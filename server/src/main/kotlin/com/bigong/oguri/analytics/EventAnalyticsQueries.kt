package com.bigong.oguri.analytics

import com.bigong.oguri.analytics.AdminAnalyticsQueries.Companion.EVENT_FILTER
import org.springframework.stereotype.Repository

@Repository
class EventAnalyticsQueries(private val database: AdminAnalyticsQueries) {
    fun eventReport(window: AnalyticsWindow, filters: AnalyticsFilters): List<AnalyticsSection> {
        val event = AnalyticsEvents.definitions[filters.event ?: "app_foregrounded"]
            ?: invalidAnalyticsRequest("등록된 이벤트를 선택해 주세요.")
        if (filters.property != null && filters.property !in event.properties) invalidAnalyticsRequest("이벤트에 등록된 속성을 선택해 주세요.")
        if (filters.value != null && (filters.property == null || !AnalyticsEvents.validProperty(filters.property, filters.value))) {
            invalidAnalyticsRequest("이벤트 속성 값을 확인해 주세요.")
        }
        val params = database.windowParameters(window) + database.eventFilters(filters) +
            mapOf("name" to event.name, "property" to filters.property, "value" to filters.value)
        val coverage = database.coverage(event.origin, filters)
        val rows = database.query(
            """
            WITH dates AS (
                SELECT CAST(day AS date) AS day FROM generate_series(CAST(:from AS date), CAST(:to AS date), interval '1 day') day
            )
            SELECT dates.day, count(e.event_name) AS events, count(DISTINCT e.member_id) AS members,
                count(DISTINCT e.installation_hash) AS installations, count(DISTINCT e.session_id) AS sessions
            FROM dates LEFT JOIN analytics_exploration_events e ON $EVENT_FILTER AND e.event_name = :name
                AND e.occurred_at >= dates.day AT TIME ZONE 'Asia/Seoul'
                AND e.occurred_at < (dates.day + 1) AT TIME ZONE 'Asia/Seoul'
                AND (CAST(:value AS text) IS NULL OR e.properties ->> CAST(:property AS text) = :value)
            GROUP BY dates.day ORDER BY dates.day
            """.trimIndent(), params,
        )
        val trend = AnalyticsSection(
            "event-trend", event.label,
            listOf(AnalyticsColumn("날짜"), AnalyticsColumn("횟수", "건"), AnalyticsColumn("고유 회원", "명"),
                AnalyticsColumn("비회원 설치", "설치"), AnalyticsColumn("관측 세션", "세션")),
            rows.map { row ->
                val day = (row["day"] as java.sql.Date).toLocalDate()
                if (coverage.startDate == null || day.isBefore(coverage.startDate)) {
                    AnalyticsRow(listOf(day, null, null, null, null), "uncollected")
                } else AnalyticsRow(listOf(day, row["events"], row["members"], row["installations"], row["sessions"]))
            },
            originLabel(event.origin), chart = true, coverage = coverage,
        )
        val environmentFields = mapOf(
            "appVersion" to ("app_version" to "앱 버전"),
            "osVersion" to ("os_version" to "OS 버전"),
            "deviceManufacturer" to ("device_manufacturer" to "제조사"),
            "deviceModel" to ("device_model" to "기기 모델"),
            "platform" to ("platform" to "플랫폼"),
        )
        val dimension = environmentFields[filters.dimension]
        val groupBy = dimension?.first ?: "properties ->> CAST(:property AS text)"
        val label = dimension?.second ?: filters.property
        if (label == null) return listOf(trend)
        val distribution = database.query(
            """
            SELECT coalesce($groupBy, '미상') AS value, count(*) AS events,
                count(DISTINCT member_id) AS members, count(DISTINCT installation_hash) AS installations
            FROM analytics_exploration_events e WHERE $EVENT_FILTER AND e.event_name = :name
                AND e.occurred_at >= :start AND e.occurred_at < :end
                AND (CAST(:value AS text) IS NULL OR e.properties ->> CAST(:property AS text) = :value)
            GROUP BY value ORDER BY events DESC, value LIMIT 100
            """.trimIndent(), params,
        )
        return listOf(
            trend,
            AnalyticsSection("event-distribution", "속성별 분포",
                listOf(AnalyticsColumn(label), AnalyticsColumn("횟수", "건"), AnalyticsColumn("고유 회원", "명"), AnalyticsColumn("비회원 설치", "설치")),
                distribution.map { row -> AnalyticsRow(listOf(row["value"], row["events"], row["members"], row["installations"])) },
                originLabel(event.origin), coverage = coverage),
        )
    }

    fun rankings(window: AnalyticsWindow, filters: AnalyticsFilters, overview: Boolean = false): List<AnalyticsSection> {
        val params = database.windowParameters(window) + database.eventFilters(filters) + mapOf(
            "destination" to filters.destination?.toString(), "period" to filters.period, "limit" to if (overview) 5 else 100,
        )
        val byDestination = database.query(
            """
            SELECT d.id, d.name,
                count(*) FILTER (WHERE e.event_name = 'screen_viewed') AS viewed,
                count(*) FILTER (WHERE e.event_name = 'destination_saved') AS saved,
                count(*) FILTER (WHERE e.event_name = 'share_clicked') AS shared
            FROM analytics_events e JOIN destinations d ON CAST(d.id AS text) = e.properties ->> 'place_id'
            WHERE $EVENT_FILTER AND e.occurred_at >= :start AND e.occurred_at < :end
                AND (CAST(:destination AS text) IS NULL OR e.properties ->> 'place_id' = :destination)
                AND ((e.event_name = 'screen_viewed' AND e.properties ->> 'screen' = 'destination')
                    OR e.event_name IN ('destination_saved', 'share_clicked'))
            GROUP BY d.id, d.name ORDER BY viewed DESC, saved DESC, d.id LIMIT :limit
            """.trimIndent(), params,
        )
        val top = AnalyticsSection(
            "destination-ranking", "인기 여행지",
            listOf(AnalyticsColumn("순위"), AnalyticsColumn("여행지"), AnalyticsColumn("상세 조회", "건"),
                AnalyticsColumn("저장 성공", "건"), AnalyticsColumn("공유 클릭", "건")),
            byDestination.mapIndexed { index, row ->
                AnalyticsRow(listOf(index + 1, row["name"], row["viewed"], row["saved"], row["shared"]),
                    link = "/admin/analytics/recommendations?entry=CITY&destination=" + row["id"])
            },
            "앱 이벤트 · 서버 확정 이력", link = "/admin/analytics/recommendations",
        )
        if (overview) return listOf(top)
        val summaries = database.query(
            """
            SELECT label, count(*) AS events FROM (
                SELECT CASE WHEN event_name = 'search_submitted' THEN '검색 제출'
                    WHEN event_name = 'screen_viewed' AND properties ->> 'screen' = 'search' THEN '검색 화면 진입'
                    WHEN event_name = 'screen_viewed' AND properties ->> 'screen' IN ('destination', 'period') THEN '추천 상세 조회'
                    WHEN event_name IN ('destination_saved', 'recommendation_saved') THEN '저장 성공'
                    WHEN event_name = 'share_clicked' THEN '공유 클릭' END AS label
                FROM analytics_events e WHERE $EVENT_FILTER AND e.occurred_at >= :start AND e.occurred_at < :end
                    AND (CAST(:destination AS text) IS NULL OR properties ->> 'place_id' = :destination)
                    AND (CAST(:period AS text) IS NULL OR properties ->> 'recommendation_period_key' = :period)
            ) summary WHERE label IS NOT NULL GROUP BY label ORDER BY label
            """.trimIndent(), params,
        )
        val periodRows = database.query(
            """
            SELECT properties ->> 'recommendation_period_key' AS period,
                count(*) FILTER (WHERE event_name = 'screen_viewed') AS viewed,
                count(*) FILTER (WHERE event_name = 'recommendation_saved') AS saved,
                count(*) FILTER (WHERE event_name = 'share_clicked') AS shared
            FROM analytics_events e WHERE $EVENT_FILTER AND e.occurred_at >= :start AND e.occurred_at < :end
                AND properties ->> 'recommendation_period_key' IS NOT NULL
                AND (CAST(:period AS text) IS NULL OR properties ->> 'recommendation_period_key' = :period)
                AND ((event_name = 'screen_viewed' AND properties ->> 'screen' = 'period')
                    OR event_name IN ('recommendation_saved', 'share_clicked'))
            GROUP BY period ORDER BY viewed DESC, saved DESC, period LIMIT 100
            """.trimIndent(), params,
        )
        val distribution = listOf(
            Triple("home_rank_toggle_clicked", "rank", "홈 추천 순위"),
            Triple("calendar_leave_days_changed", "leave_days", "캘린더 연차 선택"),
        ).map { (event, property, title) ->
            val rows = database.query(
                """
                SELECT properties ->> :property AS value, count(*) AS events FROM analytics_events e
                WHERE $EVENT_FILTER AND e.occurred_at >= :start AND e.occurred_at < :end AND event_name = :event
                    AND properties ->> :property IS NOT NULL
                GROUP BY value ORDER BY value
                """.trimIndent(), params + mapOf("property" to property, "event" to event),
            )
            AnalyticsSection(property, title, listOf(AnalyticsColumn(if (property == "rank") "순위" else "연차", if (property == "rank") null else "일"),
                AnalyticsColumn("선택", "건")), rows.map { AnalyticsRow(listOf(it["value"], it["events"])) }, "앱 이벤트", chart = true)
        }
        val period = AnalyticsSection(
            "period-ranking", "인기 추천 기간",
            listOf(AnalyticsColumn("기간"), AnalyticsColumn("상세 조회", "건"), AnalyticsColumn("저장 성공", "건"), AnalyticsColumn("공유 클릭", "건")),
            periodRows.map { row ->
                AnalyticsRow(listOf(row["period"], row["viewed"], row["saved"], row["shared"]),
                    link = "/admin/analytics/recommendations?entry=PERIOD&period=" + java.net.URLEncoder.encode(row["period"].toString(), Charsets.UTF_8))
            },
            "앱 이벤트 · 서버 확정 이력",
        )
        return listOf(
            AnalyticsSection("recommendation-summary", "추천 조회·저장·공유",
                listOf(AnalyticsColumn("행동"), AnalyticsColumn("횟수", "건")),
                summaries.map { AnalyticsRow(listOf(it["label"], it["events"])) }, "앱 이벤트 · 서버 확정 이력"),
        ) + distribution + listOfNotNull(top.takeUnless { filters.entry == "PERIOD" }, period.takeUnless { filters.entry == "CITY" })
    }

    fun eventSummary(window: AnalyticsWindow, filters: AnalyticsFilters): AnalyticsSection {
        val names = listOf("share_clicked", "place_detail_flight_clicked", "place_detail_experience_clicked")
        val values = database.query(
            """
            SELECT event_name, count(*) AS events FROM analytics_events e
            WHERE $EVENT_FILTER AND e.occurred_at >= :start AND e.occurred_at < :end AND event_name IN (:names)
            GROUP BY event_name
            """.trimIndent(), database.windowParameters(window) + database.eventFilters(filters) + ("names" to names),
        ).associate { it["event_name"] to it.count("events") }
        val coverage = database.coverage("APP", filters)
        val available = coverage.startDate?.let { !window.from.isBefore(it) } == true
        return AnalyticsSection(
            "event-summary", "이벤트 요약", listOf(AnalyticsColumn("행동"), AnalyticsColumn("횟수", "건")),
            names.map { name -> AnalyticsRow(listOf(AnalyticsEvents.definitions.getValue(name).label,
                (values[name] ?: 0L).takeIf { available }), link = "/admin/analytics/events?event=$name") },
            "앱 이벤트", coverage = coverage, link = "/admin/analytics/events",
        )
    }

    fun participation(window: AnalyticsWindow, filters: AnalyticsFilters): AnalyticsSection {
        val counts = database.query(
            """
            WITH sessions AS (
                SELECT session_id FROM analytics_events e
                WHERE $EVENT_FILTER AND event_name = 'app_session_started' AND occurred_at >= :start AND occurred_at < :end
                GROUP BY session_id
            ), observed AS (
                SELECT s.session_id, count(*) FILTER (WHERE event_name = 'screen_viewed') AS views,
                    sum(CAST(properties ->> 'duration_millis' AS bigint)) FILTER (WHERE event_name = 'app_engagement_recorded') AS millis,
                    bool_or(event_name IN ('destination_saved','recommendation_saved','onboarding_completed')) AS key_action,
                    max(occurred_at) <= :now - interval '30 minutes' AS ended
                FROM sessions s JOIN analytics_events e ON e.session_id = s.session_id GROUP BY s.session_id
            )
            SELECT count(*) AS sessions, count(*) FILTER (WHERE ended) AS observed, sum(views) AS views,
                count(*) FILTER (WHERE ended AND (millis >= 10000 OR views >= 2 OR key_action)) AS engaged,
                count(*) FILTER (WHERE millis IS NOT NULL) AS timed, avg(millis) / 1000 AS seconds
            FROM observed
            """.trimIndent(), database.windowParameters(window) + database.eventFilters(filters),
        ).single()
        return AnalyticsSection(
            "participation", "앱 참여",
            listOf(AnalyticsColumn("세션", "세션"), AnalyticsColumn("화면 조회", "건"), AnalyticsColumn("참여 세션", "세션"),
                AnalyticsColumn("관측 완료", "세션"), AnalyticsColumn("참여 세션 비율", "%"),
                AnalyticsColumn("세션당 관측 이용시간", "초"), AnalyticsColumn("이용시간 수집 세션", "세션")),
            listOf(AnalyticsRow(listOf(counts["sessions"], counts["views"] ?: 0L, counts["engaged"], counts["observed"],
                percentage(counts.count("engaged"), counts.count("observed")), counts["seconds"], counts["timed"]))),
            "앱 이벤트 · 서버 확정 이력", coverage = database.coverage("APP", filters),
        )
    }

    fun collection(window: AnalyticsWindow): List<AnalyticsSection> {
        val params = database.windowParameters(window)
        val minutes = database.query(
            """
            SELECT slots.minute, coalesce(r.accepted, 0) AS accepted, coalesce(r.duplicate, 0) AS duplicate, coalesce(r.rejected, 0) AS rejected
            FROM generate_series(date_trunc('minute', CAST(:now AS timestamptz)) - interval '29 minutes',
                date_trunc('minute', CAST(:now AS timestamptz)), interval '1 minute') slots(minute)
            LEFT JOIN analytics_reception_minutes r ON r.minute = slots.minute ORDER BY slots.minute
            """.trimIndent(), params,
        )
        val ranges = database.query(
            """
            SELECT event_name, platform, app_version, origin, min(occurred_at) AS first_event, max(received_at) AS last_received,
                avg(EXTRACT(EPOCH FROM (received_at - occurred_at))) AS delay_seconds, count(*) AS events,
                count(os_version) AS os, count(device_manufacturer) AS manufacturers, count(device_model) AS models
            FROM analytics_events WHERE occurred_at >= :start AND occurred_at < :end
            GROUP BY event_name, platform, app_version, origin ORDER BY last_received DESC LIMIT 500
            """.trimIndent(), params,
        )
        return listOf(
            AnalyticsSection("reception", "최근 30분 수신",
                listOf(AnalyticsColumn("수신 시각"), AnalyticsColumn("수락", "건"), AnalyticsColumn("중복", "건"), AnalyticsColumn("거절", "건")),
                minutes.map { AnalyticsRow(listOf(instant(it["minute"]), it["accepted"], it["duplicate"], it["rejected"])) },
                "서버 수신 시각", chart = true),
            AnalyticsSection("coverage", "이벤트·버전별 집계 범위",
                listOf(AnalyticsColumn("이벤트"), AnalyticsColumn("원천"), AnalyticsColumn("플랫폼"), AnalyticsColumn("앱 버전"),
                    AnalyticsColumn("첫 발생"), AnalyticsColumn("마지막 수신"), AnalyticsColumn("평균 수신 지연", "초"),
                    AnalyticsColumn("수락", "건"), AnalyticsColumn("OS 수신", "%"), AnalyticsColumn("제조사 수신", "%"), AnalyticsColumn("기기 모델 수신", "%")),
                ranges.map { row ->
                    val events = row.count("events")
                    val app = row["origin"] == "APP"
                    AnalyticsRow(listOf(AnalyticsEvents.definitions[row["event_name"]]?.label ?: row["event_name"],
                        originLabel(row["origin"].toString()), row["platform"] ?: "미상", row["app_version"] ?: "미상",
                        instant(row["first_event"]), instant(row["last_received"]), row["delay_seconds"], events,
                        percentage(row.count("os"), events).takeIf { app }, percentage(row.count("manufacturers"), events).takeIf { app },
                        percentage(row.count("models"), events).takeIf { app }))
                }, "서버 수신 시각"),
        )
    }

    private fun instant(value: Any?): String? = (value as? java.sql.Timestamp)?.toInstant()?.toString()

    private fun originLabel(origin: String): String = when (origin) {
        "APP" -> "앱 이벤트"
        "WEB" -> "공식 웹·초대 안내"
        else -> "서버 확정 이력"
    }
}
