package com.bigong.oguri.feature.travelplanner.ui.component

import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TravelDirectionsButtonTest {
    @Test
    fun googlePlaceOpensSearchWithItsIdAndEncodedName() {
        val name = "서울숲 & Café #1"
        val url = Url(assertNotNull(googleMapsPlaceUrl("ChIJ-example", name)))

        assertEquals("www.google.com", url.host)
        assertEquals("/maps/search/", url.encodedPath)
        assertEquals("1", url.parameters["api"])
        assertEquals(name, url.parameters["query"])
        assertEquals("ChIJ-example", url.parameters["query_place_id"])
        assertNull(url.parameters["destination"])
    }

    @Test
    fun manualPlaceUsesItsLocationAndRequiresAQuery() {
        val url = Url(assertNotNull(googleMapsPlaceUrl(null, "서울 성동구")))

        assertEquals("서울 성동구", url.parameters["query"])
        assertNull(url.parameters["query_place_id"])
        assertNull(googleMapsPlaceUrl(null, " "))
    }

    @Test
    fun googlePlaceWithNoSavedTitleCanStillOpen() {
        val url = Url(assertNotNull(googleMapsPlaceUrl("ChIJ-example", null)))

        assertEquals("place_id:ChIJ-example", url.parameters["query"])
        assertEquals("ChIJ-example", url.parameters["query_place_id"])
    }
}
