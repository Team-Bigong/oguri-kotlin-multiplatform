package com.bigong.oguri.controller

import com.bigong.oguri.dto.request.AdminLoginRequest
import com.bigong.oguri.dto.response.AdminLoginResponse
import com.bigong.oguri.service.AdminAuthService
import com.bigong.oguri.service.AdminRememberedSessions
import io.swagger.v3.oas.annotations.Hidden
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseCookie
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.CookieValue
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

@Hidden
@RestController
@RequestMapping("/api/admin/v1/auth")
class AdminAuthController(
    private val adminAuthService: AdminAuthService,
) {
    @PostMapping("/login")
    fun login(
        @RequestBody request: AdminLoginRequest,
        @CookieValue(name = REMEMBER_COOKIE, required = false) previousCookie: String?,
        response: HttpServletResponse,
    ): AdminLoginResponse {
        val (accessToken, expiresInSeconds, rememberCookie) =
            adminAuthService.login(request.username, request.password, request.rememberMe, previousCookie)
        if (request.rememberMe || previousCookie != null) {
            writeCookie(response, rememberCookie)
        }
        return AdminLoginResponse(accessToken, expiresInSeconds)
    }

    @PostMapping("/session", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun restore(
        @CookieValue(name = REMEMBER_COOKIE, required = false) cookie: String?,
    ): ResponseEntity<AdminLoginResponse> {
        val (accessToken, expiresInSeconds) = adminAuthService.restoreLogin(cookie) ?: return ResponseEntity.noContent().build()
        return ResponseEntity.ok(AdminLoginResponse(accessToken, expiresInSeconds))
    }

    @PostMapping("/logout", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun logout(
        @CookieValue(name = REMEMBER_COOKIE, required = false) cookie: String?,
        response: HttpServletResponse,
    ): ResponseEntity<Void> {
        adminAuthService.logout(cookie)
        writeCookie(response, null)
        return ResponseEntity.noContent().build()
    }

    private fun writeCookie(response: HttpServletResponse, value: String?) {
        val cookie =
            ResponseCookie.from(REMEMBER_COOKIE, value.orEmpty())
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/api/admin/v1/auth")
                .maxAge(if (value == null) Duration.ZERO else AdminRememberedSessions.VALIDITY)
                .build()
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString())
    }

    private companion object {
        private const val REMEMBER_COOKIE = "__Secure-oguri-admin-remember"
    }
}
