package com.bigong.oguri.data.repository

import com.bigong.oguri.core.network.AuthTokenStore
import com.bigong.oguri.core.network.BASE_URL
import com.bigong.oguri.core.network.RequestAccessToken
import com.bigong.oguri.data.local.TravelRecoveryFile
import com.bigong.oguri.data.local.travelRecoveryStorage
import com.bigong.oguri.data.remote.AuthRequestExecutor
import com.bigong.oguri.data.remote.AuthSessionChangedException
import com.bigong.oguri.domain.model.TravelExpenseInput
import com.bigong.oguri.domain.model.TravelLedger
import com.bigong.oguri.domain.model.TravelLedgerChange
import com.bigong.oguri.domain.model.TravelLedgerCommand
import com.bigong.oguri.domain.model.TravelLedgerException
import com.bigong.oguri.domain.model.TravelLedgerFailure
import com.bigong.oguri.domain.model.TravelLedgerLeavePreview
import com.bigong.oguri.domain.model.TravelLedgerMutation
import com.bigong.oguri.domain.model.TravelLedgerRate
import com.bigong.oguri.domain.repository.TravelLedgerRepository
import dev.zacsweers.metro.Inject
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@Inject
internal class DefaultTravelLedgerRepository(
    private val client: HttpClient,
    private val auth: AuthRequestExecutor,
) : TravelLedgerRepository {
    private val sessionVersion: Long = AuthTokenStore.currentSession().version

    override suspend fun load(planId: String): TravelLedger =
        request<TravelLedger>(planId).also { snapshot -> update(planId) { it.remember(snapshot) } }

    override suspend fun cached(planId: String): TravelLedger? = access { it[planId]?.snapshot }

    override suspend fun pending(planId: String): TravelLedgerCommand? = access { it[planId]?.pending }

    override suspend fun forget(planId: String) {
        access { it.remove(planId) }
    }

    override suspend fun rate(planId: String, currency: String): TravelLedgerRate =
        request(planId, "/rates/${currency.encodeURLPathPart()}")

    override suspend fun leavePreview(planId: String): TravelLedgerLeavePreview = request(planId, "/leave-preview")

    override suspend fun change(planId: String, command: TravelLedgerCommand): TravelLedgerMutation {
        val change = command.change
        val path = when (change) {
            is TravelLedgerChange.Add -> "/expenses"
            is TravelLedgerChange.Edit -> "/expenses/${change.id.encodeURLPathPart()}"
            is TravelLedgerChange.Delete -> "/expenses/${change.id.encodeURLPathPart()}/delete"
            is TravelLedgerChange.Restore -> "/expenses/${change.id.encodeURLPathPart()}/restore"
            is TravelLedgerChange.SetBudget -> "/budget"
            is TravelLedgerChange.RemoveBudget -> "/budget/remove"
            is TravelLedgerChange.Complete -> "/settlements"
            is TravelLedgerChange.Cancel -> "/settlements/${change.settlementId.encodeURLPathPart()}/cancel"
        }
        val method = when (change) {
            is TravelLedgerChange.Edit, is TravelLedgerChange.SetBudget -> HttpMethod.Put
            else -> HttpMethod.Post
        }
        val input = buildJsonObject {
            put("requestId", command.id)
            when (change) {
                is TravelLedgerChange.Add -> put("expense", Json.encodeToJsonElement(TravelExpenseInput.serializer(), change.expense))
                is TravelLedgerChange.Edit -> {
                    put("expectedRevision", change.revision)
                    put("expense", Json.encodeToJsonElement(TravelExpenseInput.serializer(), change.expense))
                }
                is TravelLedgerChange.Delete -> put("expectedRevision", change.revision)
                is TravelLedgerChange.Restore -> put("deleteRequestId", change.deleteRequestId)
                is TravelLedgerChange.SetBudget -> {
                    put("expectedRevision", change.revision)
                    put("amountKrw", change.amountKrw)
                }
                is TravelLedgerChange.RemoveBudget -> put("expectedRevision", change.revision)
                is TravelLedgerChange.Complete -> {
                    put("expectedRevision", change.revision)
                    put("payerId", change.transfer.payerId)
                    put("recipientId", change.transfer.recipientId)
                    put("amountKrw", change.transfer.amountKrw)
                }
                is TravelLedgerChange.Cancel -> put("expectedRevision", change.revision)
            }
        }
        update(planId) { it.copy(pending = command, pendingAt = now()) }
        return try {
            request<TravelLedgerMutation>(planId, path, method, input).also { result ->
                update(planId) { it.remember(result.ledger).copy(pending = null) }
            }
        } catch (exception: TravelLedgerException) {
            if (exception.failure !in setOf(TravelLedgerFailure.CONNECTION, TravelLedgerFailure.UNAVAILABLE)) {
                update(planId) { it.copy(pending = null) }
            }
            throw exception
        }
    }

    private suspend inline fun <reified Result> request(
        planId: String,
        suffix: String = "",
        verb: HttpMethod = HttpMethod.Get,
        body: JsonObject? = null,
    ): Result =
        try {
            auth.executeForSession(sessionVersion) { token ->
                client.request("$BASE_URL/api/v1/trips/${planId.encodeURLPathPart()}/ledger$suffix") {
                    timeout { requestTimeoutMillis = 20_000 }
                    method = verb
                    attributes.put(RequestAccessToken, token)
                    if (body != null) {
                        contentType(ContentType.Application.Json)
                        setBody(body)
                    }
                }.body()
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: AuthSessionChangedException) {
            throw TravelLedgerException(TravelLedgerFailure.UNAVAILABLE, cause = exception)
        } catch (exception: ResponseException) {
            val status = exception.response.status
            val error = try {
                exception.response.body<LedgerError>()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            val failure = when (status) {
                HttpStatusCode.Unauthorized, HttpStatusCode.NotFound, HttpStatusCode.Gone -> TravelLedgerFailure.UNAVAILABLE
                HttpStatusCode.BadRequest, HttpStatusCode.Forbidden -> TravelLedgerFailure.INVALID
                HttpStatusCode.Conflict -> when (error?.code) {
                    "LEDGER_EXPENSE_DELETED" -> TravelLedgerFailure.EXPENSE_DELETED
                    "LEDGER_UNDO_UNAVAILABLE" -> TravelLedgerFailure.UNDO_UNAVAILABLE
                    else -> TravelLedgerFailure.CONFLICT
                }
                else -> if (error?.code == "LEDGER_RATE_UNAVAILABLE") TravelLedgerFailure.RATE_UNAVAILABLE else TravelLedgerFailure.CONNECTION
            }
            if (failure == TravelLedgerFailure.UNAVAILABLE) forget(planId)
            error?.ledger?.let { latest -> update(planId) { it.remember(latest) } }
            throw TravelLedgerException(failure, error?.ledger, exception)
        } catch (exception: Exception) {
            throw TravelLedgerException(TravelLedgerFailure.CONNECTION, cause = exception)
        }

    private suspend fun update(planId: String, transform: (StoredLedger) -> StoredLedger) {
        access { entries -> entries[planId] = transform(entries[planId] ?: StoredLedger()) }
    }

    private suspend fun <Result> access(block: (MutableMap<String, StoredLedger>) -> Result): Result? =
        withContext(Dispatchers.Default) {
            try {
                travelRecoveryStorage(TravelRecoveryFile.LEDGER).access storage@{ raw, write ->
                    val session = AuthTokenStore.currentSession()
                    val account = session.accountKey
                    if (session.version != sessionVersion || session.tokens == null || account == null) return@storage null
                    val existing = raw?.let { runCatching { Json.decodeFromString<LedgerVault>(it) }.getOrNull() }
                    val time = now()
                    val entries = existing?.takeIf { it.account == account }?.entries.orEmpty()
                        .mapValues { (_, entry) ->
                            entry.copy(
                                snapshot = entry.snapshot?.takeIf { time - entry.snapshotAt in 0..SNAPSHOT_TTL },
                                pending = entry.pending?.takeIf { time - entry.pendingAt in 0..PENDING_TTL },
                            )
                        }.toMutableMap()
                    val result = block(entries)
                    val updated = entries.filterValues { it.snapshot != null || it.pending != null }
                    if (updated.isEmpty()) {
                        if (raw != null) write(null)
                    } else if (updated != existing?.entries || account != existing.account) {
                        write(Json.encodeToString(LedgerVault(account, updated)))
                    }
                    result
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                null
            }
        }

    private fun StoredLedger.remember(ledger: TravelLedger): StoredLedger =
        if ((snapshot?.revision ?: -1) > ledger.revision) this else copy(snapshot = ledger, snapshotAt = now())

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    private companion object {
        val SNAPSHOT_TTL: Long = 15.minutes.inWholeMilliseconds
        val PENDING_TTL: Long = 24.hours.inWholeMilliseconds
    }
}

@Serializable
private data class LedgerError(val code: String, val ledger: TravelLedger? = null)

@Serializable
private data class StoredLedger(
    val snapshot: TravelLedger? = null,
    val snapshotAt: Long = 0,
    val pending: TravelLedgerCommand? = null,
    val pendingAt: Long = 0,
)

@Serializable
private data class LedgerVault(val account: String, val entries: Map<String, StoredLedger>)
