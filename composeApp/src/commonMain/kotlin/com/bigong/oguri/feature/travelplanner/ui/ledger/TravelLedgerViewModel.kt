package com.bigong.oguri.feature.travelplanner.ui.ledger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bigong.oguri.domain.model.TravelExpense
import com.bigong.oguri.domain.model.TravelExpenseCategory
import com.bigong.oguri.domain.model.TravelLedger
import com.bigong.oguri.domain.model.TravelLedgerChange
import com.bigong.oguri.domain.model.TravelLedgerCommand
import com.bigong.oguri.domain.model.TravelLedgerDay
import com.bigong.oguri.domain.model.TravelLedgerDayKind
import com.bigong.oguri.domain.model.TravelLedgerException
import com.bigong.oguri.domain.model.TravelLedgerFailure
import com.bigong.oguri.domain.model.TravelLedgerLeavePreview
import com.bigong.oguri.domain.model.TravelLedgerMutation
import com.bigong.oguri.domain.model.TravelLedgerTransfer
import com.bigong.oguri.domain.model.TravelPlace
import com.bigong.oguri.domain.model.TravelPlanException
import com.bigong.oguri.domain.model.TravelVisit
import com.bigong.oguri.domain.repository.TravelLedgerRepository
import com.bigong.oguri.domain.repository.TravelPlaceRepository
import com.bigong.oguri.domain.repository.TravelPlanRepository
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.ExpenseDraft
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.ExpenseEditor
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.ExpenseUndo
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.LedgerItinerary
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.LedgerNotice
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.TravelLedgerUiState
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.WON_LEDGER_RATE
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
@Inject
internal class TravelLedgerViewModel(
    private val repository: TravelLedgerRepository,
    private val plans: TravelPlanRepository,
    private val places: TravelPlaceRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(TravelLedgerUiState())
    val state: StateFlow<TravelLedgerUiState> = mutableState
    private val mutableNotices = MutableSharedFlow<LedgerNotice>(extraBufferCapacity = 4)
    val notices: SharedFlow<LedgerNotice> = mutableNotices
    private var rateJob: Job? = null
    private var itineraryJob: Job? = null
    private var itineraryPlaceContext: Pair<String, String>? = null
    private var itineraryPlaces: Map<String, TravelPlace> = emptyMap()
    private var retryJob: Job? = null
    private var generation = 0L

    /** A background refresh keeps the current screen, including a load failure, until the result arrives. */
    suspend fun refresh(planId: String, background: Boolean = false) {
        if (state.value.saving || (background && state.value.loading)) return
        val requestGeneration = ++generation
        if (!background) mutableState.update { it.copy(loading = true) }
        try {
            val confirmed = repository.load(planId)
            val pending = repository.pending(planId)
            if (generation == requestGeneration) {
                mutableState.update { it.copy(ledger = confirmed, pending = it.pending ?: pending, offline = false, failure = null) }
            }
        } catch (exception: TravelLedgerException) {
            if (generation != requestGeneration) return
            if (exception.failure == TravelLedgerFailure.UNAVAILABLE) {
                clearAccess()
            } else {
                val cached = repository.cached(planId)
                val pending = repository.pending(planId)
                if (generation == requestGeneration) {
                    mutableState.update {
                        it.copy(ledger = cached, pending = it.pending ?: pending, offline = cached != null, failure = exception.failure)
                    }
                }
            }
        } finally {
            if (generation == requestGeneration) mutableState.update { it.copy(loading = false) }
        }
    }

    fun retryLoad(planId: String) {
        if (retryJob?.isActive == true || state.value.loading) return
        retryJob = viewModelScope.launch { refresh(planId) }
    }

    fun openExpense(planId: String, expense: TravelExpense?, selectedDay: TravelLedgerDay?) {
        val current = state.value
        val ledger = current.ledger ?: return
        if (!current.canWrite || current.editor != null) return
        val draft = expense?.let(ExpenseDraft::from) ?: newDraft(ledger, selectedDay)
        installEditor(planId, draft, expense)
    }

    private fun newDraft(ledger: TravelLedger, selectedDay: TravelLedgerDay?): ExpenseDraft {
        val timeZone = runCatching { TimeZone.of(ledger.timeZone) }.getOrDefault(TimeZone.UTC)
        val today = Clock.System.now().toLocalDateTime(timeZone).date
        val dates = ledger.dates
        val date = when (selectedDay?.kind) {
            TravelLedgerDayKind.BEFORE_TRIP -> null
            TravelLedgerDayKind.TRIP_DAY -> selectedDay.date
            else -> today.takeIf { it >= dates.start }?.coerceAtMost(dates.endInclusive)?.toString()
        }
        val currency = ledger.expenses.firstOrNull { it.payerId == ledger.currentMemberId }?.rate?.currencyCode ?: "KRW"
        return ExpenseDraft("", null, date, null, ledger.currentMemberId, ledger.activeMembers.mapTo(mutableSetOf()) { it.id }, true, currency, "")
    }

    private fun installEditor(planId: String, draft: ExpenseDraft, expense: TravelExpense?) {
        rateJob?.cancel()
        itineraryJob?.cancel()
        val rate = expense?.rate ?: WON_LEDGER_RATE.takeIf { draft.currency == it.currencyCode }
        mutableState.update {
            it.copy(editor = ExpenseEditor(draft, draft, expense, rate), itinerary = LedgerItinerary())
        }
        if (rate == null) refreshRate(planId)
    }

    fun updateDraft(transform: (ExpenseDraft) -> ExpenseDraft) {
        if (!state.value.canWrite) return
        mutableState.update { current ->
            current.copy(editor = current.editor?.let { it.copy(draft = transform(it.draft), failure = null) })
        }
    }

    fun chooseCurrency(planId: String, currency: String) {
        if (state.value.editor?.draft?.currency == currency) return
        updateDraft { it.copy(currency = currency) }
        refreshRate(planId)
    }

    fun refreshRate(planId: String) {
        val editor = state.value.editor ?: return
        val currency = editor.draft.currency
        val existing = editor.base?.rate?.takeIf { it.currencyCode == currency } ?: WON_LEDGER_RATE.takeIf { it.currencyCode == currency }
        rateJob?.cancel()
        mutableState.update { it.copy(editor = it.editor?.copy(rate = existing, rateLoading = existing == null, rateFailed = false)) }
        if (existing != null) return
        rateJob = viewModelScope.launch {
            try {
                val rate = repository.rate(planId, currency)
                mutableState.update { it.copy(editor = it.editor?.copy(rate = rate, rateLoading = false)) }
            } catch (exception: TravelLedgerException) {
                if (exception.failure == TravelLedgerFailure.UNAVAILABLE) clearAccess()
                else mutableState.update { it.copy(editor = it.editor?.copy(rateLoading = false, rateFailed = true)) }
            }
        }
    }

    fun closeExpense() {
        if (state.value.saving) return
        rateJob?.cancel()
        itineraryJob?.cancel()
        mutableState.update { it.copy(editor = null, itinerary = LedgerItinerary()) }
    }

    fun loadItinerary(planId: String, language: String, knownPlaces: Map<String, TravelPlace> = emptyMap()) {
        if (state.value.editor == null || itineraryJob?.isActive == true) return
        val context = planId to language
        val previous = state.value.itinerary.takeIf { itineraryPlaceContext == context } ?: LedgerItinerary()
        if (itineraryPlaceContext != context) {
            itineraryPlaceContext = context
            itineraryPlaces = emptyMap()
        }
        mutableState.update { it.copy(itinerary = previous.copy(loading = true, failed = false)) }
        itineraryJob = viewModelScope.launch {
            val plan = try {
                previous.plan ?: plans.get(planId)
            } catch (_: TravelPlanException) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(itinerary = LedgerItinerary(failed = true)) }
                return@launch
            }
            currentCoroutineContext().ensureActive()
            val ids = plan.visits.mapNotNull { it.details.googlePlaceId }.toSet()
            val available = (knownPlaces + itineraryPlaces).filterKeys { it in ids }
            itineraryPlaces = available
            mutableState.update { it.copy(itinerary = LedgerItinerary(plan, available, loading = true)) }
            for (batch in (ids - available.keys).chunked(30)) {
                val result = try {
                    places.forPlan(planId, language, batch)
                } catch (_: TravelPlanException) {
                    // Keep the itinerary and the names that have already loaded.
                    break
                }
                currentCoroutineContext().ensureActive()
                itineraryPlaces = itineraryPlaces + result.places.filterKeys { it in batch }
                mutableState.update { it.copy(itinerary = it.itinerary.copy(places = itineraryPlaces)) }
            }
            currentCoroutineContext().ensureActive()
            mutableState.update { it.copy(itinerary = it.itinerary.copy(loading = false)) }
        }
    }

    fun selectVisit(visit: TravelVisit, name: String?) {
        val dates = state.value.ledger?.dates ?: return
        updateDraft {
            it.copy(
                description = name?.take(150) ?: it.description,
                visitId = visit.id,
                date = if (visit.dayNumber in 1..dates.dayCount) dates.dateOn(visit.dayNumber).toString() else it.date,
                category = TravelExpenseCategory.fromVisit(visit.details.category) ?: it.category,
            )
        }
    }

    fun useSavedExpense(planId: String) {
        val latest = state.value.editor?.conflict ?: return
        installEditor(planId, ExpenseDraft.from(latest), latest)
    }

    fun saveExpense(planId: String, replace: Boolean = false) {
        val editor = state.value.editor ?: return
        val base = if (replace) editor.conflict ?: return else editor.base
        if (!replace && editor.conflict != null) return
        if (replace && base != null) {
            val rate = base.rate.takeIf { it.currencyCode == editor.draft.currency } ?: editor.rate
            mutableState.update { it.copy(editor = editor.copy(base = base, conflict = null, failure = null, rate = rate)) }
        }
        val input = state.value.editor?.let { it.draft.input(it.rate) } ?: return
        submit(planId, if (base == null) TravelLedgerChange.Add(input) else TravelLedgerChange.Edit(base.id, base.revision, input))
    }

    fun deleteExpense(planId: String, expense: TravelExpense) =
        submit(planId, TravelLedgerChange.Delete(expense.id, expense.revision))

    fun restoreExpense(planId: String, undo: ExpenseUndo) =
        submit(planId, TravelLedgerChange.Restore(undo.expense.id, undo.deletionRequestId))

    fun saveBudget(planId: String, revision: Long, amount: Long) = submit(planId, TravelLedgerChange.SetBudget(revision, amount))
    fun removeBudget(planId: String, revision: Long) = submit(planId, TravelLedgerChange.RemoveBudget(revision))
    fun dismissBudgetFailure() = mutableState.update { it.copy(failedBudgetChange = null) }
    fun complete(planId: String, revision: Long, transfer: TravelLedgerTransfer) = submit(planId, TravelLedgerChange.Complete(revision, transfer))
    fun cancelCompletion(planId: String, revision: Long, id: String) = submit(planId, TravelLedgerChange.Cancel(revision, id))

    suspend fun leavePreview(planId: String): TravelLedgerLeavePreview = repository.leavePreview(planId)

    suspend fun forget(planId: String) {
        clearAccess()
        withContext(NonCancellable) { repository.forget(planId) }
    }

    fun retryPending(planId: String) {
        val current = state.value
        val command = current.pending ?: return
        if (!current.saving && !current.offline && current.ledger != null) execute(planId, command)
    }

    private fun submit(planId: String, change: TravelLedgerChange) {
        if (!state.value.canWrite) return
        execute(planId, TravelLedgerCommand(Uuid.random().toString(), change))
    }

    private fun execute(planId: String, command: TravelLedgerCommand) {
        val writeGeneration = ++generation
        val previous = state.value
        mutableState.update { it.copy(saving = true, loading = false, pending = command, failedBudgetChange = null, editor = it.editor?.copy(failure = null)) }
        viewModelScope.launch {
            try {
                val result = repository.change(planId, command)
                if (generation == writeGeneration) applySuccess(command, result, previous)
            } catch (exception: TravelLedgerException) {
                if (generation == writeGeneration) applyFailure(command, exception)
            } finally {
                if (generation == writeGeneration) mutableState.update { it.copy(saving = false) }
            }
        }
    }

    private fun applySuccess(command: TravelLedgerCommand, result: TravelLedgerMutation, previous: TravelLedgerUiState) {
        val change = command.change
        val deletedIndex = if (change is TravelLedgerChange.Delete) previous.ledger?.expenses?.indexOfFirst { it.id == change.id } else null
        val undo = deletedIndex?.takeIf { it >= 0 }?.let { index ->
            previous.ledger?.expenses?.get(index)?.let { ExpenseUndo(it, index, command.id) }
        }
        val editedExpense = change is TravelLedgerChange.Add || change is TravelLedgerChange.Edit
        val deletedEditor = change is TravelLedgerChange.Delete && previous.editor?.base?.id == change.id
        mutableState.update { current ->
            current.copy(
                ledger = result.ledger,
                pending = null,
                offline = false,
                failure = null,
                editor = current.editor.takeUnless { editedExpense || deletedEditor },
                undo = current.undo.filterNot { it.expense.id == result.affectedId } + listOfNotNull(undo),
            )
        }
        if (undo != null) {
            viewModelScope.launch {
                delay(10.minutes)
                mutableState.update { it.copy(undo = it.undo.filterNot { item -> item.deletionRequestId == command.id }) }
            }
        }
        val notice = when (change) {
            is TravelLedgerChange.Add -> if (result.budgetExceeded) LedgerNotice.BUDGET_OVER else LedgerNotice.ADDED
            is TravelLedgerChange.Edit -> if (result.budgetExceeded) LedgerNotice.BUDGET_OVER else LedgerNotice.EDITED
            is TravelLedgerChange.Delete -> LedgerNotice.DELETED.takeIf { deletedEditor || undo == null }
            is TravelLedgerChange.Restore -> LedgerNotice.UNDONE
            is TravelLedgerChange.SetBudget -> LedgerNotice.BUDGET_SAVED
            is TravelLedgerChange.RemoveBudget -> LedgerNotice.BUDGET_REMOVED
            is TravelLedgerChange.Complete -> LedgerNotice.SETTLEMENT_COMPLETED
            is TravelLedgerChange.Cancel -> LedgerNotice.SETTLEMENT_CANCELLED
        }
        notice?.let { mutableNotices.tryEmit(it) }
    }

    private fun applyFailure(command: TravelLedgerCommand, exception: TravelLedgerException) {
        if (exception.failure == TravelLedgerFailure.UNAVAILABLE) {
            clearAccess()
            return
        }
        val change = command.change
        val deleted = exception.failure == TravelLedgerFailure.EXPENSE_DELETED
        val expired = exception.failure == TravelLedgerFailure.UNDO_UNAVAILABLE
        val changedExpenseId = when (change) {
            is TravelLedgerChange.Edit -> change.id
            is TravelLedgerChange.Delete -> change.id
            else -> null
        }
        val expenseConflict = changedExpenseId?.let { id ->
            exception.latest?.expenses?.firstOrNull { it.id == id }
        }.takeIf { exception.failure == TravelLedgerFailure.CONFLICT }
        val editor = state.value.editor
        val editorAction = editor != null && (
            change is TravelLedgerChange.Add || change is TravelLedgerChange.Edit ||
                (change is TravelLedgerChange.Delete && editor.base?.id == change.id)
        )
        mutableState.update { current ->
            current.copy(
                ledger = exception.latest ?: current.ledger,
                pending = command.takeIf { exception.failure == TravelLedgerFailure.CONNECTION },
                failedBudgetChange = change.takeIf {
                    (it is TravelLedgerChange.SetBudget || it is TravelLedgerChange.RemoveBudget) &&
                        exception.failure != TravelLedgerFailure.CONNECTION && exception.failure != TravelLedgerFailure.CONFLICT
                },
                editor = if (deleted && editorAction) null else current.editor?.let {
                    if (editorAction) it.copy(
                        failure = exception.failure,
                        deleteFailed = change is TravelLedgerChange.Delete,
                        conflict = expenseConflict,
                    ) else it
                },
                undo = if (expired && change is TravelLedgerChange.Restore) current.undo.filterNot { it.expense.id == change.id } else current.undo,
            )
        }
        when {
            deleted -> mutableNotices.tryEmit(LedgerNotice.REMOVED_ELSEWHERE)
            expired -> mutableNotices.tryEmit(LedgerNotice.UNDO_EXPIRED)
            !editorAction && exception.failure == TravelLedgerFailure.CONFLICT -> mutableNotices.tryEmit(LedgerNotice.CONFLICT)
            !editorAction -> mutableNotices.tryEmit(LedgerNotice.FAILED)
        }
    }

    private fun clearAccess() {
        generation++
        rateJob?.cancel()
        itineraryJob?.cancel()
        itineraryPlaceContext = null
        itineraryPlaces = emptyMap()
        mutableState.value = TravelLedgerUiState(loading = false, failure = TravelLedgerFailure.UNAVAILABLE)
    }
}
