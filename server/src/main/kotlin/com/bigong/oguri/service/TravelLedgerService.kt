package com.bigong.oguri.service

import com.bigong.oguri.domain.MAX_LEDGER_AMOUNT
import com.bigong.oguri.domain.TravelExpenseDetails
import com.bigong.oguri.domain.TravelLedgerCurrency
import com.bigong.oguri.domain.TravelLedgerExpense
import com.bigong.oguri.domain.TravelLedgerRate
import com.bigong.oguri.domain.TravelPlan
import com.bigong.oguri.domain.TravelPlanConflict
import com.bigong.oguri.dto.request.CreateTravelExpenseRequest
import com.bigong.oguri.dto.request.DeleteTravelExpenseRequest
import com.bigong.oguri.dto.request.RestoreTravelExpenseRequest
import com.bigong.oguri.dto.request.TravelExpenseInput
import com.bigong.oguri.dto.request.UpdateTravelExpenseRequest
import com.bigong.oguri.dto.response.TravelExpenseResponse
import com.bigong.oguri.dto.response.TravelLedgerMemberResponse
import com.bigong.oguri.dto.response.TravelLedgerMutationResponse
import com.bigong.oguri.dto.response.TravelLedgerRateResponse
import com.bigong.oguri.dto.response.TravelLedgerResponse
import com.bigong.oguri.repository.TravelCollaborationRepository
import com.bigong.oguri.repository.TravelLedgerRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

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
        return mutate(memberId, planId, requestId, fingerprint) { plan ->
            val previous = editableExpense(planId, expenseId, expectedRevision)
            validate(details, previous?.details, plan)
            val appliedRate = rate ?: unavailableRate()
            val amountKrw = appliedRate.convertToWon(details.amountMinor)
            requireTotalWithinLimit(planId, expenseId, amountKrw)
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
            requireTotalWithinLimit(planId, expenseId, expense.amountKrw)
            if (!ledger.restore(planId, expenseId, memberId, request.deleteRequestId, ledger.advanceRevision(planId))) {
                throw TravelPlanConflict("LEDGER_UNDO_UNAVAILABLE")
            }
            expenseId
        }

    private fun mutate(
        memberId: String,
        planId: UUID,
        requestId: UUID,
        fingerprint: String,
        change: (TravelPlan) -> UUID?,
    ): TravelLedgerMutationResponse =
        checkNotNull(transaction.execute {
            val plan = authorizedPlan(memberId, planId, write = true)
            replay(plan, memberId, requestId, fingerprint)?.let { return@execute it }
            val affectedId = change(plan)
            ledger.recordCommand(planId, memberId, requestId, fingerprint, affectedId)
            TravelLedgerMutationResponse(snapshot(plan, memberId), affectedId, replayed = false)
        })

    private fun replay(plan: TravelPlan, memberId: String, requestId: UUID, fingerprint: String): TravelLedgerMutationResponse? {
        val command = ledger.command(plan.id, memberId, requestId) ?: return null
        if (command.fingerprint != fingerprint) throw TravelPlanConflict("REQUEST_ID_REUSED")
        return TravelLedgerMutationResponse(snapshot(plan, memberId), command.affectedId, replayed = true)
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

    private fun requireTotalWithinLimit(planId: UUID, expenseId: UUID?, newAmountKrw: Long) {
        val otherExpenses = ledger.expenses(planId).sumOf { if (it.id == expenseId) 0L else it.amountKrw }
        require(newAmountKrw <= MAX_LEDGER_AMOUNT - otherExpenses)
    }

    private fun snapshot(plan: TravelPlan, memberId: String): TravelLedgerResponse {
        val expenses = ledger.expenses(plan.id)
        val members = collaboration.members(plan.id, plan.ownerId).map { TravelLedgerMemberResponse(it.id, it.nickname, active = true) }
        val currentMemberIds = members.mapTo(mutableSetOf()) { it.id }
        val formerMembers =
            expenses.flatMap { it.details.participantIds + it.details.payerId }.distinct().sorted()
                .filterNot { it in currentMemberIds }.map { TravelLedgerMemberResponse(it, null, active = false) }
        return TravelLedgerResponse(
            revision = ledger.revision(plan.id),
            startDate = plan.startDate,
            endDate = plan.endDate,
            timeZone = plan.timeZone,
            currentMemberId = memberId,
            members = members + formerMembers,
            expenses = expenses.map { it.toResponse() },
            totalSpentKrw = expenses.sumOf { it.amountKrw },
        )
    }

    private fun fingerprint(vararg parts: Any): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(objectMapper.writeValueAsBytes(parts)))

    private fun TravelExpenseInput.toDetails(): TravelExpenseDetails =
        TravelExpenseDetails(description.trim(), category, date, visitId, payerId, participantIds.sorted(), includedInBudget, amountMinor)

    private fun TravelLedgerExpense.toResponse(): TravelExpenseResponse =
        TravelExpenseResponse(
            id, revision, details.description, details.category, details.date, details.visitId, details.payerId,
            details.participantIds, details.includedInBudget, details.amountMinor, rate.toResponse(), amountKrw,
        )

    private fun TravelLedgerRate.toResponse(): TravelLedgerRateResponse =
        TravelLedgerRateResponse(currency.code, currency.minorUnitScale, krwPerMajorUnit.toPlainString(), asOf)

    private fun unavailableRate(): Nothing = throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LEDGER_RATE_UNAVAILABLE")

    private data class ExpensePreparation(val replay: TravelLedgerMutationResponse? = null, val rate: TravelLedgerRate? = null)
}
