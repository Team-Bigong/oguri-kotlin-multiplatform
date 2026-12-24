package com.bigong.oguri.feature.travelplanner.ui

import com.bigong.oguri.domain.model.*
import com.bigong.oguri.domain.repository.*
import com.bigong.oguri.feature.travelplanner.ui.ledger.TravelLedgerViewModel
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.acceptsLedgerAmount
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.dayOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TravelManagementAccessTest {
    @BeforeTest fun prepare() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest fun reset() = Dispatchers.resetMain()

    @Test
    fun ledgerResolvesLargeItinerariesAndRetriesOnlyMissingNames() = runTest {
        val visits = List(54) { index ->
            TravelVisit(
                "visit-$index", index / 18 + 1,
                TravelVisitDetails(null, null, null, null, googlePlaceId = "place-$index"), 1,
            )
        }
        val ids = visits.map { requireNotNull(it.details.googlePlaceId) }
        val plans = ManagementPlans().apply { this.visits = visits }
        val batches = mutableListOf<List<String>>()
        var failSecondBatch = true
        val places = object : TravelPlaceRepository by UnusedLedgerPlaces() {
            override suspend fun forPlan(planId: String, language: String, placeIds: List<String>): TravelDayPlaces {
                batches += placeIds
                if (failSecondBatch && placeIds == ids.drop(30)) throw TravelPlanException(TravelPlanFailure.CONNECTION)
                return TravelDayPlaces(placeIds.associateWith { TravelPlace(it, "Name for $it", null, null, emptyList()) }, false)
            }
        }
        val viewModel = TravelLedgerViewModel(ManagementLedger(), plans, places)
        viewModel.refresh("plan")
        viewModel.openExpense("plan", null, null)
        viewModel.updateDraft { it.copy(description = "My description") }
        viewModel.loadItinerary("plan", "ko")
        advanceUntilIdle()

        assertEquals(ids.chunked(30), batches)
        assertEquals(ids.take(30).toSet(), viewModel.state.value.itinerary.places.keys)
        assertFalse(viewModel.state.value.itinerary.loading)
        viewModel.selectVisit(visits.last(), null)
        assertEquals("My description", viewModel.state.value.editor?.draft?.description)

        failSecondBatch = false
        viewModel.loadItinerary("plan", "ko")
        advanceUntilIdle()

        assertEquals(ids.chunked(30) + listOf(ids.drop(30)), batches)
        assertEquals(ids.toSet(), viewModel.state.value.itinerary.places.keys)
        val name = viewModel.state.value.itinerary.places.getValue(ids.last()).name
        viewModel.selectVisit(visits.last(), name)
        assertEquals("Name for ${ids.last()}", viewModel.state.value.editor?.draft?.description)
        assertEquals(visits.last().id, viewModel.state.value.editor?.draft?.visitId)

        viewModel.closeExpense()
        viewModel.openExpense("plan", null, null)
        viewModel.loadItinerary("plan", "ko")
        advanceUntilIdle()

        assertEquals(ids.chunked(30) + listOf(ids.drop(30)), batches)
        assertEquals(ids.toSet(), viewModel.state.value.itinerary.places.keys)
    }

    @Test
    fun ledgerEditRetriesTheSameCommandThenRebasesAnExplicitOverwrite() = runTest {
        val repository = ManagementLedger()
        val viewModel = TravelLedgerViewModel(repository, ManagementPlans(), UnusedLedgerPlaces())
        viewModel.refresh("plan")
        viewModel.openExpense("plan", repository.initial.expenses.single(), null)
        viewModel.updateDraft { it.copy(description = "My edit") }
        repository.failure = TravelLedgerException(TravelLedgerFailure.CONNECTION)
        viewModel.saveExpense("plan")
        advanceUntilIdle()
        val ambiguous = repository.commands.single()
        val updatedExpense = repository.initial.expenses.single().copy(revision = 2, description = "Other edit")
        repository.failure = TravelLedgerException(
            TravelLedgerFailure.CONFLICT,
            repository.initial.copy(revision = 2, expenses = listOf(updatedExpense)),
        )
        viewModel.retryPending("plan")
        advanceUntilIdle()
        assertEquals(ambiguous, repository.commands.last())
        assertEquals(updatedExpense, viewModel.state.value.editor?.conflict)
        assertEquals("My edit", viewModel.state.value.editor?.draft?.description)

        repository.failure = TravelLedgerException(TravelLedgerFailure.INVALID)
        viewModel.saveExpense("plan", replace = true)
        advanceUntilIdle()
        assertEquals(2L, (repository.commands.last().change as TravelLedgerChange.Edit).revision)
        viewModel.saveExpense("plan")
        advanceUntilIdle()
        val retry = repository.commands.last().change as TravelLedgerChange.Edit
        assertEquals(2L, retry.revision)
        assertEquals("My edit", retry.expense.description)
    }

    @Test
    fun closingLedgerEditorClearsDraftAndKeepsUnconfirmedWriteForRetry() = runTest {
        val repository = ManagementLedger()
        val viewModel = TravelLedgerViewModel(repository, ManagementPlans(), UnusedLedgerPlaces())
        viewModel.refresh("plan")
        viewModel.openExpense("plan", null, null)
        viewModel.updateDraft { it.copy(description = "Discard this") }
        viewModel.closeExpense()
        assertNull(viewModel.state.value.editor)
        viewModel.openExpense("plan", null, null)
        assertEquals("", viewModel.state.value.editor?.draft?.description)
        viewModel.closeExpense()

        viewModel.openExpense("plan", repository.initial.expenses.single(), null)
        viewModel.updateDraft { it.copy(description = "Submitted") }
        repository.failure = TravelLedgerException(TravelLedgerFailure.CONNECTION)
        viewModel.saveExpense("plan")
        advanceUntilIdle()
        val submitted = repository.commands.single()
        viewModel.closeExpense()
        assertNull(viewModel.state.value.editor)
        assertEquals(submitted, viewModel.state.value.pending)
        viewModel.retryPending("plan")
        advanceUntilIdle()
        assertEquals(listOf(submitted, submitted), repository.commands)
    }

    @Test
    fun ledgerAccessRevocationDiscardsARefreshAlreadyInFlight() = runTest {
        val repository = ManagementLedger()
        val viewModel = TravelLedgerViewModel(repository, ManagementPlans(), UnusedLedgerPlaces())
        viewModel.refresh("plan")
        viewModel.openExpense("plan", null, null)

        val response = CompletableDeferred<TravelLedger>()
        repository.loadSnapshot = { response.await() }
        launch { viewModel.refresh("plan") }
        runCurrent()
        repository.rateFailure = TravelLedgerException(TravelLedgerFailure.UNAVAILABLE)
        viewModel.chooseCurrency("plan", "USD")
        runCurrent()
        assertNull(viewModel.state.value.ledger)

        response.complete(repository.initial)
        advanceUntilIdle()
        assertNull(viewModel.state.value.ledger)
        assertNull(viewModel.state.value.editor)
        assertEquals(TravelLedgerFailure.UNAVAILABLE, viewModel.state.value.failure)
    }

    @Test
    fun ledgerAmountOnlyAcceptsDecimalsTheCurrencyUses() {
        assertTrue(acceptsLedgerAmount("13200", "1320", scale = 0))
        assertFalse(acceptsLedgerAmount("13200.", "13200", scale = 0))
        assertTrue(acceptsLedgerAmount("12.50", "12.5", scale = 2))
        assertFalse(acceptsLedgerAmount("12.505", "12.50", scale = 2))
        assertFalse(acceptsLedgerAmount("1.2.", "1.2", scale = 2))
        assertTrue(acceptsLedgerAmount("12.5", "12.50", scale = 0))
        assertTrue(acceptsLedgerAmount("12.5", "12.", scale = null))
    }

    @Test
    fun backgroundLedgerRefreshShowsOtherMembersChangesWithoutReturningToLoading() = runTest {
        val repository = ManagementLedger()
        val viewModel = TravelLedgerViewModel(repository, ManagementPlans(), UnusedLedgerPlaces())
        repository.loadSnapshot = { throw TravelLedgerException(TravelLedgerFailure.CONNECTION) }
        viewModel.refresh("plan")
        assertEquals(TravelLedgerFailure.CONNECTION, viewModel.state.value.failure)

        val response = CompletableDeferred<TravelLedger>()
        repository.loadSnapshot = { response.await() }
        launch { viewModel.refresh("plan", background = true) }
        runCurrent()
        assertFalse(viewModel.state.value.loading)
        assertEquals(TravelLedgerFailure.CONNECTION, viewModel.state.value.failure)

        response.complete(repository.initial.copy(revision = 2))
        advanceUntilIdle()
        assertEquals(2L, viewModel.state.value.ledger?.revision)
        assertNull(viewModel.state.value.failure)
    }

    @Test
    fun failedDeletionIsNotPresentedAsAFailedSaveAndConflictsShowTheLatestExpense() = runTest {
        val repository = ManagementLedger()
        val viewModel = TravelLedgerViewModel(repository, ManagementPlans(), UnusedLedgerPlaces())
        val expense = repository.initial.expenses.single()
        viewModel.refresh("plan")
        viewModel.openExpense("plan", expense, null)
        repository.failure = TravelLedgerException(TravelLedgerFailure.INVALID)
        viewModel.deleteExpense("plan", expense)
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value.editor?.deleteFailed)

        val latest = expense.copy(revision = 2, description = "Other edit")
        repository.failure = TravelLedgerException(
            TravelLedgerFailure.CONFLICT, repository.initial.copy(revision = 2, expenses = listOf(latest)),
        )
        viewModel.deleteExpense("plan", expense)
        advanceUntilIdle()
        assertEquals(latest, viewModel.state.value.editor?.conflict)

        viewModel.useSavedExpense("plan")
        repository.failure = TravelLedgerException(TravelLedgerFailure.INVALID)
        viewModel.saveExpense("plan")
        advanceUntilIdle()
        assertEquals(false, viewModel.state.value.editor?.deleteFailed)
    }

    @Test
    fun expenseDatesOutsideAChangedTripStayOnTheCorrectSide() {
        val ledger = ManagementLedger().initial
        assertEquals(TravelLedgerDayKind.BEFORE_TRIP, ledger.dayOf(null).kind)
        assertEquals(TravelLedgerDayKind.BEFORE_TRIP, ledger.dayOf("2027-03-31").kind)
        assertEquals(1, ledger.dayOf("2027-04-01").dayNumber)
        assertEquals(TravelLedgerDayKind.AFTER_TRIP, ledger.dayOf("2027-04-02").kind)
    }

    @Test
    fun rejectedBudgetStaysVisibleUntilDismissed() = runTest {
        val repository = ManagementLedger()
        val viewModel = TravelLedgerViewModel(repository, ManagementPlans(), UnusedLedgerPlaces())
        viewModel.refresh("plan")
        repository.failure = TravelLedgerException(TravelLedgerFailure.INVALID)
        viewModel.saveBudget("plan", 1, 1_000)
        advanceUntilIdle()
        assertEquals(TravelLedgerChange.SetBudget(1, 1_000), viewModel.state.value.failedBudgetChange)

        viewModel.dismissBudgetFailure()
        assertNull(viewModel.state.value.failedBudgetChange)
    }

    @Test
    fun losingTripAccessClearsTheLedgerAndItsDraft() = runTest {
        val repository = ManagementLedger()
        val viewModel = TravelLedgerViewModel(repository, ManagementPlans(), UnusedLedgerPlaces())
        viewModel.refresh("plan")
        viewModel.openExpense("plan", null, null)

        viewModel.forget("plan")

        assertEquals(listOf("plan"), repository.forgottenPlans)
        assertNull(viewModel.state.value.ledger)
        assertNull(viewModel.state.value.editor)
        assertEquals(TravelLedgerFailure.UNAVAILABLE, viewModel.state.value.failure)
    }

    @Test
    fun existingMembershipOpensThePlanWithoutJoiningOrShowingAPreview() = runTest {
        val repository = ManagementCollaboration().apply { existingPlanId = "shared-trip" }
        val viewModel = TravelCollaborationViewModel(repository, ManagementPlans())

        viewModel.preview("invite")
        advanceUntilIdle()

        assertEquals("shared-trip", viewModel.state.value.joinedPlanId)
        assertNull(viewModel.state.value.preview)
        assertTrue(repository.joinedTokens.isEmpty())
    }

    @Test
    fun terminalInvitationsKeepTheirOwnReasonAndCannotBeJoined() = runTest {
        for (reason in listOf(TravelPlanFailure.INVITE_EXPIRED, TravelPlanFailure.INVITE_REVOKED, TravelPlanFailure.INVITE_TRIP_DELETED)) {
            val repository = ManagementCollaboration()
            val viewModel = TravelCollaborationViewModel(repository, ManagementPlans())
            viewModel.preview("valid")
            advanceUntilIdle()
            assertNotNull(viewModel.state.value.preview)
            repository.failure = reason
            viewModel.preview("closed")
            advanceUntilIdle()
            assertEquals(reason, viewModel.state.value.failure)
            assertNull(viewModel.state.value.preview)
            assertFalse(viewModel.state.value.busy)
            viewModel.join("closed")
            advanceUntilIdle()
            assertTrue(repository.joinedTokens.isEmpty())
        }
    }

    @Test
    fun replacingAnInvitationBlocksAStaleJoinAndDiscardsItsLateFailure() =
        runTest {
            val repository = ManagementCollaboration()
            val viewModel = TravelCollaborationViewModel(repository, ManagementPlans())
            val oldJoin = CompletableDeferred<Unit>()
            repository.joinInvite = {
                withContext(NonCancellable) { oldJoin.await() }
                throw TravelPlanException(TravelPlanFailure.SIGN_IN_REQUIRED)
            }
            viewModel.preview("first")
            advanceUntilIdle()
            assertTrue(viewModel.matchesInvite("first"))
            assertFalse(viewModel.matchesInvite("second"))
            viewModel.join("second")
            advanceUntilIdle()
            assertTrue(repository.joinedTokens.isEmpty())

            viewModel.join("first")
            runCurrent()
            viewModel.preview("second")
            runCurrent()
            oldJoin.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("first"), repository.joinedTokens)
            assertEquals("second", viewModel.state.value.preview?.title)
            assertNull(viewModel.state.value.failure)
            assertNull(viewModel.state.value.joinedPlanId)
        }

    @Test
    fun revokedMembershipClearsMembersInviteAndPreviouslyShownChanges() =
        runTest {
            val repository = ManagementCollaboration()
            val viewModel = TravelCollaborationViewModel(repository, ManagementPlans())
            viewModel.members("plan")
            advanceUntilIdle()
            viewModel.issue("plan")
            advanceUntilIdle()
            viewModel.recentChanges("plan")
            advanceUntilIdle()
            assertNotNull(viewModel.state.value.members)
            assertNotNull(viewModel.state.value.members?.inviteToken)
            assertNotNull(viewModel.state.value.recentChanges)
            repository.failure = TravelPlanFailure.UNAVAILABLE
            viewModel.members("plan")
            advanceUntilIdle()
            assertNull(viewModel.state.value.members)
            assertNull(viewModel.state.value.members?.inviteToken)
            assertNull(viewModel.state.value.recentChanges)
            assertEquals(TravelPlanFailure.UNAVAILABLE, viewModel.state.value.failure)
        }

    @Test
    fun reopeningManagementRestoresTheSameInviteUntilRevoked() =
        runTest {
            val repository = ManagementCollaboration()
            val firstViewModel = TravelCollaborationViewModel(repository, ManagementPlans())
            firstViewModel.members("plan")
            advanceUntilIdle()
            assertFalse(assertNotNull(firstViewModel.state.value.members).hasActiveInvite)

            firstViewModel.issue("plan")
            advanceUntilIdle()
            val issued = assertNotNull(firstViewModel.state.value.members)
            assertTrue(issued.hasActiveInvite)
            assertNotNull(issued.inviteToken)

            val reopenedViewModel = TravelCollaborationViewModel(repository, ManagementPlans())
            reopenedViewModel.members("plan")
            advanceUntilIdle()
            assertEquals(issued.inviteToken, reopenedViewModel.state.value.members?.inviteToken)

            reopenedViewModel.revoke("plan")
            advanceUntilIdle()
            val revoked = assertNotNull(reopenedViewModel.state.value.members)
            assertFalse(revoked.hasActiveInvite)
            assertNull(revoked.inviteToken)
        }

    @Test
    fun connectionFailurePreservesDetailsButExpiredAuthenticationClearsThem() =
        runTest {
            val repository = ManagementCollaboration()
            val viewModel = TravelCollaborationViewModel(repository, ManagementPlans())
            viewModel.loadDetails("plan")
            advanceUntilIdle()
            val original = assertNotNull(viewModel.state.value.detailsPlan)
            repository.failure = TravelPlanFailure.CONNECTION
            viewModel.members("plan")
            advanceUntilIdle()
            assertEquals(original, viewModel.state.value.detailsPlan)
            repository.failure = TravelPlanFailure.SIGN_IN_REQUIRED
            viewModel.members("plan")
            advanceUntilIdle()
            assertNull(viewModel.state.value.detailsPlan)
            assertEquals(TravelPlanFailure.SIGN_IN_REQUIRED, viewModel.state.value.failure)
        }

    @Test
    fun deniedAcknowledgementAlsoClearsTheManagementScreen() =
        runTest {
            val repository = ManagementCollaboration()
            val viewModel = TravelCollaborationViewModel(repository, ManagementPlans())
            viewModel.members("plan")
            advanceUntilIdle()
            repository.failure = TravelPlanFailure.UNAVAILABLE
            viewModel.dismissChanges("plan", 1)
            advanceUntilIdle()
            assertNull(viewModel.state.value.members)
            assertEquals(TravelPlanFailure.UNAVAILABLE, viewModel.state.value.failure)
        }

    @Test
    fun lateDetailsResponseCannotRestoreInformationAfterAccessEnds() =
        runTest {
            val repository = ManagementCollaboration()
            val plans = ManagementPlans().apply { barrier = CompletableDeferred() }
            val viewModel = TravelCollaborationViewModel(repository, plans)
            viewModel.members("plan")
            advanceUntilIdle()
            viewModel.loadDetails("plan")
            runCurrent()
            repository.failure = TravelPlanFailure.UNAVAILABLE
            viewModel.dismissChanges("plan", 1)
            runCurrent()
            assertNull(viewModel.state.value.members)
            plans.barrier?.complete(Unit)
            advanceUntilIdle()
            assertNull(viewModel.state.value.detailsPlan)
            assertEquals(TravelPlanFailure.UNAVAILABLE, viewModel.state.value.failure)
            assertFalse(viewModel.state.value.busy)
        }

    @Test
    fun cancelledDetailsFailureCannotReplaceTheAccessEndedState() =
        runTest {
            val repository = ManagementCollaboration()
            val plans =
                ManagementPlans().apply {
                    barrier = CompletableDeferred()
                    failureAfterRead = TravelPlanFailure.CONNECTION
                }
            val viewModel = TravelCollaborationViewModel(repository, plans)
            viewModel.loadDetails("plan")
            runCurrent()
            repository.failure = TravelPlanFailure.UNAVAILABLE
            viewModel.dismissChanges("plan", 1)
            runCurrent()
            plans.barrier?.complete(Unit)
            advanceUntilIdle()
            assertEquals(TravelPlanFailure.UNAVAILABLE, viewModel.state.value.failure)
            assertNull(viewModel.state.value.detailsPlan)
        }

    @Test
    fun unavailableReminderSettingsDoNotKeepThePreviousReservationVisible() =
        runTest {
            val repository = ManagementReminders()
            val viewModel = TravelReminderViewModel(repository, isPermissionDenied = { true })
            viewModel.load("plan")
            advanceUntilIdle()
            assertNotNull(viewModel.state.value.settings)
            assertTrue(viewModel.state.value.permissionDenied)
            repository.failure = TravelPlanFailure.CONNECTION
            viewModel.load("plan")
            advanceUntilIdle()
            assertNotNull(viewModel.state.value.settings)
            repository.failure = TravelPlanFailure.UNAVAILABLE
            viewModel.load("plan")
            advanceUntilIdle()
            assertNull(viewModel.state.value.settings)
            assertEquals(TravelPlanFailure.UNAVAILABLE, viewModel.state.value.failure)
        }
}

private class ManagementCollaboration : TravelCollaborationRepository {
    var failure: TravelPlanFailure? = null

    private fun checkAccess() {
        failure?.let { throw TravelPlanException(it) }
    }

    private var activeInvite: TravelIssuedInvite? = null

    override suspend fun members(planId: String): TravelMembers {
        checkAccess()
        return TravelMembers(
            "owner",
            listOf(TravelMember("owner", "Nickname", true)),
            null,
            hasActiveInvite = activeInvite != null,
            inviteToken = activeInvite?.token,
        )
    }

    override suspend fun issue(planId: String): TravelIssuedInvite =
        TravelIssuedInvite("secret-invite", null).also { activeInvite = it }

    override suspend fun recentChanges(planId: String): TravelRecentChanges =
        TravelRecentChanges(1, listOf(TravelChange(1, 1, "VISIT_ADDED")))

    override suspend fun markChangesSeen(
        planId: String,
        revision: Long,
    ) = checkAccess()

    override suspend fun revoke(planId: String) {
        activeInvite = null
    }

    override suspend fun remove(
        planId: String,
        memberId: String,
    ): Unit = error("Unused")

    override suspend fun leave(planId: String): Unit = error("Unused")

    override suspend fun delete(planId: String): Unit = error("Unused")

    override suspend fun updateDetails(
        planId: String,
        details: TravelPlanDetails,
        revision: Long,
        unassignedCount: Int,
    ): Unit = error("Unused")

    override suspend fun offerOwnership(
        planId: String,
        targetId: String,
    ): Unit = error("Unused")

    override suspend fun acceptOwnership(planId: String): Unit = error("Unused")

    var existingPlanId: String? = null
    val joinedTokens = mutableListOf<String>()
    var joinInvite: suspend (String) -> String = { error("Unused") }

    override suspend fun preview(token: String): TravelInvitePreview {
        checkAccess()
        return TravelInvitePreview(token, LocalDate(2027, 4, 1), LocalDate(2027, 4, 3), null, existingPlanId = existingPlanId)
    }

    override suspend fun join(token: String): String {
        joinedTokens.add(token)
        return joinInvite(token)
    }
}

private class ManagementPlans : TravelPlanRepository {
    override suspend fun recordActivity(
        planId: String,
        kind: com.bigong.oguri.domain.model.TravelUsageActivity,
    ) = Unit

    var visits: List<TravelVisit> = emptyList()
    var barrier: CompletableDeferred<Unit>? = null
    var failureAfterRead: TravelPlanFailure? = null

    override suspend fun get(planId: String): TravelPlan =
        withContext(NonCancellable) {
            barrier?.await()
            failureAfterRead?.let { throw TravelPlanException(it) }
            TravelPlan(
                TravelPlanSummary(
                    planId,
                    TravelPlanDetails(
                        "Seoul",
                        TimeZone.of("Asia/Seoul"),
                        "Private trip",
                        TravelDates(LocalDate(2027, 4, 1), LocalDate(2027, 4, 3)),
                    ),
                ),
                1,
                emptyMap(),
                visits,
            )
        }

    override suspend fun list(): List<TravelPlanSummary> = error("Unused")

    override suspend fun resume(): TravelPlanSummary? = error("Unused")

    override suspend fun recordView(
        planId: String,
        dayNumber: Int,
    ): Unit = error("Unused")

    override suspend fun create(
        requestId: String,
        details: TravelPlanDetails,
    ): TravelPlanSummary = error("Unused")

    override suspend fun changeVisit(
        planId: String,
        requestId: String,
        change: TravelVisitChange,
    ): TravelPlan = error("Unused")
}

private class ManagementReminders : TravelReminderRepository {
    var failure: TravelPlanFailure? = null

    override suspend fun settings(planId: String): TravelReminderSettings {
        failure?.let { throw TravelPlanException(it) }
        return TravelReminderSettings(
            TravelDates(LocalDate(2027, 4, 1), LocalDate(2027, 4, 3)),
            TimeZone.of("Asia/Seoul"),
            true,
            TravelReminder(
                "reminder",
                kotlin.time.Instant.parse("2027-03-31T10:00:00Z"),
                TimeZone.of("Asia/Seoul"),
                TravelReminderStatus.PENDING,
            ),
        )
    }

    override suspend fun syncDevice(): Unit = error("Unused")

    override suspend fun schedule(
        planId: String,
        settings: TravelReminderSettings,
        time: TravelReminderTime,
    ): TravelReminder = error("Unused")

    override suspend fun cancel(
        planId: String,
        reminderId: String,
    ): Unit = error("Unused")

    override suspend fun open(reminderId: String): String = error("Unused")
}

private class ManagementLedger : TravelLedgerRepository {
    private val day = TravelLedgerDay(TravelLedgerDayKind.TRIP_DAY, "2027-04-01", 1)
    private val rate = TravelLedgerRate("KRW", 0, "1")
    private val statistics = TravelLedgerStatistics(100, 100, 1, emptyList(), listOf(TravelLedgerDayTotal(day, 100, 1)))
    val initial = TravelLedger(
        1, "2027-04-01", "2027-04-01", "Asia/Seoul", "owner",
        listOf(TravelLedgerMember("owner", "Owner", true)),
        listOf(TravelExpense("expense", 1, "Dinner", TravelExpenseCategory.RESTAURANT, day.date, day, null,
            "owner", listOf("owner"), true, 100, rate, 100)),
        100, TravelLedgerBudget(includedSpentKrw = 100, exceededKrw = 0), statistics, statistics,
        TravelLedgerSettlement(0, memberBalances = emptyList(), outstandingTransfers = emptyList(), completedTransfers = emptyList()),
    )
    val commands = mutableListOf<TravelLedgerCommand>()
    val forgottenPlans = mutableListOf<String>()
    var failure: TravelLedgerException? = null

    var loadSnapshot: suspend () -> TravelLedger = { initial }
    var rateFailure: TravelLedgerException? = null

    override suspend fun load(planId: String): TravelLedger = loadSnapshot()
    override suspend fun cached(planId: String): TravelLedger? = null
    override suspend fun rate(planId: String, currency: String): TravelLedgerRate = rateFailure?.let { throw it } ?: rate
    override suspend fun pending(planId: String): TravelLedgerCommand? = null
    override suspend fun forget(planId: String) {
        forgottenPlans += planId
    }
    override suspend fun leavePreview(planId: String): TravelLedgerLeavePreview = error("Unused")
    override suspend fun change(planId: String, command: TravelLedgerCommand): TravelLedgerMutation {
        commands += command
        failure?.let { throw it }
        error("Unexpected successful write")
    }
}

private class UnusedLedgerPlaces : TravelPlaceRepository {
    override suspend fun cities(query: String, language: String): List<TravelCitySuggestion> = error("Unused")
    override suspend fun cityTimeZone(placeId: String): String? = error("Unused")
    override suspend fun search(planId: String, query: String, language: String): List<TravelPlace> = error("Unused")
    override suspend fun forPlan(planId: String, language: String, placeIds: List<String>): TravelDayPlaces = error("Unused")
    override suspend fun forDay(planId: String, dayNumber: Int, language: String): TravelDayPlaces = error("Unused")
}
