package com.bigong.oguri.analytics

import com.fasterxml.jackson.annotation.JsonIgnore
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

internal val analyticsTimeZone: ZoneId = ZoneId.of("Asia/Seoul")

data class AnalyticsFilters(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val platform: String? = null,
    val comparison: Boolean = false,
    val appVersion: String? = null,
    val osVersion: String? = null,
    val deviceManufacturer: String? = null,
    val deviceModel: String? = null,
    val event: String? = null,
    val property: String? = null,
    val value: String? = null,
    val campaign: String? = null,
    val source: String? = null,
    val medium: String? = null,
    val store: String? = null,
    val page: String? = null,
    val destination: Int? = null,
    val period: String? = null,
    val entry: String? = null,
    val dimension: String? = null,
    val activityWindow: Int = 1,
    val acquisition: String? = null,
)

data class AnalyticsWindow(val from: LocalDate, val to: LocalDate, val generatedAt: OffsetDateTime) {
    @get:JsonIgnore
    val start: OffsetDateTime get() = from.atStartOfDay(analyticsTimeZone).toOffsetDateTime()
    @get:JsonIgnore
    val end: OffsetDateTime get() = to.plusDays(1).atStartOfDay(analyticsTimeZone).toOffsetDateTime()
    @get:JsonIgnore
    val previous: AnalyticsWindow get() = copy(from = from.minusDays(ChronoUnit.DAYS.between(from, to) + 1), to = from.minusDays(1))

    companion object {
        fun resolve(filters: AnalyticsFilters, now: Instant = Instant.now()): AnalyticsWindow {
            val today = now.atZone(analyticsTimeZone).toLocalDate()
            val end = filters.to ?: today.minusDays(1)
            val start = filters.from ?: end.minusDays(29)
            if (end.isBefore(start) || end.isAfter(today) || ChronoUnit.DAYS.between(start, end) >= 90) {
                invalidAnalyticsRequest("조회 기간은 오늘까지 최대 90일입니다.")
            }
            return AnalyticsWindow(start, end, now.atOffset(ZoneOffset.UTC))
        }
    }
}

data class AnalyticsMetric(
    val key: String,
    val label: String,
    val value: Number?,
    val unit: String,
    val numerator: Long? = null,
    val denominator: Long? = null,
    val pending: Long? = null,
    val status: String? = null,
    val link: String? = null,
)

data class AnalyticsColumn(val label: String, val unit: String? = null)
data class AnalyticsRow(val cells: List<Any?>, val status: String? = null, val link: String? = null)
data class AnalyticsSection(
    val key: String,
    val title: String,
    val columns: List<AnalyticsColumn>,
    val rows: List<AnalyticsRow>,
    val source: String,
    val note: String? = null,
    val chart: Boolean = false,
    val coverage: AnalyticsCoverage? = null,
    val link: String? = null,
)

data class AnalyticsCoverage(val startDate: LocalDate?, val lastReceivedAt: OffsetDateTime?, val source: String)
data class AnalyticsDashboard(
    val window: AnalyticsWindow,
    val metrics: List<AnalyticsMetric>,
    val sections: List<AnalyticsSection>,
    val comparison: AnalyticsDashboard? = null,
    val eventDefinitions: List<AnalyticsEventDefinition>? = null,
    val holidays: Map<LocalDate, String> = emptyMap(),
    val testEnabled: Boolean = false,
)

internal fun invalidAnalyticsRequest(message: String): Nothing = throw ResponseStatusException(HttpStatus.BAD_REQUEST, message)

internal fun AnalyticsWindow.coverageStatus(start: LocalDate?): String? = when {
    start == null || to < start -> "uncollected"
    from < start -> "partial"
    else -> null
}

internal fun countMetric(key: String, label: String, value: Long?, unit: String = "건", link: String? = null): AnalyticsMetric =
    AnalyticsMetric(key, label, value, unit, status = if (value == null) "uncollected" else null, link = link)

internal fun rateMetric(
    key: String, label: String, numerator: Long, denominator: Long, pending: Long, link: String? = null,
): AnalyticsMetric =
    AnalyticsMetric(
        key, label, percentage(numerator, denominator), "%", numerator, denominator, pending,
        if (denominator == 0L) if (pending > 0) "pending" else "empty" else null, link,
    )

internal fun percentage(numerator: Long, denominator: Long): Double? =
    if (denominator > 0) numerator * 100.0 / denominator else null

internal fun Map<String, Any?>.count(column: String): Long = (get(column) as Number).toLong()
