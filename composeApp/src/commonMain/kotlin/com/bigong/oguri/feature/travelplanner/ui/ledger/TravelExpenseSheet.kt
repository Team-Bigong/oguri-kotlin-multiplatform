package com.bigong.oguri.feature.travelplanner.ui.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.core.ui.component.SkeletonBox
import com.bigong.oguri.core.util.extension.noRippleClickable
import com.bigong.oguri.domain.model.TravelExpense
import com.bigong.oguri.domain.model.TravelExpenseCategory
import com.bigong.oguri.domain.model.TravelLedger
import com.bigong.oguri.domain.model.TravelLedgerDay
import com.bigong.oguri.domain.model.TravelLedgerDayKind
import com.bigong.oguri.domain.model.TravelLedgerFailure
import com.bigong.oguri.domain.model.TravelLedgerRate
import com.bigong.oguri.domain.model.TravelPlan
import com.bigong.oguri.domain.model.TravelPlanFailure
import com.bigong.oguri.domain.model.TravelVisit
import com.bigong.oguri.feature.travelplanner.ui.component.*
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.*
import com.bigong.oguri.feature.travelplanner.ui.model.travelDayMarkerColors
import com.bigong.oguri.feature.travelplanner.ui.model.travelOverviewScene
import oguri.composeapp.generated.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToLong

private enum class ExpensePicker { CURRENCY, DATE, ITINERARY }

@Composable
internal fun TravelExpenseSheet(
    ledger: TravelLedger,
    state: TravelLedgerUiState,
    actions: LedgerActions,
) {
    val editor = state.editor ?: return
    val draft = editor.draft
    val frozen = !state.canWrite
    var picker by remember(editor.base?.id) { mutableStateOf<ExpensePicker?>(null) }
    var discardConfirmation by remember { mutableStateOf(false) }
    var deleteConfirmation by remember { mutableStateOf(false) }
    val pickingItinerary = picker == ExpensePicker.ITINERARY
    val formScroll = rememberScrollState()
    val close = {
        when {
            pickingItinerary -> picker = null
            state.pending != null -> actions.closeEditor()
            editor.dirty -> discardConfirmation = true
            else -> actions.closeEditor()
        }
    }
    LedgerSheet(
        stringResource(
            when {
                pickingItinerary -> Res.string.ledger_from_itinerary
                editor.base == null -> Res.string.ledger_add
                else -> Res.string.ledger_edit
            },
        ),
        onClose = close,
        canSwipeClose = !pickingItinerary && !editor.dirty && state.pending == null,
        busy = state.saving,
        containsInput = !pickingItinerary,
    ) {
        if (pickingItinerary) {
            ItineraryExpensePicker(
                state.itinerary, draft.visitId, onClose = close, onRetry = actions.loadItinerary,
                onSelect = { visit, name -> actions.selectVisit(visit, name); picker = null },
            )
            return@LedgerSheet
        }
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val keyboardVisible = ledgerKeyboardVisible()
        fun openPicker(target: ExpensePicker) {
            focus.clearFocus()
            keyboard?.hide()
            picker = target
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(formScroll).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val conflict = editor.conflict
            when {
                conflict != null -> Column {
                    TravelIssueCard(
                        title = stringResource(Res.string.ledger_conflict),
                        description = stringResource(
                            Res.string.ledger_latest_expense,
                            if (conflict.rate.currencyCode == "KRW") ledgerWon(conflict.amountKrw)
                            else ledgerForeign(conflict.amountMinor, conflict.rate),
                        ),
                    )
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TravelTextButton(onClick = actions.useSavedExpense, enabled = !frozen) { Text(stringResource(Res.string.ledger_use_saved)) }
                        TravelTextButton(onClick = { actions.saveExpense(true) }, enabled = !frozen && editor.canSave) {
                            Text(stringResource(Res.string.ledger_use_mine))
                        }
                    }
                }
                editor.failure != null || state.pending != null && !state.saving -> TravelIssueCard(
                    title = stringResource(
                        when {
                            editor.deleteFailed -> Res.string.ledger_delete_failed
                            editor.failure == TravelLedgerFailure.RATE_UNAVAILABLE -> Res.string.ledger_rate_failed
                            else -> Res.string.travel_save_failed_label
                        },
                    ),
                    description = stringResource(Res.string.ledger_keep_input),
                    onRetry = {
                        when {
                            state.offline -> actions.retryLoad()
                            state.pending != null -> actions.retryPending()
                            editor.failure == TravelLedgerFailure.RATE_UNAVAILABLE -> actions.retryRate()
                            editor.deleteFailed && editor.base != null -> actions.deleteExpense(editor.base)
                            else -> actions.saveExpense(false)
                        }
                    }.takeUnless { state.saving },
                )
            }
            ExpenseAmountField(editor, !frozen, { amount -> actions.updateDraft { it.copy(amount = amount) } }, { openPicker(ExpensePicker.CURRENCY) }, actions.retryRate)
            OutlinedTextField(
                value = draft.description,
                onValueChange = { description -> actions.updateDraft { it.copy(description = description.take(150)) } },
                modifier = Modifier.fillMaxWidth(),
                enabled = !frozen,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                label = { Text(stringResource(Res.string.ledger_description)) },
                placeholder = { Text(stringResource(Res.string.ledger_description_hint)) },
                trailingIcon = {
                    TravelTextButton(
                        onClick = { openPicker(ExpensePicker.ITINERARY); actions.loadItinerary() },
                        enabled = !frozen,
                    ) { Text(stringResource(Res.string.ledger_from_itinerary), style = OguriTheme.typography.caption) }
                },
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                LedgerMuted(stringResource(Res.string.travel_category_label))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TravelExpenseCategory.entries.forEach { category ->
                        TravelChoiceChip(
                            stringResource(category.label()), draft.category == category, !frozen,
                            { actions.updateDraft { it.copy(category = category) } }, categoryChip = true,
                        )
                    }
                }
                if (editor.needsCategory) {
                    Text(
                        stringResource(Res.string.ledger_category_required),
                        style = OguriTheme.typography.caption, color = OguriTheme.colors.orange,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LedgerMuted(stringResource(Res.string.ledger_date))
                val day = ledger.dayOf(draft.date)
                LedgerCard(Modifier.fillMaxWidth().noRippleClickable(onClick = { openPicker(ExpensePicker.DATE) }, enabled = !frozen)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ledgerDayLabel(day), Modifier.weight(1f), style = OguriTheme.typography.bodyMedium)
                        Icon(painterResource(Res.drawable.ic_travel_chevron_down), null, Modifier.size(16.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.ledger_included), Modifier.weight(1f), style = OguriTheme.typography.cardSubtitle)
                val budgetToggle = stringResource(Res.string.ledger_included)
                Switch(
                    checked = draft.included, onCheckedChange = { included -> actions.updateDraft { it.copy(included = included) } },
                    enabled = !frozen,
                    modifier = Modifier.heightIn(min = 48.dp).then(Modifier.ledgerDescription(budgetToggle)),
                    colors = SwitchDefaults.colors(checkedTrackColor = OguriTheme.colors.mint),
                )
            }
            val available = ledger.members.filter { it.active || it.id == draft.payer || it.id in draft.participants }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                LedgerMuted(stringResource(Res.string.ledger_payer))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    available.forEach { member ->
                        TravelChoiceChip(
                            ledgerPerson(ledger, member.id), draft.payer == member.id, !frozen && member.active,
                            { actions.updateDraft { it.copy(payer = member.id) } },
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LedgerMuted(stringResource(Res.string.ledger_participants))
                    draft.estimateKrw(editor.rate)?.takeIf { draft.participants.isNotEmpty() }?.let {
                        LedgerMuted(stringResource(Res.string.ledger_per_person, ledgerWon(it / draft.participants.size)))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    available.forEach { member ->
                        val selected = member.id in draft.participants
                        TravelChoiceChip(
                            ledgerPerson(ledger, member.id), selected, !frozen && (member.active || selected),
                            {
                                actions.updateDraft {
                                    it.copy(participants = if (selected) it.participants - member.id else it.participants + member.id)
                                }
                            },
                        )
                    }
                }
            }
        }
        val showDelete = editor.base != null && !keyboardVisible
        if (showDelete) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TravelTextButton(onClick = { deleteConfirmation = true }, enabled = !frozen && editor.conflict == null) {
                    Text(stringResource(Res.string.ledger_delete), color = OguriTheme.colors.orange)
                }
            }
        }
        TravelBottomAction(
            enabled = !frozen && editor.canSave && editor.conflict == null,
            onClick = { actions.saveExpense(false) },
            showDivider = false,
            topPadding = if (keyboardVisible) 8.dp else 12.dp,
            bottomPadding = if (keyboardVisible) 8.dp else 20.dp,
        ) { Text(stringResource(if (state.saving) Res.string.ledger_saving else Res.string.ledger_save)) }
    }
    if (discardConfirmation) {
        TravelDiscardConfirmation(
            onDiscard = { discardConfirmation = false; actions.closeEditor() },
            onKeep = { discardConfirmation = false },
        )
    }
    editor.base?.takeIf { deleteConfirmation }?.let { expense ->
        LedgerConfirm(
            stringResource(Res.string.ledger_delete_title),
            stringResource(Res.string.ledger_delete_description, expense.description, ledgerWon(expense.amountKrw)),
            stringResource(Res.string.travel_delete),
            onClose = { deleteConfirmation = false },
            onConfirm = { deleteConfirmation = false; actions.deleteExpense(expense) },
            destructive = true,
        )
    }
    when (picker) {
        ExpensePicker.CURRENCY -> CurrencyPicker(editor) { currency ->
            if (currency != null) actions.currency(currency)
            picker = null
        }
        ExpensePicker.DATE -> ExpenseDatePicker(ledger, ledger.dayOf(draft.date), onClose = { picker = null }) { day ->
            actions.updateDraft { it.copy(date = day.date) }
            picker = null
        }
        ExpensePicker.ITINERARY, null -> Unit
    }
}

@Composable
private fun ExpenseAmountField(
    editor: ExpenseEditor,
    enabled: Boolean,
    onAmount: (String) -> Unit,
    onCurrency: () -> Unit,
    onRateRetry: () -> Unit,
) {
    val draft = editor.draft
    val amountScale = editor.rate?.minorUnitScale
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        OutlinedTextField(
            draft.amount,
            { value -> if (acceptsLedgerAmount(value, draft.amount, amountScale)) onAmount(value) },
            Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true,
            label = { Text(stringResource(Res.string.ledger_amount)) },
            placeholder = { Text("0") },
            textStyle = OguriTheme.typography.cardTitle,
            visualTransformation = LedgerAmountGrouping,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (amountScale == 0) KeyboardType.Number else KeyboardType.Decimal,
                imeAction = ImeAction.Done,
            ),
            trailingIcon = {
                TravelTextButton(onClick = onCurrency, enabled = enabled) {
                    Text(stringResource(Res.string.ledger_currency_choice, ledgerCurrencyName(draft.currency), draft.currency))
                }
            },
        )
        when {
            editor.rateFailed -> Row(verticalAlignment = Alignment.CenterVertically) {
                LedgerMuted(stringResource(Res.string.ledger_rate_failed), Modifier.weight(1f))
                TravelTextButton(onClick = onRateRetry, enabled = enabled) { Text(stringResource(Res.string.travel_retry)) }
            }
            editor.rateLoading -> SkeletonBox(
                Modifier.width(120.dp).height(14.dp).travelLoadingSemantics(),
                RoundedCornerShape(4.dp),
            )
            draft.currency != "KRW" -> {
                val estimate = draft.estimateKrw(editor.rate)
                val rate = editor.rate
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (estimate != null) LedgerMuted(stringResource(Res.string.ledger_approx, ledgerWon(estimate)))
                    if (rate != null) LedgerMuted(displayRate(rate))
                }
            }
        }
    }
}

@Composable
private fun displayRate(rate: TravelLedgerRate): String {
    val labelUnit = when (rate.currencyCode) {
        "VND" -> 1_000
        "JPY", "IDR" -> 100
        else -> 1
    }
    val amount = (rate.krwPerMajorUnit.toDoubleOrNull() ?: 0.0) * labelUnit
    val label = stringResource(Res.string.ledger_foreign_amount, groupedLedgerNumber(labelUnit.toString()), ledgerCurrencyName(rate.currencyCode))
    return stringResource(Res.string.ledger_rate, label, ledgerWon(amount.roundToLong()))
}

@Composable
private fun CurrencyPicker(editor: ExpenseEditor, choose: (String?) -> Unit) {
    LedgerSheet(stringResource(Res.string.ledger_currency), onClose = { choose(null) }, expanded = false) {
        LazyColumn(Modifier.heightIn(max = 400.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
            items((LEDGER_CURRENCIES + editor.draft.currency).distinct(), key = { it }) { code ->
                val selected = code == editor.draft.currency
                LedgerPickerRow(stringResource(Res.string.ledger_currency_choice, ledgerCurrencyName(code), code), selected, onClick = { choose(code) }) {
                    editor.rate?.takeIf { selected && it.currencyCode != "KRW" }?.let { LedgerMuted(displayRate(it)) }
                }
            }
        }
    }
}

@Composable
private fun ExpenseDatePicker(ledger: TravelLedger, selected: TravelLedgerDay, onClose: () -> Unit, choose: (TravelLedgerDay) -> Unit) {
    LedgerSheet(stringResource(Res.string.ledger_date), onClose, expanded = false) {
        LazyColumn(Modifier.heightIn(max = 420.dp).padding(horizontal = 12.dp)) {
            items(ledger.filterDays().filter { it.kind != TravelLedgerDayKind.AFTER_TRIP }, key = { it.date.orEmpty() }) { day ->
                LedgerPickerRow(ledgerDayLabel(day), selected == day, onClick = { choose(day) })
            }
        }
    }
}

@Composable
private fun LedgerPickerRow(
    title: String?,
    selected: Boolean,
    onClick: () -> Unit,
    leading: @Composable RowScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = OguriTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.mintContainer else colors.backgroundSecondary)
            .noRippleClickable(onClick = onClick, enabled = title != null).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        leading()
        Box(Modifier.weight(1f)) {
            if (title == null) {
                SkeletonBox(
                    Modifier.width(120.dp).height(18.dp).travelLoadingSemantics(),
                    RoundedCornerShape(4.dp),
                )
            } else {
                Text(title, style = OguriTheme.typography.bodyMedium)
            }
        }
        trailing()
        if (selected) Icon(painterResource(Res.drawable.ic_travel_check), null, Modifier.size(16.dp), tint = colors.success)
    }
}

@Composable
private fun ItineraryExpensePicker(
    state: LedgerItinerary,
    selected: String?,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onSelect: (TravelVisit, String?) -> Unit,
) {
    val plan = state.plan
    when {
        plan == null && state.loading -> TravelSearchResultsSkeleton()
        state.failed -> TravelLoadFailure(TravelPlanFailure.CONNECTION, onRetry)
        plan == null || plan.visits.isEmpty() -> Column(
            Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(Res.string.ledger_no_places), style = OguriTheme.typography.cardTitle)
            TravelOutlineButton(onClick = onClose) { Text(stringResource(Res.string.ledger_direct_input)) }
        }
        else -> {
            val groups = remember(plan.visits) { plan.visits.groupBy { it.dayNumber }.toSortedDayGroups() }
            val scene = remember(plan, state.places) { travelOverviewScene(plan.visits, state.places, null) }
            var mapFailed by remember(scene) { mutableStateOf(false) }
            val mapVisible = !state.loading && scene.markers.isNotEmpty() && !mapFailed
            val visitsById = remember(plan) { plan.visits.associateBy { it.id } }
            val visitNames = remember(plan.visits, state.places) {
                plan.visits.associate { visit ->
                    visit.id to (visit.details.name ?: state.places[visit.details.googlePlaceId]?.name)
                }
            }
            val missingNames = plan.visits.any { it.details.googlePlaceId != null && visitNames[it.id] == null }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    LedgerMuted(stringResource(Res.string.ledger_places, plan.visits.size), Modifier.padding(bottom = 8.dp))
                    if (!state.loading && missingNames) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LedgerMuted(stringResource(Res.string.ledger_place_names_unavailable), Modifier.weight(1f))
                            TravelTextButton(onClick = onRetry) { Text(stringResource(Res.string.travel_retry)) }
                        }
                    }
                    if (mapVisible) {
                        PlatformTravelMap(
                            scene = scene, viewportRequest = 1, focusedVisitId = selected,
                            onMarkerClick = { id -> visitsById[id]?.let { onSelect(it, visitNames[id]) } },
                            onUnavailable = { mapFailed = true },
                            modifier = Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            groups.forEach { (day, _) ->
                                if (day > 0) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(8.dp).background(travelDayMarkerColors(day).fill, RoundedCornerShape(50)))
                                        LedgerMuted(stringResource(Res.string.travel_day_number, day))
                                    }
                                }
                            }
                        }
                    }
                }
                groups.forEach { (day, visits) ->
                    item(key = "day-$day") {
                        val label = if (day in 1..plan.summary.details.dates.dayCount) {
                            ledgerDayLabel(TravelLedgerDay(TravelLedgerDayKind.TRIP_DAY, plan.summary.details.dates.dateOn(day).toString(), day))
                        } else stringResource(Res.string.ledger_date_unassigned)
                        Text(label, Modifier.padding(vertical = 8.dp), style = OguriTheme.typography.cardSubtitle)
                    }
                    itemsIndexed(visits, key = { _, visit -> visit.id }) { index, visit ->
                        val name = visitNames[visit.id]
                        val loadingName = state.loading && name == null && visit.details.googlePlaceId != null
                        val label = if (loadingName) null else name ?: stringResource(Res.string.travel_visit_fallback, index + 1)
                        LedgerPickerRow(label, selected == visit.id, { onSelect(visit, name) }, leading = {
                            TravelVisitNumber((index + 1).toString(), travelDayMarkerColors(day))
                        }) {
                            visit.details.category?.let { LedgerMuted(stringResource(it.label())) }
                        }
                    }
                }
                val attributions = state.places.values.flatMap { it.attributions }
                if (attributions.isNotEmpty() || state.places.isNotEmpty() && !mapVisible) {
                    item { GooglePlacesAttribution(attributions, includeGoogleBranding = !mapVisible) }
                }
            }
        }
    }
}

private fun Map<Int, List<TravelVisit>>.toSortedDayGroups(): List<Map.Entry<Int, List<TravelVisit>>> =
    entries.sortedBy { if (it.key == TravelPlan.UNASSIGNED_DAY) Int.MAX_VALUE else it.key }
