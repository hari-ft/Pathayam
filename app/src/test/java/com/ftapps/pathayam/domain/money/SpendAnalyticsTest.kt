package com.ftapps.pathayam.domain.money

import com.ftapps.pathayam.domain.money.SpendAnalytics.PurchaseInput
import com.ftapps.pathayam.domain.money.SpendAnalytics.SpendLine
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class SpendAnalyticsTest {

    private val march = YearMonth.of(2026, 3)

    @Test
    fun monthTotalsByCategoryAndPlan() {
        val purchases = listOf(
            PurchaseInput(
                "p1",
                LocalDate.of(2026, 3, 1),
                500.0,
                listOf(
                    SpendLine("grain", true, 200.0, 110.0, 2.0),
                    SpendLine("oil", false, 150.0, 140.0, 1.0),
                    SpendLine(null, false, 100.0, null, 1.0),
                ),
            ),
            PurchaseInput(
                "p2",
                LocalDate.of(2026, 3, 31),
                300.0,
                listOf(
                    SpendLine("grain", false, 120.0, 65.0, 2.0),
                    SpendLine("oil", true, 180.0, null, 1.0),
                ),
            ),
            PurchaseInput("p3", LocalDate.of(2026, 2, 28), 999.0, listOf(SpendLine("grain", true, 999.0, 2000.0, 1.0))),
            PurchaseInput("p4", LocalDate.of(2026, 4, 1), 50.0, emptyList()),
        )
        val spend = SpendAnalytics.month(purchases, march)
        assertEquals(800.0, spend.total, 1e-9)
        assertEquals(mapOf<String?, Double>("grain" to 320.0, "oil" to 330.0, null to 100.0), spend.byCategory)
        assertEquals(380.0, spend.planned, 1e-9)
        assertEquals(370.0, spend.notPlanned, 1e-9)
        assertEquals(50.0, spend.unallocated, 1e-9)
        assertEquals(30.0, spend.savedVsMrp, 1e-9)
        assertEquals(2, spend.purchaseCount)
    }

    @Test
    fun purchaseWithoutLinesIsAllUnallocated() {
        val spend = SpendAnalytics.month(listOf(PurchaseInput("p", LocalDate.of(2026, 3, 9), 75.5, emptyList())), march)
        assertEquals(75.5, spend.total, 1e-9)
        assertEquals(75.5, spend.unallocated, 1e-9)
        assertEquals(0.0, spend.planned, 0.0)
        assertEquals(emptyMap<String?, Double>(), spend.byCategory)
        assertEquals(1, spend.purchaseCount)
    }

    @Test
    fun emptyMonth() {
        val spend = SpendAnalytics.month(emptyList(), march)
        assertEquals(SpendAnalytics.MonthSpend(0.0, emptyMap(), 0.0, 0.0, 0.0, 0.0, 0), spend)
    }

    @Test
    fun budgetLevels() {
        assertEquals(BudgetStatus(BudgetLevel.NONE, 0.0, 0.0), Budget.status(0.0, 100.0))
        assertEquals(BudgetLevel.NONE, Budget.status(-5.0, 1.0).level)
        assertEquals(BudgetStatus(BudgetLevel.OK, 0.0, 1000.0), Budget.status(1000.0, 0.0))
        assertEquals(BudgetLevel.OK, Budget.status(1000.0, 799.99).level)
        assertEquals(BudgetLevel.WARN_80, Budget.status(1000.0, 800.0).level)
        assertEquals(BudgetLevel.WARN_80, Budget.status(1000.0, 999.99).level)
        assertEquals(BudgetLevel.OVER_100, Budget.status(1000.0, 1000.0).level)
        val over = Budget.status(1000.0, 1250.0)
        assertEquals(BudgetLevel.OVER_100, over.level)
        assertEquals(1.25, over.fraction, 1e-9)
        assertEquals(-250.0, over.remaining, 1e-9)
        val warn = Budget.status(5000.0, 4100.0)
        assertEquals(0.82, warn.fraction, 1e-9)
        assertEquals(900.0, warn.remaining, 1e-9)
    }
}
