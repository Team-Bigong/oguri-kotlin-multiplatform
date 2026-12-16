package com.bigong.oguri.controller

import com.bigong.oguri.domain.TravelVisitCategory
import com.bigong.oguri.dto.request.CreateTravelPlanRequest
import com.bigong.oguri.dto.request.TravelPlanCommand
import com.bigong.oguri.dto.request.TravelPlanSourceRequest
import com.bigong.oguri.dto.request.TravelVisitRequest
import com.bigong.oguri.service.RegisterTravelReminderDevice
import com.bigong.oguri.service.ScheduleTravelReminder
import com.bigong.oguri.service.TravelReminderDelivery
import com.bigong.oguri.util.JwtTokenProvider
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@EnabledIfEnvironmentVariable(named = "TRAVEL_TEST_DATABASE_URL", matches = "jdbc:postgresql:.*")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TravelHttpIntegrationTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired private lateinit var dataSource: DataSource
    @Autowired private lateinit var json: ObjectMapper
    @Autowired private lateinit var tokens: JwtTokenProvider
    @MockitoBean private lateinit var reminderDelivery: TravelReminderDelivery

    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    @AfterAll
    fun cleanTestSchema() {
        Flyway.configure().dataSource(dataSource).schemas(schema).cleanDisabled(false).load().clean()
    }

    @Test
    fun `도시 목록이 비어 있으면 외부 검색 없이 빈 결과를 반환한다`() {
        val result =
            request(
                "POST",
                "/travel-places/cities/search",
                200,
                memberToken(),
                mapOf("query" to "시드니", "language" to "ko"),
            )
        assertTrue(result.isArray && result.isEmpty)
    }

    @Test
    fun `숙소를 한 번에 추가할 때 이미 숙소가 있는 날은 건너뛰고 재시도해도 중복되지 않는다`() {
        val owner = memberToken()
        val start = LocalDate.of(2027, 4, 1)
        val creation = CreateTravelPlanRequest(UUID.randomUUID(), "Fukuoka", "Asia/Tokyo", "Trip", start, start.plusDays(3), null)
        val tripId = request("POST", "/trips", 200, owner, creation).path("id").asText()
        val commands = "/trips/$tripId/commands"
        val lodging = TravelVisitRequest("Hotel", null, null, "Check-in", null, TravelVisitCategory.LODGING)
        request("POST", commands, 200, owner, TravelPlanCommand.AddVisit(UUID.randomUUID(), 2, lodging.copy(name = "Existing hotel"), 0))
        val command = TravelPlanCommand.AddVisit(UUID.randomUUID(), 1, lodging, 0, additionalLodgingDays = listOf(2, 4))

        val saved = request("POST", commands, 200, owner, command)
        val visits = saved.path("visits").associateBy { it.path("dayNumber").asInt() }
        assertEquals(setOf(1, 2, 4), visits.keys)
        assertEquals(3, saved.path("visits").size())
        assertEquals("Check-in", visits.getValue(1).path("note").asText())
        assertEquals("Existing hotel", visits.getValue(2).path("name").asText())
        assertEquals("Hotel", visits.getValue(4).path("name").asText())
        assertTrue(visits.getValue(4).path("note").isNull)
        assertEquals(saved.path("visits"), request("POST", commands, 200, owner, command).path("visits"))
    }

    @Test
    fun `초대 참여부터 편집 충돌과 멤버 제외까지 실제 HTTP로 검증한다`() {
        val owner = memberToken()
        val member = memberToken()
        val day = LocalDate.of(2027, 4, 1)
        val destinationId =
            JdbcClient.create(dataSource)
                .sql("SELECT id FROM destinations WHERE flight_time_minutes = 80 AND name = '후쿠오카'")
                .query(Int::class.javaObjectType)
                .single()
        val source = TravelPlanSourceRequest(destinationId, day, day)
        val creation = CreateTravelPlanRequest(UUID.randomUUID(), "Fukuoka", "Asia/Tokyo", "Trip", day, day, source, cities = listOf("Fukuoka", "Osaka"))
        val created = request("POST", "/trips", 200, owner, creation)
        val tripId = created.get("id").asText()
        assertEquals(destinationId, created.get("source").get("destinationId").asInt())
        val trip = "/trips/$tripId"
        val membersWithoutInvite = request("GET", "$trip/members", 200, owner)
        assertTrue(!membersWithoutInvite.get("hasActiveInvite").asBoolean())
        assertTrue(membersWithoutInvite.get("inviteExpiresAt").isNull)
        assertTrue(membersWithoutInvite.get("inviteToken").isNull)
        val issued = request("POST", "$trip/invites", 200, owner)
        val token = issued.get("token").asText()
        val membersWithInvite = request("GET", "$trip/members", 200, owner)
        assertTrue(membersWithInvite.get("hasActiveInvite").asBoolean())
        assertEquals(issued.get("expiresAt").asText(), membersWithInvite.get("inviteExpiresAt").asText())
        assertEquals(token, membersWithInvite.get("inviteToken").asText())
        val invite = mapOf("token" to token)
        val preview = request("POST", "/trip-invites/preview", 200, body = invite)
        assertEquals("Trip", preview.get("title").asText())
        assertEquals("Fukuoka", preview.get("city").asText())
        assertEquals(listOf("Fukuoka", "Osaka"), preview.path("cities").map { it.asText() })
        assertEquals(1, preview.get("memberCount").asInt())
        assertTrue(preview.path("existingPlanId").isNull || preview.path("existingPlanId").isMissingNode)
        assertEquals(tripId, request("POST", "/trip-invites/preview", 200, owner, invite).path("existingPlanId").asText())
        val nonMemberPreview = request("POST", "/trip-invites/preview", 200, member, invite)
        assertTrue(nonMemberPreview.path("existingPlanId").isNull || nonMemberPreview.path("existingPlanId").isMissingNode)
        request("POST", "/trip-invites/join", 401, body = invite)
        request("GET", trip, 404, member)
        assertEquals(tripId, request("POST", "/trip-invites/join", 200, member, invite).get("planId").asText())

        assertEquals(tripId, request("POST", "/trip-invites/preview", 200, member, invite).path("existingPlanId").asText())
        assertEquals(2, request("GET", "/trips", 200, member).single().get("memberCount").asInt())
        val memberView = request("GET", "$trip/members", 200, member)
        assertTrue(memberView.get("inviteExpiresAt").isNull)
        assertTrue(memberView.get("inviteToken").isNull)

        JdbcClient.create(dataSource)
            .sql("UPDATE travel_plan_invites SET token_nonce = NULL WHERE travel_plan_id = :trip")
            .param("trip", UUID.fromString(tripId))
            .update()
        val legacyInvite = request("GET", "$trip/members", 200, owner)
        assertTrue(legacyInvite.get("hasActiveInvite").asBoolean())
        assertTrue(legacyInvite.get("inviteToken").isNull)
        request("POST", "/trip-invites/preview", 200, body = invite)

        val original = TravelVisitRequest("Museum", null, null, null, null, TravelVisitCategory.SIGHTSEEING)
        val added = request("POST", "$trip/commands", 200, owner, TravelPlanCommand.AddVisit(UUID.randomUUID(), 1, original, 0))
        val visit = added.get("visits").single()
        assertEquals("SIGHTSEEING", visit.get("category").asText())
        val visitId = UUID.fromString(visit.get("id").asText())
        val baseRevision = visit.get("revision").asLong()
        request("GET", "$trip?knownRevision=1", 204, member)

        val edit =
            TravelPlanCommand.EditVisit(UUID.randomUUID(), visitId, baseRevision, 1, original.copy(note = "Shared note"), original, 1, 0)
        request("POST", "$trip/commands", 200, owner, edit)
        val opposingEdit = edit.copy(requestId = UUID.randomUUID(), details = original.copy(note = "Other note"))
        val conflict = request("POST", "$trip/commands", 409, member, opposingEdit)
        assertEquals("VISIT_CHANGED", conflict.get("code").asText())
        val updated = request("GET", "$trip?knownRevision=1", 200, member)
        assertEquals("Shared note", updated.get("visits").single().get("note").asText())

        val oldClientEdit = edit.copy(
            requestId = UUID.randomUUID(),
            details = original.copy(note = "Updated by an older app", category = null),
            base = original.copy(note = "Shared note", category = null),
        )
        request("POST", "$trip/commands", 200, owner, oldClientEdit)
        val latestVisit = request("GET", trip, 200, owner).get("visits").single()
        assertEquals("SIGHTSEEING", latestVisit.get("category").asText())
        val remove = TravelPlanCommand.RemoveVisit(UUID.randomUUID(), visitId, latestVisit.get("revision").asLong(), 0)
        request("POST", "$trip/commands", 200, owner, remove)
        val restored = request("POST", "$trip/commands", 200, owner, TravelPlanCommand.UndoVisit(UUID.randomUUID(), remove.requestId, null))
        assertEquals("SIGHTSEEING", restored.get("visits").single().get("category").asText())

        val memberId = tokens.getMemberId(member)
        request("DELETE", "$trip/members/$memberId", 204, owner)
        val membersAfterRemoval = request("GET", "$trip/members", 200, owner)
        assertTrue(!membersAfterRemoval.get("hasActiveInvite").asBoolean())
        assertTrue(membersAfterRemoval.get("inviteExpiresAt").isNull)
        assertTrue(membersAfterRemoval.get("inviteToken").isNull)
        request("GET", "$trip?knownRevision=${updated.get("revision").asLong()}", 404, member)
        request("POST", "$trip/commands", 404, member, edit.copy(requestId = UUID.randomUUID()))
        assertEquals("INVITE_REVOKED", request("POST", "/trip-invites/join", 410, member, invite).get("code").asText())
    }

    @Test
    fun `알림 예약은 개인별로 관리하고 이전 알림의 진입을 차단한다`() {
        `when`(reminderDelivery.configured).thenReturn(true)
        val owner = memberToken()
        val member = memberToken()
        val departure = LocalDate.now(ZoneOffset.UTC).plusDays(5)
        val creation = CreateTravelPlanRequest(UUID.randomUUID(), "Seoul", "UTC", "Reminder trip", departure, departure, null)
        val tripId = request("POST", "/trips", 200, owner, creation).get("id").asText()
        val trip = "/trips/$tripId"
        val invitation = request("POST", "$trip/invites", 200, owner).get("token").asText()
        request("POST", "/trip-invites/join", 200, member, mapOf("token" to invitation))
        val settings = "$trip/reminder"
        val initial = request("GET", settings, 200, member)
        assertTrue(initial.get("canSchedule").asBoolean())
        assertTrue(initial.get("reminder").isNull)

        val deviceId = UUID.randomUUID()
        val device = RegisterTravelReminderDevice("a".repeat(64), "test-push-token-$deviceId")
        request("PUT", "/travel-reminder-devices/$deviceId", 204, member, device)
        val booking =
            ScheduleTravelReminder(
                UUID.randomUUID(),
                departure.minusDays(1).atTime(LocalTime.NOON),
                "UTC",
                departure,
                departure,
                "UTC",
                deviceId,
            )
        val firstId = booking.requestId
        val firstLink = "/travel-reminders/$firstId"
        assertEquals("PENDING", request("PUT", settings, 200, member, booking).get("status").asText())
        assertEquals(firstId.toString(), request("PUT", settings, 200, member, booking).get("id").asText())
        assertTrue(request("GET", settings, 200, owner).get("reminder").isNull)
        request("GET", firstLink, 404, member)

        markReminderSent(firstId)
        request("GET", firstLink, 401)
        request("GET", firstLink, 404, owner)
        assertEquals(tripId, request("GET", firstLink, 200, member).get("planId").asText())

        val secondId = UUID.randomUUID()
        request("PUT", settings, 200, member, booking.copy(requestId = secondId))
        request("GET", firstLink, 404, member)
        request("DELETE", "$settings/$firstId", 204, member)
        assertEquals(secondId.toString(), request("GET", settings, 200, member).get("reminder").get("id").asText())

        markReminderSent(secondId)
        request("DELETE", "$settings/$secondId", 204, member)
        request("GET", "/travel-reminders/$secondId", 404, member)
        assertTrue(request("GET", settings, 200, member).get("reminder").isNull)

        val thirdId = UUID.randomUUID()
        request("PUT", settings, 200, member, booking.copy(requestId = thirdId))
        markReminderSent(thirdId)
        val memberId = tokens.getMemberId(member)
        request("DELETE", "$trip/members/$memberId", 204, owner)
        assertTrue(!request("GET", "$trip/members", 200, owner).get("hasActiveInvite").asBoolean())
        request("GET", "/travel-reminders/$thirdId", 404, member)
        request("GET", settings, 404, member)
    }

    @Test
    fun `프로필의 닉네임과 연차를 함께 저장하고 중복이면 모두 유지한다`() {
        val member = memberToken()
        val other = memberToken()
        val update = mapOf(
            "nickname" to "\u3000오구리_42 ",
            "dayOff" to mapOf("preferredDayOff" to 2, "remainingDayOff" to 15),
        )
        request("PATCH", PROFILE_PATH, 401, body = update)
        request("PATCH", PROFILE_PATH, 400, member, mapOf("nickname" to "__"))
        request("PATCH", PROFILE_PATH, 400, member, mapOf("dayOff" to mapOf("remainingDayOff" to 2)))
        val saved = request("PATCH", PROFILE_PATH, 200, member, update)
        assertEquals("오구리_42", saved.path("nickname").asText())
        assertEquals(2, saved.path("preferredDayOff").asInt())
        assertEquals(15, saved.path("remainingDayOff").asInt())
        assertEquals(saved, request("PATCH", PROFILE_PATH, 200, member, update))

        request("PATCH", PROFILE_PATH, 409, other, update)
        val unchanged = request("GET", "/members/me", 200, other)
        assertEquals("", unchanged.path("nickname").asText())
        assertEquals(3, unchanged.path("remainingDayOff").asInt())
    }

    @Test
    fun `동시에 같은 닉네임을 저장하면 한 회원만 등록된다`() {
        val first = memberToken()
        val second = memberToken()
        val nickname = mapOf("nickname" to "동시저장_42")
        val requests = listOf(first, second).map { token ->
            CompletableFuture.supplyAsync { sendRequest("PATCH", PROFILE_PATH, token, nickname).statusCode() }
        }

        assertEquals(listOf(200, 409), requests.map { it.get(15, TimeUnit.SECONDS) }.sorted())
    }

    @Test
    fun `기존 연차 요청과 닉네임 변경이 동시에 저장된다`() {
        val member = memberToken()
        val nickname = CompletableFuture.supplyAsync {
            request("PATCH", PROFILE_PATH, 200, member, mapOf("nickname" to "연차동시_42"))
        }
        request("POST", "/members/day-off", 200, member, mapOf("preferredDayOff" to 4, "remainingDayOff" to 23))
        nickname.get(15, TimeUnit.SECONDS)

        val saved = request("GET", "/members/me", 200, member)
        assertEquals("연차동시_42", saved.path("nickname").asText())
        assertEquals(4, saved.path("preferredDayOff").asInt())
        assertEquals(23, saved.path("remainingDayOff").asInt())
    }

    private fun markReminderSent(id: UUID) {
        // Set up the server state after provider acceptance without sending a real notification.
        val changed =
            JdbcClient.create(dataSource)
                .sql("UPDATE travel_reminders SET status = 'SENT' WHERE id = :id AND status = 'PENDING'")
                .param("id", id)
                .update()
        assertEquals(1, changed)
    }

    @Test
    fun `가계부가 지출 복구와 완료 후 정산 차액을 HTTP로 반환한다`() {
        val owner = memberToken()
        val member = memberToken()
        val day = LocalDate.of(2027, 4, 1)
        val creation = CreateTravelPlanRequest(UUID.randomUUID(), "Fukuoka", "Asia/Tokyo", "Ledger", day, day.plusDays(1), null)
        val trip = "/trips/${request("POST", "/trips", 200, owner, creation).path("id").asText()}"
        val ledger = "$trip/ledger"
        request("GET", ledger, 401)
        request("GET", ledger, 404, member)
        val invite = request("POST", "$trip/invites", 200, owner).path("token").asText()
        request("POST", "/trip-invites/join", 200, member, mapOf("token" to invite))
        val initial = request("GET", ledger, 200, owner)
        val ownerId = initial.path("currentMemberId").asText()
        val memberId = initial.path("members").first { it.path("id").asText() != ownerId }.path("id").asText()
        assertTrue(initial.path("budget").path("limitKrw").isNull)
        request("PUT", "$ledger/budget", 200, owner, mapOf("requestId" to UUID.randomUUID(), "expectedRevision" to 0, "amountKrw" to 90))
        val expense = mapOf(
            "description" to "Dinner", "category" to "RESTAURANT", "date" to day, "payerId" to ownerId,
            "participantIds" to listOf(ownerId, memberId), "amountMinor" to 100, "currencyCode" to "KRW",
            "includedInBudget" to true,
        )
        val add = mapOf("requestId" to UUID.randomUUID(), "expense" to expense)
        val created = request("POST", "$ledger/expenses", 200, owner, add)
        val expenseId = created.path("affectedId").asText()
        val saved = created.path("ledger")
        val expenseRevision = saved.path("expenses").single().path("revision").asLong()
        assertTrue(created.path("budgetExceeded").asBoolean())
        assertTrue(request("POST", "$ledger/expenses", 200, owner, add).path("replayed").asBoolean())
        val transfer = mapOf(
            "requestId" to UUID.randomUUID(), "expectedRevision" to saved.path("revision").asLong(),
            "payerId" to memberId, "recipientId" to ownerId, "amountKrw" to 50,
        )
        val completed = request("POST", "$ledger/settlements", 200, member, transfer)
        assertTrue(completed.path("ledger").path("settlement").path("outstandingTransfers").isEmpty)
        val edit = mapOf(
            "requestId" to UUID.randomUUID(), "expectedRevision" to expenseRevision,
            "expense" to (expense + mapOf("amountMinor" to 120, "includedInBudget" to false)),
        )
        val changed = request("PUT", "$ledger/expenses/$expenseId", 200, member, edit).path("ledger")
        assertEquals(120, changed.path("totalSpentKrw").asInt())
        assertEquals(0, changed.path("budget").path("includedSpentKrw").asInt())
        assertEquals(10, request("GET", "$ledger/leave-preview", 200, member).path("payableKrw").asInt())
        val conflict = request("PUT", "$ledger/expenses/$expenseId", 409, owner, edit)
        assertEquals("LEDGER_EXPENSE_CHANGED", conflict.path("code").asText())
        assertEquals(ownerId, conflict.path("ledger").path("currentMemberId").asText())
        assertEquals(changed.path("revision"), conflict.path("ledger").path("revision"))
        assertEquals(changed.path("expenses"), conflict.path("ledger").path("expenses"))
        val deleteId = UUID.randomUUID()
        val deletion = mapOf("requestId" to deleteId, "expectedRevision" to changed.path("expenses").single().path("revision").asLong())
        val gone = request("POST", "$ledger/expenses/$expenseId/delete", 200, member, deletion).path("ledger")
        assertTrue(gone.path("expenses").isEmpty)
        val restore = mapOf("requestId" to UUID.randomUUID(), "deleteRequestId" to deleteId)
        request("POST", "$ledger/expenses/$expenseId/restore", 409, owner, restore)
        val restored = request("POST", "$ledger/expenses/$expenseId/restore", 200, member, restore).path("ledger")
        assertEquals(expenseId, restored.path("expenses").single().path("id").asText())
        val settlementId = completed.path("affectedId").asText()
        val cancel = mapOf("requestId" to UUID.randomUUID(), "expectedRevision" to restored.path("revision").asLong())
        val reopened = request("POST", "$ledger/settlements/$settlementId/cancel", 200, member, cancel).path("ledger")
        assertEquals(60, reopened.path("settlement").path("outstandingTransfers").single().path("amountKrw").asInt())
        val remove = mapOf("requestId" to UUID.randomUUID(), "expectedRevision" to reopened.path("revision").asLong())
        val noBudget = request("POST", "$ledger/budget/remove", 200, owner, remove).path("ledger")
        assertTrue(noBudget.path("budget").path("limitKrw").isNull)
        assertEquals(120, noBudget.path("tripStatistics").path("totalKrw").asInt())
        request("DELETE", "$trip/membership", 204, member)
        request("GET", ledger, 404, member)
    }

    private fun memberToken(): String {
        val id = "http-test-${UUID.randomUUID()}"
        JdbcClient.create(dataSource).sql("INSERT INTO members (id) VALUES (:id)").param("id", id).update()
        return tokens.createAccessToken(id)
    }

    private fun request(
        method: String,
        path: String,
        expected: Int,
        token: String? = null,
        body: Any? = null,
    ): JsonNode {
        val response = sendRequest(method, path, token, body)
        assertEquals(expected, response.statusCode(), "$method $path")
        return if (response.body().isBlank()) json.nullNode() else json.readTree(response.body())
    }

    private fun sendRequest(
        method: String,
        path: String,
        token: String?,
        body: Any?,
    ): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:$port/api/v1$path")).timeout(Duration.ofSeconds(10))
        if (token != null) builder.header("Authorization", "Bearer $token")
        val publisher =
            if (body == null) {
                HttpRequest.BodyPublishers.noBody()
            } else {
                builder.header("Content-Type", "application/json")
                HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))
            }
        return client.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
    }

    companion object {
        private const val PROFILE_PATH = "/members/me/profile"
        private val schema = "travel_http_" + UUID.randomUUID().toString().replace("-", "")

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
            registry.add("TRAVEL_WRITES_ENABLED") { "true" }
            registry.add("TRAVEL_INVITES_ENABLED") { "true" }
            registry.add("TRAVEL_REMINDERS_ENABLED") { "false" }
        }
    }
}
