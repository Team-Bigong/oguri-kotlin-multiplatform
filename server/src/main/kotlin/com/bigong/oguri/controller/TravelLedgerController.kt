package com.bigong.oguri.controller

import com.bigong.oguri.config.RequiresTravelOperation
import com.bigong.oguri.config.TravelOperation
import com.bigong.oguri.config.resolveMemberId
import com.bigong.oguri.domain.TravelPlanConflict
import com.bigong.oguri.dto.request.CancelTravelSettlementRequest
import com.bigong.oguri.dto.request.CompleteTravelSettlementRequest
import com.bigong.oguri.dto.request.CreateTravelExpenseRequest
import com.bigong.oguri.dto.request.DeleteTravelExpenseRequest
import com.bigong.oguri.dto.request.RemoveTravelBudgetRequest
import com.bigong.oguri.dto.request.RestoreTravelExpenseRequest
import com.bigong.oguri.dto.request.SetTravelBudgetRequest
import com.bigong.oguri.dto.request.UpdateTravelExpenseRequest
import com.bigong.oguri.dto.response.TravelLedgerErrorResponse
import com.bigong.oguri.dto.response.TravelLedgerLeavePreviewResponse
import com.bigong.oguri.dto.response.TravelLedgerMutationResponse
import com.bigong.oguri.dto.response.TravelLedgerRateResponse
import com.bigong.oguri.dto.response.TravelLedgerResponse
import com.bigong.oguri.service.TravelLedgerService
import jakarta.servlet.http.HttpServletRequest
import java.util.UUID
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.HandlerMapping

@RestController
@RequestMapping("/api/v1/trips/{tripId}/ledger")
class TravelLedgerController(private val ledger: TravelLedgerService) {
    @GetMapping
    fun get(request: HttpServletRequest, @PathVariable tripId: UUID): ResponseEntity<TravelLedgerResponse> =
        noStore(ledger.get(request.resolveMemberId(), tripId))

    @GetMapping("/rates/{currencyCode}")
    fun rate(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @PathVariable currencyCode: String,
    ): ResponseEntity<TravelLedgerRateResponse> = noStore(ledger.rate(request.resolveMemberId(), tripId, currencyCode))

    @PostMapping("/expenses")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun createExpense(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @RequestBody body: CreateTravelExpenseRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.createExpense(request.resolveMemberId(), tripId, body))

    @PutMapping("/expenses/{expenseId}")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun updateExpense(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @PathVariable expenseId: UUID,
        @RequestBody body: UpdateTravelExpenseRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.updateExpense(request.resolveMemberId(), tripId, expenseId, body))

    @PostMapping("/expenses/{expenseId}/delete")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun deleteExpense(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @PathVariable expenseId: UUID,
        @RequestBody body: DeleteTravelExpenseRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.deleteExpense(request.resolveMemberId(), tripId, expenseId, body))

    @PostMapping("/expenses/{expenseId}/restore")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun restoreExpense(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @PathVariable expenseId: UUID,
        @RequestBody body: RestoreTravelExpenseRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.restoreExpense(request.resolveMemberId(), tripId, expenseId, body))

    @PutMapping("/budget")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun setBudget(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @RequestBody body: SetTravelBudgetRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.setBudget(request.resolveMemberId(), tripId, body))

    @PostMapping("/budget/remove")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun removeBudget(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @RequestBody body: RemoveTravelBudgetRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.removeBudget(request.resolveMemberId(), tripId, body))

    @PostMapping("/settlements")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun completeSettlement(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @RequestBody body: CompleteTravelSettlementRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.completeTransfer(request.resolveMemberId(), tripId, body))

    @PostMapping("/settlements/{settlementId}/cancel")
    @RequiresTravelOperation(TravelOperation.WRITE)
    fun cancelSettlement(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
        @PathVariable settlementId: UUID,
        @RequestBody body: CancelTravelSettlementRequest,
    ): ResponseEntity<TravelLedgerMutationResponse> = noStore(ledger.cancelTransfer(request.resolveMemberId(), tripId, settlementId, body))

    @GetMapping("/leave-preview")
    fun leavePreview(
        request: HttpServletRequest,
        @PathVariable tripId: UUID,
    ): ResponseEntity<TravelLedgerLeavePreviewResponse> = noStore(ledger.leavePreview(request.resolveMemberId(), tripId))

    @ExceptionHandler(TravelPlanConflict::class)
    fun conflict(request: HttpServletRequest, exception: TravelPlanConflict): ResponseEntity<TravelLedgerErrorResponse> {
        val variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) as? Map<*, *>
        val tripId = (variables?.get("tripId") as? String)?.let(UUID::fromString)
        val latest = try {
            tripId?.let { ledger.get(request.resolveMemberId(), it) }
        } catch (access: ResponseStatusException) {
            return statusError(access)
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).cacheControl(CacheControl.noStore())
            .body(TravelLedgerErrorResponse(exception.code, latest))
    }

    @ExceptionHandler(IllegalArgumentException::class, HttpMessageNotReadableException::class)
    fun invalidRequest(): ResponseEntity<TravelLedgerErrorResponse> =
        ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(TravelLedgerErrorResponse("INVALID_TRAVEL_LEDGER_REQUEST"))

    @ExceptionHandler(ResponseStatusException::class)
    fun statusError(exception: ResponseStatusException): ResponseEntity<TravelLedgerErrorResponse> {
        val code =
            when (exception.statusCode) {
                HttpStatus.UNAUTHORIZED -> "TRAVEL_AUTH_REQUIRED"
                HttpStatus.NOT_FOUND -> "TRAVEL_PLAN_NOT_FOUND"
                HttpStatus.FORBIDDEN -> "LEDGER_ACTION_FORBIDDEN"
                else -> exception.reason ?: "TRAVEL_LEDGER_UNAVAILABLE"
            }
        return ResponseEntity.status(exception.statusCode).cacheControl(CacheControl.noStore()).body(TravelLedgerErrorResponse(code))
    }

    private fun <Result> noStore(body: Result): ResponseEntity<Result> =
        ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body)
}
