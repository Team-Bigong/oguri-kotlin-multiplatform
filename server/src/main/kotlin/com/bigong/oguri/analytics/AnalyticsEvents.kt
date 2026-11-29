package com.bigong.oguri.analytics

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import java.time.Instant
import java.util.UUID

data class AnalyticsEventDefinition(
    val name: String,
    val label: String,
    val origin: String,
    val properties: Set<String>,
    val countsAsActivity: Boolean = false,
)

object AnalyticsEvents {
    val definitions: Map<String, AnalyticsEventDefinition> =
        listOf(
            app("home_rank_toggle_clicked", "홈 추천 순위 선택", "rank"),
            app("home_advertisement_clicked", "홈 광고 클릭", "ad_platform", "ad_index", "rank"),
            app("calendar_leave_days_changed", "캘린더 연차 변경", "leave_days"),
            app("calendar_period_detail_clicked", "캘린더 기간 상세 열기", "period_id", "recommendation_period_key"),
            app("place_detail_experience_clicked", "체험 링크 클릭", "place_id", "experience_id"),
            app("place_detail_flight_clicked", "항공권 링크 클릭", "place_id"),
            app("place_detail_photo_detail_clicked", "여행지 사진 열기", "place_id", "photo_index"),
            app("share_clicked", "공유 버튼 클릭", "share_type", "place_id", "recommendation_period_key", "leave_days"),
            app("app_foregrounded", "앱 활성"),
            app("screen_viewed", "화면 조회", "screen", "place_id", "recommendation_period_key", "leave_days"),
            app("search_submitted", "여행지 검색 제출"),
            app("app_installation_observed", "최초 관측 설치", active = false),
            app("app_entry_observed", "앱 링크 진입", "entry_type", active = false),
            app("app_session_started", "앱 세션 시작", active = false),
            app("app_engagement_recorded", "관측 이용시간", "duration_millis", active = false),
            server("member_registered", "신규 가입"),
            server("onboarding_completed", "온보딩 완료"),
            server("destination_saved", "여행지 저장 성공", "place_id"),
            server("recommendation_saved", "추천 기간 저장 성공", "recommendation_period_key", "leave_days"),
            server("travel_created", "여행 생성", "entry_source", "recommendation_source"),
            server("travel_joined", "여행 첫 참여"),
            server("travel_first_dated_visit", "첫 날짜 지정 장소 저장"),
            server("travel_displayed", "여행 다시 표시"),
            AnalyticsEventDefinition("web_landing_viewed", "안내 페이지 열기", "WEB", setOf("page")),
            AnalyticsEventDefinition("web_store_link_clicked", "스토어 링크 클릭", "WEB", setOf("page", "store")),
        ).associateBy(AnalyticsEventDefinition::name)

    private fun app(name: String, label: String, vararg properties: String, active: Boolean = true): AnalyticsEventDefinition =
        AnalyticsEventDefinition(name, label, "APP", properties.toSet(), active)

    private fun server(name: String, label: String, vararg properties: String): AnalyticsEventDefinition =
        AnalyticsEventDefinition(name, label, "SERVER", properties.toSet())

    private val numericProperties = setOf("rank", "ad_index", "place_id", "experience_id", "leave_days", "photo_index", "duration_millis")
    private val choices =
        mapOf(
            "screen" to setOf("home", "calendar", "search", "destination", "period", "travel_list", "travel_detail", "my"),
            "page" to setOf("official", "invite"),
            "store" to setOf("PLAY", "APPSTORE"),
            "entry_type" to setOf("campaign", "invite"),
            "share_type" to setOf("place", "period"),
            "ad_platform" to setOf("agoda", "skyscanner", "klook", "unknown"),
            "entry_source" to setOf("DIRECT", "RECOMMENDATION"),
            "recommendation_source" to setOf("CITY", "PERIOD"),
        )
    private val periodKey = Regex("""\d{4}-\d{2}-\d{2}/\d{4}-\d{2}-\d{2}""")
    private val periodIndex = Regex("""\d{1,12}(?:[-_:]\d{1,12})?""")

    fun validProperty(key: String, value: String): Boolean =
        when (key) {
            in numericProperties -> value.length <= 12 && value.toLongOrNull()?.let {
                it >= 0 && (key != "duration_millis" || it in 1..1_800_000)
            } == true
            "period_id" -> periodIndex.matches(value)
            "recommendation_period_key" -> periodKey.matches(value)
            else -> choices[key]?.contains(value) == true
        }

    fun periodKey(start: Any, end: Any): String = "$start/$end"
}

data class AppAnalyticsEvent(
    val eventId: UUID?,
    val name: String?,
    val schemaVersion: Int?,
    val occurredAt: Instant?,
    val sessionId: UUID? = null,
    val sessionSequence: Long? = null,
    val installationId: UUID? = null,
    val platform: String? = null,
    val appVersion: String? = null,
    val osVersion: String? = null,
    val deviceManufacturer: String? = null,
    val deviceModel: String? = null,
    val campaignCode: String? = null,
    @param:JsonSetter(contentNulls = Nulls.FAIL) val properties: Map<String, String> = emptyMap(),
)

data class WebAnalyticsEvent(
    val eventId: UUID,
    val name: String,
    val pageId: UUID,
    val page: String,
    val store: String? = null,
    val source: String? = null,
    val medium: String? = null,
    val campaign: String? = null,
)

data class AnalyticsReceipt(val eventId: UUID?, val status: String)
