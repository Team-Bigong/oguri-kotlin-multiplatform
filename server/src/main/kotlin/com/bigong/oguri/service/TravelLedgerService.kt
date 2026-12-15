package com.bigong.oguri.service

import com.bigong.oguri.domain.MAX_LEDGER_AMOUNT
import com.bigong.oguri.domain.TravelExpenseDetails
import com.bigong.oguri.domain.TravelLedgerCurrency
import com.bigong.oguri.domain.TravelLedgerDay
import com.bigong.oguri.domain.TravelLedgerExpense
import com.bigong.oguri.domain.TravelLedgerRate
import com.bigong.oguri.domain.TravelLedgerSettlement
import com.bigong.oguri.domain.TravelLedgerStatistics
import com.bigong.oguri.domain.TravelLedgerTransfer
import com.bigong.oguri.domain.TravelPlan
import com.bigong.oguri.domain.TravelPlanConflict
import com.bigong.oguri.dto.request.CancelTravelSettlementRequest
import com.bigong.oguri.dto.request.CompleteTravelSettlementRequest
import com.bigong.oguri.dto.request.CreateTravelExpenseRequest
import com.bigong.oguri.dto.request.DeleteTravelExpenseRequest
import com.bigong.oguri.dto.request.RemoveTravelBudgetRequest
import com.bigong.oguri.dto.request.RestoreTravelExpenseRequest
import com.bigong.oguri.dto.request.SetTravelBudgetRequest
import com.bigong.oguri.dto.request.TravelExpenseInput
import com.bigong.oguri.dto.request.UpdateTravelExpenseRequest
import com.bigong.oguri.dto.response.TravelExpenseResponse
import com.bigong.oguri.dto.response.TravelLedgerBudgetResponse
import com.bigong.oguri.dto.response.TravelLedgerCategoryTotalResponse
import com.bigong.oguri.dto.response.TravelLedgerCompletedTransferResponse
import com.bigong.oguri.dto.response.TravelLedgerDayResponse
import com.bigong.oguri.dto.response.TravelLedgerDayTotalResponse
import com.bigong.oguri.dto.response.TravelLedgerLeavePreviewResponse
import com.bigong.oguri.dto.response.TravelLedgerMemberBalanceResponse
import com.bigong.oguri.dto.response.TravelLedgerMemberResponse
import com.bigong.oguri.dto.response.TravelLedgerMutationResponse
import com.bigong.oguri.dto.response.TravelLedgerRateResponse
import com.bigong.oguri.dto.response.TravelLedgerResponse
import com.bigong.oguri.dto.response.TravelLedgerSettlementResponse
import com.bigong.oguri.dto.response.TravelLedgerStatisticsResponse
import com.bigong.oguri.dto.response.TravelLedgerTransferResponse
import com.bigong.oguri.repository.TravelCollaborationRepository
import com.bigong.oguri.repository.TravelLedgerRepository
import com.fasterxml.jackson.databind.ObjectMapper
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException

@Service
class TravelLedgerService(
    private val plans: TravelPlanService,
    private val collaboration: TravelCollaborationRepository,
    private val ledger: TravelLedgerRepository,
    private val exchange: ExchangeService,
    private val objectMapper: ObjectMapper,
    transactionManager: PlatformTransactionManager,
) {
    private val transaction: TransactionTemplate = TransactionTemplate(transactionManager)

    fun get(memberId: String, planId: UUID): TravelLedgerResponse =
        checkNotNull(transaction.execute { snapshot(authorizedPlan(memberId, planId), memberId) })

    fun rate(memberId: String, planId: UUID, currencyCode: String): TravelLedgerRateResponse {
        val currency = TravelLedgerCurrency.parse(currencyCode)
        transaction.executeWithoutResult { authorizedPlan(memberId, planId) }
        return (exchange.getLedgerRate(currency) ?: unavailableRate()).toResponse()
    }

    fun createExpense(memberId: String, planId: UUID, request: CreateTravelExpenseRequest): TravelLedgerMutationResponse =
        saveExpense(memberId, planId, null, null, request.requestId, request.expense, fingerprint("create_expense", request))

    fun updateExpense(memberId: String, planId: UUID, expenseId: UUID, request: UpdateTravelExpenseRequest): TravelLedgerMutationResponse =
        saveExpense(
            memberId, planId, expenseId, request.expectedRevision, request.requestId, request.expense,
            fingerprint("update_expense", expenseId, request),
        )

    private fun saveExpense(
        memberId: String,
        planId: UUID,
        expenseId: UUID?,
        expectedRevision: Long?,
        requestId: UUID,
        input: TravelExpenseInput,
        fingerprint: String,
    ): TravelLedgerMutationResponse {
        val currency = TravelLedgerCurrency.parse(input.currencyCode)
        val details = input.toDetails()
        val preparation =
            checkNotNull(transaction.execute {
                val plan = authorizedPlan(memberId, planId)
                replay(plan, memberId, requestId, fingerprint)?.let { return@execute ExpensePreparation(replay = it) }
                val previous = editableExpense(planId, expenseId, expectedRevision)
                validate(details, previous?.details, plan)
                ExpensePreparation(rate = previous?.rate?.takeIf { it.currency == currency })
            })
        preparation.replay?.let { return it }
        // Keep the trip lock out of the network call. The write checks the revision again.
        val rate = preparation.rate ?: exchange.getLedgerRate(currency)
        return mutate(memberId, planId, requestId, fingerprint, trackBudgetCrossing = true) { plan ->
            val previous = editableExpense(planId, expenseId, expectedRevision)
            validate(details, previous?.details, plan)
            val appliedRate = rate ?: unavailableRate()
            val amountKrw = appliedRate.convertToWon(details.amountMinor)
            requireTotalWithinLimit(planId, amountKrw, previous?.amountKrw ?: 0)
            val id = expenseId ?: UUID.randomUUID()
            ledger.save(planId, TravelLedgerExpense(id, ledger.advanceRevision(planId), details, appliedRate, amountKrw, null, null))
            id
        }
    }

    fun deleteExpense(memberId: String, planId: UUID, expenseId: UUID, request: DeleteTravelExpenseRequest): TravelLedgerMutationResponse =
        mutate(memberId, planId, request.requestId, fingerprint("delete_expense", expenseId, request)) {
            editableExpense(planId, expenseId, request.expectedRevision)
            ledger.delete(planId, expenseId, memberId, request.requestId, ledger.advanceRevision(planId))
            expenseId
        }

    fun restoreExpense(memberId: String, planId: UUID, expenseId: UUID, request: RestoreTravelExpenseRequest): TravelLedgerMutationResponse =
        mutate(memberId, planId, request.requestId, fingerprint("restore_expense", expenseId, request)) {
            val expense = ledger.expense(planId, expenseId)
            if (expense == null || expense.deleteRequestId != request.deleteRequestId) {
                throw TravelPlanConflict("LEDGER_UNDO_UNAVAILABLE")
            }
            requireTotalWithinLimit(planId, expense.amountKrw)
            if (!ledger.restore(planId, expenseId, memberId, request.deleteRequestId, ledger.advanceRevision(planId))) {
                throw TravelPlanConflict("LEDGER_UNDO_UNAVAILABLE")
            }
            expenseId
        }

    fun setBudget(memberId: String, planId: UUID, request: SetTravelBudgetRequest): TravelLedgerMutationResponse =
        mutate(memberId, planId, request.requestId, fingerprint("set_budget", request)) {
            require(request.amountKrw in 1..MAX_LEDGER_AMOUNT)
            requireRevision(planId, request.expectedRevision)
            ledger.advanceRevision(planId)
            ledger.setBudget(planId, request.amountKrw)
            null
        }

    fun removeBudget(memberId: String, planId: UUID, request: RemoveTravelBudgetRequest): TravelLedgerMutationResponse =
        mutate(memberId, planId, request.requestId, fingerprint("remove_budget", request)) {
            requireRevision(planId, request.expectedRevision)
            ledger.advanceRevision(planId)
            ledger.setBudget(planId, null)
            null
        }

    fun completeTransfer(memberId: String, planId: UUID, request: CompleteTravelSettlementRequest): TravelLedgerMutationResponse =
        mutate(memberId, planId, request.requestId, fingerprint("complete_settlement", request)) {
            requireRevision(planId, request.expectedRevision)
            val transfer = TravelLedgerTransfer(request.payerId, request.recipientId, request.amountKrw)
            requireTransferMember(transfer, memberId)
            val settlement = TravelLedgerSettlement.calculate(ledger.expenses(planId), ledger.completedTransfers(planId))
            if (transfer !in settlement.outstandingTransfers) throw TravelPlanConflict("LEDGER_SETTLEMENT_CHANGED")
            val id = UUID.randomUUID()
            ledger.advanceRevision(planId)
            ledger.completeTransfer(planId, id, transfer)
            id
        }

    fun cancelTransfer(
        memberId: String, planId: UUID, settlementId: UUID, request: CancelTravelSettlementRequest,
    ): TravelLedgerMutationResponse = mutate(memberId, planId, request.requestId, fingerprint("cancel_settlement", settlementId, request)) {
        requireRevision(planId, request.expectedRevision)
        val completed = ledger.completedTransfers(planId).firstOrNull { it.id == settlementId }
            ?: throw TravelPlanConflict("LEDGER_SETTLEMENT_CHANGED")
        requireTransferMember(completed.transfer, memberId)
        ledger.advanceRevision(planId)
        ledger.cancelTransfer(planId, settlementId)
        settlementId
    }

    fun leavePreview(memberId: String, planId: UUID): TravelLedgerLeavePreviewResponse =
        checkNotNull(transaction.execute {
            val plan = authorizedPlan(memberId, planId)
            if (plan.ownerId == memberId) throw TravelPlanConflict("OWNER_MUST_TRANSFER_OR_DELETE")
            val settlement = TravelLedgerSettlement.calculate(ledger.expenses(planId), ledger.completedTransfers(planId))
            val outstanding = settlement.balances.firstOrNull { it.memberId == memberId }?.outstandingKrw ?: 0
            TravelLedgerLeavePreviewResponse(ledger.revision(planId), outstanding.coerceAtLeast(0), (-outstanding).coerceAtLeast(0))
        })

    private fun requireTransferMember(transfer: TravelLedgerTransfer, memberId: String) {
        if (!transfer.involves(memberId)) throw ResponseStatusException(HttpStatus.FORBIDDEN)
    }

    private fun requireRevision(planId: UUID, expectedRevision: Long) {
        if (ledger.revision(planId) != expectedRevision) throw TravelPlanConflict("LEDGER_REVISION_CHANGED")
    }

    private fun mutate(
        memberId: String,
        planId: UUID,
        requestId: UUID,
        fingerprint: String,
        trackBudgetCrossing: Boolean = false,
        change: (TravelPlan) -> UUID?,
    ): TravelLedgerMutationResponse =
        checkNotNull(transaction.execute {
            val plan = authorizedPlan(memberId, planId, write = true)
            replay(plan, memberId, requestId, fingerprint)?.let { return@execute it }
            val previousBudgetSpend = if (trackBudgetCrossing) ledger.expenseTotals(planId).includedInBudgetKrw else null
            val affectedId = change(plan)
            val current = snapshot(plan, memberId)
            val budgetExceeded = previousBudgetSpend != null && current.budget.limitKrw?.let { previousBudgetSpend <= it } == true &&
                current.budget.exceededKrw > 0
            ledger.recordCommand(planId, memberId, requestId, fingerprint, affectedId, budgetExceeded)
            TravelLedgerMutationResponse(current, affectedId, replayed = false, budgetExceeded = budgetExceeded)
        })

    private fun replay(plan: TravelPlan, memberId: String, requestId: UUID, fingerprint: String): TravelLedgerMutationResponse? {
        val command = ledger.command(plan.id, memberId, requestId) ?: return null
        if (command.fingerprint != fingerprint) throw TravelPlanConflict("REQUEST_ID_REUSED")
        return TravelLedgerMutationResponse(snapshot(plan, memberId), command.affectedId, replayed = true, budgetExceeded = command.budgetExceeded)
    }

    private fun authorizedPlan(memberId: String, planId: UUID, write: Boolean = false): TravelPlan {
        plans.requireMember(memberId)
        return plans.accessiblePlan(memberId, planId, write)
    }

    private fun editableExpense(planId: UUID, expenseId: UUID?, expectedRevision: Long?): TravelLedgerExpense? {
        if (expenseId == null) return null
        val expense = ledger.expense(planId, expenseId) ?: throw TravelPlanConflict("LEDGER_EXPENSE_DELETED")
        expense.requireEditable(requireNotNull(expectedRevision))
        return expense
    }

    private fun validate(details: TravelExpenseDetails, previous: TravelExpenseDetails?, plan: TravelPlan) {
        val members = collaboration.members(plan.id, plan.ownerId).mapTo(mutableSetOf()) { it.id }
        details.requireEligibleMembers(members, previous)
        if (details.date != null && details.date != previous?.date) require(details.date in plan.startDate..plan.endDate)
        if (details.visitId != null && details.visitId != previous?.visitId) {
            require(plan.orderedVisits().any { it.id == details.visitId })
        }
    }

    private fun requireTotalWithinLimit(planId: UUID, newAmountKrw: Long, previousAmountKrw: Long = 0) {
        val otherExpenses = ledger.expenseTotals(planId).totalKrw - previousAmountKrw
        require(newAmountKrw <= MAX_LEDGER_AMOUNT - otherExpenses)
    }

    private fun snapshot(plan: TravelPlan, memberId: String): TravelLedgerResponse {
        val expenses = ledger.expenses(plan.id)
        val completed = ledger.completedTransfers(plan.id)
        val settlement = TravelLedgerSettlement.calculate(expenses, completed)
        val members = collaboration.members(plan.id, plan.ownerId).map { TravelLedgerMemberResponse(it.id, it.nickname, active = true) }
        val currentMemberIds = members.mapTo(mutableSetOf()) { it.id }
        val formerMembers = settlement.balances.map { it.memberId }.filterNot { it in currentMemberIds }
            .map { TravelLedgerMemberResponse(it, null, active = false) }
        val ledgerMembers = members + formerMembers
        val balancesByMember = settlement.balances.associateBy { it.memberId }
        val budget = ledger.budget(plan.id)
        val includedSpend = expenses.sumOf { if (it.details.includedInBudget) it.amountKrw else 0 }
        val allStatistics = TravelLedgerStatistics.calculate(expenses, plan.startDate, plan.endDate, tripDaysOnly = false)
        val tripStatistics = TravelLedgerStatistics.calculate(expenses, plan.startDate, plan.endDate, tripDaysOnly = true)
        return TravelLedgerResponse(
            revision = ledger.revision(plan.id),
            startDate = plan.startDate,
            endDate = plan.endDate,
            timeZone = plan.timeZone,
            currentMemberId = memberId,
            members = ledgerMembers,
            expenses = expenses.map { it.toResponse(plan) },
            totalSpentKrw = allStatistics.totalKrw,
            budget = TravelLedgerBudgetResponse(
                limitKrw = budget,
                includedSpentKrw = includedSpend,
                remainingKrw = budget?.let { (it - includedSpend).coerceAtLeast(0) },
                exceededKrw = budget?.let { (includedSpend - it).coerceAtLeast(0) } ?: 0,
                perMemberKrw = budget?.let { it / members.size },
            ),
            allStatistics = allStatistics.toResponse(),
            tripStatistics = tripStatistics.toResponse(),
            settlement = TravelLedgerSettlementResponse(
                sharedSpentKrw = settlement.sharedSpentKrw,
                equalShareKrw = settlement.equalShareKrw,
                memberBalances = ledgerMembers.map { member ->
                    val balance = balancesByMember[member.id]
                    TravelLedgerMemberBalanceResponse(
                        member.id, balance?.paidKrw ?: 0, balance?.shareKrw ?: 0, balance?.outstandingKrw ?: 0,
                    )
                },
                outstandingTransfers = settlement.outstandingTransfers.map { it.toResponse() },
                completedTransfers = completed.map { TravelLedgerCompletedTransferResponse(it.id, it.transfer.toResponse(), it.completedAt) },
            ),
        )
    }

    private fun TravelLedgerStatistics.toResponse(): TravelLedgerStatisticsResponse =
        TravelLedgerStatisticsResponse(
            totalKrw, averagePerRecordedDayKrw, recordedDayCount,
            categories.map { TravelLedgerCategoryTotalResponse(it.category, it.amountKrw, it.percent) },
            days.map { TravelLedgerDayTotalResponse(it.day.toResponse(), it.amountKrw, it.expenseCount) },
        )

    private fun TravelLedgerTransfer.toResponse(): TravelLedgerTransferResponse =
        TravelLedgerTransferResponse(payerId, recipientId, amountKrw)

    private fun TravelLedgerDay.toResponse(): TravelLedgerDayResponse = TravelLedgerDayResponse(kind, date, dayNumber)

    private fun fingerprint(vararg parts: Any): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(objectMapper.writeValueAsBytes(parts)))

    private fun TravelExpenseInput.toDetails(): TravelExpenseDetails =
        TravelExpenseDetails(description.trim(), category, date, visitId, payerId, participantIds.sorted(), includedInBudget, amountMinor)

    private fun TravelLedgerExpense.toResponse(plan: TravelPlan): TravelExpenseResponse =
        TravelExpenseResponse(
            id, revision, details.description, details.category, details.date,
            TravelLedgerDay.of(details.date, plan.startDate, plan.endDate).toResponse(), details.visitId, details.payerId,
            details.participantIds, details.includedInBudget, details.amountMinor, rate.toResponse(), amountKrw,
        )

    private fun TravelLedgerRate.toResponse(): TravelLedgerRateResponse =
        TravelLedgerRateResponse(currency.code, currency.minorUnitScale, krwPerMajorUnit.toPlainString(), asOf)

    private fun unavailableRate(): Nothing = throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LEDGER_RATE_UNAVAILABLE")

    private data class ExpensePreparation(val replay: TravelLedgerMutationResponse? = null, val rate: TravelLedgerRate? = null)
}
