package com.bigong.oguri.feature.travelplanner.ui.ledger

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.core.platform.PlatformBackHandler
import com.bigong.oguri.core.ui.component.SkeletonBox
import com.bigong.oguri.core.util.extension.noRippleClickable
import com.bigong.oguri.domain.model.*
import com.bigong.oguri.feature.travelplanner.ui.TravelPlansEmpty
import com.bigong.oguri.feature.travelplanner.ui.component.*
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.*
import oguri.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal class LedgerActions(
    val retryLoad: () -> Unit,
    val openEditor: (TravelExpense?, TravelLedgerDay?) -> Unit,
    val closeEditor: () -> Unit,
    val updateDraft: ((ExpenseDraft) -> ExpenseDraft) -> Unit,
    val loadItinerary: () -> Unit,
    val selectVisit: (TravelVisit, String) -> Unit,
    val currency: (String) -> Unit,
    val retryRate: () -> Unit,
    val saveExpense: (Boolean) -> Unit,
    val useSavedExpense: () -> Unit,
    val deleteExpense: (TravelExpense) -> Unit,
    val undo: (ExpenseUndo) -> Unit,
    val retryPending: () -> Unit,
    val saveBudget: (Long, Long) -> Unit,
    val removeBudget: (Long) -> Unit,
    val complete: (Long, TravelLedgerTransfer) -> Unit,
    val cancelCompletion: (Long, String) -> Unit,
    val copied: () -> Unit,
)

internal fun LedgerPage.title(): StringResource = when (this) {
    LedgerPage.LEDGER -> Res.string.ledger_title
    LedgerPage.STATISTICS -> Res.string.ledger_statistics
    LedgerPage.SETTLEMENT -> Res.string.ledger_settlement
}

@Composable
internal fun ColumnScope.TravelLedgerScreen(
    state: TravelLedgerUiState,
    page: LedgerPage,
    onOpenPage: (LedgerPage) -> Unit,
    actions: LedgerActions,
) {
    val ledger = state.ledger
    val expensesListState = rememberLazyListState()
    var selectedFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var budgetVisible by rememberSaveable { mutableStateOf(false) }
    PlatformBackHandler(
        enabled = page != LedgerPage.LEDGER && state.editor == null && !budgetVisible,
        onBack = { onOpenPage(LedgerPage.LEDGER) },
    )
    when {
        ledger == null && state.loading -> LedgerSkeleton()
        ledger == null && state.failure == TravelLedgerFailure.UNAVAILABLE -> TravelPlansEmpty(
            Res.drawable.img_oguri_empty, stringResource(Res.string.ledger_load_description),
            stringResource(Res.string.ledger_retry), actions.retryLoad, stringResource(Res.string.ledger_unavailable), Modifier.weight(1f),
        )
        ledger == null -> TravelPlansEmpty(
            Res.drawable.img_oguri_empty, stringResource(Res.string.ledger_load_description),
            stringResource(Res.string.ledger_retry), actions.retryLoad, stringResource(Res.string.ledger_load_failed), Modifier.weight(1f),
        )
        else -> {
            if (state.offline) {
                Row(
                    Modifier.fillMaxWidth().background(OguriTheme.colors.backgroundTertiary).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(Res.drawable.ic_travel_offline), null, Modifier.size(18.dp))
                    LedgerMuted(stringResource(Res.string.ledger_offline), Modifier.weight(1f).padding(start = 6.dp))
                    TravelTextButton(onClick = actions.retryLoad, enabled = !state.loading) { Text(stringResource(Res.string.travel_retry)) }
                }
            }
            if (state.pending != null && state.editor == null && !budgetVisible && !state.saving) {
                TravelIssueCard(
                    stringResource(Res.string.ledger_pending), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    onRetry = actions.retryPending.takeUnless { state.offline },
                )
            }
            when (page) {
                LedgerPage.LEDGER -> LedgerExpensesPage(
                    ledger, state, selectedFilter, { selectedFilter = it }, expensesListState, { budgetVisible = true },
                    { onOpenPage(LedgerPage.STATISTICS) }, { onOpenPage(LedgerPage.SETTLEMENT) }, actions,
                )
                LedgerPage.STATISTICS -> LedgerStatisticsPage(ledger)
                LedgerPage.SETTLEMENT -> LedgerSettlementPage(ledger, state, actions)
            }
        }
    }
    if (ledger != null && state.editor != null) TravelExpenseSheet(ledger, state, actions)
    if (ledger != null && budgetVisible) LedgerBudgetSheet(ledger, state, actions) { budgetVisible = false }
}

@Composable
private fun ColumnScope.LedgerSkeleton() {
    Column(
        Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SkeletonBox(Modifier.fillMaxWidth().height(134.dp), RoundedCornerShape(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(2) { SkeletonBox(Modifier.weight(1f).height(65.dp), RoundedCornerShape(8.dp)) }
        }
        SkeletonBox(Modifier.width(180.dp).height(26.dp), RoundedCornerShape(16.dp))
        repeat(3) { SkeletonBox(Modifier.fillMaxWidth().height(52.dp), RoundedCornerShape(8.dp)) }
    }
    TravelBottomAction(enabled = false, onClick = {}) { Text(stringResource(Res.string.ledger_add)) }
}

@Composable
private fun ColumnScope.LedgerExpensesPage(
    ledger: TravelLedger,
    state: TravelLedgerUiState,
    selectedFilter: String?,
    onSelectFilter: (String?) -> Unit,
    listState: LazyListState,
    onBudget: () -> Unit,
    onStatistics: () -> Unit,
    onSettlement: () -> Unit,
    actions: LedgerActions,
) {
    val colors = OguriTheme.colors
    val canEdit = state.canWrite && state.editor == null
    val filters = remember(ledger.allStatistics.days) { ledger.filterDays() }
    val visibleFilter = filters.firstOrNull { it.filterKey == selectedFilter }
    if (ledger.expenses.isEmpty() && state.undo.isEmpty() && ledger.budget.limitKrw == null && !state.offline) {
        if (state.canWrite) {
            TravelPlansEmpty(
                Res.drawable.img_oguri_parasol, stringResource(Res.string.ledger_empty_description),
                stringResource(Res.string.ledger_budget_set), onBudget, stringResource(Res.string.ledger_empty_title),
                Modifier.weight(1f), outlinedAction = true,
            )
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(Res.string.ledger_empty_title), style = OguriTheme.typography.cardTitle)
            }
        }
    } else {
        val grouped = remember(ledger.expenses, state.undo) {
            val rows = ledger.expenses.map { LedgerRow(it, null) }.toMutableList()
            state.undo.sortedBy { it.removedIndex }.forEach { undo ->
                if (rows.none { it.expense.id == undo.expense.id }) rows.add(undo.removedIndex.coerceIn(0, rows.size), LedgerRow(undo.expense, undo))
            }
            rows.groupBy { it.expense.day }
        }
        val visible = grouped.filterKeys { day -> visibleFilter == null || day == visibleFilter }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 4.dp),
        ) {
            item(key = "summary") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LedgerBudgetCard(ledger, state.canWrite, onBudget)
                    LedgerSummaryLinks(ledger, onStatistics, onSettlement)
                }
            }
            item(key = "days") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        TravelChoiceChip(stringResource(Res.string.ledger_all), visibleFilter == null, true, { onSelectFilter(null) })
                    }
                    items(filters, key = { it.filterKey }) { day ->
                        TravelChoiceChip(ledgerDayLabel(day, short = true), visibleFilter == day, true, { onSelectFilter(day.filterKey) })
                    }
                }
            }
            if (visible.isEmpty()) {
                item { LedgerMuted(stringResource(Res.string.ledger_filter_empty), Modifier.padding(horizontal = 20.dp, vertical = 26.dp)) }
            }
            visible.forEach { (day, rows) ->
                item(key = "group-${day.date}") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(ledgerDayLabel(day), Modifier.weight(1f), style = OguriTheme.typography.cardSubtitle)
                        LedgerMuted(ledgerWon(rows.sumOf { if (it.undo == null) it.expense.amountKrw else 0L }))
                    }
                }
                items(rows, key = { it.expense.id }) { row ->
                    val undo = row.undo
                    if (undo == null) {
                        ExpenseRow(
                            ledger, row.expense, canEdit,
                            onClick = { actions.openEditor(row.expense, null) },
                            onDelete = { actions.deleteExpense(row.expense) },
                        )
                    } else {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                                .background(colors.backgroundTertiary, RoundedCornerShape(8.dp)).padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(Res.string.ledger_undo_row, undo.expense.description), Modifier.weight(1f), style = OguriTheme.typography.bodyMedium)
                            TravelIconButton(onClick = { actions.undo(undo) }, enabled = state.canWrite) {
                                Icon(painterResource(Res.drawable.ic_travel_undo), stringResource(Res.string.ledger_undo), Modifier.size(22.dp))
                            }
                        }
                    }
                }
                item(key = "end-${day.date}") { HorizontalDivider(Modifier.padding(top = 6.dp), color = colors.borderSubtle) }
            }
        }
    }
    TravelBottomAction(enabled = state.canWrite, onClick = { actions.openEditor(null, visibleFilter) }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_travel_plus), null, Modifier.size(20.dp))
            Text(stringResource(Res.string.ledger_add))
        }
    }
}

private val TravelLedgerDay.filterKey: String get() = date ?: "before"

private data class LedgerRow(val expense: TravelExpense, val undo: ExpenseUndo?)

@Composable
private fun ExpenseRow(ledger: TravelLedger, expense: TravelExpense, editable: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    val colors = OguriTheme.colors
    var revealed by remember(expense.id, editable) { mutableStateOf(false) }
    val deleteWidth = 72.dp
    val threshold = with(LocalDensity.current) { deleteWidth.toPx() / 3 }
    val offset by animateDpAsState(if (revealed) -deleteWidth else 0.dp)
    val deleteLabel = stringResource(Res.string.travel_delete)
    val delete by rememberUpdatedState(onDelete)
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(8.dp))) {
        if (revealed) {
            Box(
                Modifier.matchParentSize().padding(start = 4.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    Modifier.width(deleteWidth).fillMaxHeight().background(colors.orange).noRippleClickable(onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) { Text(deleteLabel, color = colors.textOnOrange, style = OguriTheme.typography.bodyMedium) }
            }
        }
        Row(
            Modifier.fillMaxWidth().offset(x = offset)
                .background(if (revealed) colors.mintContainer else colors.backgroundSecondary)
                .then(
                    if (editable) Modifier.pointerInput(expense.id, threshold) {
                        var drag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { drag = 0f },
                            onDragEnd = { if (drag < -threshold) revealed = true else if (drag > threshold) revealed = false },
                            onHorizontalDrag = { change, delta -> change.consume(); drag += delta },
                        )
                    }.semantics { customActions = listOf(CustomAccessibilityAction(deleteLabel) { delete(); true }) }
                    else Modifier,
                )
                .noRippleClickable(onClick = { if (revealed) revealed = false else onClick() }, enabled = editable)
                .heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(34.dp).background(colors.mintContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(expense.category.icon()), null, Modifier.size(19.dp), tint = colors.success)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(expense.description, style = OguriTheme.typography.cardSubtitle, color = colors.textPrimary)
                val detail = listOfNotNull(
                    stringResource(expense.category.label()),
                    stringResource(Res.string.ledger_paid_by, ledgerPerson(ledger, expense.payerId)),
                    stringResource(Res.string.ledger_excluded).takeUnless { expense.includedInBudget },
                )
                LedgerMuted(detail.joinToString(" · "))
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ledgerWon(expense.amountKrw), style = OguriTheme.typography.cardSubtitle)
                if (expense.rate.currencyCode != "KRW") LedgerMuted(ledgerForeign(expense.amountMinor, expense.rate))
            }
        }
    }
}
