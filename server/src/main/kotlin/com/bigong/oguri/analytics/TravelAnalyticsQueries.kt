package com.bigong.oguri.analytics

import org.springframework.stereotype.Repository

@Repository
class TravelAnalyticsQueries(private val database: AdminAnalyticsQueries) {
    data class TravelResults(val metrics: List<AnalyticsMetric>, val sections: List<AnalyticsSection>)

    fun travel(window: AnalyticsWindow, filters: AnalyticsFilters, includeDetails: Boolean = true): TravelResults {
        val params = database.windowParameters(window) + ("entry" to filters.entry)
        val rows = database.query(
            """
            WITH selected AS (
                SELECT c.*,
                    CASE WHEN entry_source = 'DIRECT' THEN 'DIRECT' ELSE COALESCE(recommendation_source, 'UNKNOWN') END AS source
                FROM travel_usage_cohorts c WHERE started_at >= :start AND started_at < :end
            ), observed AS (
                SELECT c.*,
                    EXISTS (SELECT 1 FROM travel_usage_edits e WHERE e.plan_key = c.plan_key AND e.has_dated_visit
                        AND e.occurred_at >= c.started_at AND e.occurred_at <= c.started_at + interval '168 hours') AS activated,
                    EXISTS (SELECT 1 FROM travel_usage_edits e WHERE e.cohort_id = c.id AND e.occurred_at >= c.started_at) AS edited,
                    (EXISTS (SELECT 1 FROM travel_usage_activity a WHERE a.cohort_id = c.id AND a.session_id <> c.start_session_id
                        AND a.kind IN ('OVERVIEW_VIEWED','DAY_SELECTED','PIN_SELECTED','CHANGES_VIEWED','CHANGE_DAY_OPENED','DIRECTIONS_OPENED')
                        AND a.occurred_at BETWEEN c.started_at + interval '24 hours' AND c.started_at + interval '168 hours')
                    OR EXISTS (SELECT 1 FROM travel_usage_edits e WHERE e.cohort_id = c.id AND e.session_id <> c.start_session_id
                        AND e.occurred_at BETWEEN c.started_at + interval '24 hours' AND c.started_at + interval '168 hours')) AS reused,
                    EXISTS (SELECT 1 FROM travel_usage_activity a WHERE a.cohort_id = c.id AND a.kind = 'VISIT_SAVE_FAILED') AS failed,
                    EXISTS (SELECT 1 FROM travel_usage_activity a WHERE a.cohort_id = c.id
                        AND a.kind IN ('VISIT_SAVE_CONFLICT','VISIT_CONFLICT_RECOVERED')) AS conflicted,
                    EXISTS (SELECT 1 FROM travel_usage_activity a WHERE a.cohort_id = c.id AND a.kind = 'VISIT_CONFLICT_RECOVERED') AS recovered
                FROM selected c WHERE CAST(:entry AS text) IS NULL OR c.source = :entry
            )
            SELECT coalesce(source, '전체') AS source,
                count(DISTINCT plan_key) FILTER (WHERE entry_kind = 'CREATED') AS created,
                count(*) FILTER (WHERE entry_kind = 'JOINED') AS joined,
                count(*) FILTER (WHERE entry_kind = 'CREATED' AND started_at + interval '168 hours' <= :now) AS matured,
                count(*) FILTER (WHERE entry_kind = 'CREATED' AND started_at + interval '168 hours' <= :now AND activated) AS activated,
                count(*) FILTER (WHERE entry_kind = 'JOINED' AND edited) AS joined_edited,
                count(*) FILTER (WHERE entry_kind = 'EXISTING') AS unknown_start,
                count(*) FILTER (WHERE days_until_start >= 8 AND started_at + interval '168 hours' > :now) AS preparation_pending,
                count(*) FILTER (WHERE days_until_start >= 8 AND started_at + interval '168 hours' <= :now AND start_session_id IS NOT NULL) AS preparation_observed,
                count(*) FILTER (WHERE days_until_start >= 8 AND started_at + interval '168 hours' <= :now AND start_session_id IS NULL) AS preparation_unknown,
                count(*) FILTER (WHERE days_until_start >= 8 AND started_at + interval '168 hours' <= :now AND reused) AS preparation_reused,
                count(*) FILTER (WHERE failed) AS failed, count(*) FILTER (WHERE conflicted) AS conflicted,
                count(*) FILTER (WHERE recovered) AS recovered
            FROM observed GROUP BY GROUPING SETS ((source), ()) ORDER BY GROUPING(source) DESC, source
            """.trimIndent(), params,
        )
        val totals = rows.first()
        val coverage = database.query("SELECT CAST(min(started_at) AT TIME ZONE 'Asia/Seoul' AS date) AS dates FROM travel_usage_cohorts")
            .single()["dates"]?.let { (it as java.sql.Date).toLocalDate() }
        val status = window.coverageStatus(coverage)
        val available = status == null
        val created = totals.count("created")
        val matured = totals.count("matured")
        val metrics = listOf(
            countMetric("travel-created", "여행 생성", created.takeIf { available }, link = "/admin/analytics/travel").copy(status = status),
            rateMetric("travel-activation", "7일 여행 활성화율", totals.count("activated"), matured, created - matured, "/admin/analytics/travel")
                .let { if (available) it else it.copy(value = null, status = status, numerator = null, denominator = null, pending = null) },
            countMetric("travel-joined", "여행 첫 참여", totals.count("joined").takeIf { available }).copy(status = status),
        )
        if (!includeDetails) return TravelResults(metrics, emptyList())
        val origin = "여행 서버 확정 이력"
        val note = "여행 이력은 전체 플랫폼으로 집계합니다."
        val travelCoverage = AnalyticsCoverage(coverage, null, "TRAVEL")
        val sections = listOf(
            AnalyticsSection(
                "travel-start", "생성과 참여",
                columns("진입 경로", "생성", "첫 참여", "참여 후 편집", "7일 이내 활성화", "관측 완료", "관측 중"),
                rows.map { row(it, "created", "joined", "joined_edited", "activated", "matured", transform = { it.count("created") - it.count("matured") }) },
                origin, note, coverage = travelCoverage,
            ),
            AnalyticsSection(
                "travel-preparation", "출발 전 재사용",
                columns("진입 경로", "재사용", "관측 완료", "관측 중", "세션 미상", "시작 미상"),
                rows.map { row(it, "preparation_reused", "preparation_observed", "preparation_pending", "preparation_unknown", "unknown_start") },
                origin, "출발 8일 이상 전에 시작한 여행에서 새 세션에 편집하거나 일정 확인 행동을 한 경우를 셉니다.",
                coverage = travelCoverage,
            ),
            nextTrip(params, travelCoverage),
            AnalyticsSection(
                "travel-quality", "방문 저장 품질",
                columns("진입 경로", "저장 실패", "충돌", "충돌 복구"),
                rows.map { row(it, "failed", "conflicted", "recovered") },
                origin, "사용자와 여행의 조합마다 한 번씩 셉니다.", coverage = travelCoverage,
            ),
        )
        return TravelResults(metrics, sections)
    }

    private fun nextTrip(params: Map<String, Any?>, coverage: AnalyticsCoverage): AnalyticsSection {
        val counts = database.query(
            """
            WITH ended AS (
                SELECT member_id, initial_end_at FROM travel_usage_cohorts c
                WHERE days_until_start >= 8 AND started_at + interval '168 hours' <= initial_end_at
                    AND initial_end_at >= :start AND initial_end_at < :end AND initial_end_at <= :now
                    AND (CAST(:entry AS text) IS NULL OR
                        CASE WHEN entry_source = 'DIRECT' THEN 'DIRECT' ELSE COALESCE(recommendation_source, 'UNKNOWN') END = :entry)
            ), first_end AS (
                SELECT member_id, min(initial_end_at) AS ended_at FROM ended WHERE member_id IS NOT NULL GROUP BY member_id
            ), observations AS (
                SELECT member_id, ended_at, ended_at + interval '2160 hours' AS until FROM first_end
            )
            SELECT
                count(*) FILTER (WHERE until <= :now) AS observed,
                count(*) FILTER (WHERE until > :now) AS pending,
                count(*) FILTER (WHERE until <= :now AND EXISTS (
                    SELECT 1 FROM travel_usage_cohorts c WHERE c.member_id = observations.member_id
                    AND c.entry_kind IN ('CREATED', 'JOINED') AND c.started_at > ended_at AND c.started_at <= until
                )) AS started,
                (SELECT count(*) FROM ended WHERE member_id IS NULL) AS unknown
            FROM observations
            """.trimIndent(), params,
        ).single()
        return AnalyticsSection(
            "travel-next", "여행 종료 후 90일 내 다음 여행 시작",
            listOf(AnalyticsColumn("다음 여행 시작", "명"), AnalyticsColumn("관측 완료", "명"), AnalyticsColumn("관측 중", "명"), AnalyticsColumn("연결 미상", "건")),
            listOf(AnalyticsRow(listOf(counts["started"], counts["observed"], counts["pending"], counts["unknown"]))),
            "여행 서버 확정 이력", "선택 기간에 종료한 여행을 기준으로 계정별 첫 종료를 사용합니다.", coverage = coverage,
        )
    }

    fun recommendationFlow(window: AnalyticsWindow, filters: AnalyticsFilters): AnalyticsSection? {
        val firstDate = database.query(
            "SELECT CAST(min(occurred_at) AT TIME ZONE 'Asia/Seoul' AS date) AS first FROM analytics_recommendation_flow_steps WHERE kind = 'EXPOSED'",
        ).single()["first"] as? java.sql.Date ?: return null
        val rows = database.query(
            """
            WITH steps AS (
                SELECT exposure.source, exposure.occurred_at + interval '24 hours' AS deadline,
                    click.flow_id IS NOT NULL AS clicked, click.member_id IS NULL AND click.flow_id IS NOT NULL AS login_needed,
                    resume.flow_id IS NOT NULL AS resumed, completed.created
                FROM analytics_recommendation_flow_steps exposure
                LEFT JOIN analytics_recommendation_flow_steps click ON click.flow_id = exposure.flow_id
                    AND click.source = exposure.source AND click.kind = 'CLICKED'
                    AND click.occurred_at > exposure.occurred_at AND click.occurred_at <= exposure.occurred_at + interval '24 hours'
                    AND (exposure.member_id IS NULL OR exposure.member_id = click.member_id)
                LEFT JOIN analytics_recommendation_flow_steps resume ON resume.flow_id = click.flow_id AND resume.source = click.source
                    AND resume.kind = 'LOGIN_RESUMED' AND click.member_id IS NULL AND resume.occurred_at > click.occurred_at
                    AND resume.occurred_at <= exposure.occurred_at + interval '24 hours'
                LEFT JOIN LATERAL (
                    SELECT true AS created FROM travel_usage_cohorts c
                    WHERE c.recommendation_flow_id = click.flow_id AND c.entry_kind = 'CREATED'
                        AND c.recommendation_source = click.source AND c.member_id = coalesce(click.member_id, resume.member_id)
                        AND c.started_at > coalesce(resume.occurred_at, click.occurred_at)
                        AND c.started_at <= exposure.occurred_at + interval '24 hours'
                    ORDER BY c.started_at LIMIT 1
                ) completed ON true
                WHERE exposure.kind = 'EXPOSED' AND exposure.occurred_at >= :start AND exposure.occurred_at < :end
                    AND (CAST(:entry AS text) IS NULL OR exposure.source = :entry)
            )
            SELECT coalesce(source, '전체') AS source, count(*) FILTER (WHERE deadline <= :now) AS exposed,
                count(*) FILTER (WHERE deadline <= :now AND clicked) AS clicked,
                count(*) FILTER (WHERE deadline <= :now AND login_needed) AS login_needed,
                count(*) FILTER (WHERE deadline <= :now AND resumed) AS resumed,
                count(*) FILTER (WHERE deadline <= :now AND created) AS created,
                count(*) FILTER (WHERE deadline > :now) AS pending
            FROM steps GROUP BY GROUPING SETS ((source), ()) ORDER BY GROUPING(source) DESC, source
            """.trimIndent(), database.windowParameters(window) + ("entry" to filters.entry),
        )
        val columns = listOf(AnalyticsColumn("추천 상세")) + listOf("노출", "클릭", "여행 생성", "로그인 필요", "로그인 복귀", "관측 중")
            .map { AnalyticsColumn(it, "흐름") } + listOf("노출 대비 클릭", "클릭 대비 생성", "노출 대비 생성", "로그인 복귀율").map { AnalyticsColumn(it, "%") }
        return AnalyticsSection(
            "recommendation-travel", "추천에서 여행 만들기", columns,
            rows.map { item ->
                row(item, "exposed", "clicked", "created", "login_needed", "resumed", "pending").let {
                    it.copy(cells = it.cells + listOf(percentage(item.count("clicked"), item.count("exposed")),
                        percentage(item.count("created"), item.count("clicked")), percentage(item.count("created"), item.count("exposed")),
                        percentage(item.count("resumed"), item.count("login_needed"))))
                }
            }, "추천 흐름 · 여행 서버 확정 이력", "노출부터 24시간을 관측해 순서대로 이어진 행동을 셉니다. 전체 플랫폼 기준입니다.",
            coverage = AnalyticsCoverage(firstDate.toLocalDate(), null, "TRAVEL"), link = "/admin/analytics/recommendations",
        )
    }

    fun recommendation(window: AnalyticsWindow, filters: AnalyticsFilters): AnalyticsSection {
        val rows = database.query(
            """
            WITH sources AS (SELECT source FROM (VALUES ('CITY'), ('PERIOD')) s(source))
            SELECT sources.source,
                (SELECT count(DISTINCT session_id) FROM travel_recommendation_entries r
                    WHERE r.source = sources.source AND kind = 'EXPOSED' AND occurred_at >= :start AND occurred_at < :end) AS exposed,
                (SELECT count(DISTINCT session_id) FROM travel_recommendation_entries r
                    WHERE r.source = sources.source AND kind = 'CLICKED' AND occurred_at >= :start AND occurred_at < :end) AS clicked,
                (SELECT count(DISTINCT session_id) FROM travel_recommendation_entries r
                    WHERE r.source = sources.source AND kind = 'LOGIN_RESUMED' AND occurred_at >= :start AND occurred_at < :end) AS resumed,
                (SELECT count(DISTINCT plan_key) FROM travel_usage_cohorts c WHERE recommendation_source = sources.source
                    AND entry_kind = 'CREATED' AND started_at >= :start AND started_at < :end) AS created
            FROM sources WHERE CAST(:entry AS text) IS NULL OR source = :entry ORDER BY source
            """.trimIndent(), database.windowParameters(window) + ("entry" to filters.entry),
        )
        return AnalyticsSection(
            "recommendation-legacy", "추천 진입 세션과 여행 생성",
            listOf(AnalyticsColumn("추천 상세"), AnalyticsColumn("노출", "세션"), AnalyticsColumn("클릭", "세션"),
                AnalyticsColumn("로그인 복귀", "세션"), AnalyticsColumn("여행 생성", "건")),
            rows.map { row(it, "exposed", "clicked", "resumed", "created") },
            "기존 추천 진입 기록", "기존 기록은 단계별로 집계합니다.", link = "/admin/analytics/recommendations",
        )
    }

    private fun columns(first: String, vararg labels: String): List<AnalyticsColumn> =
        listOf(AnalyticsColumn(first)) + labels.map { AnalyticsColumn(it, "건") }

    private fun row(values: Map<String, Any?>, vararg keys: String, transform: ((Map<String, Any?>) -> Any)? = null): AnalyticsRow {
        val name = when (values["source"]) {
            "DIRECT" -> "직접 생성"
            "CITY" -> "도시 추천"
            "PERIOD" -> "기간 추천"
            "UNKNOWN" -> "추천 상세 출처 미상"
            else -> "전체"
        }
        return AnalyticsRow(listOf(name) + keys.map(values::get) + listOfNotNull(transform?.invoke(values)))
    }
}
