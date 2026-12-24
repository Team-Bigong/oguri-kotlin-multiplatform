package com.bigong.oguri.service

import com.bigong.oguri.dto.response.TravelPlaceAttribution
import com.bigong.oguri.dto.response.TravelPlacePhotoResponse
import com.bigong.oguri.dto.response.TravelPlaceResponse
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Semaphore

@Component
class GoogleTravelPlacesClient(
    private val objectMapper: ObjectMapper,
    private val metrics: MeterRegistry,
    @param:Value("\${GOOGLE_PLACES_API_KEY:}") private val apiKey: String,
) {
    private val client: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()
    private val concurrentRequests: Semaphore = Semaphore(32)
    private val detailsInFlight = mutableMapOf<Pair<String, String>, CompletableFuture<TravelPlaceResponse?>>()

    internal fun search(
        query: String,
        language: String,
        center: TravelPlaceSearchCenter? = null,
        includePhoto: Boolean = false,
    ): List<TravelPlaceResponse> {
        val body =
            objectMapper.writeValueAsString(
                buildMap {
                    put("textQuery", query)
                    put("languageCode", language)
                    put("pageSize", SEARCH_PAGE_SIZE)
                    if (center != null) {
                        put(
                            "locationBias",
                            mapOf(
                                "circle" to
                                    mapOf(
                                        "center" to mapOf("latitude" to center.latitude, "longitude" to center.longitude),
                                        "radius" to CITY_SEARCH_RADIUS_METERS,
                                    ),
                            ),
                        )
                    }
                },
            )
        return request(
            TravelPlacesOperation.SEARCH,
            requestBuilder("/places:searchText", if (includePhoto) SEARCH_FIELDS_WITH_PHOTO else SEARCH_FIELDS)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(),
        ).join()?.path("places")?.mapNotNull(::toPlace).orEmpty()
    }

    fun details(
        placeId: String,
        language: String,
    ): CompletableFuture<TravelPlaceResponse?> {
        val key = placeId to language
        val pending = synchronized(detailsInFlight) {
            detailsInFlight[key] ?: request(
                TravelPlacesOperation.DETAILS,
                requestBuilder("/places/$placeId?languageCode=$language", PLACE_FIELDS).GET().build(),
            ).thenApply { node -> node?.let(::toPlace) }.also { lookup ->
                detailsInFlight[key] = lookup
                lookup.whenComplete { _, _ ->
                    synchronized(detailsInFlight) { detailsInFlight.remove(key, lookup) }
                }
            }
        }
        return pending.copy()
    }

    internal fun photoUrl(resourceName: String): String? {
        require(resourceName.length <= MAX_PHOTO_RESOURCE_LENGTH && PHOTO_RESOURCE_NAME.matches(resourceName))
        val photoRequest =
            requestBuilder("/$resourceName/media?maxWidthPx=$PHOTO_MAX_PIXELS&maxHeightPx=$PHOTO_MAX_PIXELS&skipHttpRedirect=true")
                .GET()
                .build()
        return request(TravelPlacesOperation.PHOTO, photoRequest).join()?.path("photoUri")?.textValue()
            ?.takeIf { it.startsWith("https://") }
    }

    private fun requestBuilder(
        path: String,
        fields: String? = null,
    ): HttpRequest.Builder {
        if (apiKey.isBlank()) throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE)
        return HttpRequest
            .newBuilder(URI.create("$BASE_URL$path"))
            .timeout(Duration.ofSeconds(5))
            .header("X-Goog-Api-Key", apiKey)
            .apply { fields?.let { header("X-Goog-FieldMask", it) } }
    }

    private fun request(
        operation: TravelPlacesOperation,
        request: HttpRequest,
    ): CompletableFuture<JsonNode?> {
        if (!concurrentRequests.tryAcquire()) {
            metrics.counter("oguri.travel.places.rejected", "operation", operation.tag, "reason", "concurrency").increment()
            return CompletableFuture.failedFuture(ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS))
        }
        val sample = Timer.start(metrics)
        val response =
            try {
                client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
            } catch (failure: RuntimeException) {
                CompletableFuture.failedFuture(failure)
            }
        return response
            .whenComplete { _, _ -> concurrentRequests.release() }
            .thenApply { result ->
                when (result.statusCode()) {
                    200 -> objectMapper.readTree(result.body())
                    404 -> null
                    429 -> throw ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS)
                    else -> throw ResponseStatusException(HttpStatus.BAD_GATEWAY)
                }
            }.whenComplete { place, failure ->
                val outcome =
                    when (val cause = (failure as? CompletionException)?.cause ?: failure) {
                        null -> if (place == null) "missing" else "completed"
                        is ResponseStatusException -> if (cause.statusCode == HttpStatus.TOO_MANY_REQUESTS) "provider_limited" else "failed"
                        else -> "failed"
                    }
                sample.stop(metrics.timer("oguri.travel.places.request", "operation", operation.tag, "outcome", outcome))
            }
    }

    private fun toPlace(node: JsonNode): TravelPlaceResponse? {
        val id = node.path("id").asText()
        val name = node.path("displayName").path("text").asText()
        if (id.isBlank() || name.isBlank()) return null
        val location = node.path("location")
        return TravelPlaceResponse(
            id = id,
            name = name,
            address = node.path("formattedAddress").asText().takeIf(String::isNotBlank),
            latitude = location.path("latitude").takeIf(JsonNode::isNumber)?.asDouble(),
            longitude = location.path("longitude").takeIf(JsonNode::isNumber)?.asDouble(),
            attributions =
                node.path("attributions").mapNotNull {
                    val provider = it.path("provider").asText()
                    if (provider.isBlank()) {
                        null
                    } else {
                        TravelPlaceAttribution(
                            provider,
                            it.path("providerUri").asText().takeIf { uri -> uri.startsWith("https://") || uri.startsWith("http://") },
                        )
                    }
                },
            suggestedCategory =
                googleTravelPlaceCategory(
                    primaryType = node.path("primaryType").textValue(),
                    types = node.path("types").mapNotNull(JsonNode::textValue),
                ),
            photo = node.path("photos").firstNotNullOfOrNull(::toPhoto),
        )
    }

    private fun toPhoto(node: JsonNode): TravelPlacePhotoResponse? {
        val resourceName = node.path("name").textValue()
            ?.takeIf { it.length <= MAX_PHOTO_RESOURCE_LENGTH && PHOTO_RESOURCE_NAME.matches(it) }
            ?: return null
        val attributions =
            node.path("authorAttributions").mapNotNull {
                val author = it.path("displayName").asText()
                if (author.isBlank()) {
                    null
                } else {
                    val profileUrl = it.path("uri").asText().let { uri -> if (uri.startsWith("//")) "https:$uri" else uri }
                    TravelPlaceAttribution(author, profileUrl.takeIf { uri -> uri.startsWith("https://") })
                }
            }
        return TravelPlacePhotoResponse(resourceName, attributions)
    }

    private companion object {
        const val BASE_URL: String = "https://places.googleapis.com/v1"
        const val SEARCH_PAGE_SIZE: Int = 12
        const val PHOTO_MAX_PIXELS: Int = 256
        const val MAX_PHOTO_RESOURCE_LENGTH: Int = 2048
        val PHOTO_RESOURCE_NAME: Regex = Regex("places/[A-Za-z0-9_-]+/photos/[A-Za-z0-9_-]+")
        const val CITY_SEARCH_RADIUS_METERS: Double = 25_000.0
        const val PLACE_FIELDS: String = "id,displayName,formattedAddress,location,attributions"
        val SEARCH_FIELDS: String = "$PLACE_FIELDS,primaryType,types".split(',').joinToString(",") { "places.$it" }
        val SEARCH_FIELDS_WITH_PHOTO: String = "$SEARCH_FIELDS,places.photos"
    }
}

internal enum class TravelPlacesOperation(val tag: String) {
    SEARCH("search"),
    DETAILS("details"),
    PHOTO("photo"),
}
