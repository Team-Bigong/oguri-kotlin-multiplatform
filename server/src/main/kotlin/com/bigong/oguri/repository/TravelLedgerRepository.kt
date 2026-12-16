package com.bigong.oguri.repository

import com.bigong.oguri.domain.CompletedTravelLedgerTransfer
import com.bigong.oguri.domain.TravelExpenseCategory
import com.bigong.oguri.domain.TravelExpenseDetails
import com.bigong.oguri.domain.TravelLedgerCurrency
import com.bigong.oguri.domain.TravelLedgerExpense
import com.bigong.oguri.domain.TravelLedgerRate
import com.bigong.oguri.domain.TravelLedgerTransfer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.support.SqlArrayValue
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

@Repository
class TravelLedgerRepository(private val jdbc: JdbcClient) {
    fun revision(planId: UUID): Long =
        jdbc.sql("SELECT revision FROM travel_ledgers WHERE travel_plan_id = :plan")
            .param("plan", planId).query(Long::class.javaObjectType).optional().orElse(0L)

    fun advanceRevision(planId: UUID): Long =
        jdbc.sql(
            """
            INSERT INTO travel_ledgers (travel_plan_id, revision) VALUES (:plan, 1)
            ON CONFLICT (travel_plan_id) DO UPDATE SET revision = travel_ledgers.revision + 1
            RETURNING revision
            """.trimIndent(),
        ).param("plan", planId).query(Long::class.javaObjectType).single()

    fun budget(planId: UUID): Long? =
        jdbc.sql("SELECT budget_krw FROM travel_ledgers WHERE travel_plan_id = :plan AND budget_krw IS NOT NULL")
            .param("plan", planId)
            .query(Long::class.javaObjectType).optional().orElse(null)

    fun setBudget(planId: UUID, amountKrw: Long?) {
        jdbc.sql("UPDATE travel_ledgers SET budget_krw = :amount WHERE travel_plan_id = :plan")
            .param("plan", planId).param("amount", amountKrw).update()
    }

    fun expenseTotals(planId: UUID): TravelLedgerExpenseTotals =
        jdbc.sql(
            """
            SELECT coalesce(sum(amount_krw), 0) AS total,
                   coalesce(sum(amount_krw) FILTER (WHERE included_in_budget), 0) AS budget
            FROM travel_ledger_expenses WHERE travel_plan_id = :plan AND deleted_at IS NULL
            """.trimIndent(),
        ).param("plan", planId).query { row, _ -> TravelLedgerExpenseTotals(row.getLong("total"), row.getLong("budget")) }.single()

    fun completedTransfers(planId: UUID): List<CompletedTravelLedgerTransfer> =
        jdbc.sql(
            """
            SELECT id, payer_id, recipient_id, amount_krw, completed_at
            FROM travel_ledger_settlements WHERE travel_plan_id = :plan AND cancelled_at IS NULL
            ORDER BY completed_at DESC, id
            """.trimIndent(),
        ).param("plan", planId).query { row, _ ->
            CompletedTravelLedgerTransfer(
                row.getObject("id", UUID::class.java),
                TravelLedgerTransfer(row.getString("payer_id"), row.getString("recipient_id"), row.getLong("amount_krw")),
                row.getObject("completed_at", OffsetDateTime::class.java),
            )
        }.list()

    fun completeTransfer(planId: UUID, id: UUID, transfer: TravelLedgerTransfer) {
        jdbc.sql(
            """
            INSERT INTO travel_ledger_settlements (id, travel_plan_id, payer_id, recipient_id, amount_krw)
            VALUES (:id, :plan, :payer, :recipient, :amount)
            """.trimIndent(),
        ).param("id", id).param("plan", planId).param("payer", transfer.payerId)
            .param("recipient", transfer.recipientId).param("amount", transfer.amountKrw).update()
    }

    fun cancelTransfer(planId: UUID, id: UUID) {
        jdbc.sql(
            """
            UPDATE travel_ledger_settlements SET cancelled_at = statement_timestamp()
            WHERE travel_plan_id = :plan AND id = :id AND cancelled_at IS NULL
            """.trimIndent(),
        ).param("plan", planId).param("id", id).update()
    }

    fun expenses(planId: UUID): List<TravelLedgerExpense> =
        jdbc.sql(
            """
            SELECT * FROM travel_ledger_expenses
            WHERE travel_plan_id = :plan AND deleted_at IS NULL
            ORDER BY expense_date DESC NULLS LAST, created_at DESC, id
            """.trimIndent(),
        ).param("plan", planId).query { row, _ -> expenseFrom(row) }.list()

    fun expense(planId: UUID, expenseId: UUID): TravelLedgerExpense? =
        jdbc.sql("SELECT * FROM travel_ledger_expenses WHERE travel_plan_id = :plan AND id = :expense")
            .param("plan", planId).param("expense", expenseId)
            .query { row, _ -> expenseFrom(row) }.optional().orElse(null)

    fun save(planId: UUID, expense: TravelLedgerExpense) {
        jdbc.sql(
            """
            INSERT INTO travel_ledger_expenses (
                id, travel_plan_id, revision, description, category, expense_date, visit_id, payer_id,
                participant_ids, included_in_budget, currency_code, amount_minor, krw_per_major_unit, rate_as_of, amount_krw
            ) VALUES (
                :id, :plan, :revision, :description, :category, :date, :visit, :payer,
                :participants, :included, :currency, :minor, :rate, :asOf, :won
            )
            ON CONFLICT (id) DO UPDATE SET
                revision = EXCLUDED.revision, description = EXCLUDED.description, category = EXCLUDED.category,
                expense_date = EXCLUDED.expense_date, visit_id = EXCLUDED.visit_id, payer_id = EXCLUDED.payer_id,
                participant_ids = EXCLUDED.participant_ids, included_in_budget = EXCLUDED.included_in_budget,
                currency_code = EXCLUDED.currency_code, amount_minor = EXCLUDED.amount_minor, krw_per_major_unit = EXCLUDED.krw_per_major_unit,
                rate_as_of = EXCLUDED.rate_as_of, amount_krw = EXCLUDED.amount_krw
            WHERE travel_ledger_expenses.travel_plan_id = EXCLUDED.travel_plan_id AND travel_ledger_expenses.deleted_at IS NULL
            """.trimIndent(),
        ).param("id", expense.id).param("plan", planId).param("revision", expense.revision)
            .param("description", expense.details.description).param("category", expense.details.category.name)
            .param("date", expense.details.date).param("visit", expense.details.visitId).param("payer", expense.details.payerId)
            .param("participants", SqlArrayValue("varchar", *expense.details.participantIds.toTypedArray()))
            .param("included", expense.details.includedInBudget).param("currency", expense.rate.currency.code)
            .param("minor", expense.details.amountMinor).param("rate", expense.rate.krwPerMajorUnit)
            .param("asOf", expense.rate.asOf).param("won", expense.amountKrw)
            .update().also { check(it == 1) }
    }

    fun delete(planId: UUID, expenseId: UUID, memberId: String, requestId: UUID, revision: Long) {
        jdbc.sql(
            """
            UPDATE travel_ledger_expenses
            SET deleted_at = statement_timestamp(), delete_request_id = :request, deleted_by = :member, revision = :revision
            WHERE travel_plan_id = :plan AND id = :expense
            """.trimIndent(),
        ).param("plan", planId).param("expense", expenseId).param("request", requestId).param("member", memberId)
            .param("revision", revision).update()
    }

    fun restore(planId: UUID, expenseId: UUID, memberId: String, deleteRequestId: UUID, revision: Long): Boolean =
        jdbc.sql(
            """
            UPDATE travel_ledger_expenses SET deleted_at = NULL, delete_request_id = NULL, deleted_by = NULL, revision = :revision
            WHERE travel_plan_id = :plan AND id = :expense AND delete_request_id = :request AND deleted_by = :member
              AND deleted_at > statement_timestamp() - interval '10 minutes'
            """.trimIndent(),
        ).param("plan", planId).param("expense", expenseId).param("request", deleteRequestId).param("member", memberId)
            .param("revision", revision).update() == 1

    @Scheduled(fixedDelayString = "PT1M")
    fun purgeExpiredDeletes() {
        jdbc.sql("DELETE FROM travel_ledger_expenses WHERE deleted_at <= statement_timestamp() - interval '10 minutes'").update()
    }

    fun command(planId: UUID, memberId: String, requestId: UUID): TravelLedgerCommandRow? =
        jdbc.sql(
            """
            SELECT fingerprint, affected_id, budget_exceeded FROM travel_ledger_commands
            WHERE travel_plan_id = :plan AND member_id = :member AND request_id = :request
            """.trimIndent(),
        ).param("plan", planId).param("member", memberId).param("request", requestId)
            .query { row, _ -> TravelLedgerCommandRow(
                row.getString("fingerprint"), row.getObject("affected_id", UUID::class.java), row.getBoolean("budget_exceeded"),
            ) }
            .optional().orElse(null)

    fun recordCommand(
        planId: UUID,
        memberId: String,
        requestId: UUID,
        fingerprint: String,
        affectedId: UUID?,
        budgetExceeded: Boolean,
    ) {
        jdbc.sql(
            """
            INSERT INTO travel_ledger_commands (travel_plan_id, member_id, request_id, fingerprint, affected_id, budget_exceeded)
            VALUES (:plan, :member, :request, :fingerprint, :affected, :budgetExceeded)
            """.trimIndent(),
        ).param("plan", planId).param("member", memberId).param("request", requestId)
            .param("fingerprint", fingerprint).param("affected", affectedId).param("budgetExceeded", budgetExceeded).update()
    }

    private fun expenseFrom(row: ResultSet): TravelLedgerExpense {
        val participants = row.getArray("participant_ids")
        val participantIds = try {
            (participants.array as Array<*>).map { it as String }
        } finally {
            participants.free()
        }
        return TravelLedgerExpense(
            id = row.getObject("id", UUID::class.java),
            revision = row.getLong("revision"),
            details = TravelExpenseDetails(
                description = row.getString("description"),
                category = TravelExpenseCategory.valueOf(row.getString("category")),
                date = row.getObject("expense_date", LocalDate::class.java),
                visitId = row.getObject("visit_id", UUID::class.java),
                payerId = row.getString("payer_id"),
                participantIds = participantIds,
                includedInBudget = row.getBoolean("included_in_budget"),
                amountMinor = row.getLong("amount_minor"),
            ),
            rate = TravelLedgerRate(
                TravelLedgerCurrency.parse(row.getString("currency_code")),
                row.getBigDecimal("krw_per_major_unit"),
                row.getObject("rate_as_of", OffsetDateTime::class.java),
            ),
            amountKrw = row.getLong("amount_krw"),
            deletedAt = row.getObject("deleted_at", OffsetDateTime::class.java),
            deleteRequestId = row.getObject("delete_request_id", UUID::class.java),
        )
    }
}

data class TravelLedgerCommandRow(val fingerprint: String, val affectedId: UUID?, val budgetExceeded: Boolean)

data class TravelLedgerExpenseTotals(val totalKrw: Long, val includedInBudgetKrw: Long)
