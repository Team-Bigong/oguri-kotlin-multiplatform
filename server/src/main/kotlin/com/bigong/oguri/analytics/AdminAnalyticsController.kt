package com.bigong.oguri.analytics

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.swagger.v3.oas.annotations.Hidden
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.OffsetDateTime
import java.util.UUID

@Hidden
@RestController
@RequestMapping("/api/admin/v1/analytics")
class AdminAnalyticsController(
    private val dashboards: AdminAnalyticsDashboards,
    private val exploration: AnalyticsExploration,
    private val definitions: SavedAnalyticsDefinitions,
    private val acquisition: AnalyticsAcquisition,
    private val verification: AnalyticsVerification,
) {
    @GetMapping("/{reportName:overview|users|recommendations|travel|events|acquisition|collection}")
    fun dashboard(@PathVariable reportName: String, filters: AnalyticsFilters): AnalyticsDashboard =
        dashboards.show(reportName, filters).let { if (reportName == "collection") it.copy(testEnabled = verification.enabled) else it }

    @GetMapping("/collection/test-events")
    fun testEvents(@RequestParam code: String): List<AnalyticsVerificationEvent> = verification.read(code)

    @GetMapping("/dictionary")
    fun dictionary(): List<AnalyticsEventDefinition> = AnalyticsEvents.definitions.values.toList()

    @PostMapping("/explore")
    fun explore(@RequestBody request: AnalyticsExplorationRequest): AnalyticsDashboard = exploration.explore(request)

    @GetMapping("/reports")
    fun reports(): List<SavedAnalyticsDefinition> = definitions.list("REPORT")

    @GetMapping("/reports/{id}")
    fun report(@PathVariable id: UUID): SavedAnalyticsDefinition = definitions.get("REPORT", id)

    @PostMapping("/reports")
    fun createReport(@RequestBody request: SaveAnalyticsDefinition): SavedAnalyticsDefinition = definitions.save("REPORT", null, request)

    @PutMapping("/reports/{id}")
    fun updateReport(@PathVariable id: UUID, @RequestBody request: SaveAnalyticsDefinition): SavedAnalyticsDefinition =
        definitions.save("REPORT", id, request)

    @GetMapping("/segments")
    fun segments(): List<SavedAnalyticsDefinition> = definitions.list("SEGMENT")

    @PostMapping("/segments")
    fun createSegment(@RequestBody request: SaveAnalyticsDefinition): SavedAnalyticsDefinition = definitions.save("SEGMENT", null, request)

    @PutMapping("/segments/{id}")
    fun updateSegment(@PathVariable id: UUID, @RequestBody request: SaveAnalyticsDefinition): SavedAnalyticsDefinition =
        definitions.save("SEGMENT", id, request)

    @GetMapping("/campaigns")
    fun campaigns(): List<AnalyticsCampaign> = acquisition.campaigns()

    @PostMapping("/campaigns")
    fun createCampaign(@RequestBody campaign: AnalyticsCampaign): AnalyticsCampaign = acquisition.saveCampaign(campaign)

    @PutMapping("/campaigns/{code}")
    fun updateCampaign(@PathVariable code: String, @RequestBody campaign: AnalyticsCampaign): AnalyticsCampaign =
        acquisition.saveCampaign(campaign, code)

    @PostMapping("/acquisition/store-reports")
    fun importStoreReports(@RequestBody reports: List<AnalyticsStoreReport>): Map<String, Int> = acquisition.importStoreReports(reports)
}

@Service
class AdminAnalyticsDashboards(
    private val database: AdminAnalyticsQueries,
    private val events: EventAnalyticsQueries,
    private val travel: TravelAnalyticsQueries,
    private val acquisition: AnalyticsAcquisition,
    private val dictionary: AnalyticsDictionary,
) {
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 15)
    fun show(page: String, filters: AnalyticsFilters): AnalyticsDashboard {
        if (filters.platform != null && filters.platform !in AnalyticsCollector.PLATFORMS) {
            invalidAnalyticsRequest("플랫폼을 선택해 주세요.")
        }
        if (filters.activityWindow !in setOf(1, 7, 30)) invalidAnalyticsRequest("활성 집계 범위를 선택해 주세요.")
        if (filters.entry != null && filters.entry !in setOf("DIRECT", "CITY", "PERIOD", "UNKNOWN")) {
            invalidAnalyticsRequest("지원하는 진입 경로를 선택해 주세요.")
        }
        val window = AnalyticsWindow.resolve(filters)
        val current = dashboard(page, window, filters)
        return if (filters.comparison && page != "collection") current.copy(comparison = dashboard(page, window.previous, filters)) else current
    }

    private fun dashboard(page: String, window: AnalyticsWindow, filters: AnalyticsFilters): AnalyticsDashboard {
        var metrics: List<AnalyticsMetric> = emptyList()
        val sections = when (page) {
            "overview", "users" -> {
                val activityFilters = filters.copy(appVersion = null, osVersion = null, deviceManufacturer = null, deviceModel = null)
                val coverage = database.coverage("APP", activityFilters)
                val (active, trend) = database.active(window, activityFilters, coverage)
                val registration = database.registration(window, activityFilters)
                if (page == "overview") {
                    val travelMetrics = travel.travel(window, filters, includeDetails = false).metrics.take(2)
                    metrics = listOf(active.first(), registration.first()) + travelMetrics
                    listOf(trend) + events.rankings(window, filters, overview = true) +
                        listOf((travel.recommendationFlow(window, filters) ?: travel.recommendation(window, filters)
                            .copy(key = "recommendation-travel", title = "추천에서 여행 만들기")), events.eventSummary(window, filters))
                } else {
                    metrics = active + registration
                    val registrations = events.eventReport(window, activityFilters.copy(event = "member_registered", dimension = null, property = null, value = null))
                    listOf(trend, database.devices(window, filters, database.coverage("APP", filters))) +
                        registrations + database.userRetention(window, activityFilters) + events.participation(window, activityFilters)
                }
            }
            "events" -> events.eventReport(window, filters)
            "acquisition" -> acquisition.report(window, filters)
            "recommendations" -> events.rankings(window, filters) +
                listOfNotNull(travel.recommendationFlow(window, filters), travel.recommendation(window, filters))
            "travel" -> travel.travel(window, filters).let {
                metrics = it.metrics
                it.sections
            }
            "collection" -> events.collection(window) + dictionary.section()
            else -> throw ResponseStatusException(HttpStatus.NOT_FOUND)
        }
        return AnalyticsDashboard(window, metrics, sections, eventDefinitions = AnalyticsEvents.definitions.values.toList().takeIf { page == "events" },
            holidays = if (page in setOf("overview", "users")) database.holidays(window) else emptyMap())
    }
}

data class SaveAnalyticsDefinition(val title: String, val definition: JsonNode, val pinned: Boolean = false, val recentDays: Int? = null)

data class SavedAnalyticsDefinition(
    val id: UUID,
    val title: String,
    val definition: JsonNode,
    val pinned: Boolean,
    val definitionVersion: Int,
    val updatedAt: OffsetDateTime,
    val recentDays: Int? = null,
)

@Service
class SavedAnalyticsDefinitions(private val database: AdminAnalyticsQueries, private val json: ObjectMapper) {
    fun list(kind: String): List<SavedAnalyticsDefinition> =
        database.query("SELECT * FROM analytics_definitions WHERE kind = :kind ORDER BY pinned DESC, updated_at DESC LIMIT 200", mapOf("kind" to kind))
            .map(::read)

    fun get(kind: String, id: UUID): SavedAnalyticsDefinition =
        database.query("SELECT * FROM analytics_definitions WHERE kind = :kind AND id = :id", mapOf("kind" to kind, "id" to id))
            .firstOrNull()?.let(::read) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)

    @Transactional
    fun save(kind: String, id: UUID?, request: SaveAnalyticsDefinition): SavedAnalyticsDefinition {
        val title = request.title.trim()
        if (title.isEmpty() || title.length > 120 || request.definition.toString().length > MAX_DEFINITION_LENGTH ||
            (request.recentDays != null && (kind != "REPORT" || request.recentDays !in 1..90))
        ) invalidAnalyticsRequest("제목과 리포트 기간을 확인해 주세요.")
        val normalized = try {
            if (kind == "REPORT") {
                val definition = json.treeToValue(request.definition, AnalyticsExplorationRequest::class.java)
                definition.validate()
                if (request.recentDays == null) AnalyticsWindow.resolve(definition.filters)
                json.valueToTree<JsonNode>(definition)
            } else {
                val definition = json.treeToValue(request.definition, AnalyticsSegment::class.java)
                definition.validate()
                json.valueToTree<JsonNode>(definition)
            }
        } catch (_: com.fasterxml.jackson.core.JsonProcessingException) {
            invalidAnalyticsRequest("분석 조건이 올바르지 않습니다.")
        }
        val params = mapOf("id" to (id ?: UUID.randomUUID()), "kind" to kind, "title" to title, "definition" to normalized.toString(),
            "version" to AnalyticsDictionary.DEFINITION_VERSION, "pinned" to (kind == "REPORT" && request.pinned), "recent" to request.recentDays)
        val sql = if (id == null) {
            """INSERT INTO analytics_definitions (id, kind, title, definition, definition_version, pinned, recent_days)
                VALUES (:id, :kind, :title, CAST(:definition AS jsonb), :version, :pinned, :recent) RETURNING *"""
        } else {
            """UPDATE analytics_definitions SET title = :title, definition = CAST(:definition AS jsonb), definition_version = :version,
                pinned = :pinned, recent_days = :recent, updated_at = statement_timestamp() WHERE id = :id AND kind = :kind RETURNING *"""
        }
        return database.query(sql, params).firstOrNull()?.let(::read) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
    }

    private fun read(row: Map<String, Any?>): SavedAnalyticsDefinition = SavedAnalyticsDefinition(
        row["id"] as UUID, row["title"].toString(), json.readTree(row["definition"].toString()), row["pinned"] as Boolean,
        (row["definition_version"] as Number).toInt(), (row["updated_at"] as java.sql.Timestamp).toInstant().atOffset(java.time.ZoneOffset.UTC),
        (row["recent_days"] as? Number)?.toInt(),
    )

    private companion object {
        private const val MAX_DEFINITION_LENGTH: Int = 16_384
    }
}
