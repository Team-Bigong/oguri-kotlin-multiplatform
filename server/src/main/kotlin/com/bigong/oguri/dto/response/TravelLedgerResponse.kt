package com.bigong.oguri.dto.response

import com.bigong.oguri.domain.TravelExpenseCategory
import com.bigong.oguri.domain.TravelLedgerDayKind
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

data class TravelLedgerResponse(
    val revision: Long,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val timeZone: String,
    val currentMemberId: String,
    val members: List<TravelLedgerMemberResponse>,
    val expenses: List<TravelExpenseResponse>,
    val totalSpentKrw: Long,
    val budget: TravelLedgerBudgetResponse,
    val allStatistics: TravelLedgerStatisticsResponse,
    val tripStatistics: TravelLedgerStatisticsResponse,
    val settlement: TravelLedgerSettlementResponse,
)

data class TravelLedgerMemberResponse(val id: String, val nickname: String?, val active: Boolean)

data class TravelExpenseResponse(
    val id: UUID,
    val revision: Long,
    val description: String,
    val category: TravelExpenseCategory,
    val date: LocalDate?,
    val day: TravelLedgerDayResponse,
    val visitId: UUID?,
    val payerId: String,
    val participantIds: List<String>,
    val includedInBudget: Boolean,
    val amountMinor: Long,
    val rate: TravelLedgerRateResponse,
    val amountKrw: Long,
)

data class TravelLedgerRateResponse(
    val currencyCode: String,
    val minorUnitScale: Int,
    val krwPerMajorUnit: String,
    val asOf: OffsetDateTime?,
)

data class TravelLedgerMutationResponse(
    val ledger: TravelLedgerResponse,
    val affectedId: UUID?,
    val replayed: Boolean,
    val budgetExceeded: Boolean,
)

data class TravelLedgerErrorResponse(val code: String, val ledger: TravelLedgerResponse? = null)

data class TravelLedgerBudgetResponse(
    val limitKrw: Long?,
    val includedSpentKrw: Long,
    val remainingKrw: Long?,
    val exceededKrw: Long,
    val perMemberKrw: Long?,
)

data class TravelLedgerStatisticsResponse(
    val totalKrw: Long,
    val averagePerRecordedDayKrw: Long,
    val recordedDayCount: Int,
    val categories: List<TravelLedgerCategoryTotalResponse>,
    val days: List<TravelLedgerDayTotalResponse>,
)

data class TravelLedgerDayResponse(val kind: TravelLedgerDayKind, val date: LocalDate?, val dayNumber: Int?)
data class TravelLedgerDayTotalResponse(val day: TravelLedgerDayResponse, val amountKrw: Long, val expenseCount: Int)
data class TravelLedgerCategoryTotalResponse(val category: TravelExpenseCategory, val amountKrw: Long, val percent: Int)

data class TravelLedgerSettlementResponse(
    val sharedSpentKrw: Long,
    val equalShareKrw: Long?,
    val memberBalances: List<TravelLedgerMemberBalanceResponse>,
    val outstandingTransfers: List<TravelLedgerTransferResponse>,
    val completedTransfers: List<TravelLedgerCompletedTransferResponse>,
)

data class TravelLedgerMemberBalanceResponse(val memberId: String, val paidKrw: Long, val shareKrw: Long, val outstandingKrw: Long)

data class TravelLedgerTransferResponse(val payerId: String, val recipientId: String, val amountKrw: Long)

data class TravelLedgerCompletedTransferResponse(
    val id: UUID,
    val transfer: TravelLedgerTransferResponse,
    val completedAt: OffsetDateTime,
)

data class TravelLedgerLeavePreviewResponse(val revision: Long, val receivableKrw: Long, val payableKrw: Long)
