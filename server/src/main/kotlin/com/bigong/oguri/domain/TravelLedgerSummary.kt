package com.bigong.oguri.domain

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.min

data class TravelLedgerTransfer(val payerId: String, val recipientId: String, val amountKrw: Long) {
    fun involves(memberId: String): Boolean = memberId == payerId || memberId == recipientId
}

data class CompletedTravelLedgerTransfer(
    val id: UUID,
    val transfer: TravelLedgerTransfer,
    val completedAt: OffsetDateTime,
)

data class TravelLedgerMemberBalance(val memberId: String, val paidKrw: Long, val shareKrw: Long, val outstandingKrw: Long)

data class TravelLedgerSettlement(
    val sharedSpentKrw: Long,
    val equalShareKrw: Long?,
    val balances: List<TravelLedgerMemberBalance>,
    val outstandingTransfers: List<TravelLedgerTransfer>,
) {
    companion object {
        fun calculate(expenses: List<TravelLedgerExpense>, completed: List<CompletedTravelLedgerTransfer>): TravelLedgerSettlement {
            val paid = mutableMapOf<String, Long>()
            val shares = mutableMapOf<String, Long>()
            val sharedShares = mutableMapOf<String, Long>()
            var sharedTotal = 0L
            for (expense in expenses) {
                val participants = expense.details.participantIds.sorted()
                val amount = expense.amountKrw
                paid.add(expense.details.payerId, amount)
                if (participants.size > 1) sharedTotal += amount
                val share = amount / participants.size
                val remainder = amount % participants.size
                participants.forEachIndexed { index, participant ->
                    val allocated = share + if (index.toLong() < remainder) 1 else 0
                    shares.add(participant, allocated)
                    if (participants.size > 1) sharedShares.add(participant, allocated)
                }
            }
            val settled = mutableMapOf<String, Long>()
            for ((_, transfer) in completed) {
                settled.add(transfer.payerId, -transfer.amountKrw)
                settled.add(transfer.recipientId, transfer.amountKrw)
            }
            val balances = (paid.keys + shares.keys + settled.keys).sorted().map { memberId ->
                val amountPaid = paid.getOrDefault(memberId, 0)
                val share = shares.getOrDefault(memberId, 0)
                TravelLedgerMemberBalance(memberId, amountPaid, share, amountPaid - share - settled.getOrDefault(memberId, 0))
            }
            return TravelLedgerSettlement(
                sharedTotal,
                sharedShares.values.distinct().singleOrNull()?.takeIf { sharedTotal > 0 },
                balances,
                matchTransfers(balances),
            )
        }

        private fun matchTransfers(balances: List<TravelLedgerMemberBalance>): List<TravelLedgerTransfer> {
            val payers = balances.filter { it.outstandingKrw < 0 }.map { Remaining(it.memberId, -it.outstandingKrw) }
            val recipients = balances.filter { it.outstandingKrw > 0 }.map { Remaining(it.memberId, it.outstandingKrw) }
            var payerIndex = 0
            var recipientIndex = 0
            return buildList {
                while (payerIndex < payers.size && recipientIndex < recipients.size) {
                    val payer = payers[payerIndex]
                    val recipient = recipients[recipientIndex]
                    val amount = min(payer.amount, recipient.amount)
                    add(TravelLedgerTransfer(payer.memberId, recipient.memberId, amount))
                    payer.amount -= amount
                    recipient.amount -= amount
                    if (payer.amount == 0L) payerIndex++
                    if (recipient.amount == 0L) recipientIndex++
                }
            }
        }

        private fun MutableMap<String, Long>.add(memberId: String, amount: Long) {
            this[memberId] = getOrDefault(memberId, 0) + amount
        }

        private data class Remaining(val memberId: String, var amount: Long)
    }
}

enum class TravelLedgerDayKind { BEFORE_TRIP, TRIP_DAY, AFTER_TRIP }

data class TravelLedgerDay(val kind: TravelLedgerDayKind, val date: LocalDate?, val dayNumber: Int?) {
    companion object {
        fun of(date: LocalDate?, start: LocalDate, end: LocalDate): TravelLedgerDay =
            when {
                date == null || date < start -> TravelLedgerDay(TravelLedgerDayKind.BEFORE_TRIP, null, null)
                date > end -> TravelLedgerDay(TravelLedgerDayKind.AFTER_TRIP, date, null)
                else -> TravelLedgerDay(TravelLedgerDayKind.TRIP_DAY, date, ChronoUnit.DAYS.between(start, date).toInt() + 1)
            }
    }
}

data class TravelLedgerDayTotal(val day: TravelLedgerDay, val amountKrw: Long, val expenseCount: Int)
data class TravelLedgerCategoryTotal(val category: TravelExpenseCategory, val amountKrw: Long, val percent: Int)

data class TravelLedgerStatistics(
    val totalKrw: Long,
    val averagePerRecordedDayKrw: Long,
    val recordedDayCount: Int,
    val categories: List<TravelLedgerCategoryTotal>,
    val days: List<TravelLedgerDayTotal>,
) {
    companion object {
        fun calculate(
            expenses: List<TravelLedgerExpense>,
            start: LocalDate,
            end: LocalDate,
            tripDaysOnly: Boolean,
        ): TravelLedgerStatistics {
            val groups = expenses.groupBy { TravelLedgerDay.of(it.details.date, start, end) }
                .filterKeys { !tripDaysOnly || it.kind == TravelLedgerDayKind.TRIP_DAY }
            val included = groups.values.flatten()
            val total = included.sumOf { it.amountKrw }
            val categories = included.groupBy { it.details.category }.map { (category, entries) ->
                val subtotal = entries.sumOf { it.amountKrw }
                val percent = if (total == 0L) 0 else ((subtotal * 100 + total / 2) / total).toInt()
                TravelLedgerCategoryTotal(category, subtotal, percent)
            }.sortedWith(compareByDescending<TravelLedgerCategoryTotal> { it.amountKrw }.thenBy { it.category })
            val tripDays = start.datesUntil(end.plusDays(1)).map { TravelLedgerDay.of(it, start, end) }.toList()
            val days = (groups.keys + tripDays).sortedWith(compareBy({ it.kind }, { it.date })).map { day ->
                val entries = groups[day].orEmpty()
                TravelLedgerDayTotal(day, entries.sumOf { it.amountKrw }, entries.size)
            }
            val average = if (groups.isEmpty()) 0L else (total + groups.size / 2) / groups.size
            return TravelLedgerStatistics(total, average, groups.size, categories, days)
        }
    }
}
