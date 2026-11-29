package com.bigong.oguri.analytics

import org.springframework.stereotype.Component

@Component
class AnalyticsDictionary(private val database: AdminAnalyticsQueries) {
    fun section(): AnalyticsSection {
        val app = database.coverage("APP", AnalyticsFilters()).startDate
        val confirmed = database.coverage("SERVER", AnalyticsFilters()).startDate
        val travel = database.query(
            "SELECT CAST(min(started_at) AT TIME ZONE 'Asia/Seoul' AS date) AS first FROM travel_usage_cohorts",
        ).single()["first"]?.toString()
        val web = database.coverage("WEB", AnalyticsFilters()).startDate
        val definitions = listOf(
            listOf("활성 회원", "선택 기간에 앱 활동이 1건 이상인 고유 계정", "명", "해당 없음", app),
            listOf("비회원 활성 설치", "선택 기간에 앱 활동이 1건 이상인 고유 비회원 설치", "설치", "해당 없음", app),
            listOf("신규 가입", "소셜 로그인에서 최초 가입이 확정된 계정", "명", "해당 없음", confirmed),
            listOf("7일 온보딩 완료율", "가입 후 7일 이내 온보딩을 완료한 계정", "%", "가입 후 7일 관측 완료 계정", confirmed),
            listOf("D1·D7·D30 재방문율", "가입일 기준 해당 KST 날짜에 활동한 계정", "%", "해당 날짜 관측 완료 계정", confirmed),
            listOf("여행 생성", "여행 서버에서 생성이 확정된 고유 여행", "건", "해당 없음", travel),
            listOf("7일 여행 활성화율", "생성 후 7일 이내 날짜가 지정된 장소를 처음 저장한 여행", "%", "생성 후 7일 관측 완료 여행", travel),
            listOf("참여 세션 비율", "관측 이용시간 10초 이상, 화면 조회 2회 이상 또는 주요 행동을 한 세션", "%", "관측을 마친 세션", app),
            listOf("최초 관측 설치", "오구리 수집기가 처음 확인한 설치", "설치", "해당 없음", app),
            listOf("열기당 클릭 비율", "스토어 버튼을 1회 이상 누른 페이지 열기", "%", "공식 웹·여행 초대 페이지 열기", web),
        )
        return AnalyticsSection(
            "metric-dictionary", "지표 사전",
            listOf("지표", "정의·분자", "단위", "분모", "수집 시작일", "정의 버전").map { AnalyticsColumn(it) },
            definitions.map { AnalyticsRow(it + DEFINITION_VERSION) },
            "오구리 분석 집계 기준",
        )
    }

    companion object {
        const val DEFINITION_VERSION: Int = 1
    }
}
