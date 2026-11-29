package com.bigong.oguri.analytics

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

data class AnalyticsStep(val event: String, val conditions: Map<String, String> = emptyMap()) {
    internal fun validate() {
        val definition = AnalyticsEvents.definitions[event] ?: invalidAnalyticsRequest("등록된 이벤트를 선택해 주세요.")
        if (conditions.any { (key, value) -> key !in definition.properties || !AnalyticsEvents.validProperty(key, value) }) {
            invalidAnalyticsRequest("이벤트의 속성과 값을 확인해 주세요.")
        }
    }

    internal fun matches(eventName: String, properties: Map<String, String>): Boolean =
        event == eventName && conditions.all { (key, value) -> properties[key] == value }
}

data class AnalyticsSegment(
    val step: AnalyticsStep,
    val minimumCount: Int = 1,
    val maximumCount: Int? = null,
    val daysFromStart: Int? = null,
) {
    internal fun validate() {
        step.validate()
        if (minimumCount !in 0..500 || (maximumCount != null && maximumCount !in minimumCount..500) ||
            (daysFromStart != null && daysFromStart !in 1..30)
        ) invalidAnalyticsRequest("세그먼트의 행동 횟수와 기간을 확인해 주세요.")
    }
}

data class AnalyticsExplorationRequest(
    val type: String,
    val steps: List<AnalyticsStep>,
    val filters: AnalyticsFilters = AnalyticsFilters(),
    val unit: String = "events",
    val interval: String = "day",
    val observation: String = "24h",
    val retention: String = "D7",
    val dimension: String? = null,
    val segments: List<AnalyticsSegment> = emptyList(),
) {
    internal fun validate() {
        val validSize = when (type) {
            "trend" -> steps.size in 1..5
            "funnel" -> steps.size in 2..5
            "retention" -> steps.size == 2
            "path" -> steps.size == 1
            else -> false
        }
        if (!validSize || unit !in setOf("events", "members", "installations", "sessions") ||
            interval !in setOf("day", "week") || observation !in setOf("session", "24h", "7d") ||
            retention !in setOf("D1", "D7", "D30", "D7-D30") || segments.size > 2 ||
            (type in setOf("funnel", "retention") && unit == "events") ||
            (type == "retention" && unit == "sessions")
        ) invalidAnalyticsRequest("분석 유형, 이벤트 수, 단위와 관측 범위를 확인해 주세요.")
        steps.forEach(AnalyticsStep::validate)
        segments.forEach(AnalyticsSegment::validate)
        if (dimension != null && (type != "trend" || dimension !in ENVIRONMENT &&
                steps.any { dimension !in AnalyticsEvents.definitions.getValue(it.event).properties })
        ) invalidAnalyticsRequest("분류할 속성을 확인해 주세요.")
        if (type != "retention" && segments.any { it.daysFromStart != null }) {
            invalidAnalyticsRequest("시작일 기준 세그먼트는 재방문에서 선택해 주세요.")
        }
    }

    internal companion object {
        val ENVIRONMENT: Map<String, String> = mapOf(
            "platform" to "platform", "appVersion" to "app_version", "osVersion" to "os_version",
            "deviceManufacturer" to "device_manufacturer", "deviceModel" to "device_model", "campaign" to "campaign_code",
        )
    }
}

@Service
class AnalyticsExploration(private val database: AdminAnalyticsQueries, private val json: ObjectMapper) {
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 15)
    fun explore(request: AnalyticsExplorationRequest): AnalyticsDashboard {
        request.validate()
        val window = AnalyticsWindow.resolve(request.filters)
        return dashboard(request, window, request.filters.comparison)
    }

    fun section(request: AnalyticsExplorationRequest, window: AnalyticsWindow): List<AnalyticsSection> {
        val events = load(request, window)
        val bySubject = events.filter { it.subject(request.unit) != null }.groupBy { it.subject(request.unit) }
        val coverage = request.steps.associate { step ->
            val origin = AnalyticsEvents.definitions.getValue(step.event).origin
            step.event to database.coverage(origin, request.filters)
        }
        val groups = request.segments.ifEmpty { listOf(null) }
        return groups.mapIndexed { index, segment ->
            val eligibleSubjects = if (segment == null || segment.daysFromStart != null) null else {
                bySubject.filterValues { group -> segment.accepts(group, window.start.toInstant(), window.end.toInstant()) }.keys
            }
            val scoped = events.filter { eligibleSubjects == null || it.subject(request.unit) in eligibleSubjects }
            val result = when (request.type) {
                "trend" -> trend(request, window, scoped, coverage)
                "funnel" -> funnel(request, window, scoped, coverage)
                "retention" -> retention(request, window, scoped, segment, coverage)
                else -> path(request, window, scoped, coverage)
            }
            if (segment == null) result else result.copy(key = result.key + "-${index + 1}", title = result.title + " · 그룹 ${index + 1}")
        }
    }

    private fun dashboard(request: AnalyticsExplorationRequest, window: AnalyticsWindow, compare: Boolean): AnalyticsDashboard =
        AnalyticsDashboard(window, emptyList(), section(request, window),
            if (compare) dashboard(request, window.previous, false) else null)

    private fun trend(
        request: AnalyticsExplorationRequest, window: AnalyticsWindow, events: List<ObservedEvent>, coverage: Map<String, AnalyticsCoverage>,
    ): AnalyticsSection {
        val grouped = events.filter { it.inWindow(window) }.groupBy {
            if (request.interval == "week") it.day.minusDays(it.day.dayOfWeek.value.toLong() - 1) else it.day
        }
        val periodStarts = if (request.interval == "week") {
            generateSequence(window.from.minusDays(window.from.dayOfWeek.value.toLong() - 1)) { it.plusWeeks(1) }
        } else generateSequence(window.from) { it.plusDays(1) }
        val columns = listOf(AnalyticsColumn("날짜"), AnalyticsColumn("이벤트")) +
            listOfNotNull(request.dimension?.let { AnalyticsColumn(it) }) + AnalyticsColumn("값", unitLabel(request.unit))
        val rows = periodStarts.takeWhile { !it.isAfter(window.to) }.flatMap { day ->
            request.steps.asSequence().flatMap { step ->
                val bucket = grouped[day].orEmpty().filter { it.matches(step) && it.matches(request.filters) }
                val valueGroups = if (request.dimension == null) mapOf("" to bucket) else {
                    bucket.groupBy { it.environment[request.dimension] ?: it.properties[request.dimension] ?: "미상" }
                        .ifEmpty { mapOf("미상" to emptyList()) }
                }
                val known = covered(coverage[step.event], maxOf(day, window.from))
                valueGroups.entries.asSequence().map { (dimension, group) ->
                    AnalyticsRow(listOf(day, AnalyticsEvents.definitions.getValue(step.event).label) +
                        listOfNotNull(dimension.takeIf { request.dimension != null }) +
                        listOf(if (known) count(group, request.unit) else null), if (known) null else "uncollected")
                }
            }
        }.take(MAX_RESULT_ROWS + 1).toList()
        if (rows.size > MAX_RESULT_ROWS) invalidAnalyticsRequest("분류가 너무 많습니다. 기간을 줄이거나 필터를 적용해 주세요.")
        return AnalyticsSection("explore-trend", "이벤트 추이", columns, rows, "탐색 분석", chart = true)
    }

    private fun funnel(
        request: AnalyticsExplorationRequest, window: AnalyticsWindow, events: List<ObservedEvent>, coverage: Map<String, AnalyticsCoverage>,
    ): AnalyticsSection {
        val steps = request.steps
        val windowLength = if (request.observation == "7d") Duration.ofDays(7) else Duration.ofHours(24)
        val reached = LongArray(steps.size)
        val unknown = LongArray(steps.size)
        val completionSeconds = mutableListOf<Long>()
        var pending = 0L
        var insufficient = 0L
        val lastBySession = sessionEnds(events)
        for ((_, history) in events.filter { it.subject(request.unit) != null }.groupBy { it.subject(request.unit) }) {
            val start = history.firstOrNull { it.inWindow(window) && it.matches(steps.first()) && it.matches(request.filters) } ?: continue
            if (steps.any { !covered(coverage[it.event], start.day) } || (request.observation == "session" && start.session == null)) {
                insufficient++
                continue
            }
            val deadline = start.at.plus(windowLength)
            val ended = if (request.observation == "session") lastBySession[start.session]?.isAfter(window.generatedAt.toInstant()) == false
                else !deadline.isAfter(window.generatedAt.toInstant())
            if (!ended) {
                pending++
                continue
            }
            reached[0]++
            var previous = start
            for (index in 1 until steps.size) {
                val candidates = history.asSequence().filter { candidate ->
                    candidate !== previous && candidate.matches(steps[index]) &&
                        (if (request.observation == "session") candidate.session == start.session else candidate.at <= deadline)
                }
                val next = candidates.firstOrNull { it.strictlyAfter(previous) }
                if (next == null) {
                    if (candidates.any { it.at == previous.at && it.orderIsUnknownWith(previous) }) unknown[index]++
                    break
                }
                reached[index]++
                previous = next
                if (index == steps.lastIndex) completionSeconds.add(Duration.between(start.at, next.at).seconds)
            }
        }
        val sorted = completionSeconds.sorted()
        val median = if (sorted.isEmpty()) null else (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2.0
        return AnalyticsSection(
            "explore-funnel", "순서형 퍼널", listOf(AnalyticsColumn("단계"), AnalyticsColumn("도달", unitLabel(request.unit)),
                AnalyticsColumn("이탈", unitLabel(request.unit)), AnalyticsColumn("직전 대비", "%"), AnalyticsColumn("첫 단계 대비", "%"),
                AnalyticsColumn("순서 미상", unitLabel(request.unit)), AnalyticsColumn("완료 시간 중앙값", "초")),
            steps.mapIndexed { index, step -> AnalyticsRow(listOf(
                "${index + 1}. ${AnalyticsEvents.definitions.getValue(step.event).label}", reached[index],
                reached[(index - 1).coerceAtLeast(0)] - reached[index] - unknown[index],
                percentage(reached[index], reached[(index - 1).coerceAtLeast(0)]),
                percentage(reached[index], reached[0]), unknown[index], median.takeIf { index == steps.lastIndex },
            )) },
            "탐색 분석", "관측 중 $pending · 관측 부족 $insufficient · 확정 분모 ${reached[0]}", chart = true,
        )
    }

    private fun retention(
        request: AnalyticsExplorationRequest, window: AnalyticsWindow, events: List<ObservedEvent>,
        segment: AnalyticsSegment?, coverage: Map<String, AnalyticsCoverage>,
    ): AnalyticsSection {
        val sameTrip = request.steps[0].event == "travel_created" && request.steps[1].event == "travel_displayed"
        val minimum = when (request.retention) { "D1" -> 1L; "D30" -> 30L; else -> 7L }
        val maximum = if (request.retention == "D7-D30") 30L else minimum
        val cohorts = mutableMapOf<LocalDate, LongArray>()
        val segmentCoverage = segment?.takeIf { it.daysFromStart != null }?.let {
            databaseCoverageForSegment(AnalyticsEvents.definitions.getValue(it.step.event).origin, coverage, AnalyticsFilters())
        }
        for ((_, history) in events.filter { it.subject(request.unit) != null }.groupBy { it.subject(request.unit) }) {
            val first = history.firstOrNull { it.inWindow(window) && it.matches(request.steps[0]) && it.matches(request.filters) } ?: continue
            val day = first.day
            val end = day.plusDays(maximum + 1).atStartOfDay(analyticsTimeZone).toInstant()
            val counts = cohorts.getOrPut(day) { LongArray(4) }
            if (segment?.daysFromStart != null) {
                val segmentEnd = first.at.plus(Duration.ofDays(segment.daysFromStart.toLong()))
                if (segmentEnd.isAfter(window.generatedAt.toInstant())) {
                    counts[2]++
                    continue
                }
                if (!covered(segmentCoverage, day)) {
                    counts[3]++
                    continue
                }
                if (!segment.accepts(history, first.at, segmentEnd)) continue
            }
            if (!covered(coverage[request.steps[0].event], day) ||
                !covered(coverage[request.steps[1].event], day.plusDays(minimum)) ||
                (sameTrip && (first.session == null || first.plan == null))
            ) {
                counts[3]++
            } else if (end.isAfter(window.generatedAt.toInstant())) {
                counts[2]++
            } else {
                counts[1]++
                if (history.any { it.matches(request.steps[1]) && it.day in day.plusDays(minimum)..day.plusDays(maximum) &&
                        (!sameTrip || (it.plan == first.plan && it.session != null && it.session != first.session))
                    }) counts[0]++
            }
        }
        return AnalyticsSection(
            "explore-retention", "재방문 · ${request.retention}", listOf(AnalyticsColumn("시작일"), AnalyticsColumn("재방문", unitLabel(request.unit)),
                AnalyticsColumn("관측 완료", unitLabel(request.unit)), AnalyticsColumn("재방문율", "%"),
                AnalyticsColumn("관측 중", unitLabel(request.unit)), AnalyticsColumn("관측 부족", unitLabel(request.unit))),
            generateSequence(window.from) { it.plusDays(1) }.takeWhile { !it.isAfter(window.to) }.map { day ->
                val counts = cohorts[day] ?: LongArray(4)
                if (!covered(coverage[request.steps[0].event], day)) AnalyticsRow(listOf(day, null, null, null, null, null), "uncollected")
                else AnalyticsRow(listOf(day, counts[0], counts[1], percentage(counts[0], counts[1]), counts[2], counts[3]),
                    if (counts[1] == 0L && counts[2] > 0L) "pending" else null)
            }.toList(),
            "탐색 분석", if (sameTrip) "첫 관측 여행을 만든 계정이 새 세션에서 같은 여행을 연 경우를 셉니다." else null,
        )
    }

    private fun path(
        request: AnalyticsExplorationRequest, window: AnalyticsWindow, events: List<ObservedEvent>, coverage: Map<String, AnalyticsCoverage>,
    ): AnalyticsSection {
        val paths = mutableMapOf<List<String>, Long>()
        var pending = 0
        val lastBySession = sessionEnds(events)
        for ((session, history) in events.filter { it.session != null }.groupBy { it.session }) {
            val anchor = history.firstOrNull { it.inWindow(window) && it.matches(request.steps.single()) && it.matches(request.filters) } ?: continue
            if (!covered(coverage[anchor.event], anchor.day)) continue
            if (lastBySession[session]?.isAfter(window.generatedAt.toInstant()) != false) {
                pending++
                continue
            }
            val before = collapseScreens(history.filter { anchor.strictlyAfter(it) }).takeLast(3)
            val after = collapseScreens(history.filter { it.strictlyAfter(anchor) }).take(3)
            val unknown = history.any { it !== anchor && it.at == anchor.at && it.orderIsUnknownWith(anchor) }
            val key = listOf(before.joinToString(" → ").ifBlank { "이전 기록 없음" }, label(anchor),
                after.joinToString(" → ").ifBlank { if (unknown) "순서 미상" else "후속 기록 없음" })
            paths.merge(key, 1L, Long::plus)
        }
        return AnalyticsSection("explore-path", "같은 세션의 행동 경로", listOf(AnalyticsColumn("이전 행동"),
            AnalyticsColumn("기준 이벤트"), AnalyticsColumn("다음 행동"), AnalyticsColumn("관측 세션", "세션")),
            paths.entries.sortedWith(compareByDescending<Map.Entry<List<String>, Long>> { it.value }.thenBy { it.key.joinToString() })
                .take(100).map { AnalyticsRow(it.key + it.value) }, "탐색 분석", "관측 중인 세션 ${pending}개",
            coverage = coverage[request.steps.single().event])
    }

    private fun load(request: AnalyticsExplorationRequest, window: AnalyticsWindow): List<ObservedEvent> {
        val names = if (request.type == "path") AnalyticsEvents.definitions.keys.toList()
            else (request.steps + request.segments.map { it.step }).map { it.event }.distinct()
        // Bounds include follow-up actions after the selection range and surrounding session history.
        val extraDays = when (request.type) { "retention" -> 31L; "funnel" -> 7L; "path" -> 1L; else -> 0L }
        val params = mapOf(
            "from" to window.start.minusDays(if (request.type == "path") 1 else 0),
            "through" to minOf(window.end.plusDays(extraDays), window.generatedAt),
            "names" to names, "maximum" to MAX_EVENTS + 1,
        )
        val rows = database.query(
            """
            SELECT *, CAST(occurred_at AT TIME ZONE 'Asia/Seoul' AS date) AS day
            FROM analytics_exploration_events WHERE occurred_at >= :from AND occurred_at < :through AND event_name IN (:names)
            ORDER BY occurred_at, session_sequence NULLS LAST, event_name, session_id LIMIT :maximum
            """.trimIndent(), params,
        )
        if (rows.size > MAX_EVENTS) invalidAnalyticsRequest("분석 대상이 너무 많습니다. 조회 기간을 줄여 주세요.")
        return rows.map { row ->
            ObservedEvent(
                row["event_name"].toString(), (row["occurred_at"] as java.sql.Timestamp).toInstant(),
                (row["day"] as java.sql.Date).toLocalDate(), row["member_id"]?.toString(), row["installation_hash"]?.toString(),
                row["session_id"]?.toString(), (row["session_sequence"] as? Number)?.toLong(), row["plan_key"]?.toString(),
                json.readValue(row["properties"].toString(), object : TypeReference<Map<String, String>>() {}),
                AnalyticsExplorationRequest.ENVIRONMENT.mapValues { (_, field) -> row[field]?.toString() },
            )
        }
    }

    private fun count(events: List<ObservedEvent>, unit: String): Int =
        if (unit == "events") events.size else events.mapNotNull { it.subject(unit) }.toSet().size

    private fun sessionEnds(events: List<ObservedEvent>): Map<String?, Instant> {
        val sessions = events.mapNotNull(ObservedEvent::session).toSet().toList()
        return sessions.chunked(1000).flatMap { chunk ->
            database.query(
                """SELECT session_id, max(occurred_at) + interval '30 minutes' AS ended
                    FROM analytics_exploration_events WHERE session_id IN (:sessions) GROUP BY session_id""",
                mapOf("sessions" to chunk.map(java.util.UUID::fromString)),
            ).map { it["session_id"].toString() to (it["ended"] as java.sql.Timestamp).toInstant() }
        }.toMap()
    }

    private fun databaseCoverageForSegment(origin: String, coverage: Map<String, AnalyticsCoverage>, filters: AnalyticsFilters): AnalyticsCoverage =
        coverage.values.firstOrNull { it.source == origin } ?: database.coverage(origin, filters)

    private fun covered(coverage: AnalyticsCoverage?, day: LocalDate): Boolean = coverage?.startDate?.let { day >= it } == true

    private fun collapseScreens(events: List<ObservedEvent>): List<String> = buildList {
        events.forEachIndexed { index, event ->
            if (event.event != "screen_viewed" || index == 0 || label(events[index - 1]) != label(event)) add(label(event))
        }
    }

    private fun label(event: ObservedEvent): String =
        if (event.event != "screen_viewed") AnalyticsEvents.definitions.getValue(event.event).label else when (event.properties["screen"]) {
            "home" -> "홈"
            "calendar" -> "캘린더"
            "search" -> "검색"
            "destination" -> "여행지 상세"
            "period" -> "기간 상세"
            "travel_list" -> "여행 목록"
            "travel_detail" -> "여행 상세"
            "my" -> "마이"
            else -> "화면 조회"
        }

    private fun unitLabel(unit: String): String = when (unit) {
        "members" -> "명"
        "installations" -> "설치"
        "sessions" -> "세션"
        else -> "건"
    }

    private data class ObservedEvent(
        val event: String, val at: Instant, val day: LocalDate, val member: String?, val installation: String?, val session: String?,
        val sequence: Long?, val plan: String?, val properties: Map<String, String>, val environment: Map<String, String?>,
    ) {
        fun subject(unit: String): String? = when (unit) {
            "members" -> member
            "installations" -> installation
            "sessions" -> session
            else -> member?.let { "member:$it" } ?: installation?.let { "installation:$it" } ?: session
        }

        fun inWindow(window: AnalyticsWindow): Boolean = !day.isBefore(window.from) && !day.isAfter(window.to)

        fun matches(step: AnalyticsStep): Boolean = step.matches(event, properties)

        fun matches(filters: AnalyticsFilters): Boolean = mapOf(
            "platform" to filters.platform, "appVersion" to filters.appVersion, "osVersion" to filters.osVersion,
            "deviceManufacturer" to filters.deviceManufacturer, "deviceModel" to filters.deviceModel, "campaign" to filters.campaign,
        ).all { (key, value) -> value == null || environment[key] == value }

        fun strictlyAfter(other: ObservedEvent): Boolean =
            at > other.at || (at == other.at && session != null && session == other.session &&
                sequence != null && other.sequence != null && sequence > other.sequence)

        fun orderIsUnknownWith(other: ObservedEvent): Boolean =
            session == null || session != other.session || sequence == null || other.sequence == null || sequence == other.sequence
    }

    private fun AnalyticsSegment.accepts(events: List<ObservedEvent>, start: Instant, end: Instant): Boolean {
        val count = events.count { it.at >= start && it.at < end && it.matches(step) }
        return count >= minimumCount && (maximumCount == null || count <= maximumCount)
    }

    companion object {
        private const val MAX_EVENTS: Int = 100_000
        private const val MAX_RESULT_ROWS: Int = 5_000
    }
}
