package com.bigong.oguri.service

import com.bigong.oguri.dto.response.TravelDayPlacesResponse
import com.bigong.oguri.dto.response.TravelPlaceResponse
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletionException

@Service
class TravelPlacesService(
    private val plans: TravelPlanService,
    private val google: GoogleTravelPlacesClient,
    private val metrics: MeterRegistry,
    @param:Value("\${GOOGLE_PLACES_REQUESTS_PER_MINUTE:300}") private val requestsPerMinute: Int,
) {
    private var currentMinute: Long = Long.MIN_VALUE
    private var totalRequests: Int = 0
    private val memberRequests: MutableMap<String, Int> = mutableMapOf()

    fun search(
        memberId: String,
        tripId: UUID,
        query: String,
        language: String,
        selectedCity: String? = null,
        includePhoto: Boolean = false,
    ): List<TravelPlaceResponse> {
        val trimmed = query.trim()
        require(trimmed.length in 2..120)
        val city = plans.cityForPlaces(memberId, tripId, selectedCity)
        reserve(memberId, 1, TravelPlacesOperation.SEARCH)
        val textQuery = if (city.center == null) "$trimmed ${city.label}" else trimmed
        return googleCall { google.search(textQuery, supportedLanguage(language), city.center, includePhoto) }
    }

    fun photoUrl(
        memberId: String,
        tripId: UUID,
        resourceName: String,
    ): String? {
        plans.requirePlaceSearchAccess(memberId, tripId)
        reserve(memberId, 1, TravelPlacesOperation.PHOTO)
        return googleCall { google.photoUrl(resourceName) }
    }

    private fun <Result> googleCall(block: () -> Result): Result =
        try {
            block()
        } catch (failure: CompletionException) {
            throw failure.cause as? ResponseStatusException ?: ResponseStatusException(HttpStatus.BAD_GATEWAY)
        }

    fun dayPlaces(
        memberId: String,
        tripId: UUID,
        dayNumber: Int,
        language: String,
    ): TravelDayPlacesResponse = details(memberId, plans.placeIdsForDay(memberId, tripId, dayNumber), language)

    fun planPlaces(
        memberId: String,
        tripId: UUID,
        language: String,
    ): TravelDayPlacesResponse = details(memberId, plans.placeIdsForPlan(memberId, tripId), language)

    fun planPlaceBatch(
        memberId: String,
        tripId: UUID,
        placeIds: List<String>,
        language: String,
    ): TravelDayPlacesResponse {
        val allowed = plans.placeIdsForPlan(memberId, tripId).toSet()
        require(placeIds.size in 1..MEMBER_REQUESTS_PER_MINUTE && placeIds.all { it in allowed })
        return details(memberId, placeIds.distinct(), language)
    }

    private fun details(
        memberId: String,
        placeIds: List<String>,
        language: String,
    ): TravelDayPlacesResponse {
        if (placeIds.isEmpty()) return TravelDayPlacesResponse(emptyList(), false)
        val granted = reserve(memberId, placeIds.size, TravelPlacesOperation.DETAILS, allowPartial = true)
        val locale = supportedLanguage(language)
        // Older clients send the full itinerary. Keep the provider fan-out bounded per group.
        val places = placeIds.take(granted).chunked(MAX_CONCURRENT_DETAILS).flatMap { group ->
            group
                .map { google.details(it, locale).exceptionally { null } }
                .mapNotNull { it.join() }
        }
        return TravelDayPlacesResponse(places, places.size != placeIds.size)
    }

    @Synchronized
    private fun reserve(
        memberId: String,
        count: Int,
        operation: TravelPlacesOperation,
        allowPartial: Boolean = false,
    ): Int {
        val minute = Instant.now().epochSecond / SECONDS_PER_MINUTE
        if (minute != currentMinute) {
            currentMinute = minute
            totalRequests = 0
            memberRequests.clear()
        }
        val memberTotal = memberRequests[memberId] ?: 0
        val available = minOf(requestsPerMinute - totalRequests, MEMBER_REQUESTS_PER_MINUTE - memberTotal).coerceAtLeast(0)
        val granted = if (allowPartial) minOf(count, available) else if (count <= available) count else 0
        if (granted < count) {
            metrics.counter("oguri.travel.places.rejected", "operation", operation.tag, "reason", "budget")
                .increment((count - granted).toDouble())
        }
        if (granted == 0) throw ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS)
        totalRequests += granted
        memberRequests[memberId] = memberTotal + granted
        return granted
    }

    private fun supportedLanguage(language: String): String =
        when (language.substringBefore('-').lowercase()) {
            "ko" -> "ko"
            "ja" -> "ja"
            "zh" -> "zh-CN"
            else -> "en"
        }

    private companion object {
        const val MAX_CONCURRENT_DETAILS: Int = 30
        const val SECONDS_PER_MINUTE: Long = 60
        const val MEMBER_REQUESTS_PER_MINUTE: Int = 90
    }
}

internal data class TravelPlaceSearchCity(
    val label: String,
    val center: TravelPlaceSearchCenter?,
)

internal data class TravelPlaceSearchCenter(
    val latitude: Double,
    val longitude: Double,
)
