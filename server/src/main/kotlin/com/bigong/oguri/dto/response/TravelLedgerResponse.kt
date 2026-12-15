package com.bigong.oguri.dto.response

import com.bigong.oguri.domain.TravelExpenseCategory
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
)

data class TravelLedgerMemberResponse(val id: String, val nickname: String?, val active: Boolean)

data class TravelExpenseResponse(
    val id: UUID,
    val revision: Long,
    val description: String,
    val category: TravelExpenseCategory,
    val date: LocalDate?,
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
)

data class TravelLedgerErrorResponse(val code: String, val ledger: TravelLedgerResponse? = null)
