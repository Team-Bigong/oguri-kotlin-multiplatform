package com.bigong.oguri.controller

import com.bigong.oguri.analytics.analyticsTimeZone
import com.bigong.oguri.util.JwtTokenProvider
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.sql.DataSource

@EnabledIfEnvironmentVariable(named = "TRAVEL_TEST_DATABASE_URL", matches = "jdbc:postgresql:.*")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminAnalyticsPostgresTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var json: ObjectMapper
    @Autowired private lateinit var tokens: JwtTokenProvider

    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    @AfterAll
    fun close() {
        Flyway.configure().dataSource(dataSource).schemas(schema).cleanDisabled(false).load().clean()
    }

    @Test
    fun `앱 재전송과 허용하지 않은 속성을 구분하고 플랫폼을 합쳐 회원을 중복 제거한다`() {
        val database = JdbcClient.create(dataSource)
        val member = "GOOGLE_analytics_member"
        database.sql("INSERT INTO members (id) VALUES (:id)").param("id", member).update()
        val appToken = tokens.createAccessToken(member)
        val adminToken = login()
        val admin = "/api/admin/v1/analytics"
        val collection = "/api/v1/analytics/events"
        val occurred = Instant.now().minusSeconds(120)
        val date = occurred.atZone(analyticsTimeZone).toLocalDate()
        val first = event("app_foregrounded", occurred)
        val second = event("app_foregrounded", occurred, platform = "iOS")
        val invalid = event("search_submitted", occurred) + ("properties" to mapOf("query" to "비공개 검색어"))
        val received = call("POST", collection, 200, appToken, listOf(first, second, first, invalid))
        assertEquals(listOf("accepted", "accepted", "duplicate", "rejected"), received.map { it["status"].asText() })
        call("GET", "$admin/overview", 401, appToken)
        call("GET", "$admin/overview", 401)
        val day = "from=$date&to=$date"
        val current = call("GET", "$admin/overview?$day&comparison=true", 200, adminToken)
        assertEquals(1, current["metrics"].first { it["key"].asText() == "active-members" }["value"].asInt())
        assertFalse(current.toString().contains(member))
        for (page in listOf("users", "acquisition", "travel", "recommendations", "collection")) {
            call("GET", "$admin/$page?$day", 200, adminToken)
        }
        call("GET", "$admin/events?$day&event=screen_viewed&property=screen&dimension=appVersion", 200, adminToken)
        call("DELETE", "/api/admin/v1/members/$member", 204, adminToken)
        val left = database.sql("SELECT count(*) FROM analytics_events WHERE member_id = :id").param("id", member).query(Long::class.java).single()
        assertEquals(0L, left)
    }

    @Test
    fun `KST 경계와 발생 순서에 따라 퍼널을 확정하고 탐색 정의를 저장한다`() {
        val database = JdbcClient.create(dataSource)
        val member = "GOOGLE_analytics_funnel"
        database.sql("INSERT INTO members (id) VALUES (:id)").param("id", member).update()
        val appToken = tokens.createAccessToken(member)
        val adminToken = login()
        val session = UUID.randomUUID()
        val date = LocalDate.now(analyticsTimeZone).minusDays(3)
        val start = date.atStartOfDay(analyticsTimeZone).toInstant()
        val first = event("app_foregrounded", start.plusSeconds(10), session = session)
        val intermediate = event("search_submitted", start.plusSeconds(11), session = session, sequence = 2)
        val last = event("screen_viewed", start.plusSeconds(12), session = session, sequence = 3) + ("properties" to mapOf("screen" to "home"))
        call("POST", "/api/v1/analytics/events", 200, appToken, listOf(last, intermediate, first))
        val definition = mapOf(
            "type" to "funnel", "steps" to listOf(mapOf("event" to "app_foregrounded"), mapOf("event" to "screen_viewed")),
            "filters" to mapOf("from" to date, "to" to date),
            "unit" to "members", "observation" to "session",
        )
        val prefix = "/api/admin/v1/analytics"
        val result = call("POST", "$prefix/explore", 200, adminToken, definition)
        assertEquals(1, result["sections"][0]["rows"][1]["cells"][1].asInt())
        assertEquals(100.0, result["sections"][0]["rows"][1]["cells"][4].asDouble())
        val report = call("POST", "$prefix/reports", 200, adminToken, mapOf("title" to "퍼널", "definition" to definition, "pinned" to true))
        val loaded = call("GET", "$prefix/reports/" + report["id"].asText(), 200, adminToken)
        assertEquals(report["definition"], loaded["definition"])
        assertEquals(date.toString(), result["window"]["from"].asText())
    }

    @Test
    fun `등록한 캠페인의 페이지 열기와 스토어 클릭을 함께 집계한다`() {
        val adminToken = login()
        val prefix = "/api/admin/v1/analytics"
        call("POST", "$prefix/campaigns", 200, adminToken, mapOf(
            "code" to "campaign-fixture", "name" to "웹 유입 검증", "source" to "test", "medium" to "campaign",
        ))
        val page = mapOf(
            "pageId" to UUID.randomUUID(), "page" to "official",
            "source" to "test", "medium" to "campaign", "campaign" to "campaign-fixture",
        )
        val start = LocalDate.now(analyticsTimeZone)
        val receiver = "/api/v1/analytics/web-events"
        val opened = call("POST", receiver, 200, body = page + mapOf("eventId" to UUID.randomUUID(), "name" to "web_landing_viewed"))
        val clicked = call("POST", receiver, 200, body = page + mapOf("eventId" to UUID.randomUUID(), "name" to "web_store_link_clicked", "store" to "PLAY"))
        assertEquals("accepted", opened["status"].asText())
        assertEquals("accepted", clicked["status"].asText())
        for (filter in listOf("", "&page=official")) {
            val now = LocalDate.now(analyticsTimeZone)
            val result = call("GET", "$prefix/acquisition?acquisition=web&from=$start&to=$now&campaign=campaign-fixture$filter", 200, adminToken)
            val row = result["sections"].first { it["key"].asText() == "acquisition-web" }["rows"].single()["cells"]
            assertEquals("웹 유입 검증", row[3].asText())
            assertEquals(listOf(1, 1, 1), (5..7).map { row[it].asInt() })
            assertEquals(100.0, row[8].asDouble())
        }
    }

    private fun event(name: String, at: Instant, platform: String = "Android", session: UUID = UUID.randomUUID(), sequence: Long = 1): Map<String, Any> =
        mapOf("eventId" to UUID.randomUUID(), "name" to name, "schemaVersion" to 1, "occurredAt" to at,
            "sessionId" to session, "sessionSequence" to sequence, "platform" to platform, "appVersion" to "1.3.6", "deviceModel" to "Test Device")

    private fun login(): String =
        call("POST", "/api/admin/v1/auth/login", 200, body = mapOf("username" to "analytics", "password" to "fixture"))["accessToken"].asText()

    private fun call(method: String, path: String, expected: Int, token: String? = null, body: Any? = null): JsonNode {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).timeout(Duration.ofSeconds(20))
        if (token != null) request.header("Authorization", "Bearer $token")
        if (body != null) request.header("Content-Type", "application/json")
        request.method(method, body?.let { HttpRequest.BodyPublishers.ofString(json.writeValueAsString(it)) } ?: HttpRequest.BodyPublishers.noBody())
        val response = client.send(request.build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(expected, response.statusCode(), "$method $path: ${response.body()}")
        return if (response.body().isBlank()) json.nullNode() else json.readTree(response.body())
    }

    companion object {
        private val schema = "analytics_http_" + UUID.randomUUID().toString().replace("-", "")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("server.address") { "127.0.0.1" }
            registry.add("spring.datasource.url") { requireNotNull(System.getenv("TRAVEL_TEST_DATABASE_URL")) }
            registry.add("spring.datasource.username") { System.getenv("TRAVEL_TEST_DATABASE_USER") ?: "postgres" }
            registry.add("spring.datasource.password") { System.getenv("TRAVEL_TEST_DATABASE_PASSWORD") ?: "postgres" }
            registry.add("spring.datasource.hikari.schema") { schema }
            registry.add("spring.flyway.schemas") { schema }
            registry.add("spring.jpa.properties.hibernate.default_schema") { schema }
            registry.add("ADMIN_USERNAME") { "analytics" }
            registry.add("ADMIN_PASSWORD") { "fixture" }
            registry.add("ADMIN_SESSION_SECRET") { "test-admin-signing-secret-for-local-analytics-only" }
            registry.add("TRAVEL_REMINDERS_ENABLED") { "false" }
        }
    }
}
