package com.bigong.oguri.analytics

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.time.OffsetDateTime

@Repository
class AdminAnalyticsQueries(private val database: NamedParameterJdbcTemplate) {
    fun query(sql: String, params: Map<String, Any?> = emptyMap()): List<Map<String, Any?>> = database.queryForList(sql, params)

    fun coverage(origin: String, filters: AnalyticsFilters): AnalyticsCoverage {
        val params = mapOf("origin" to origin, "platform" to filters.platform, "version" to filters.appVersion)
        return database.query(
            """
            SELECT CAST(min(occurred_at) AT TIME ZONE 'Asia/Seoul' AS date) AS starts_at, max(received_at) AS received
            FROM analytics_events
            WHERE origin = :origin AND (
                CAST(:platform AS text) IS NULL OR platform = :platform
            ) AND (CAST(:version AS text) IS NULL OR app_version = :version)
            """.trimIndent(), params,
        ) { row, _ ->
            AnalyticsCoverage(row.getObject("starts_at", LocalDate::class.java), row.getObject("received", OffsetDateTime::class.java), origin)
        }.single()
    }

    fun windowParameters(window: AnalyticsWindow): Map<String, Any?> = mapOf(
        "start" to window.start, "end" to window.end, "now" to window.generatedAt, "from" to window.from, "to" to window.to,
        "activeNames" to AnalyticsEvents.definitions.values.filter { it.countsAsActivity }.map { it.name },
    )

    fun eventFilters(filters: AnalyticsFilters): Map<String, Any?> =
        mapOf(
            "platform" to filters.platform, "version" to filters.appVersion, "os" to filters.osVersion,
            "manufacturer" to filters.deviceManufacturer, "model" to filters.deviceModel, "campaign" to filters.campaign,
        )

    fun active(
        window: AnalyticsWindow, filters: AnalyticsFilters, coverage: AnalyticsCoverage,
    ): Pair<List<AnalyticsMetric>, AnalyticsSection> {
        val status = window.coverageStatus(coverage.startDate)
        val complete = status == null
        val params = windowParameters(window) + eventFilters(filters) + ("lookback" to (filters.activityWindow - 1))
        val totals = query(
            """
            SELECT count(DISTINCT member_id) AS members, count(DISTINCT installation_hash) AS installations
            FROM analytics_events e WHERE $EVENT_FILTER AND e.event_name IN (:activeNames)
                AND e.occurred_at >= :start AND e.occurred_at < :end
            """.trimIndent(), params,
        ).single()
        val days = query(
            """
            WITH days AS (
                SELECT CAST(day AS date) AS day FROM generate_series(CAST(:from AS date), CAST(:to AS date), interval '1 day') day
            )
            SELECT days.day, count(DISTINCT e.member_id) AS members, count(DISTINCT e.installation_hash) AS installations
            FROM days LEFT JOIN analytics_events e
              ON e.occurred_at >= (days.day - :lookback) AT TIME ZONE 'Asia/Seoul'
             AND e.occurred_at < (days.day + 1) AT TIME ZONE 'Asia/Seoul'
             AND e.event_name IN (:activeNames) AND $EVENT_FILTER
            GROUP BY days.day ORDER BY days.day
            """.trimIndent(), params,
        )
        return listOf(
            countMetric("active-members", "활성 회원", totals.count("members").takeIf { complete }, "명", "/admin/analytics/users").copy(status = status),
            countMetric("active-installations", "비회원 활성 설치", totals.count("installations").takeIf { complete }, "설치").copy(status = status),
        ) to AnalyticsSection(
            "activity", "활성 추이",
            listOf(AnalyticsColumn("날짜"), AnalyticsColumn("활성 회원", "명"), AnalyticsColumn("비회원 활성 설치", "설치")),
            days.map { row ->
                val day = (row["day"] as java.sql.Date).toLocalDate()
                if (coverage.startDate == null || day.minusDays((filters.activityWindow - 1).toLong()).isBefore(coverage.startDate)) {
                    AnalyticsRow(listOf(day, null, null), "uncollected")
                } else {
                    AnalyticsRow(listOf(day, row["members"], row["installations"]))
                }
            },
            "앱 이벤트", chart = true, coverage = coverage,
        )
    }

    fun registration(window: AnalyticsWindow, filters: AnalyticsFilters): List<AnalyticsMetric> {
        val coverage = coverage("SERVER", filters.copy(appVersion = null))
        val totals = query(
            """
            SELECT count(*) AS registrations,
                count(*) FILTER (WHERE e.occurred_at + interval '168 hours' <= :now) AS observed,
                count(*) FILTER (WHERE e.occurred_at + interval '168 hours' <= :now AND EXISTS (
                    SELECT 1 FROM analytics_events o WHERE o.member_id = e.member_id AND o.event_name = 'onboarding_completed'
                    AND o.occurred_at >= e.occurred_at AND o.occurred_at <= e.occurred_at + interval '168 hours'
                )) AS completed
            FROM analytics_events e WHERE e.event_name = 'member_registered'
                AND e.occurred_at >= :start AND e.occurred_at < :end
                AND (CAST(:platform AS text) IS NULL OR e.platform = :platform)
            """.trimIndent(), windowParameters(window) + mapOf("platform" to filters.platform),
        ).single()
        val registrations = totals.count("registrations")
        val observed = totals.count("observed")
        val status = window.coverageStatus(coverage.startDate)
        val available = status == null
        return listOf(
            countMetric("registrations", "신규 가입", registrations.takeIf { available }, "명", "/admin/analytics/users").copy(status = status),
            rateMetric("onboarding", "7일 온보딩 완료율", totals.count("completed"), observed, registrations - observed)
                .let { if (available) it else it.copy(value = null, status = status, numerator = null, denominator = null, pending = null) },
        )
    }

    fun userRetention(window: AnalyticsWindow, filters: AnalyticsFilters): List<AnalyticsSection> {
        val startCoverage = coverage("SERVER", filters)
        val activityCoverage = coverage("APP", AnalyticsFilters()).startDate
        val rows = query(
            """
            WITH dates AS (
                SELECT CAST(day AS date) AS day
                FROM generate_series(CAST(:from AS date), CAST(:to AS date), interval '1 day') day
            ), cohorts AS (
                SELECT e.member_id, CAST(e.occurred_at AT TIME ZONE 'Asia/Seoul' AS date) AS day
                FROM analytics_events e WHERE e.event_name = 'member_registered'
                AND e.occurred_at >= :start AND e.occurred_at < :end
                AND (CAST(:platform AS text) IS NULL OR e.platform = :platform)
            ), windows AS (
                SELECT dates.day, observation.days, (dates.day + observation.days) AT TIME ZONE 'Asia/Seoul' AS day_start,
                    (dates.day + observation.days + 1) AT TIME ZONE 'Asia/Seoul' AS day_end,
                    dates.day + observation.days >= CAST(:activityStart AS date) AS known
                FROM dates CROSS JOIN (VALUES (1), (7), (30)) observation(days)
            )
            SELECT w.day, w.days,
                count(cohort.member_id) FILTER (WHERE w.known AND w.day_end <= :now) AS observed,
                count(cohort.member_id) FILTER (WHERE w.day_end > :now) AS pending,
                count(cohort.member_id) FILTER (WHERE w.day_end <= :now AND NOT coalesce(w.known, false)) AS insufficient,
                count(cohort.member_id) FILTER (WHERE w.known AND w.day_end <= :now AND EXISTS (
                    SELECT 1 FROM analytics_events a WHERE a.member_id = cohort.member_id AND a.event_name IN (:activeNames)
                    AND a.occurred_at >= w.day_start AND a.occurred_at < w.day_end
                )) AS returned
            FROM windows w LEFT JOIN cohorts cohort ON cohort.day = w.day
            GROUP BY w.day, w.days ORDER BY w.day, w.days
            """.trimIndent(), windowParameters(window) + mapOf("platform" to filters.platform, "activityStart" to activityCoverage),
        )
        return listOf(1, 7, 30).map { duration ->
            AnalyticsSection(
                "users-retention-D$duration", "가입 후 D$duration 재방문",
                listOf(
                    AnalyticsColumn("가입일"), AnalyticsColumn("재방문", "명"), AnalyticsColumn("관측 완료", "명"),
                    AnalyticsColumn("재방문율", "%"), AnalyticsColumn("관측 중", "명"), AnalyticsColumn("관측 부족", "명"),
                ),
                rows.filter { (it["days"] as Number).toInt() == duration }.map { row ->
                    val day = (row["day"] as java.sql.Date).toLocalDate()
                    val observed = row.count("observed")
                    val pending = row.count("pending")
                    val insufficient = row.count("insufficient")
                    if (startCoverage.startDate == null || day < startCoverage.startDate) {
                        AnalyticsRow(listOf(day, null, null, null, null, null), "uncollected")
                    } else {
                        AnalyticsRow(
                            listOf(day, row["returned"], observed, percentage(row.count("returned"), observed), pending, insufficient),
                            when {
                                observed > 0 -> null
                                pending > 0 -> "pending"
                                insufficient > 0 -> "insufficient"
                                else -> "empty"
                            },
                        )
                    }
                },
                "가입 확정 이력 · 앱 활동",
                "가입 플랫폼으로 대상을 선택하고 같은 계정의 모든 플랫폼에서 발생한 활동으로 재방문을 확인합니다.",
                coverage = startCoverage,
            )
        }
    }

    fun devices(window: AnalyticsWindow, filters: AnalyticsFilters, coverage: AnalyticsCoverage): AnalyticsSection {
        val dimension = when (filters.dimension) {
            "osVersion" -> "os_version"
            "deviceManufacturer" -> "device_manufacturer"
            else -> "device_model"
        }
        val manufacturer = if (dimension == "device_model") ", device_manufacturer" else ""
        val rows = query(
            """
            SELECT COALESCE($dimension, '미상') AS dimension $manufacturer,
                count(DISTINCT member_id) AS members, count(DISTINCT installation_hash) AS installations
            FROM analytics_events e WHERE $EVENT_FILTER AND e.event_name IN (:activeNames)
                AND e.occurred_at >= :start AND e.occurred_at < :end
            GROUP BY $dimension $manufacturer ORDER BY members DESC, installations DESC, dimension LIMIT 100
            """.trimIndent(), windowParameters(window) + eventFilters(filters),
        )
        return AnalyticsSection(
            "devices", "기기 환경",
            listOf(AnalyticsColumn("기기 환경"), AnalyticsColumn("활성 회원", "명"), AnalyticsColumn("비회원 활성 설치", "설치")),
            rows.map { row ->
                val label = listOfNotNull(row["device_manufacturer"], row["dimension"]).joinToString(" ")
                val url = if (row["dimension"] == "미상") null else {
                    val field = when (dimension) {
                        "os_version" -> "osVersion"
                        "device_manufacturer" -> "deviceManufacturer"
                        else -> "deviceModel"
                    }
                    "/admin/analytics/events?event=app_foregrounded&$field=" +
                        java.net.URLEncoder.encode(row["dimension"].toString(), Charsets.UTF_8) +
                        if (dimension == "device_model" && row["device_manufacturer"] != null) {
                            "&deviceManufacturer=" + java.net.URLEncoder.encode(row["device_manufacturer"].toString(), Charsets.UTF_8)
                        } else ""
                }
                AnalyticsRow(listOf(label, row["members"], row["installations"]), link = url)
            },
            "앱 이벤트", "전체 활성 회원은 여러 기기에서 활동해도 계정당 한 번만 셉니다.", coverage = coverage,
        )
    }

    fun holidays(window: AnalyticsWindow): Map<LocalDate, String> =
        query(
            """SELECT holiday_date, string_agg(name, ', ' ORDER BY name) AS names FROM public_holidays
                WHERE is_actual_holiday AND holiday_date BETWEEN :from AND :to GROUP BY holiday_date""",
            windowParameters(window),
        ).associate { (it["holiday_date"] as java.sql.Date).toLocalDate() to it["names"].toString() }

    companion object {
        const val EVENT_FILTER: String = """
            (CAST(:platform AS text) IS NULL OR e.platform = :platform)
            AND (CAST(:version AS text) IS NULL OR e.app_version = :version)
            AND (CAST(:os AS text) IS NULL OR e.os_version = :os)
            AND (CAST(:manufacturer AS text) IS NULL OR e.device_manufacturer = :manufacturer)
            AND (CAST(:model AS text) IS NULL OR e.device_model = :model)
            AND (CAST(:campaign AS text) IS NULL OR e.campaign_code = :campaign)
        """
    }
}
