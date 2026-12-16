package com.bigong.oguri.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Currency
import java.util.UUID

enum class TravelExpenseCategory {
    RESTAURANT,
    CAFE,
    SIGHTSEEING,
    LODGING,
    TRANSPORT,
    SHOPPING,
    OTHER,
}

data class TravelLedgerCurrency(val code: String, val minorUnitScale: Int) {
    companion object {
        fun parse(code: String): TravelLedgerCurrency {
            val currency = Currency.getInstance(if (code == "CNH") "CNY" else code)
            require(currency.defaultFractionDigits >= 0)
            return TravelLedgerCurrency(currency.currencyCode, currency.defaultFractionDigits)
        }
    }
}

data class TravelLedgerRate(
    val currency: TravelLedgerCurrency,
    val krwPerMajorUnit: BigDecimal,
    val asOf: OffsetDateTime?,
) {
    fun convertToWon(amountMinor: Long): Long {
        require(amountMinor in 1..MAX_LEDGER_AMOUNT)
        val won =
            BigDecimal.valueOf(amountMinor, currency.minorUnitScale)
                .multiply(krwPerMajorUnit)
                .setScale(0, RoundingMode.HALF_UP)
        require(won <= BigDecimal.valueOf(MAX_LEDGER_AMOUNT))
        return won.longValueExact()
    }
}

data class TravelExpenseDetails(
    val description: String,
    val category: TravelExpenseCategory,
    val date: LocalDate?,
    val visitId: UUID?,
    val payerId: String,
    val participantIds: List<String>,
    val includedInBudget: Boolean,
    val amountMinor: Long,
) {
    init {
        require(description.isNotBlank() && description.length <= MAX_DESCRIPTION_LENGTH)
        require(participantIds.isNotEmpty() && participantIds.distinct().size == participantIds.size)
        require(amountMinor in 1..MAX_LEDGER_AMOUNT)
    }

    fun requireEligibleMembers(activeMembers: Set<String>, previous: TravelExpenseDetails?) {
        val retainedPayer = previous?.payerId == payerId
        val retainedParticipants = previous?.participantIds.orEmpty().toSet()
        require(retainedPayer || payerId in activeMembers)
        require(participantIds.all { it in activeMembers || it in retainedParticipants })
    }

    companion object {
        private const val MAX_DESCRIPTION_LENGTH: Int = 150
    }
}

data class TravelLedgerExpense(
    val id: UUID,
    val revision: Long,
    val details: TravelExpenseDetails,
    val rate: TravelLedgerRate,
    val amountKrw: Long,
    val deletedAt: OffsetDateTime?,
    val deleteRequestId: UUID?,
) {
    fun requireEditable(expectedRevision: Long) {
        if (deletedAt != null) throw TravelPlanConflict("LEDGER_EXPENSE_DELETED")
        if (revision != expectedRevision) throw TravelPlanConflict("LEDGER_EXPENSE_CHANGED")
    }
}

internal const val MAX_LEDGER_AMOUNT: Long = 1_000_000_000_000_000
