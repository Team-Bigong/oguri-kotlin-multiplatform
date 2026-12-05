package com.bigong.oguri.service

import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.nio.charset.StandardCharsets
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey

@Service
class AdminAuthService(
    private val rememberedSessions: AdminRememberedSessions,
    @Value("\${admin.username:}")
    private val configuredUsername: String,
    @Value("\${admin.password:}")
    private val configuredPassword: String,
    @Value("\${admin.session-secret:}")
    private val configuredSessionSecret: String,
    @Value("\${admin.session-validity-seconds:28800}")
    private val sessionValiditySeconds: Long,
) {
    data class Login(val accessToken: String, val expiresInSeconds: Long, val rememberCookie: String? = null)

    fun login(
        username: String,
        password: String,
        rememberMe: Boolean,
        previousCookie: String?,
    ): Login {
        validateAdminConfiguration()

        if (username != configuredUsername || password != configuredPassword) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "관리자 계정 정보가 올바르지 않습니다.")
        }
        val remembered =
            if (rememberMe || previousCookie != null) rememberedSessions.replace(previousCookie, rememberMe) else null
        return issueAccessToken(remembered?.id).copy(rememberCookie = remembered?.cookie)
    }

    fun restoreLogin(cookie: String?): Login? {
        val sessionId = rememberedSessions.activeSessionId(cookie) ?: return null
        validateAdminConfiguration()
        return issueAccessToken(sessionId)
    }

    fun logout(cookie: String?) {
        rememberedSessions.revoke(cookie)
    }

    private fun issueAccessToken(sessionId: UUID?): Login {
        val now = Date()
        val expiration = Date(now.time + sessionValiditySeconds * MILLISECONDS_PER_SECOND)
        val token =
            Jwts
                .builder()
                .subject(configuredUsername)
                .claim(ADMIN_ROLE_CLAIM_NAME, ADMIN_ROLE_CLAIM_VALUE)
                .claim(REMEMBERED_SESSION_CLAIM_NAME, sessionId?.toString())
                .issuedAt(now)
                .expiration(expiration)
                .signWith(resolveSigningKey())
                .compact()

        return Login(token, sessionValiditySeconds)
    }

    fun validateAccessToken(token: String) {
        validateAdminConfiguration()
        val sessionId =
            try {
                val parser = Jwts.parser().verifyWith(resolveSigningKey()).build()
                val claims = parser.parseSignedClaims(token).payload
                require(claims.subject == configuredUsername && claims[ADMIN_ROLE_CLAIM_NAME] == ADMIN_ROLE_CLAIM_VALUE)
                claims.get(REMEMBERED_SESSION_CLAIM_NAME, String::class.java)?.let(UUID::fromString)
            } catch (_: JwtException) {
                throw invalidToken()
            } catch (_: IllegalArgumentException) {
                throw invalidToken()
            }
        if (sessionId != null && !rememberedSessions.isActive(sessionId)) {
            throw invalidToken()
        }
    }

    private fun invalidToken(): ResponseStatusException =
        ResponseStatusException(HttpStatus.UNAUTHORIZED, "관리자 인증 토큰이 유효하지 않습니다.")

    private fun validateAdminConfiguration() {
        if (configuredUsername.isBlank() || configuredPassword.isBlank()) {
            throw ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "ADMIN 사용자 계정 설정이 필요합니다.")
        }
        if (configuredSessionSecret.isBlank()) {
            throw ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "ADMIN_SESSION_SECRET 설정이 필요합니다.")
        }
        if (configuredSessionSecret.toByteArray(StandardCharsets.UTF_8).size < MINIMUM_SECRET_BYTE_LENGTH) {
            throw ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "ADMIN_SESSION_SECRET 길이가 너무 짧습니다.")
        }
    }

    private fun resolveSigningKey(): SecretKey = Keys.hmacShaKeyFor(configuredSessionSecret.toByteArray(StandardCharsets.UTF_8))

    private companion object {
        private const val ADMIN_ROLE_CLAIM_NAME = "role"
        private const val ADMIN_ROLE_CLAIM_VALUE = "ADMIN"
        private const val REMEMBERED_SESSION_CLAIM_NAME = "rememberedSession"
        private const val MILLISECONDS_PER_SECOND = 1000L
        private const val MINIMUM_SECRET_BYTE_LENGTH = 32
    }
}
