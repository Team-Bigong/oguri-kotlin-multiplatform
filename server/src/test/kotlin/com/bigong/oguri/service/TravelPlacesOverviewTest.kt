package com.bigong.oguri.service

import com.bigong.oguri.dto.response.TravelPlaceAttribution
import com.bigong.oguri.dto.response.TravelPlaceResponse
import com.fasterxml.jackson.databind.ObjectMapper
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.http.HttpStatus
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.server.ResponseStatusException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import java.util.concurrent.CompletableFuture

class TravelPlacesOverviewTest {
    private val plans = mock(TravelPlanService::class.java)
    private val google = mock(GoogleTravelPlacesClient::class.java)
    private val service = TravelPlacesService(plans, google, SimpleMeterRegistry(), 300)
    private val trip = UUID.randomUUID()

    @Test
    fun `같은 장소와 언어의 동시 상세 조회는 Google 호출을 공유한다`() {
        val client = GoogleTravelPlacesClient(ObjectMapper(), SimpleMeterRegistry(), "test-key")
        val transport = mock(HttpClient::class.java)
        ReflectionTestUtils.setField(client, "client", transport)
        val response = CompletableFuture<HttpResponse<String>>()
        `when`(transport.sendAsync(any(HttpRequest::class.java), any<HttpResponse.BodyHandler<String>>())).thenReturn(response)

        val first = client.details("museum", "ko")
        val second = client.details("museum", "ko")
        verify(transport).sendAsync(any(HttpRequest::class.java), any<HttpResponse.BodyHandler<String>>())

        @Suppress("UNCHECKED_CAST")
        val result = mock(HttpResponse::class.java) as HttpResponse<String>
        `when`(result.statusCode()).thenReturn(200)
        `when`(result.body()).thenReturn("""{"id":"museum","displayName":{"text":"Museum"}}""")
        response.complete(result)
        assertEquals("Museum", first.join()?.name)
        assertEquals("Museum", second.join()?.name)

        assertEquals("Museum", client.details("museum", "ko").join()?.name)
        verify(transport, times(2)).sendAsync(any(HttpRequest::class.java), any<HttpResponse.BodyHandler<String>>())
    }

    @Test
    fun `장소 검색은 선택한 도시의 좌표를 사용하고 기존 여행은 도시 이름으로 검색한다`() {
        val center = TravelPlaceSearchCenter(46.14, -60.19)
        `when`(plans.cityForPlaces("member", trip, "시드니 · 캐나다")).thenReturn(TravelPlaceSearchCity("시드니 · 캐나다", center))
        `when`(plans.cityForPlaces("member", trip, null)).thenReturn(TravelPlaceSearchCity("오사카", null))
        `when`(google.search("박물관", "ko", center)).thenReturn(emptyList())
        `when`(google.search("박물관 오사카", "ko", null)).thenReturn(emptyList())

        service.search("member", trip, "박물관", "ko", "시드니 · 캐나다")
        service.search("member", trip, "박물관", "ko")

        verify(google).search("박물관", "ko", center)
        verify(google).search("박물관 오사카", "ko", null)
    }

    @Test
    fun `접근이 종료되면 외부 장소를 조회하지 않는다`() {
        doThrow(ResponseStatusException(HttpStatus.NOT_FOUND)).`when`(plans).placeIdsForPlan("removed", trip)
        assertThrows(ResponseStatusException::class.java) { service.planPlaces("removed", trip, "ko") }
        verifyNoInteractions(google)
    }

    @Test
    fun `전체 날짜 조회는 일부 실패에도 성공한 장소를 출처와 함께 유지한다`() {
        val place =
            TravelPlaceResponse(
                "first",
                "Museum",
                "Address",
                37.5,
                127.0,
                listOf(TravelPlaceAttribution("Provider", "https://example.com/provider")),
            )
        `when`(plans.placeIdsForPlan("member", trip)).thenReturn(listOf("first", "failed", "missing"))
        `when`(google.details("first", "ko")).thenReturn(CompletableFuture.completedFuture(place))
        `when`(google.details("failed", "ko")).thenReturn(CompletableFuture.failedFuture(IllegalStateException()))
        `when`(google.details("missing", "ko")).thenReturn(CompletableFuture.completedFuture(null))
        val result = service.planPlaces("member", trip, "ko-KR")
        assertEquals(listOf(place), result.places)
        assertTrue(result.incomplete)
        verify(google).details("first", "ko")
    }

    @Test
    fun `장소 묶음은 상한을 넘기거나 여행 밖 장소를 포함하면 외부 호출 전에 거절한다`() {
        `when`(plans.placeIdsForPlan("member", trip)).thenReturn(listOf("first"))
        assertThrows(IllegalArgumentException::class.java) { service.planPlaceBatch("member", trip, List(91) { "first" }, "ko") }
        assertThrows(IllegalArgumentException::class.java) { service.planPlaceBatch("member", trip, listOf("outside"), "ko") }
        assertThrows(IllegalArgumentException::class.java) { service.planPlaceBatch("member", trip, emptyList(), "ko") }
        verifyNoInteractions(google)
    }

    @Test
    fun `장소 묶음은 동일 장소를 한 번만 조회한다`() {
        val place = TravelPlaceResponse("first", "Museum", null, 37.5, 127.0, emptyList())
        `when`(plans.placeIdsForPlan("member", trip)).thenReturn(listOf("first"))
        `when`(google.details("first", "ko")).thenReturn(CompletableFuture.completedFuture(place))
        assertEquals(listOf(place), service.planPlaceBatch("member", trip, listOf("first", "first"), "ko").places)
        verify(google).details("first", "ko")
    }

    @Test
    fun `기존 앱의 장소 54개 묶음도 이름을 모두 반환한다`() {
        val places = stubItinerary(54)

        val response = service.planPlaceBatch("member", trip, places, "ko")

        assertEquals(places, response.places.map { it.id })
        assertFalse(response.incomplete)
    }

    @Test
    fun `장소 상세 예산이 일부 남아 있으면 조회 가능한 이름부터 반환한다`() {
        val places = stubItinerary(54)
        val limited = TravelPlacesService(plans, google, SimpleMeterRegistry(), 35)

        val response = limited.planPlaceBatch("member", trip, places, "ko")

        assertEquals(places.take(35), response.places.map { it.id })
        assertTrue(response.incomplete)
        verify(google, never()).details(places[35], "ko")
    }

    private fun stubItinerary(size: Int): List<String> {
        val places = List(size) { "place-${it + 1}" }
        `when`(plans.placeIdsForPlan("member", trip)).thenReturn(places)
        for (id in places) {
            val place = TravelPlaceResponse(id, "Name for $id", null, null, null, emptyList())
            `when`(google.details(id, "ko")).thenReturn(CompletableFuture.completedFuture(place))
        }
        return places
    }

    @Test
    fun `묶음 조회도 전체 외부 API 예산 제한을 우회하지 않는다`() {
        val places = listOf("first", "second")
        `when`(plans.placeIdsForPlan("member", trip)).thenReturn(places)
        val metrics = SimpleMeterRegistry()
        val limited = TravelPlacesService(plans, google, metrics, 0)
        val failure = assertThrows(ResponseStatusException::class.java) { limited.planPlaceBatch("member", trip, places, "ko") }
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, failure.statusCode)
        fun rejected(operation: String): Double =
            metrics.get("oguri.travel.places.rejected").tags("reason", "budget", "operation", operation).counter().count()
        assertEquals(2.0, rejected("details"))
        verifyNoInteractions(google)
    }

    @Test
    fun `묶음 조회도 접근 종료 시 외부 호출 전에 차단한다`() {
        doThrow(ResponseStatusException(HttpStatus.NOT_FOUND)).`when`(plans).placeIdsForPlan("removed", trip)
        assertThrows(ResponseStatusException::class.java) { service.planPlaceBatch("removed", trip, listOf("first"), "ko") }
        verifyNoInteractions(google)
    }

    @Test
    fun `외부 장소 없는 계획은 외부 호출 없이 빈 지도를 반환한다`() {
        `when`(plans.placeIdsForPlan("member", trip)).thenReturn(emptyList())
        val result = service.planPlaces("member", trip, "ko")
        assertTrue(result.places.isEmpty())
        assertFalse(result.incomplete)
        verifyNoInteractions(google)
    }
}
