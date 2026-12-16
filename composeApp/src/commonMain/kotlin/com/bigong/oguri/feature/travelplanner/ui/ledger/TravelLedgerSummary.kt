package com.bigong.oguri.feature.travelplanner.ui.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.core.util.extension.noRippleClickable
import com.bigong.oguri.domain.model.TravelLedger
import com.bigong.oguri.domain.model.TravelLedgerChange
import com.bigong.oguri.domain.model.TravelLedgerCompletedTransfer
import com.bigong.oguri.domain.model.TravelLedgerTransfer
import com.bigong.oguri.feature.travelplanner.ui.component.*
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.MAX_LEDGER_AMOUNT
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.TravelLedgerUiState
import oguri.composeapp.generated.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LedgerBudgetCard(ledger: TravelLedger, editable: Boolean, onBudget: () -> Unit) {
    val budget = ledger.budget
    val limit = budget.limitKrw
    val budgetLabelStyle = OguriTheme.typography.labelSmall
    LedgerCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 17.dp, top = 9.dp, end = 17.dp, bottom = 17.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 30.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LedgerMuted(stringResource(Res.string.ledger_total), Modifier.weight(1f))
            if (editable) {
                Box(
                    modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 30.dp)
                        .clickable(role = Role.Button, onClick = onBudget)
                        .padding(start = 8.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = stringResource(if (limit == null) Res.string.ledger_budget_add else Res.string.ledger_budget_edit),
                        style = budgetLabelStyle,
                        color = OguriTheme.colors.success,
                    )
                }
            }
        }
        LedgerAmount(ledger.totalSpentKrw)
        if (limit != null) {
            Spacer(Modifier.height(12.dp))
            val over = budget.exceededKrw > 0
            LedgerProgress((budget.includedSpentKrw.toDouble() / limit).toFloat(), over, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = stringResource(Res.string.ledger_budget, ledgerWon(limit)),
                    style = budgetLabelStyle,
                    color = OguriTheme.colors.textTertiary,
                )
                val feedback = if (over) stringResource(Res.string.ledger_budget_exceeded, ledgerWon(budget.exceededKrw))
                else stringResource(Res.string.ledger_budget_left, ledgerWon(budget.remainingKrw ?: 0))
                Text(feedback, style = budgetLabelStyle, color = if (over) OguriTheme.colors.orange else OguriTheme.colors.success)
            }
        }
    }
}

@Composable
internal fun LedgerSummaryLinks(ledger: TravelLedger, onStatistics: () -> Unit, onSettlement: () -> Unit) {
    val category = ledger.tripStatistics.categories.firstOrNull()
    val mine = ledger.settlement.memberBalances.firstOrNull { it.memberId == ledger.currentMemberId }?.outstandingKrw ?: 0
    val completed = ledger.settlement.completedTransfers.firstOrNull { it.transfer.involves(ledger.currentMemberId) }
    val statsValue = if (category == null) ledgerWon(0) else stringResource(category.category.label()) + " " + ledgerWon(category.amountKrw)
    val direction = when {
        mine > 0 -> stringResource(Res.string.ledger_settlement_direction, stringResource(Res.string.ledger_receivable))
        mine < 0 -> stringResource(Res.string.ledger_settlement_direction, stringResource(Res.string.ledger_payable))
        completed != null -> stringResource(Res.string.ledger_settled)
        else -> stringResource(Res.string.ledger_settlement)
    }
    val amount = when {
        mine != 0L -> kotlin.math.abs(mine)
        else -> completed?.transfer?.amountKrw ?: 0
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LedgerSummaryLink(Modifier.weight(1f), stringResource(Res.string.ledger_stats_trip_card), statsValue, onStatistics)
        LedgerSummaryLink(Modifier.weight(1f), direction, ledgerWon(amount), onSettlement)
    }
}

@Composable
private fun LedgerSummaryLink(modifier: Modifier, title: String, value: String, onOpen: () -> Unit) {
    LedgerCard(modifier.noRippleClickable(onClick = onOpen), emphasized = true) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LedgerMuted(title)
                Text(value, style = OguriTheme.typography.cardSubtitle)
            }
            Icon(painterResource(Res.drawable.ic_travel_row_arrow), null, Modifier.size(16.dp), tint = OguriTheme.colors.textTertiary)
        }
    }
}

@Composable
internal fun LedgerBudgetSheet(ledger: TravelLedger, state: TravelLedgerUiState, actions: LedgerActions, close: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf(ledger.budget.limitKrw?.toString().orEmpty()) }
    var revision by rememberSaveable { mutableLongStateOf(ledger.revision) }
    var confirmRemove by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Long?>(null) }
    val value = amount.toLongOrNull()?.takeIf { it in 1..MAX_LEDGER_AMOUNT }
    LaunchedEffect(state.saving, state.pending, ledger.revision) {
        if (!state.saving && state.pending == null && submitted && ledger.revision > revision && ledger.budget.limitKrw == target) close()
    }
    LedgerSheet(
        title = stringResource(Res.string.ledger_budget_set),
        onClose = close,
        expanded = false,
        busy = state.saving,
        containsInput = true,
    ) {
        val keyboardVisible = ledgerKeyboardVisible()
        val showRemove = ledger.budget.limitKrw != null && !keyboardVisible
        Column(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (state.pending != null && !state.saving) {
                TravelIssueCard(
                    stringResource(Res.string.ledger_pending),
                    onRetry = actions.retryPending.takeUnless { state.offline },
                )
            }
            state.failedBudgetChange?.let { change ->
                val removing = change is TravelLedgerChange.RemoveBudget
                TravelIssueCard(
                    stringResource(if (removing) Res.string.ledger_delete_failed else Res.string.travel_save_failed_label),
                    description = if (removing) null else stringResource(Res.string.ledger_keep_input),
                )
            }
            if (ledger.revision != revision && state.pending == null) LedgerMuted(stringResource(Res.string.ledger_changed))
            OutlinedTextField(
                value = amount,
                onValueChange = { if (it.length <= 16 && it.all { digit -> digit in '0'..'9' }) amount = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.ledger_budget_total)) },
                visualTransformation = LedgerAmountGrouping,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                textStyle = OguriTheme.typography.cardTitle,
                singleLine = true,
                enabled = state.canWrite,
            )
            if (value != null && ledger.activeMembers.isNotEmpty()) {
                LedgerMuted(stringResource(Res.string.ledger_per_person, ledgerWon(value / ledger.activeMembers.size)))
            }
        }
        if (showRemove) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TravelTextButton(onClick = { revision = ledger.revision; confirmRemove = true }, enabled = state.canWrite) {
                    Text(stringResource(Res.string.ledger_budget_remove), color = OguriTheme.colors.orange)
                }
            }
        }
        TravelBottomAction(
            enabled = value != null && state.canWrite,
            onClick = {
                if (value != null) {
                    revision = ledger.revision
                    target = value
                    submitted = true
                    actions.saveBudget(revision, value)
                }
            },
            showDivider = false,
            topPadding = if (keyboardVisible) 8.dp else 12.dp,
            bottomPadding = if (keyboardVisible) 8.dp else 20.dp,
        ) { Text(stringResource(if (state.saving) Res.string.ledger_saving else Res.string.ledger_save)) }
    }
    if (confirmRemove) {
        LedgerConfirm(
            stringResource(Res.string.ledger_budget_remove_title), stringResource(Res.string.ledger_budget_remove_description),
            stringResource(Res.string.travel_delete), onClose = { confirmRemove = false },
            onConfirm = { confirmRemove = false; target = null; submitted = true; actions.removeBudget(revision) },
            destructive = true,
        )
    }
}

@Composable
internal fun LedgerStatisticsPage(ledger: TravelLedger) {
    var travelOnly by rememberSaveable { mutableStateOf(true) }
    val statistics = if (travelOnly) ledger.tripStatistics else ledger.allStatistics
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TravelChoiceChip(stringResource(Res.string.ledger_all), !travelOnly, true, { travelOnly = false })
            TravelChoiceChip(stringResource(Res.string.ledger_during_trip), travelOnly, true, { travelOnly = true })
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            LedgerMuted(stringResource(if (travelOnly) Res.string.ledger_trip_spend else Res.string.ledger_total))
            LedgerAmount(statistics.totalKrw)
            LedgerMuted(stringResource(Res.string.ledger_daily_average, ledgerWon(statistics.averagePerRecordedDayKrw)))
        }
        LedgerCard(Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.ledger_by_category), style = OguriTheme.typography.cardSubtitle)
            if (statistics.categories.isEmpty()) LedgerMuted(stringResource(Res.string.ledger_empty_title))
            statistics.categories.forEach { entry ->
                Spacer(Modifier.height(3.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(entry.category.label()), style = OguriTheme.typography.bodyMedium)
                    LedgerMuted(stringResource(Res.string.ledger_percent, entry.percent), Modifier.weight(1f).padding(horizontal = 6.dp))
                    Text(ledgerWon(entry.amountKrw), style = OguriTheme.typography.cardSubtitle)
                }
                LedgerProgress(entry.percent / 100f, false, Modifier.fillMaxWidth())
            }
        }
        LedgerCard(Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.ledger_by_date), style = OguriTheme.typography.cardSubtitle)
            val max = statistics.days.maxOfOrNull { it.amountKrw }?.takeIf { it > 0 } ?: 1L
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(statistics.days, key = { it.day.date.orEmpty() }) { bucket ->
                    val height = (bucket.amountKrw.toDouble() / max * 92).dp
                    Column(
                        Modifier.heightIn(min = 130.dp).widthIn(min = 40.dp),
                        verticalArrangement = Arrangement.Bottom,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (bucket.expenseCount > 0) LedgerMuted(groupedLedgerNumber(bucket.amountKrw.toString()))
                        Spacer(Modifier.width(24.dp).height(height).background(OguriTheme.colors.mint, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                        HorizontalDivider(Modifier.width(40.dp), color = OguriTheme.colors.borderSubtle)
                        LedgerMuted(ledgerDayLabel(bucket.day, short = true), Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

private data class SettlementConfirmation(val revision: Long, val transfer: TravelLedgerTransfer, val completedId: String? = null)

@Composable
@Suppress("DEPRECATION")
internal fun ColumnScope.LedgerSettlementPage(ledger: TravelLedger, state: TravelLedgerUiState, actions: LedgerActions) {
    val settlement = ledger.settlement
    val memberId = ledger.currentMemberId
    val outstanding = settlement.outstandingTransfers
    val personal = outstanding.filter { it.involves(memberId) }
    val completed = settlement.completedTransfers
    val personalCompleted = completed.filter { it.transfer.involves(memberId) }
    val balance = settlement.memberBalances.firstOrNull { it.memberId == memberId }?.outstandingKrw ?: 0
    var confirmation by remember { mutableStateOf<SettlementConfirmation?>(null) }
    val clipboard = LocalClipboardManager.current
    val copyItems = outstanding
    val copyText = copyItems.map { ledgerTransferLabel(ledger, it) }.joinToString("\n")
    val colors = OguriTheme.colors
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LedgerCard(Modifier.fillMaxWidth(), emphasized = personal.isNotEmpty()) {
            val transfer = personal.singleOrNull()
            val latest = personalCompleted.firstOrNull()?.transfer
            when {
                transfer != null -> {
                    val incoming = transfer.recipientId == memberId
                    LedgerMuted(stringResource(if (incoming) Res.string.ledger_receive_from else Res.string.ledger_send_to,
                        ledgerPerson(ledger, if (incoming) transfer.payerId else transfer.recipientId)))
                    LedgerAmount(transfer.amountKrw)
                }
                balance != 0L -> {
                    LedgerMuted(stringResource(if (balance > 0) Res.string.ledger_receivable else Res.string.ledger_payable))
                    LedgerAmount(kotlin.math.abs(balance))
                }
                latest != null -> {
                    LedgerMuted(stringResource(Res.string.ledger_settled))
                    LedgerAmount(latest.amountKrw)
                    val incoming = latest.recipientId == memberId
                    LedgerMuted(stringResource(if (incoming) Res.string.ledger_received_from else Res.string.ledger_sent_to,
                        ledgerPerson(ledger, if (incoming) latest.payerId else latest.recipientId)))
                }
                else -> LedgerMuted(stringResource(Res.string.ledger_nothing_due))
            }
            if (copyItems.isNotEmpty()) {
                TravelOutlineButton(
                    onClick = { clipboard.setText(AnnotatedString(copyText)); actions.copied() }, modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(Res.string.ledger_copy)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(Res.string.ledger_shared), style = OguriTheme.typography.cardSubtitle)
            Text(ledgerWon(settlement.sharedSpentKrw), style = OguriTheme.typography.cardSubtitle)
        }
        settlement.equalShareKrw?.let { LedgerMuted(stringResource(Res.string.ledger_per_person, ledgerWon(it))) }
        LedgerCard(Modifier.fillMaxWidth()) {
            settlement.memberBalances.forEachIndexed { index, member ->
                if (index > 0) HorizontalDivider(color = colors.borderSubtle)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_travel_member), null, Modifier.size(28.dp), tint = colors.mint)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(ledgerPerson(ledger, member.memberId), style = OguriTheme.typography.cardSubtitle)
                        LedgerMuted(stringResource(Res.string.ledger_paid, ledgerWon(member.paidKrw)))
                    }
                    val last = completed.firstOrNull { it.transfer.involves(member.memberId) }?.transfer
                    if (member.outstandingKrw != 0L || last != null) {
                        val outgoing = if (member.outstandingKrw != 0L) member.outstandingKrw < 0 else last?.payerId == member.memberId
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                ledgerWon(if (member.outstandingKrw != 0L) kotlin.math.abs(member.outstandingKrw) else last?.amountKrw ?: 0),
                                color = if (member.outstandingKrw == 0L) colors.textTertiary else if (outgoing) colors.orange else colors.success,
                                style = OguriTheme.typography.cardSubtitle,
                            )
                            LedgerMuted(stringResource(
                                if (member.outstandingKrw == 0L) {
                                    if (outgoing) Res.string.ledger_sent else Res.string.ledger_received
                                } else if (outgoing) Res.string.ledger_payable else Res.string.ledger_receivable,
                            ))
                        }
                    }
                }
            }
        }
        if (outstanding.size > 1 || (outstanding.size == 1 && personal.isEmpty())) {
            outstanding.forEach { transfer ->
                LedgerCard(Modifier.fillMaxWidth()) {
                    Text(ledgerTransferLabel(ledger, transfer))
                    if (transfer.involves(memberId)) {
                        TravelOutlineButton(
                            onClick = { confirmation = SettlementConfirmation(ledger.revision, transfer) }, enabled = state.canWrite,
                        ) { Text(stringResource(Res.string.ledger_complete)) }
                    }
                }
            }
        }
        if (completed.size > 1 || completed.isNotEmpty() && outstanding.isNotEmpty()) {
            completed.forEach { entry ->
                CompletedSettlementRow(ledger, entry, state.canWrite) {
                    confirmation = SettlementConfirmation(ledger.revision, entry.transfer, entry.id)
                }
            }
        }
    }
    if (outstanding.size == 1 && personal.size == 1) {
        TravelBottomAction(enabled = state.canWrite, onClick = { confirmation = SettlementConfirmation(ledger.revision, personal.single()) }) {
            Text(stringResource(Res.string.ledger_complete))
        }
    } else if (outstanding.isEmpty() && completed.size == 1 && personalCompleted.size == 1) {
        val entry = personalCompleted.single()
        Box(Modifier.fillMaxWidth().padding(20.dp)) {
            TravelOutlineButton(
                onClick = { confirmation = SettlementConfirmation(ledger.revision, entry.transfer, entry.id) }, enabled = state.canWrite,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.ledger_cancel_completion)) }
        }
    }
    confirmation?.let { target ->
        val cancel = target.completedId
        LedgerConfirm(
            stringResource(if (cancel == null) Res.string.ledger_complete_title else Res.string.ledger_cancel_completion_title),
            ledgerTransferLabel(ledger, target.transfer),
            stringResource(if (cancel == null) Res.string.ledger_confirm_complete else Res.string.ledger_confirm),
            onClose = { confirmation = null },
            onConfirm = {
                confirmation = null
                if (cancel == null) actions.complete(target.revision, target.transfer) else actions.cancelCompletion(target.revision, cancel)
            },
        )
    }
}

@Composable
private fun CompletedSettlementRow(ledger: TravelLedger, entry: TravelLedgerCompletedTransfer, editable: Boolean, onCancel: () -> Unit) {
    LedgerCard(Modifier.fillMaxWidth()) {
        LedgerMuted(stringResource(Res.string.ledger_settled))
        Text(ledgerTransferLabel(ledger, entry.transfer))
        if (entry.transfer.involves(ledger.currentMemberId)) {
            TravelOutlineButton(onClick = onCancel, enabled = editable) { Text(stringResource(Res.string.ledger_cancel_completion)) }
        }
    }
}
