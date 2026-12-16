package com.bigong.oguri.feature.travelplanner.ui.ledger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.bigong.oguri.core.designsystem.OguriTheme
import com.bigong.oguri.core.platform.PlatformBackHandler
import com.bigong.oguri.core.ui.component.ConfirmAlertDialog
import com.bigong.oguri.core.util.extension.dismissKeyboardOnOutsideTouch
import com.bigong.oguri.domain.model.TravelExpenseCategory
import com.bigong.oguri.domain.model.TravelLedger
import com.bigong.oguri.domain.model.TravelLedgerDay
import com.bigong.oguri.domain.model.TravelLedgerDayKind
import com.bigong.oguri.domain.model.TravelLedgerRate
import com.bigong.oguri.domain.model.TravelLedgerTransfer
import com.bigong.oguri.domain.model.TravelVisitCategory
import com.bigong.oguri.feature.travelplanner.ui.component.TravelIconButton
import com.bigong.oguri.feature.travelplanner.ui.component.TravelSheetHandle
import com.bigong.oguri.feature.travelplanner.ui.component.TravelSheetScrim
import com.bigong.oguri.feature.travelplanner.ui.component.label
import com.bigong.oguri.feature.travelplanner.ui.component.travelTextStyle
import com.bigong.oguri.feature.travelplanner.ui.ledger.model.minorFromStringAsMajor
import com.bigong.oguri.feature.travelplanner.ui.travelMonthDay
import kotlinx.datetime.LocalDate
import oguri.composeapp.generated.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal fun groupedLedgerNumber(value: String): String {
    val integer = value.substringBefore('.')
    val fraction = value.substringAfter('.', "")
    val grouped = integer.reversed().chunked(3).joinToString(",").reversed()
    return if ('.' in value) "$grouped.$fraction" else grouped
}

@Composable
internal fun ledgerWon(amount: Long): String = stringResource(Res.string.ledger_won, groupedLedgerNumber(amount.toString()))

@Composable
internal fun ledgerForeign(amount: Long, rate: TravelLedgerRate): String =
    stringResource(
        Res.string.ledger_foreign_amount,
        groupedLedgerNumber(minorFromStringAsMajor(amount, rate.minorUnitScale)),
        ledgerCurrencyName(rate.currencyCode),
    )

@Composable
internal fun ledgerDayLabel(day: TravelLedgerDay, short: Boolean = false): String {
    val date = day.date?.let(LocalDate::parse)
    return when (day.kind) {
        TravelLedgerDayKind.BEFORE_TRIP -> stringResource(Res.string.ledger_before)
        TravelLedgerDayKind.AFTER_TRIP -> stringResource(Res.string.ledger_after, date?.let { travelMonthDay(it) }.orEmpty())
        TravelLedgerDayKind.TRIP_DAY -> {
            val ordinal = stringResource(Res.string.travel_day_number, day.dayNumber ?: 1)
            if (short || date == null) ordinal else stringResource(Res.string.ledger_day, ordinal, travelMonthDay(date))
        }
    }
}

@Composable
internal fun ledgerPerson(ledger: TravelLedger, memberId: String): String {
    if (memberId == ledger.currentMemberId) return stringResource(Res.string.ledger_mine)
    val member = ledger.member(memberId)
    return member?.nickname?.takeIf { it.isNotBlank() } ?: stringResource(
        if (member?.active == true) Res.string.ledger_member else Res.string.ledger_former_member,
    )
}

@Composable
internal fun ledgerTransferLabel(ledger: TravelLedger, transfer: TravelLedgerTransfer): String =
    stringResource(
        Res.string.ledger_transfer,
        ledgerPerson(ledger, transfer.payerId),
        ledgerPerson(ledger, transfer.recipientId),
        ledgerWon(transfer.amountKrw),
    )

internal fun TravelExpenseCategory.label() = TravelVisitCategory.valueOf(name).label()

internal fun TravelExpenseCategory.icon(): DrawableResource = when (this) {
    TravelExpenseCategory.RESTAURANT -> Res.drawable.ic_ledger_restaurant
    TravelExpenseCategory.CAFE -> Res.drawable.ic_ledger_cafe
    TravelExpenseCategory.SIGHTSEEING -> Res.drawable.ic_ledger_sightseeing
    TravelExpenseCategory.LODGING -> Res.drawable.ic_ledger_lodging
    TravelExpenseCategory.TRANSPORT -> Res.drawable.ic_ledger_transport
    TravelExpenseCategory.SHOPPING -> Res.drawable.ic_ledger_shopping
    TravelExpenseCategory.OTHER -> Res.drawable.ic_ledger_other
}

@Composable
internal fun LedgerCard(
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(6.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = OguriTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier.background(if (emphasized) colors.mintContainer else colors.surfaceCard, shape)
            .border(1.dp, if (emphasized) colors.mint.copy(alpha = 0.35f) else colors.borderSubtle, shape)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

@Composable
internal fun LedgerAmount(amount: Long, modifier: Modifier = Modifier) {
    Text(ledgerWon(amount), modifier, style = travelTextStyle(28, 34, FontWeight.Bold), color = OguriTheme.colors.textPrimary)
}

@Composable
internal fun LedgerMuted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = OguriTheme.typography.caption, color = OguriTheme.colors.textTertiary)
}

@Composable
internal fun LedgerProgress(fraction: Float, exceeded: Boolean, modifier: Modifier = Modifier) {
    val colors = OguriTheme.colors
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.height(8.dp),
        color = if (exceeded) colors.orange else colors.mint,
        trackColor = colors.borderSubtle,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LedgerSheet(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
    canSwipeClose: Boolean = true,
    busy: Boolean = false,
    containsInput: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val allowHide by rememberUpdatedState(canSwipeClose && !busy)
    val dismiss by rememberUpdatedState(onClose)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || allowHide })
    ModalBottomSheet(
        onDismissRequest = { if (!busy) dismiss() },
        sheetState = sheet,
        containerColor = OguriTheme.colors.backgroundSecondary,
        contentColor = OguriTheme.colors.textPrimary,
        dragHandle = { TravelSheetHandle() },
        scrimColor = TravelSheetScrim,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
    ) {
        PlatformBackHandler(enabled = true) { if (!busy) dismiss() }
        val editingWithKeyboard = containsInput && ledgerKeyboardVisible()
        // Material3 already measures the sheet above the keyboard.
        val height = when {
            !expanded -> Modifier
            editingWithKeyboard -> Modifier.heightIn(min = 320.dp).fillMaxHeight(0.76f)
            else -> Modifier.fillMaxHeight(0.92f)
        }
        val sheetModifier = modifier.fillMaxWidth().then(height)
        Column(if (containsInput) sheetModifier.dismissKeyboardOnOutsideTouch() else sheetModifier) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, Modifier.weight(1f), style = OguriTheme.typography.cardTitle)
                TravelIconButton(onClick = onClose, enabled = !busy) {
                    Icon(painterResource(Res.drawable.ic_travel_close), stringResource(Res.string.travel_search_close), Modifier.size(22.dp))
                }
            }
            content()
        }
    }
}

@Composable
internal fun ledgerKeyboardVisible(): Boolean =
    WindowInsets.ime.exclude(WindowInsets.navigationBars).getBottom(LocalDensity.current) > 0

@Composable
internal fun LedgerConfirm(
    title: String,
    message: String,
    confirm: String,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    primaryFirst: Boolean = false,
    destructive: Boolean = false,
) {
    val colors = OguriTheme.colors
    ConfirmAlertDialog(
        iconResource = if (destructive) Res.drawable.ic_alert else Res.drawable.ic_info,
        titleText = title,
        messageText = message,
        confirmButtonText = confirm,
        cancelButtonText = stringResource(if (primaryFirst) Res.string.travel_search_close else Res.string.travel_cancel),
        onDismissRequest = onClose,
        onConfirmClick = onConfirm,
        onCancelClick = onClose,
        iconTint = if (destructive) colors.orange else colors.mint,
        messageColor = if (destructive) colors.orange else colors.textSecondary,
        primaryFirst = primaryFirst,
    )
}

internal fun Modifier.ledgerDescription(label: String): Modifier =
    semantics { contentDescription = label }

internal val LedgerAmountGrouping: VisualTransformation = VisualTransformation { text ->
    val formatted = groupedLedgerNumber(text.text)
    TransformedText(
        AnnotatedString(formatted),
        object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                var source = 0
                var target = 0
                while (target < formatted.length && source < offset) {
                    if (formatted[target] != ',') source++
                    target++
                }
                return target
            }

            override fun transformedToOriginal(offset: Int): Int =
                formatted.take(offset).count { it != ',' }
        },
    )
}

@Composable
internal fun ledgerCurrencyName(code: String): String = when (code) {
    "KRW" -> stringResource(Res.string.ledger_currency_krw)
    "USD" -> stringResource(Res.string.ledger_currency_usd)
    "VND" -> stringResource(Res.string.ledger_currency_vnd)
    "JPY" -> stringResource(Res.string.ledger_currency_jpy)
    "EUR" -> stringResource(Res.string.ledger_currency_eur)
    "THB" -> stringResource(Res.string.ledger_currency_thb)
    "TWD" -> stringResource(Res.string.ledger_currency_twd)
    "CNY" -> stringResource(Res.string.ledger_currency_cny)
    "PHP" -> stringResource(Res.string.ledger_currency_php)
    "SGD" -> stringResource(Res.string.ledger_currency_sgd)
    "IDR" -> stringResource(Res.string.ledger_currency_idr)
    "HKD" -> stringResource(Res.string.ledger_currency_hkd)
    "GBP" -> stringResource(Res.string.ledger_currency_gbp)
    "AUD" -> stringResource(Res.string.ledger_currency_aud)
    "CAD" -> stringResource(Res.string.ledger_currency_cad)
    else -> code
}
