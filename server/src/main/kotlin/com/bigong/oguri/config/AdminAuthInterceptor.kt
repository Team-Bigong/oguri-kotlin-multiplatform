package com.bigong.oguri.config

import com.bigong.oguri.service.AdminAuthService
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.HandlerInterceptor

@Component
class AdminAuthInterceptor(
    private val adminAuthService: AdminAuthService,
) : HandlerInterceptor {
    override fun preHandle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        handler: Any,
    ): Boolean {
        response.setHeader("Cache-Control", "no-store")
        if (request.method == HttpMethod.OPTIONS.name()) {
            return true
        }
        if (request.method == HttpMethod.POST.name() && request.requestURI in BROWSER_AUTH_PATHS) {
            return true
        }

        val authorizationHeader = request.getHeader(AUTHORIZATION_HEADER_NAME)
        if (authorizationHeader.isNullOrBlank() || !authorizationHeader.startsWith(BEARER_TOKEN_PREFIX)) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "관리자 인증 토큰이 필요합니다.")
        }

        val token = authorizationHeader.removePrefix(BEARER_TOKEN_PREFIX).trim()
        if (token.isBlank()) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "관리자 인증 토큰이 비어 있습니다.")
        }

        adminAuthService.validateAccessToken(token)
        return true
    }

    private companion object {
        private const val AUTHORIZATION_HEADER_NAME = "Authorization"
        private const val BEARER_TOKEN_PREFIX = "Bearer "
        private val BROWSER_AUTH_PATHS =
            setOf("/api/admin/v1/auth/login", "/api/admin/v1/auth/session", "/api/admin/v1/auth/logout")
    }
}
