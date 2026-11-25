package com.ftapps.pathayam.domain.money

import java.time.LocalDate
import java.time.YearMonth

object SpendAnalytics {
    data class SpendLine(
        val categoryId: String?,
        val planned: Boolean,
        val amount: Double,
        val mrp: Double?,
        val quantity: Double,
    )

    data class PurchaseInput(val id: String, val date: LocalDate, val total: Double, val lines: List<SpendLine>)

    data class MonthSpend(
        val total: Double,
        val byCategory: Map<String?, Double>,
        val planned: Double,
        val notPlanned: Double,
        val unallocated: Double,
        val savedVsMrp: Double,
        val purchaseCount: Int,
    )

    fun month(purchases: List<PurchaseInput>, month: YearMonth): MonthSpend {
        val inMonth = purchases.filter { YearMonth.from(it.date) == month }
        val lines = inMonth.flatMap { it.lines }
        val total = inMonth.sumOf { it.total }
        val byCategory = LinkedHashMap<String?, Double>()
        for (line in lines) byCategory[line.categoryId] = (byCategory[line.categoryId] ?: 0.0) + line.amount
        val planned = lines.filter { it.planned }.sumOf { it.amount }
        val notPlanned = lines.filterNot { it.planned }.sumOf { it.amount }
        return MonthSpend(
            total = total,
            byCategory = byCategory,
            planned = planned,
            notPlanned = notPlanned,
            unallocated = total - (planned + notPlanned),
            savedVsMrp = lines.sumOf { savedAgainstMrp(it.mrp, it.quantity, it.amount) },
            purchaseCount = inMonth.size,
        )
    }
}

internal fun savedAgainstMrp(mrp: Double?, quantity: Double, amount: Double): Double =
    if (mrp == null) 0.0 else maxOf(0.0, mrp * quantity - amount)

enum class BudgetLevel { NONE, OK, WARN_80, OVER_100 }

data class BudgetStatus(val level: BudgetLevel, val fraction: Double, val remaining: Double)

object Budget {
    fun status(budget: Double, spent: Double): BudgetStatus {
        if (budget <= 0.0) return BudgetStatus(BudgetLevel.NONE, 0.0, 0.0)
        val fraction = spent / budget
        val level = when {
            spent >= budget -> BudgetLevel.OVER_100
            spent >= budget * 0.8 -> BudgetLevel.WARN_80
            else -> BudgetLevel.OK
        }
        return BudgetStatus(level, fraction, budget - spent)
    }
}
