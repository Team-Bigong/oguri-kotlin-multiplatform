package com.bigong.oguri.feature.travelplanner.ui.ledger

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.intl.Locale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.bigong.oguri.core.ui.component.OguriSnackBarType
import com.bigong.oguri.core.ui.component.showOguriSnackbar
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.LedgerNotice
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.LedgerPage
import com.bigong.oguri.domain.model.TravelLedgerFailure
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import oguri.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

@Composable
internal fun ColumnScope.TravelLedgerRoute(
    planId: String,
    viewModel: TravelLedgerViewModel,
    snackbar: SnackbarHostState,
    page: LedgerPage,
    onOpenPage: (LedgerPage) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val language = Locale.current.toLanguageTag()
    LaunchedEffect(viewModel, planId, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                viewModel.refresh(planId)
                viewModel.state.map { it.failure == TravelLedgerFailure.CONNECTION }
                    .distinctUntilChanged()
                    .collectLatest { connectionFailed ->
                        if (connectionFailed) {
                            while (true) {
                                delay(OFFLINE_RETRY_INTERVAL)
                                if (!viewModel.state.value.loading) viewModel.refresh(planId)
                            }
                        }
                    }
            }
            viewModel.notices.collect { notice ->
                snackbar.showOguriSnackbar(getString(notice.resource()), notice.type())
            }
        }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    TravelLedgerScreen(
        state, page, onOpenPage, LedgerActions(
            retryLoad = { viewModel.retryLoad(planId) },
            openEditor = { expense, day -> viewModel.openExpense(planId, expense, day) },
            closeEditor = viewModel::closeExpense,
            updateDraft = viewModel::updateDraft,
            loadItinerary = { viewModel.loadItinerary(planId, language) },
            selectVisit = viewModel::selectVisit,
            currency = { viewModel.chooseCurrency(planId, it) },
            retryRate = { viewModel.refreshRate(planId) },
            saveExpense = { viewModel.saveExpense(planId, it) },
            useSavedExpense = { viewModel.useSavedExpense(planId) },
            deleteExpense = { viewModel.deleteExpense(planId, it) },
            undo = { viewModel.restoreExpense(planId, it) },
            retryPending = { viewModel.retryPending(planId) },
            saveBudget = { revision, amount -> viewModel.saveBudget(planId, revision, amount) },
            removeBudget = { viewModel.removeBudget(planId, it) },
            complete = { revision, transfer -> viewModel.complete(planId, revision, transfer) },
            cancelCompletion = { revision, id -> viewModel.cancelCompletion(planId, revision, id) },
            copied = { scope.launch { snackbar.showOguriSnackbar(getString(Res.string.ledger_copied), OguriSnackBarType.SUCCESS) } },
        ),
    )
}

private fun LedgerNotice.resource() = when (this) {
    LedgerNotice.ADDED -> Res.string.ledger_added
    LedgerNotice.EDITED -> Res.string.ledger_edited
    LedgerNotice.DELETED -> Res.string.ledger_deleted
    LedgerNotice.REMOVED_ELSEWHERE -> Res.string.ledger_already_deleted
    LedgerNotice.UNDONE -> Res.string.ledger_restored
    LedgerNotice.BUDGET_OVER -> Res.string.ledger_budget_warning
    LedgerNotice.BUDGET_SAVED -> Res.string.ledger_budget_saved
    LedgerNotice.BUDGET_REMOVED -> Res.string.ledger_budget_removed
    LedgerNotice.SETTLEMENT_COMPLETED -> Res.string.ledger_completed
    LedgerNotice.SETTLEMENT_CANCELLED -> Res.string.ledger_cancelled
    LedgerNotice.CONFLICT -> Res.string.ledger_changed
    LedgerNotice.UNDO_EXPIRED -> Res.string.ledger_undo_expired
    LedgerNotice.FAILED -> Res.string.travel_save_failed_label
}

private fun LedgerNotice.type(): OguriSnackBarType = when (this) {
    LedgerNotice.REMOVED_ELSEWHERE, LedgerNotice.BUDGET_OVER, LedgerNotice.CONFLICT,
    LedgerNotice.UNDO_EXPIRED, LedgerNotice.FAILED -> OguriSnackBarType.ALERT
    else -> OguriSnackBarType.SUCCESS
}

private val OFFLINE_RETRY_INTERVAL = 15.seconds
