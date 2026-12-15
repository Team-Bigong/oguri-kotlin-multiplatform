package com.bigong.oguri.dto.request

import com.bigong.oguri.domain.TravelExpenseCategory
import java.time.LocalDate
import java.util.UUID

data class TravelExpenseInput(
    val description: String,
    val category: TravelExpenseCategory,
    val date: LocalDate?,
    val visitId: UUID?,
    val payerId: String,
    val participantIds: List<String>,
    val includedInBudget: Boolean = true,
    val currencyCode: String,
    val amountMinor: Long,
)

data class CreateTravelExpenseRequest(val requestId: UUID, val expense: TravelExpenseInput)

data class UpdateTravelExpenseRequest(val requestId: UUID, val expectedRevision: Long, val expense: TravelExpenseInput)

data class DeleteTravelExpenseRequest(val requestId: UUID, val expectedRevision: Long)

data class RestoreTravelExpenseRequest(val requestId: UUID, val deleteRequestId: UUID)
