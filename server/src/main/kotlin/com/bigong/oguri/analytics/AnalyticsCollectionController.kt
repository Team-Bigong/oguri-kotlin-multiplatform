package com.bigong.oguri.analytics

import com.bigong.oguri.config.AuthContext
import com.bigong.oguri.config.resolveMemberId
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import io.swagger.v3.oas.annotations.Hidden
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@Hidden
@RestController
@RequestMapping("/api/v1/analytics")
class AnalyticsCollectionController(
    private val collector: AnalyticsCollector,
    private val json: ObjectMapper,
) {
    @PostMapping("/events", consumes = ["application/json"])
    fun events(request: HttpServletRequest): List<AnalyticsReceipt> =
        collector.collect(
            read(request, object : TypeReference<List<AppAnalyticsEvent?>>() {}),
            request.resolveMemberId().takeUnless { it == AuthContext.GUEST_MEMBER_ID },
            request.getHeader("X-Analytics-Test-Run"),
        )

    @PostMapping("/web-events", consumes = ["application/json", "text/plain"])
    fun webEvents(request: HttpServletRequest): AnalyticsReceipt =
        collector.collectWeb(read(request, object : TypeReference<WebAnalyticsEvent>() {}))

    @GetMapping("/campaign")
    fun campaign(
        @RequestParam source: String,
        @RequestParam medium: String,
        @RequestParam code: String,
    ): PublicCampaign {
        val config = collector.findCampaign(source, medium, code)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
        return PublicCampaign(config.code, config.androidStoreUrl, config.iosStoreUrl)
    }

    private fun <T> read(request: HttpServletRequest, type: TypeReference<T>): T {
        val bytes = request.inputStream.readNBytes(MAX_REQUEST_BYTES + 1)
        if (bytes.size > MAX_REQUEST_BYTES) throw ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE)
        return try {
            json.readValue<T>(bytes, type) ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST)
        } catch (exception: com.fasterxml.jackson.core.JsonProcessingException) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "이벤트 형식이 올바르지 않습니다.", exception)
        }
    }

    private companion object {
        private const val MAX_REQUEST_BYTES: Int = 64 * 1024
    }
}

data class PublicCampaign(val code: String, val androidStoreUrl: String?, val iosStoreUrl: String?)
