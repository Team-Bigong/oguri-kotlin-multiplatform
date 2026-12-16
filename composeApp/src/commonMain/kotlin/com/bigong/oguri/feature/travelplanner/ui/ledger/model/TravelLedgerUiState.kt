package com.bigong.oguri.feature.travelplanner.ui.ledger.model

import com.bigong.oguri.domain.model.TravelExpense
import com.bigong.oguri.domain.model.TravelExpenseCategory
import com.bigong.oguri.domain.model.TravelExpenseInput
import com.bigong.oguri.domain.model.TravelLedger
import com.bigong.oguri.domain.model.TravelLedgerChange
import com.bigong.oguri.domain.model.TravelLedgerCommand
import com.bigong.oguri.domain.model.TravelLedgerDay
import com.bigong.oguri.domain.model.TravelLedgerDayKind
import com.bigong.oguri.domain.model.TravelLedgerFailure
import com.bigong.oguri.domain.model.TravelLedgerRate
import com.bigong.oguri.domain.model.TravelPlace
import com.bigong.oguri.domain.model.TravelPlan
import kotlinx.datetime.LocalDate
import kotlin.math.roundToLong

internal data class TravelLedgerUiState(
    val ledger: TravelLedger? = null,
    val loading: Boolean = true,
    val failure: TravelLedgerFailure? = null,
    val offline: Boolean = false,
    val saving: Boolean = false,
    val editor: ExpenseEditor? = null,
    val pending: TravelLedgerCommand? = null,
    val failedBudgetChange: TravelLedgerChange? = null,
    val undo: List<ExpenseUndo> = emptyList(),
    val itinerary: LedgerItinerary = LedgerItinerary(),
) {
    val canWrite: Boolean get() = ledger != null && !offline && !saving && pending == null
}

internal data class LedgerItinerary(
    val plan: TravelPlan? = null,
    val places: Map<String, TravelPlace> = emptyMap(),
    val loading: Boolean = false,
    val failed: Boolean = false,
)

internal data class ExpenseUndo(
    val expense: TravelExpense,
    val removedIndex: Int,
    val deletionRequestId: String,
)

internal data class ExpenseDraft(
    val description: String,
    val category: TravelExpenseCategory?,
    val date: String?,
    val visitId: String?,
    val payer: String,
    val participants: Set<String>,
    val included: Boolean,
    val currency: String,
    val amount: String,
) {
    fun input(rate: TravelLedgerRate?): TravelExpenseInput? {
        val selectedRate = rate?.takeIf { it.currencyCode == currency } ?: return null
        val minor = amount.toMinorUnits(selectedRate.minorUnitScale)?.takeIf { it in 1..MAX_LEDGER_AMOUNT } ?: return null
        if (description.isBlank() || participants.isEmpty() || category == null) return null
        return TravelExpenseInput(description.trim(), category, date, visitId, payer, participants.sorted(), included, currency, minor)
    }

    fun estimateKrw(rate: TravelLedgerRate?): Long? {
        val selectedRate = rate?.takeIf { it.currencyCode == currency } ?: return null
        val minor = amount.toMinorUnits(selectedRate.minorUnitScale) ?: return null
        val won = minorFromStringAsMajor(minor, selectedRate.minorUnitScale).toDoubleOrNull()
            ?.times(selectedRate.krwPerMajorUnit.toDoubleOrNull() ?: return null) ?: return null
        return won.takeIf { it.isFinite() && it >= 0 && it <= MAX_LEDGER_AMOUNT.toDouble() }?.roundToLong()
    }

    companion object {
        fun from(expense: TravelExpense): ExpenseDraft = ExpenseDraft(
            expense.description, expense.category, expense.date, expense.visitId, expense.payerId, expense.participantIds.toSet(),
            expense.includedInBudget, expense.rate.currencyCode, minorFromStringAsMajor(expense.amountMinor, expense.rate.minorUnitScale),
        )
    }
}

internal data class ExpenseEditor(
    val original: ExpenseDraft,
    val draft: ExpenseDraft,
    val base: TravelExpense? = null,
    val rate: TravelLedgerRate? = null,
    val rateLoading: Boolean = false,
    val rateFailed: Boolean = false,
    val failure: TravelLedgerFailure? = null,
    val deleteFailed: Boolean = false,
    val conflict: TravelExpense? = null,
) {
    val needsCategory: Boolean
        get() = draft.category == null && draft.description.isNotBlank() && draft.amount.isNotEmpty()
    val dirty: Boolean get() = draft != original
    val canSave: Boolean get() = !rateLoading && !rateFailed && draft.input(rate) != null
}

internal enum class LedgerNotice {
    ADDED, EDITED, DELETED, REMOVED_ELSEWHERE, UNDONE, BUDGET_OVER, BUDGET_SAVED, BUDGET_REMOVED,
    SETTLEMENT_COMPLETED, SETTLEMENT_CANCELLED, CONFLICT, UNDO_EXPIRED, FAILED,
}

internal const val MAX_LEDGER_AMOUNT: Long = 1_000_000_000_000_000
private const val MAX_LEDGER_AMOUNT_INPUT: Int = 20
internal val WON_LEDGER_RATE: TravelLedgerRate = TravelLedgerRate("KRW", 0, "1")
internal val LEDGER_CURRENCIES: List<String> = listOf("KRW", "USD", "VND", "JPY", "EUR", "THB", "TWD", "CNY", "PHP", "SGD", "IDR", "HKD", "GBP", "AUD", "CAD")

/** Deletions always pass so an amount can be corrected after switching to a currency with fewer decimals. */
internal fun acceptsLedgerAmount(value: String, previous: String, scale: Int?): Boolean {
    if (value.length > MAX_LEDGER_AMOUNT_INPUT || value.count { it == '.' } > 1 || value.any { it !in '0'..'9' && it != '.' }) return false
    if (scale == null || value.length < previous.length) return true
    return if (scale == 0) '.' !in value else value.substringAfter('.', "").length <= scale
}

internal fun String.toMinorUnits(scale: Int): Long? {
    if (scale !in 0..4 || isEmpty()) return null
    val pieces = split('.', limit = 3)
    if (pieces.size > 2) return null
    val whole = pieces[0]
    val fractional = pieces.getOrElse(1) { "" }
    if (fractional.length > scale || (scale == 0 && pieces.size != 1)) return null
    return (whole + fractional.padEnd(scale, '0')).toLongOrNull()
}

internal fun minorFromStringAsMajor(amountMinor: Long, scale: Int): String {
    if (scale == 0) return amountMinor.toString()
    val digits = amountMinor.toString().padStart(scale + 1, '0')
    return digits.dropLast(scale) + "." + digits.takeLast(scale)
}

internal fun TravelLedger.filterDays(): List<TravelLedgerDay> =
    listOf(TravelLedgerDay(TravelLedgerDayKind.BEFORE_TRIP)) +
        allStatistics.days.map { it.day }.filter { it.kind != TravelLedgerDayKind.BEFORE_TRIP }

internal fun TravelLedger.dayOf(date: String?): TravelLedgerDay =
    filterDays().firstOrNull { it.date == date }
        ?: if (date != null && LocalDate.parse(date) > dates.endInclusive) {
            TravelLedgerDay(TravelLedgerDayKind.AFTER_TRIP, date)
        } else {
            TravelLedgerDay(TravelLedgerDayKind.BEFORE_TRIP)
        }
