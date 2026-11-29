package com.bigong.oguri.core.analytics

import com.bigong.oguri.core.network.ANALYTICS_DEBUG_ENABLED
import com.bigong.oguri.core.network.ANALYTICS_TEST_RUN_CODE
import com.bigong.oguri.core.network.AuthTokenStore
import com.bigong.oguri.core.network.BASE_URL
import com.bigong.oguri.core.network.isDebugPlatformBuild
import com.bigong.oguri.core.network.providePlatformHttpClientEngineFactory
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

fun trackOguriEvent(eventName: String, eventProperties: Map<String, String> = emptyMap()) {
    if (analyticsEnabled()) {
        OguriEventCollector.record(eventName, eventProperties)
    }
}

internal fun analyticsEnabled(): Boolean = BASE_URL.isNotBlank() && (!isDebugPlatformBuild() || ANALYTICS_DEBUG_ENABLED)

internal fun trackOguriScreen(screen: String, properties: Map<String, String> = emptyMap()) {
    trackOguriEvent(OguriAnalyticsEvent.SCREEN_VIEWED, properties + (OguriAnalyticsProperty.SCREEN to screen))
}

internal fun recommendationPeriodKey(start: Any, end: Any): String = "$start/$end"

internal data class AnalyticsDevice(
    val platform: String,
    val appVersion: String?,
    val osVersion: String?,
    val manufacturer: String?,
    val model: String?,
)

internal data class AnalyticsCampaignLink(val source: String, val medium: String, val code: String)

internal expect fun analyticsDevice(): AnalyticsDevice
internal expect fun readAnalyticsStorage(key: String): String?
internal expect fun writeAnalyticsStorage(key: String, value: String)
internal expect suspend fun playInstallCampaign(): AnalyticsCampaignLink?

@OptIn(ExperimentalUuidApi::class)
internal object OguriEventCollector {
    private const val MAX_PENDING_EVENTS: Int = 250
    private const val MAX_BATCH_SIZE: Int = 50
    private val storageSuffix = if (ANALYTICS_TEST_RUN_CODE.isEmpty()) "" else "_verification_$ANALYTICS_TEST_RUN_CODE"
    private val storageKey = "oguri_analytics_queue_v1$storageSuffix"
    private const val INSTALLATION_KEY: String = "oguri_analytics_installation_v1"
    private val installationObservedKey = "oguri_analytics_installation_observed_v1$storageSuffix"
    private const val MAX_ENGAGEMENT_MILLISECONDS: Long = 1_800_000L
    private const val MAX_RETRY_MILLISECONDS: Long = 300_000L

    private val commands = Channel<Command>(capacity = 128)
    private val running = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    fun record(name: String, properties: Map<String, String>) {
        commands.trySend(Command.Record(name, properties, AuthTokenStore.currentSession(), Clock.System.now()))
    }

    fun resume() {
        if (analyticsEnabled()) commands.trySend(Command.Resume)
    }

    fun pause() {
        if (analyticsEnabled()) commands.trySend(Command.Pause)
    }

    fun visible() {
        if (analyticsEnabled()) commands.trySend(Command.Visible(AuthTokenStore.currentSession(), Clock.System.now()))
    }

    fun entry(type: String, campaign: AnalyticsCampaignLink?) {
        if (analyticsEnabled()) commands.trySend(Command.Entry(type, campaign, AuthTokenStore.currentSession(), Clock.System.now()))
    }

    suspend fun run() {
        if (!analyticsEnabled()) return
        running.withLock { withContext(Dispatchers.IO) { collectForAppLifetime() } }
    }

    private suspend fun collectForAppLifetime() = coroutineScope {
        val client = HttpClient(providePlatformHttpClientEngineFactory()) {
            install(ContentNegotiation) { json(json) }
            install(HttpTimeout) { requestTimeoutMillis = 10_000 }
            followRedirects = false
        }
        val device = analyticsDevice()
        val installation = readAnalyticsStorage(INSTALLATION_KEY) ?: Uuid.random().toString().also {
            writeAnalyticsStorage(INSTALLATION_KEY, it)
        }
        val queue = EventQueue(installation, device)
        try {
            launch(Dispatchers.IO) {
                AuthTokenStore.sessions.distinctUntilChangedBy { it.version }.collectLatest { session ->
                    queue.retainAccount(session)
                    queue.deliver(client, session)
                }
            }
            launch(Dispatchers.IO) {
                if (readAnalyticsStorage(installationObservedKey) == null) {
                    val firstObserved = Clock.System.now()
                    val code = playInstallCampaign()?.encoded()
                    queue.add(listOf(queue.event(OguriAnalyticsEvent.APP_INSTALLATION_OBSERVED, firstObserved, null, null, null, code)))
                    writeAnalyticsStorage(installationObservedKey, "true")
                }
            }
            var currentSessionId: String? = null
            var sequence = 0L
            var sessionCampaign: String? = null
            var foregroundPending = true
            var engagement: Engagement? = null

            suspend fun closeEngagement() {
                val current = engagement ?: return
                engagement = null
                val duration = current.started.elapsedNow().inWholeMilliseconds.coerceAtMost(MAX_ENGAGEMENT_MILLISECONDS)
                if (duration <= 0 || AuthTokenStore.currentSession().version != current.account.version) return
                queue.add(listOf(queue.event(
                    OguriAnalyticsEvent.APP_ENGAGEMENT_RECORDED, Clock.System.now(), current.account.accountKey,
                    current.session, ++sequence, sessionCampaign, mapOf("duration_millis" to duration.toString()),
                )))
            }

            suspend fun observe(name: String?, properties: Map<String, String>, account: AuthTokenStore.Session, at: Instant, campaign: String? = null) {
                if (AuthTokenStore.currentSession().version != account.version || (account.tokens != null && account.accountKey == null)) return
                val session = travelUsageSession.current(account.version) ?: return
                val accountKey = account.accountKey.takeIf { account.tokens != null }
                val captured = mutableListOf<PendingEvent>()
                if (currentSessionId != session) {
                    closeEngagement()
                    currentSessionId = session
                    sequence = 0
                    sessionCampaign = campaign
                    captured += queue.event(OguriAnalyticsEvent.APP_SESSION_STARTED, at, accountKey, session, ++sequence, sessionCampaign)
                }
                if (foregroundPending && name != OguriAnalyticsEvent.APP_ENTRY_OBSERVED) {
                    foregroundPending = false
                    captured += queue.event(OguriAnalyticsEvent.APP_FOREGROUNDED, at, accountKey, session, ++sequence, sessionCampaign)
                }
                if (name == OguriAnalyticsEvent.SCREEN_VIEWED || name == null) {
                    closeEngagement()
                    engagement = Engagement(account, session, TimeSource.Monotonic.markNow())
                }
                if (name != null) captured += queue.event(name, at, accountKey, session, ++sequence, campaign ?: sessionCampaign, properties)
                queue.add(captured)
            }

            for (command in commands) {
                when (command) {
                    Command.Resume -> foregroundPending = true
                    Command.Pause -> closeEngagement()
                    is Command.Visible -> if (foregroundPending) observe(null, emptyMap(), command.account, command.at)
                    is Command.Record -> observe(command.name, command.properties, command.account, command.at)
                    is Command.Entry -> {
                        // Entry display must not wait on campaign lookup. Resolve the registered code when the batch reaches the server.
                        val entryProperties = mapOf(OguriAnalyticsProperty.ENTRY_TYPE to command.type)
                        observe(OguriAnalyticsEvent.APP_ENTRY_OBSERVED, entryProperties, command.account, command.at, command.campaign?.encoded())
                    }
                }
            }
        } finally {
            client.close()
        }
    }

    private fun AnalyticsCampaignLink.encoded(): String = "$source/$medium/$code"

    private class EventQueue(private val installation: String, private val device: AnalyticsDevice) {
        private val mutex = Mutex()
        private val signal = Channel<Unit>(Channel.CONFLATED)
        private var pending = runCatching {
            json.decodeFromString<List<PendingEvent>>(readAnalyticsStorage(storageKey).orEmpty())
        }.getOrDefault(emptyList())

        fun event(
            name: String, at: Instant, account: String?, session: String?, sequence: Long?, campaign: String?,
            properties: Map<String, String> = emptyMap(),
        ): PendingEvent = PendingEvent(
            account, AnalyticsPayload(
                Uuid.random().toString(), name, 1, at.toString(), session, sequence, installation.takeIf { account == null },
                device.platform, device.appVersion, device.osVersion, device.manufacturer, device.model, campaign, properties,
            ),
        )

        suspend fun add(events: List<PendingEvent>) {
            mutex.withLock {
                val active = AuthTokenStore.currentSession()
                val accepted = events.filter { it.account == null || (active.tokens != null && it.account == active.accountKey) }
                save((pending + accepted).takeLast(MAX_PENDING_EVENTS))
            }
            signal.trySend(Unit)
        }

        suspend fun retainAccount(session: AuthTokenStore.Session) {
            mutex.withLock { save(pending.filter { it.account == null || (session.tokens != null && it.account == session.accountKey) }) }
            signal.trySend(Unit)
        }

        suspend fun deliver(client: HttpClient, session: AuthTokenStore.Session) {
            var waitMillis = 1_000L
            for (notification in signal) {
                while (true) {
                    val batch = nextBatch()
                    if (batch.isEmpty()) break
                    val account = batch.first().account
                    val current = AuthTokenStore.currentSession()
                    if (current.version != session.version) return
                    val token = if (account == null) null else current.tokens?.accessToken.takeIf { current.accountKey == account }
                    if (account != null && token == null) break
                    val finished = send(client, batch, token)
                    if (finished.isNotEmpty()) {
                        mutex.withLock { save(pending.filterNot { it.event.eventId in finished }) }
                        waitMillis = 1_000L
                    } else {
                        delay(waitMillis)
                        waitMillis = (waitMillis * 2).coerceAtMost(MAX_RETRY_MILLISECONDS)
                    }
                }
            }
        }

        private suspend fun nextBatch(): List<PendingEvent> =
            mutex.withLock {
                val cutoff = Clock.System.now() - 7.days
                val current = pending.filter { Instant.parse(it.event.occurredAt) >= cutoff }
                if (current.size != pending.size) save(current)
                val account = current.firstOrNull()?.account
                current.filter { it.account == account }.take(MAX_BATCH_SIZE)
            }

        private fun save(next: List<PendingEvent>) {
            if (pending == next) return
            pending = next
            writeAnalyticsStorage(storageKey, json.encodeToString(next))
        }

        private suspend fun send(client: HttpClient, batch: List<PendingEvent>, token: String?): Set<String> =
            try {
                val response = client.post("$BASE_URL/api/v1/analytics/events") {
                    contentType(ContentType.Application.Json)
                    token?.let(::bearerAuth)
                    if (ANALYTICS_TEST_RUN_CODE.isNotEmpty()) header("X-Analytics-Test-Run", ANALYTICS_TEST_RUN_CODE)
                    setBody(batch.map { it.event })
                }
                when {
                    response.status.isSuccess() -> response.body<List<Receipt>>()
                        .filter { it.status in setOf("accepted", "duplicate", "rejected") }.mapNotNull(Receipt::eventId).toSet()
                    response.status.value in setOf(400, 403, 413, 415, 422) -> batch.map { it.event.eventId }.toSet()
                    else -> emptySet()
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                emptySet()
            }
    }

    private sealed interface Command {
        data object Resume : Command
        data object Pause : Command
        data class Visible(val account: AuthTokenStore.Session, val at: Instant) : Command
        data class Record(val name: String, val properties: Map<String, String>, val account: AuthTokenStore.Session, val at: Instant) : Command
        data class Entry(val type: String, val campaign: AnalyticsCampaignLink?, val account: AuthTokenStore.Session, val at: Instant) : Command
    }

    private data class Engagement(val account: AuthTokenStore.Session, val session: String, val started: TimeSource.Monotonic.ValueTimeMark)

    @Serializable private data class Receipt(val eventId: String?, val status: String)
    @Serializable private data class PendingEvent(val account: String?, val event: AnalyticsPayload)

    @Serializable
    private data class AnalyticsPayload(
        val eventId: String, val name: String, val schemaVersion: Int, val occurredAt: String, val sessionId: String?,
        val sessionSequence: Long?, val installationId: String?, val platform: String, val appVersion: String?, val osVersion: String?,
        val deviceManufacturer: String?, val deviceModel: String?, val campaignCode: String?, val properties: Map<String, String>,
    )
}

private val campaignToken = Regex("[a-z0-9][a-z0-9_-]{0,63}")

internal fun analyticsCampaignFromQuery(query: String): AnalyticsCampaignLink? =
    runCatching {
        if (query.length > 1_024) return null
        val values = io.ktor.http.parseQueryString(query)
        fun token(key: String): String? = values.getAll(key)?.singleOrNull()?.takeIf(campaignToken::matches)
        AnalyticsCampaignLink(
            token("utm_source") ?: return null,
            token("utm_medium") ?: return null,
            token("utm_campaign") ?: return null,
        )
    }.getOrNull()

internal fun analyticsCampaignFromUrl(url: String): AnalyticsCampaignLink? =
    analyticsCampaignFromQuery(url.substringAfter('?', "").substringBefore('#'))
