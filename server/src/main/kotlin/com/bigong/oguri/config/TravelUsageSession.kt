package com.bigong.oguri.config

import com.bigong.oguri.analytics.AnalyticsCollector
import jakarta.servlet.http.HttpServletRequest
import java.util.UUID

fun HttpServletRequest.resolveTravelUsageSession(): UUID? = getHeader("X-Travel-Session")?.let { UUID.fromString(it) }

data class AnalyticsActionContext(val sessionId: UUID? = null, val platform: String? = null)

fun HttpServletRequest.analyticsActionContext(): AnalyticsActionContext =
    AnalyticsActionContext(
        sessionId = runCatching { resolveTravelUsageSession() }.getOrNull(),
        platform = getHeader("X-Analytics-Platform")?.takeIf(AnalyticsCollector.PLATFORMS::contains),
    )
