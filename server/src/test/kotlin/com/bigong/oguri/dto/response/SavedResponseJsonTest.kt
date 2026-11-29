package com.bigong.oguri.dto.response

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.BooleanNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.json.JsonTest
import java.time.LocalDate

@JsonTest
class SavedResponseJsonTest @Autowired constructor(
    private val json: ObjectMapper,
) {
    private val startDate = LocalDate.of(2027, 9, 10)
    private val endDate = LocalDate.of(2027, 9, 19)
    private val place = PlaceResponse(
        id = 18L,
        country = "호주",
        city = "시드니",
        summary = "",
        thumbnailUrl = "",
        isSaved = true,
    )

    @Test
    fun `홈 추천과 추천 여행지는 saved로 직렬화한다`() {
        val response = HomeRecommendPeriodResponse(
            rank = 1,
            isSaved = false,
            startDate = startDate,
            endDate = endDate,
            holiday = listOf("추석"),
            dayOffCount = 3,
            totalTripCount = 10,
            places = listOf(place),
            advertisements = emptyList(),
        )

        val body = json.valueToTree<JsonNode>(listOf(response))
        assertSavedField(body[0], false)
        assertSavedField(body.at("/0/places/0"), true)
    }

    @Test
    fun `캘린더 추천 일정은 saved로 직렬화한다`() {
        val response = CalendarPeriodRecommendationResponse(
            startDate = startDate,
            endDate = endDate,
            totalTripCount = 10,
            holidayCount = 7,
            dayOffCount = 3,
            holidays = listOf("추석"),
            holidayDateDetails = emptyList(),
            isSaved = true,
        )

        assertSavedField(json.valueToTree(response), true)
    }

    @Test
    fun `여행지 상세는 saved로 직렬화한다`() {
        val response = PlaceDetailResponse(
            id = place.id,
            country = place.country,
            city = place.city,
            thumbnailUrls = emptyList(),
            isSaved = true,
            exchangeRateInfo = null,
            relativeCostIndex = null,
            averageTemperature = null,
            averagePrecipitation = null,
            description = "",
            recommendPeriod = null,
            experiences = emptyList(),
            flightUrl = "",
            relevantPlaces = emptyList(),
        )

        assertSavedField(json.valueToTree(response), true)
    }

    private fun assertSavedField(body: JsonNode, expected: Boolean) {
        assertEquals(BooleanNode.valueOf(expected), body.get("saved"))
        assertFalse(body.has("isSaved"))
    }
}
