package com.bigong.oguri.analytics

import com.bigong.oguri.analytics.AdminAnalyticsQueries.Companion.EVENT_FILTER
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.net.URI
import java.time.LocalDate

data class AnalyticsStoreReport(val store: String, val reportDate: LocalDate, val campaignCode: String, val firstDownloads: Long)

@Service
class AnalyticsAcquisition(private val database: AdminAnalyticsQueries) {
    fun campaigns(): List<AnalyticsCampaign> =
        database.query("SELECT * FROM analytics_campaigns ORDER BY name, code").map {
            AnalyticsCampaign(it["code"].toString(), it["name"].toString(), it["source"].toString(), it["medium"].toString(),
                it["android_store_url"] as String?, it["ios_store_url"] as String?)
        }

    @Transactional
    fun saveCampaign(campaign: AnalyticsCampaign, existingCode: String? = null): AnalyticsCampaign {
        val name = campaign.name.trim()
        if (name.isEmpty() || name.length > 120 || listOf(campaign.code, campaign.source, campaign.medium).any {
                !AnalyticsCollector.CAMPAIGN_TOKEN.matches(it)
            } || (existingCode != null && existingCode != campaign.code)
        ) invalidAnalyticsRequest("캠페인 이름, 소스, 매체와 코드를 확인해 주세요.")
        validateStoreUrl(campaign.androidStoreUrl, "play.google.com")
        validateStoreUrl(campaign.iosStoreUrl, "apps.apple.com")
        val params = mapOf(
            "code" to campaign.code, "name" to name, "source" to campaign.source, "medium" to campaign.medium,
            "android" to campaign.androidStoreUrl, "ios" to campaign.iosStoreUrl,
        )
        val changed = if (existingCode == null) {
            database.query(
                """
                INSERT INTO analytics_campaigns (code, name, source, medium, android_store_url, ios_store_url)
                VALUES (:code, :name, :source, :medium, :android, :ios) ON CONFLICT DO NOTHING RETURNING code
                """.trimIndent(), params,
            )
        } else {
            database.query(
                """
                UPDATE analytics_campaigns SET name = :name, source = :source, medium = :medium,
                    android_store_url = :android, ios_store_url = :ios WHERE code = :code RETURNING code
                """.trimIndent(), params,
            )
        }
        if (changed.isEmpty()) invalidAnalyticsRequest("캠페인 코드를 확인해 주세요.")
        return campaign.copy(name = name)
    }

    @Transactional
    fun importStoreReports(reports: List<AnalyticsStoreReport>): Map<String, Int> {
        if (reports.size !in 1..500) invalidAnalyticsRequest("스토어 집계는 한 번에 1~500행까지 가져올 수 있습니다.")
        val campaignCodes = campaigns().map(AnalyticsCampaign::code).toSet()
        if (reports.any { it.store !in setOf("PLAY", "APPSTORE") || it.firstDownloads < 0 ||
                it.reportDate.isAfter(LocalDate.now(analyticsTimeZone)) || it.campaignCode !in campaignCodes
            }
        ) invalidAnalyticsRequest("스토어, 보고 날짜, 캠페인 또는 다운로드 수를 확인해 주세요.")
        for (report in reports) {
            database.query(
                """
                INSERT INTO analytics_store_reports (store, report_date, campaign_code, first_downloads)
                VALUES (:store, :date, :code, :downloads)
                ON CONFLICT (store, report_date, campaign_code) DO UPDATE SET first_downloads = EXCLUDED.first_downloads
                RETURNING store
                """.trimIndent(),
                mapOf("store" to report.store, "date" to report.reportDate, "code" to report.campaignCode, "downloads" to report.firstDownloads),
            )
        }
        return mapOf("processed" to reports.size)
    }

    fun report(window: AnalyticsWindow, filters: AnalyticsFilters): List<AnalyticsSection> {
        val tab = filters.acquisition ?: "installations"
        val parameters = database.windowParameters(window) + database.eventFilters(filters) + mapOf(
            "source" to filters.source, "medium" to filters.medium, "store" to filters.store, "page" to filters.page,
        )
        val origin = if (tab == "web") "공식 웹·여행 초대 안내" else "앱 이벤트"
        val commonColumns = listOf(AnalyticsColumn("날짜"), AnalyticsColumn("소스"), AnalyticsColumn("매체"), AnalyticsColumn("캠페인"))
        val section = when (tab) {
            "installations" -> {
                val rows = database.query(
                    """
                    SELECT CAST(e.occurred_at AT TIME ZONE 'Asia/Seoul' AS date) AS day, c.source, c.medium, c.code, c.name,
                        e.platform, count(DISTINCT e.installation_hash) AS installations
                    FROM analytics_events e LEFT JOIN analytics_campaigns c ON c.code = e.campaign_code
                    WHERE $EVENT_FILTER AND $CAMPAIGN_FILTER AND e.event_name = 'app_installation_observed'
                        AND e.occurred_at >= :start AND e.occurred_at < :end
                    GROUP BY day, c.source, c.medium, c.code, c.name, e.platform ORDER BY day DESC, c.code, e.platform LIMIT 2000
                    """.trimIndent(), parameters,
                )
                AnalyticsSection("installations", "최초 관측 설치", commonColumns +
                    listOf(AnalyticsColumn("플랫폼"), AnalyticsColumn("최초 관측 설치", "설치")),
                    rows.map { row -> acquisitionRow(row, listOf(row["platform"], row["installations"])) }, origin,
                    "자체 수집을 도입한 뒤 처음 확인한 설치입니다. 이전 버전에서 업데이트한 설치도 포함될 수 있습니다.",
                    coverage = database.coverage("APP", filters))
            }
            "sessions" -> {
                val rows = database.query(
                    """
                    WITH session_starts AS (
                        SELECT DISTINCT ON (e.session_id) e.session_id, e.occurred_at, e.campaign_code
                        FROM analytics_events e LEFT JOIN analytics_campaigns c ON c.code = e.campaign_code
                        WHERE $EVENT_FILTER AND $CAMPAIGN_FILTER AND e.event_name = 'app_session_started'
                            AND e.occurred_at >= :start AND e.occurred_at < :end
                        ORDER BY e.session_id, e.occurred_at
                    ), activity AS (
                        SELECT s.session_id, max(e.occurred_at) <= :now - interval '30 minutes' AS ended,
                            count(*) FILTER (WHERE e.event_name = 'screen_viewed') AS views,
                            sum(CAST(e.properties ->> 'duration_millis' AS bigint)) FILTER (WHERE e.event_name = 'app_engagement_recorded') AS millis,
                            count(*) FILTER (WHERE e.event_name IN ('destination_saved','recommendation_saved','onboarding_completed')) AS actions
                        FROM session_starts s JOIN analytics_events e ON e.session_id = s.session_id GROUP BY s.session_id
                    )
                    SELECT CAST(s.occurred_at AT TIME ZONE 'Asia/Seoul' AS date) AS day, c.source, c.medium, c.code, c.name,
                        count(*) AS sessions, count(*) FILTER (WHERE a.ended) AS observed,
                        count(*) FILTER (WHERE a.ended AND (a.views >= 2 OR a.millis >= 10000 OR a.actions > 0)) AS engaged,
                        sum(a.actions) AS actions
                    FROM session_starts s JOIN activity a ON a.session_id = s.session_id LEFT JOIN analytics_campaigns c ON c.code = s.campaign_code
                    GROUP BY day, c.source, c.medium, c.code, c.name ORDER BY day DESC, c.code LIMIT 2000
                    """.trimIndent(), parameters,
                )
                AnalyticsSection("acquisition-sessions", "앱 세션 유입", commonColumns +
                    listOf(AnalyticsColumn("세션", "세션"), AnalyticsColumn("참여 세션", "세션"), AnalyticsColumn("관측 완료", "세션"),
                        AnalyticsColumn("참여 세션 비율", "%"), AnalyticsColumn("주요 행동", "건")),
                    rows.map { row -> acquisitionRow(row, listOf(row["sessions"], row["engaged"], row["observed"],
                        percentage(row.count("engaged"), row.count("observed")), row["actions"])) }, origin,
                    coverage = database.coverage("APP", filters))
            }
            "web" -> {
                val rows = database.query(
                    """
                    WITH pages AS (
                        SELECT DISTINCT ON (e.session_id) e.session_id, e.campaign_code, e.properties ->> 'page' AS page,
                            CAST(e.occurred_at AT TIME ZONE 'Asia/Seoul' AS date) AS day
                        FROM analytics_events e LEFT JOIN analytics_campaigns c ON c.code = e.campaign_code
                        WHERE $CAMPAIGN_FILTER AND e.event_name = 'web_landing_viewed'
                            AND e.occurred_at >= :start AND e.occurred_at < :end
                            AND (CAST(:page AS text) IS NULL OR e.properties ->> 'page' = :page)
                        ORDER BY e.session_id, e.occurred_at
                    )
                    SELECT p.day, p.page, c.source, c.medium, c.code, c.name, count(DISTINCT p.session_id) AS views,
                        count(click.event_id) AS clicks, count(DISTINCT click.session_id) AS clicked_pages
                    FROM pages p
                    LEFT JOIN analytics_campaigns c ON c.code = p.campaign_code
                    LEFT JOIN analytics_events click ON click.session_id = p.session_id
                        AND click.event_name = 'web_store_link_clicked' AND click.properties ->> 'page' = p.page
                        AND (CAST(:store AS text) IS NULL OR click.properties ->> 'store' = :store)
                    GROUP BY p.day, p.page, c.source, c.medium, c.code, c.name ORDER BY p.day DESC, p.page, c.code LIMIT 2000
                    """.trimIndent(), parameters,
                )
                AnalyticsSection("acquisition-web", "공식 웹·여행 초대 안내", commonColumns +
                    listOf(AnalyticsColumn("페이지"), AnalyticsColumn("열기", "건"), AnalyticsColumn("스토어 클릭", "건"),
                        AnalyticsColumn("클릭한 페이지 열기", "건"), AnalyticsColumn("열기당 클릭 비율", "%")),
                    rows.map { row -> acquisitionRow(row, listOf(if (row["page"] == "invite") "여행 초대 안내" else "공식 웹",
                        row["views"], row["clicks"], row["clicked_pages"], percentage(row.count("clicked_pages"), row.count("views")))) }, origin,
                    coverage = database.coverage("WEB", AnalyticsFilters()))
            }
            else -> invalidAnalyticsRequest("유입 화면을 선택해 주세요.")
        }
        val timeline = timeline(section, window)
        if (tab == "sessions") return listOfNotNull(timeline, section)
        val storeRows = database.query(
            """
            SELECT r.store, r.report_date, c.source, c.medium, c.code, c.name, r.first_downloads
            FROM analytics_store_reports r JOIN analytics_campaigns c ON c.code = r.campaign_code
            WHERE r.report_date BETWEEN :from AND :to AND $CAMPAIGN_FILTER
                AND (CAST(:store AS text) IS NULL OR r.store = :store)
                AND (CAST(:platform AS text) IS NULL OR (r.store = 'PLAY' AND :platform = 'Android') OR (r.store = 'APPSTORE' AND :platform = 'iOS'))
            ORDER BY r.report_date DESC, r.store, c.code LIMIT 2000
            """.trimIndent(), parameters,
        )
        val storeSection = AnalyticsSection(
            "store-downloads", "스토어 최초 다운로드", listOf(AnalyticsColumn("보고 날짜"), AnalyticsColumn("출처"),
                AnalyticsColumn("캠페인"), AnalyticsColumn("최초 다운로드", "건")),
            storeRows.map { row -> AnalyticsRow(listOf(row["report_date"].toString(),
                if (row["store"] == "APPSTORE") "App Store Connect" else "Google Play", row["name"], row["first_downloads"])) },
            "스토어 보고 날짜", "스토어 집계가 없는 날짜는 데이터 미제공으로 봅니다.",
        )
        return listOfNotNull(timeline, section, storeSection)
    }

    private fun timeline(section: AnalyticsSection, window: AnalyticsWindow): AnalyticsSection? {
        // The detailed result is deliberately bounded. Avoid a partial total when it fills the bound.
        if (section.rows.size >= 2_000) return null
        val shape = when (section.key) {
            "installations" -> listOf(5)
            "acquisition-sessions" -> listOf(4, 5)
            else -> listOf(5, 6)
        }
        val byDay = section.rows.groupBy { it.cells.first().toString() }
        val receivedFrom = section.coverage?.startDate
        val rows = generateSequence(window.from) { it.plusDays(1) }.takeWhile { it <= window.to }.map { day ->
            val aggregates = if (receivedFrom == null || day < receivedFrom) {
                shape.map { null }
            } else {
                shape.map { index -> byDay[day.toString()].orEmpty().sumOf { (it.cells[index] as? Number)?.toLong() ?: 0L } }
            }
            AnalyticsRow(listOf(day) + aggregates, if (aggregates.all { it == null }) "uncollected" else null)
        }.toList()
        return AnalyticsSection(
            section.key + "-trend", section.title + " 추이", listOf(AnalyticsColumn("날짜")) + shape.map(section.columns::get),
            rows, section.source, chart = true, coverage = section.coverage,
        )
    }

    private fun validateStoreUrl(url: String?, host: String) {
        if (url == null) return
        val uri = runCatching { URI(url) }.getOrNull()
        if (url.length > 1024 || uri?.scheme != "https" || uri.host != host || uri.userInfo != null ||
            uri.port != -1 || uri.path.isNullOrEmpty()
        ) invalidAnalyticsRequest("플랫폼에 해당하는 HTTPS 스토어 링크를 입력해 주세요.")
    }

    private fun acquisitionRow(row: Map<String, Any?>, values: List<Any?>): AnalyticsRow {
        val link = row["code"]?.let { "?campaign=$it" }
        return AnalyticsRow(listOf(row["day"].toString(), row["source"] ?: "미상", row["medium"] ?: "미상", row["name"] ?: "미상") + values, link = link)
    }

    private companion object {
        private const val CAMPAIGN_FILTER: String = """
            (CAST(:source AS text) IS NULL OR c.source = :source)
            AND (CAST(:medium AS text) IS NULL OR c.medium = :medium)
            AND (CAST(:campaign AS text) IS NULL OR c.code = :campaign)
        """
    }
}
