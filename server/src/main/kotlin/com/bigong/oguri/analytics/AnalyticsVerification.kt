package com.bigong.oguri.analytics

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.OffsetDateTime
import java.util.UUID

@Service
class AnalyticsVerification(
    private val database: NamedParameterJdbcTemplate,
    private val json: ObjectMapper,
    @param:Value("\${analytics.verification.run-code:}") private val runCode: String,
) {
    val enabled: Boolean get() = AnalyticsCollector.CAMPAIGN_TOKEN.matches(runCode)

    fun check(code: String?) {
        if (!enabled || code != runCode) throw ResponseStatusException(HttpStatus.NOT_FOUND)
    }

    fun record(
        code: String, eventId: UUID, eventName: String, properties: Map<String, String>, accepted: Boolean,
    ): String {
        val status = if (accepted) "accepted" else "rejected"
        val updated = database.update(
            """
            INSERT INTO analytics_verification_events (run_code, event_id, event_name, status, properties)
            VALUES (:code, :id, :name, :status, CAST(:properties AS jsonb))
            ON CONFLICT DO NOTHING
            """.trimIndent(),
            mapOf(
                "code" to code, "id" to eventId, "name" to eventName, "status" to status,
                "properties" to json.writeValueAsString(properties),
            ),
        )
        return if (accepted && updated == 0) "duplicate" else status
    }

    fun read(code: String): List<AnalyticsVerificationEvent> {
        check(code)
        return database.query(
            """
            SELECT event_name, status, properties, received_at FROM analytics_verification_events
            WHERE run_code = :code ORDER BY received_at DESC LIMIT 100
            """.trimIndent(),
            mapOf("code" to code),
        ) { row, _ ->
            AnalyticsVerificationEvent(
                row.getString("event_name"), row.getString("status"), json.readTree(row.getString("properties")),
                row.getObject("received_at", OffsetDateTime::class.java),
            )
        }
    }
}

data class AnalyticsVerificationEvent(
    val name: String,
    val status: String,
    val properties: com.fasterxml.jackson.databind.JsonNode,
    val receivedAt: OffsetDateTime,
)
