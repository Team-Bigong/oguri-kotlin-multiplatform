package com.bigong.oguri.repository

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

@Repository
class AdminRememberedSessionRepository(private val jdbc: JdbcClient) {
    fun save(id: UUID, expiresAt: OffsetDateTime) {
        jdbc.sql("INSERT INTO admin_remembered_sessions (id, expires_at) VALUES (:id, :expiresAt)")
            .param("id", id)
            .param("expiresAt", expiresAt)
            .update()
    }

    fun isActive(id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM admin_remembered_sessions WHERE id = :id AND expires_at > CURRENT_TIMESTAMP)")
            .param("id", id)
            .query(Boolean::class.javaObjectType)
            .single()

    fun delete(id: UUID) {
        jdbc.sql("DELETE FROM admin_remembered_sessions WHERE id = :id").param("id", id).update()
    }

    fun deleteExpired() {
        jdbc.sql("DELETE FROM admin_remembered_sessions WHERE expires_at <= CURRENT_TIMESTAMP").update()
    }
}
