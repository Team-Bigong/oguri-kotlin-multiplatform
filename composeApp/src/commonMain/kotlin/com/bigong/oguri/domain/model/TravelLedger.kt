package com.bigong.oguri.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
internal enum class TravelExpenseCategory {
    RESTAURANT, CAFE, SIGHTSEEING, LODGING, TRANSPORT, SHOPPING, OTHER;

    companion object {
        fun fromVisit(category: TravelVisitCategory?): TravelExpenseCategory? = when (category) {
            null -> null
            TravelVisitCategory.FLIGHT -> TRANSPORT
            else -> valueOf(category.name)
        }
    }
}

@Serializable
internal enum class TravelLedgerDayKind { BEFORE_TRIP, TRIP_DAY, AFTER_TRIP }

@Serializable
internal data class TravelLedger(
    val revision: Long,
    val startDate: String,
    val endDate: String,
    val timeZone: String,
    val currentMemberId: String,
    val members: List<TravelLedgerMember>,
    val expenses: List<TravelExpense>,
    val totalSpentKrw: Long,
    val budget: TravelLedgerBudget,
    val allStatistics: TravelLedgerStatistics,
    val tripStatistics: TravelLedgerStatistics,
    val settlement: TravelLedgerSettlement,
) {
    val dates: TravelDates get() = TravelDates(LocalDate.parse(startDate), LocalDate.parse(endDate))
    val activeMembers: List<TravelLedgerMember> get() = members.filter { it.active }

    fun member(id: String): TravelLedgerMember? = members.firstOrNull { it.id == id }
}

@Serializable
internal data class TravelLedgerMember(val id: String, val nickname: String? = null, val active: Boolean)

@Serializable
internal data class TravelExpense(
    val id: String,
    val revision: Long,
    val description: String,
    val category: TravelExpenseCategory,
    val date: String? = null,
    val day: TravelLedgerDay,
    val visitId: String? = null,
    val payerId: String,
    val participantIds: List<String>,
    val includedInBudget: Boolean,
    val amountMinor: Long,
    val rate: TravelLedgerRate,
    val amountKrw: Long,
) {
    fun toInput(): TravelExpenseInput = TravelExpenseInput(
        description, category, date, visitId, payerId, participantIds, includedInBudget, rate.currencyCode, amountMinor,
    )
}

@Serializable
internal data class TravelLedgerRate(
    val currencyCode: String,
    val minorUnitScale: Int,
    val krwPerMajorUnit: String,
    val asOf: String? = null,
)

@Serializable
internal data class TravelLedgerMutation(
    val ledger: TravelLedger,
    val affectedId: String? = null,
    val replayed: Boolean,
    val budgetExceeded: Boolean,
)

@Serializable
internal data class TravelLedgerBudget(
    val limitKrw: Long? = null,
    val includedSpentKrw: Long,
    val remainingKrw: Long? = null,
    val exceededKrw: Long,
    val perMemberKrw: Long? = null,
)

@Serializable
internal data class TravelLedgerStatistics(
    val totalKrw: Long,
    val averagePerRecordedDayKrw: Long,
    val recordedDayCount: Int,
    val categories: List<TravelLedgerCategoryTotal>,
    val days: List<TravelLedgerDayTotal>,
)

@Serializable
internal data class TravelLedgerDay(val kind: TravelLedgerDayKind, val date: String? = null, val dayNumber: Int? = null)
@Serializable
internal data class TravelLedgerDayTotal(val day: TravelLedgerDay, val amountKrw: Long, val expenseCount: Int)
@Serializable
internal data class TravelLedgerCategoryTotal(val category: TravelExpenseCategory, val amountKrw: Long, val percent: Int)

@Serializable
internal data class TravelLedgerSettlement(
    val sharedSpentKrw: Long,
    val equalShareKrw: Long? = null,
    val memberBalances: List<TravelLedgerMemberBalance>,
    val outstandingTransfers: List<TravelLedgerTransfer>,
    val completedTransfers: List<TravelLedgerCompletedTransfer>,
)

@Serializable
internal data class TravelLedgerMemberBalance(val memberId: String, val paidKrw: Long, val shareKrw: Long, val outstandingKrw: Long)

@Serializable
internal data class TravelLedgerTransfer(val payerId: String, val recipientId: String, val amountKrw: Long) {
    fun involves(memberId: String): Boolean = memberId == payerId || memberId == recipientId
}

@Serializable
internal data class TravelLedgerCompletedTransfer(
    val id: String,
    val transfer: TravelLedgerTransfer,
    val completedAt: String,
)

@Serializable
internal data class TravelLedgerLeavePreview(val revision: Long, val receivableKrw: Long, val payableKrw: Long)

@Serializable
internal data class TravelExpenseInput(
    val description: String,
    val category: TravelExpenseCategory,
    val date: String?,
    val visitId: String?,
    val payerId: String,
    val participantIds: List<String>,
    val includedInBudget: Boolean,
    val currencyCode: String,
    val amountMinor: Long,
)

@Serializable
internal sealed interface TravelLedgerChange {
    @Serializable data class Add(val expense: TravelExpenseInput) : TravelLedgerChange
    @Serializable data class Edit(val id: String, val revision: Long, val expense: TravelExpenseInput) : TravelLedgerChange
    @Serializable data class Delete(val id: String, val revision: Long) : TravelLedgerChange
    @Serializable data class Restore(val id: String, val deleteRequestId: String) : TravelLedgerChange
    @Serializable data class SetBudget(val revision: Long, val amountKrw: Long) : TravelLedgerChange
    @Serializable data class RemoveBudget(val revision: Long) : TravelLedgerChange
    @Serializable data class Complete(val revision: Long, val transfer: TravelLedgerTransfer) : TravelLedgerChange
    @Serializable data class Cancel(val revision: Long, val settlementId: String) : TravelLedgerChange
}

@Serializable
internal data class TravelLedgerCommand(val id: String, val change: TravelLedgerChange)

internal enum class TravelLedgerFailure {
    CONNECTION, UNAVAILABLE, INVALID, RATE_UNAVAILABLE, CONFLICT, EXPENSE_DELETED, UNDO_UNAVAILABLE,
}

internal class TravelLedgerException(
    val failure: TravelLedgerFailure,
    val latest: TravelLedger? = null,
    cause: Throwable? = null,
) : Exception(cause)
