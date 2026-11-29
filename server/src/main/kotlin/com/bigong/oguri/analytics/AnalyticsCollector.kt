package com.bigong.oguri.analytics

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.HexFormat
import java.util.UUID

@Service
class AnalyticsCollector(
    private val database: NamedParameterJdbcTemplate,
    private val json: ObjectMapper,
    private val verification: AnalyticsVerification,
    @param:Value("\${analytics.collection.enabled:true}") private val enabled: Boolean,
) {
    @Transactional
    fun collect(events: List<AppAnalyticsEvent?>, memberId: String?, testCode: String? = null): List<AnalyticsReceipt> {
        ensureEnabled()
        if (events.size !in 1..MAX_BATCH_SIZE) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "이벤트는 한 번에 1~50건까지 전송할 수 있습니다.")
        }
        if (testCode != null) verification.check(testCode)
        val now = Instant.now()
        // Lock the member row for this batch so withdrawal and the analytics FK cannot race.
        val activeMember =
            memberId == null || ((testCode != null || !memberId.startsWith("MOCK_")) && database.queryForList(
                "SELECT id FROM members WHERE id = :id FOR KEY SHARE",
                mapOf("id" to memberId),
                String::class.java,
            ).isNotEmpty())
        val receipts = events.map { event ->
            AnalyticsReceipt(event?.eventId, if (activeMember && event != null) receiveApp(event, memberId, now, testCode) else "rejected")
        }
        if (testCode == null) recordReception(receipts.map(AnalyticsReceipt::status))
        return receipts
    }

    @Transactional
    fun collectWeb(event: WebAnalyticsEvent): AnalyticsReceipt {
        ensureEnabled()
        val definition = AnalyticsEvents.definitions[event.name]
        val properties = buildMap {
            put("page", event.page)
            event.store?.let { put("store", it) }
        }
        val status =
            if (definition?.origin != "WEB" ||
                (event.name == "web_store_link_clicked") != (event.store != null) ||
                properties.any { (key, value) -> key !in definition.properties || !AnalyticsEvents.validProperty(key, value) }
            ) {
                "rejected"
            } else {
                val campaign = findCampaign(event.source, event.medium, event.campaign)
                insert(
                    id = event.eventId,
                    definition = definition,
                    occurredAt = Instant.now(),
                    sessionId = event.pageId,
                    campaignCode = campaign?.code,
                    properties = properties,
                )
            }
        recordReception(listOf(status))
        return AnalyticsReceipt(event.eventId, status)
    }

    fun findCampaign(source: String?, medium: String?, code: String?): AnalyticsCampaign? {
        if (listOf(source, medium, code).any { it == null || !CAMPAIGN_TOKEN.matches(it) }) return null
        return database.query(
            "SELECT * FROM analytics_campaigns WHERE code = :code AND source = :source AND medium = :medium",
            mapOf("code" to code, "source" to source, "medium" to medium),
        ) { row, _ ->
            AnalyticsCampaign(
                row.getString("code"), row.getString("name"), row.getString("source"), row.getString("medium"),
                row.getString("android_store_url"), row.getString("ios_store_url"),
            )
        }.firstOrNull()
    }

    /** Joins the calling business transaction so facts roll back with the product action. */
    fun confirm(
        name: String,
        memberId: String,
        sessionId: UUID? = null,
        platform: String? = null,
        properties: Map<String, String> = emptyMap(),
    ) {
        if (!enabled || memberId.startsWith("MOCK_")) return
        val definition = AnalyticsEvents.definitions.getValue(name)
        require(definition.origin == "SERVER")
        insert(
            UUID.randomUUID(), definition, Instant.now(), memberId = memberId, sessionId = sessionId,
            platform = platform?.takeIf(PLATFORMS::contains),
            properties = properties.filter { (key, value) -> key in definition.properties && AnalyticsEvents.validProperty(key, value) },
        )
    }

    private fun receiveApp(event: AppAnalyticsEvent, memberId: String?, now: Instant, testCode: String?): String {
        val id = event.eventId ?: return "rejected"
        val definition = AnalyticsEvents.definitions[event.name]
        fun reject(): String =
            if (testCode == null) "rejected" else verification.record(testCode, id, definition?.name ?: "unknown", emptyMap(), false)
        val time = event.occurredAt ?: return reject()
        if (definition == null) return reject()
        val installation = event.name == "app_installation_observed"
        if (definition.origin != "APP" || event.schemaVersion != 1 || event.platform !in PLATFORMS ||
            time.isBefore(now.minus(MAX_EVENT_AGE)) || time.isAfter(now.plus(MAX_CLOCK_SKEW)) ||
            (installation && memberId != null) ||
            (memberId == null && event.installationId == null) ||
            (!installation && (event.sessionId == null || (event.sessionSequence ?: 0L) < 1)) ||
            event.properties.any { (key, value) -> key !in definition.properties || !AnalyticsEvents.validProperty(key, value) }
        ) {
            return reject()
        }
        if (testCode != null) return verification.record(testCode, id, definition.name, event.properties, true)
        val installationHash = event.installationId?.takeIf { memberId == null }?.let {
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(it.toString().toByteArray()))
        }
        val campaign = event.campaignCode?.takeIf { it.length <= 194 }?.split('/')?.takeIf { it.size == 3 }?.let {
            findCampaign(it[0], it[1], it[2])?.code
        }
        return insert(
            id, definition, time, memberId, installationHash, event.sessionId, event.sessionSequence,
            event.platform, event.appVersion?.takeIf(VERSION::matches),
            event.osVersion?.takeIf(VERSION::matches),
            event.deviceManufacturer?.takeIf(DEVICE_FIELD::matches),
            event.deviceModel?.takeIf(DEVICE_FIELD::matches), campaign, event.properties,
        )
    }

    private fun insert(
        id: UUID,
        definition: AnalyticsEventDefinition,
        occurredAt: Instant,
        memberId: String? = null,
        installationHash: String? = null,
        sessionId: UUID? = null,
        sequence: Long? = null,
        platform: String? = null,
        version: String? = null,
        os: String? = null,
        manufacturer: String? = null,
        model: String? = null,
        campaignCode: String? = null,
        properties: Map<String, String> = emptyMap(),
    ): String {
        val changed = database.update(
            """
            INSERT INTO analytics_events (
                event_id, event_name, origin, occurred_at, member_id, installation_hash, session_id, session_sequence,
                platform, app_version, os_version, device_manufacturer, device_model, campaign_code, properties
            ) VALUES (
                :id, :name, :origin, :occurred, :member, :installation, :session, :sequence,
                :platform, :version, :os, :manufacturer, :model, :campaign, CAST(:properties AS jsonb)
            ) ON CONFLICT DO NOTHING
            """.trimIndent(),
            mapOf(
                "id" to id, "name" to definition.name, "origin" to definition.origin, "occurred" to OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC),
                "member" to memberId, "installation" to installationHash, "session" to sessionId, "sequence" to sequence,
                "platform" to platform, "version" to version, "os" to os, "manufacturer" to manufacturer, "model" to model,
                "campaign" to campaignCode, "properties" to json.writeValueAsString(properties),
            ),
        )
        return if (changed == 1) "accepted" else "duplicate"
    }

    private fun recordReception(statuses: List<String>) {
        database.update(
            """
            INSERT INTO analytics_reception_minutes (minute, accepted, duplicate, rejected)
            VALUES (date_trunc('minute', statement_timestamp()), :accepted, :duplicate, :rejected)
            ON CONFLICT (minute) DO UPDATE SET
                accepted = analytics_reception_minutes.accepted + EXCLUDED.accepted,
                duplicate = analytics_reception_minutes.duplicate + EXCLUDED.duplicate,
                rejected = analytics_reception_minutes.rejected + EXCLUDED.rejected
            """.trimIndent(),
            listOf("accepted", "duplicate", "rejected").associateWith { status -> statuses.count { it == status } },
        )
    }

    private fun ensureEnabled() {
        if (!enabled) throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "이벤트 수집이 일시 중단되었습니다.")
    }

    companion object {
        const val MAX_BATCH_SIZE: Int = 50
        val PLATFORMS: Set<String> = setOf("Android", "iOS")
        val CAMPAIGN_TOKEN: Regex = Regex("[a-z0-9][a-z0-9_-]{0,63}")
        private val MAX_EVENT_AGE: Duration = Duration.ofDays(7)
        private val MAX_CLOCK_SKEW: Duration = Duration.ofMinutes(5)
        private val VERSION: Regex = Regex("[0-9]{1,6}(?:[.][0-9]{1,6}){0,4}")
        private val DEVICE_FIELD: Regex = Regex("[A-Za-z0-9][A-Za-z0-9 ._(),+-]{0,63}")
    }
}

data class AnalyticsCampaign(
    val code: String,
    val name: String,
    val source: String,
    val medium: String,
    val androidStoreUrl: String? = null,
    val iosStoreUrl: String? = null,
)
