package com.ftapps.pathayam.domain.money

import com.ftapps.pathayam.domain.money.TripSummaryCalculator.PlannedItem
import com.ftapps.pathayam.domain.money.TripSummaryCalculator.TripLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripSummaryCalculatorTest {

    @Test
    fun summariseSplitsPlannedMissedAndUnplanned() {
        val buyList = listOf(
            PlannedItem("rice", "Rice"),
            PlannedItem("dal", "Dal"),
            PlannedItem("soap", "Soap"),
        )
        val rice = TripLine("rice", "Rice", true, 240.0, 4.0, 65.0, 60.0, 55.0)
        val dal = TripLine("dal", "Dal", true, 130.0, 1.0, 125.0, 130.0, 130.0)
        val chips = TripLine("chips", "Chips", false, 20.0, 1.0, 20.0, 20.0, 18.0)
        val unknown = TripLine(null, "Mystery", false, 35.0, 1.0, 50.0, null, 30.0)
        val summary = TripSummaryCalculator.summarise(buyList, listOf(rice, dal, chips, unknown), 430.0)
        assertEquals(listOf(rice, dal), summary.plannedBought)
        assertEquals(listOf(PlannedItem("soap", "Soap")), summary.plannedMissed)
        assertEquals(listOf(chips, unknown), summary.unplannedBought)
        assertEquals(430.0, summary.totalPaid, 0.0)
        assertEquals(35.0, summary.savedVsMrp, 1e-9)
        assertEquals(listOf(rice, chips), summary.costlierThanLast)
    }

    @Test
    fun boughtUnplannedLineStillCountsForBuyListItem() {
        val buyList = listOf(PlannedItem("milk", "Milk"))
        val line = TripLine("milk", "Milk", false, 30.0, 1.0, null, null, null)
        val summary = TripSummaryCalculator.summarise(buyList, listOf(line), 30.0)
        assertTrue(summary.plannedMissed.isEmpty())
        assertEquals(0.0, summary.savedVsMrp, 0.0)
        assertTrue(summary.costlierThanLast.isEmpty())
    }

    @Test
    fun emptyTripMissesEverything() {
        val buyList = listOf(PlannedItem("a", "A"), PlannedItem("b", "B"))
        val summary = TripSummaryCalculator.summarise(buyList, emptyList(), 0.0)
        assertEquals(buyList, summary.plannedMissed)
        assertTrue(summary.plannedBought.isEmpty())
        assertTrue(summary.unplannedBought.isEmpty())
    }

    @Test
    fun runningTotalUsesNeededQuantityOrOne() {
        val result = RunningTotal.of(
            listOf(
                RunningTotal.Entry(2.5, 60.0),
                RunningTotal.Entry(0.0, 40.0),
                RunningTotal.Entry(-3.0, 10.0),
                RunningTotal.Entry(3.0, null),
                RunningTotal.Entry(1.0, null),
            ),
        )
        assertEquals(200.0, result.total, 1e-9)
        assertEquals(2, result.unknownCount)
    }

    @Test
    fun runningTotalEmpty() {
        assertEquals(RunningTotal.Result(0.0, 0), RunningTotal.of(emptyList()))
    }
}
