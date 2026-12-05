package com.bigong.oguri.service

import com.bigong.oguri.repository.AdminRememberedSessionRepository
import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Date
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@Service
class AdminRememberedSessions(
    private val repository: AdminRememberedSessionRepository,
    @param:Value("\${admin.session-secret:}") private val sessionSecret: String,
    @param:Value("\${admin.username:}") private val username: String,
    @param:Value("\${admin.password:}") private val password: String,
) {
    data class Session(val id: UUID, val cookie: String)

    private val encryptionKey: SecretKey by lazy {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(sessionSecret.toByteArray(), mac.algorithm))
        val context = "oguri-admin-remembered-session-v1:${username.length}:$username:$password"
        SecretKeySpec(mac.doFinal(context.toByteArray()), "AES")
    }

    @Transactional
    fun replace(previousCookie: String?, remember: Boolean): Session? {
        revoke(previousCookie)
        if (!remember) return null

        val id = UUID.randomUUID()
        val expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plus(VALIDITY)
        val cookie =
            Jwts.builder()
                .id(id.toString())
                .expiration(Date.from(expiresAt.toInstant()))
                .encryptWith(encryptionKey, Jwts.ENC.A256GCM)
                .compact()
        repository.deleteExpired()
        repository.save(id, expiresAt)
        return Session(id, cookie)
    }

    fun activeSessionId(cookie: String?): UUID? = readId(cookie)?.takeIf(repository::isActive)

    fun isActive(id: UUID): Boolean = repository.isActive(id)

    fun revoke(cookie: String?) {
        readId(cookie)?.let(repository::delete)
    }

    private fun readId(cookie: String?): UUID? {
        if (cookie.isNullOrBlank() || sessionSecret.isBlank() || password.isBlank()) return null
        return try {
            val claims = Jwts.parser().decryptWith(encryptionKey).build().parseEncryptedClaims(cookie).payload
            if (claims.expiration == null) return null
            UUID.fromString(claims.id ?: return null)
        } catch (_: JwtException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        val VALIDITY: Duration = Duration.ofDays(30)
    }
}
