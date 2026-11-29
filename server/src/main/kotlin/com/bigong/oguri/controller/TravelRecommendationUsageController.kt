package com.bigong.oguri.controller

import com.bigong.oguri.config.AuthContext
import com.bigong.oguri.config.resolveMemberId
import com.bigong.oguri.config.resolveTravelUsageSession
import com.bigong.oguri.repository.TravelRecommendationEntryKind
import com.bigong.oguri.repository.TravelRecommendationSource
import com.bigong.oguri.repository.TravelUsageRepository
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@RestController
class TravelRecommendationUsageController(
    private val usage: TravelUsageRepository,
) {
    @PostMapping("/api/v1/travel-recommendation-entries")
    fun record(
        request: HttpServletRequest,
        @RequestBody body: TravelRecommendationEntryRequest,
    ): ResponseEntity<Void> {
        val sessionId =
            request.resolveTravelUsageSessionSafely()
                ?: return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build()
        val member = request.resolveMemberId().takeUnless { it == AuthContext.GUEST_MEMBER_ID }
        val signedIn = member != null
        val now = Instant.now()
        val flowTime = body.occurredAt
        if ((body.flowId == null) != (flowTime == null) ||
            (flowTime != null && (flowTime.isBefore(now.minus(MAX_FLOW_EVENT_AGE)) || flowTime.isAfter(now.plus(MAX_CLOCK_SKEW))))
        ) {
            return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build()
        }
        if (!signedIn && body.kind == TravelRecommendationEntryKind.LOGIN_RESUMED) {
            return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build()
        }
        usage.recordRecommendationEntry(sessionId, body.source, body.kind, signedIn)
        if (body.flowId != null && flowTime != null && member?.startsWith("MOCK_") != true) {
            usage.recordRecommendationFlowStep(body.flowId, body.source, body.kind, flowTime.atOffset(ZoneOffset.UTC), member)
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build()
    }

    private companion object {
        private val MAX_FLOW_EVENT_AGE: Duration = Duration.ofDays(7)
        private val MAX_CLOCK_SKEW: Duration = Duration.ofMinutes(5)
    }

    private fun HttpServletRequest.resolveTravelUsageSessionSafely(): UUID? =
        try {
            resolveTravelUsageSession()
        } catch (_: IllegalArgumentException) {
            null
        }
}

data class TravelRecommendationEntryRequest(
    val source: TravelRecommendationSource,
    val kind: TravelRecommendationEntryKind,
    val flowId: UUID? = null,
    val occurredAt: Instant? = null,
)
