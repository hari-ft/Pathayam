package com.ftapps.pathayam.domain.pack

import com.ftapps.pathayam.domain.units.PriceBasis
import com.ftapps.pathayam.domain.units.UnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackComparisonTest {

    private val delta = 1e-6

    @Test
    fun emptyListGivesEmptyResult() {
        assertTrue(PackComparison.compare(emptyList()).isEmpty())
    }

    @Test
    fun findsCheapestAcrossWeightUnitsAndPacks() {
        val results = PackComparison.compare(
            listOf(
                PackOption("Small", 60.0, 500.0, UnitKey.G),
                PackOption("Big", 100.0, 1.0, UnitKey.KG),
                PackOption("Family", 450.0, 2.0, UnitKey.PACK, 2.5, UnitKey.KG),
            ),
        )
        assertEquals(listOf("Small", "Big", "Family"), results.map { it.option.label })
        assertTrue(results.all { it.comparable })
        assertEquals(listOf(false, false, true), results.map { it.isCheapest })
        assertEquals(90.0, results[2].unitPrice!!.value, delta)
        assertEquals(PriceBasis.PER_KG, results[2].unitPrice!!.basis)
        assertEquals(100.0 / 3.0, results[0].percentMoreThanCheapest!!, delta)
        assertEquals(100.0 / 9.0, results[1].percentMoreThanCheapest!!, delta)
        assertEquals(0.0, results[2].percentMoreThanCheapest!!, delta)
    }

    @Test
    fun incomparableOptionsAreMarked() {
        val results = PackComparison.compare(
            listOf(
                PackOption("Oil 1L", 180.0, 1.0, UnitKey.L),
                PackOption("Oil 5kg tin", 800.0, 1.0, UnitKey.TIN, 5.0, UnitKey.KG),
                PackOption("Oil 500ml", 95.0, 500.0, UnitKey.ML),
            ),
        )
        assertTrue(results[0].comparable)
        assertTrue(results[0].isCheapest)
        assertFalse(results[1].comparable)
        assertFalse(results[1].isCheapest)
        assertNull(results[1].percentMoreThanCheapest)
        assertEquals(160.0, results[1].unitPrice!!.value, delta)
        assertTrue(results[2].comparable)
        assertEquals(100.0 * 10.0 / 180.0, results[2].percentMoreThanCheapest!!, delta)
    }

    @Test
    fun firstOptionWithoutPriceIsSkippedAsAnchor() {
        val results = PackComparison.compare(
            listOf(
                PackOption("Broken", 10.0, 0.0, UnitKey.KG),
                PackOption("Pkt A", 10.0, 1.0, UnitKey.PACKET),
                PackOption("Pkt B", 18.0, 2.0, UnitKey.PACKET),
                PackOption("Box", 5.0, 1.0, UnitKey.BOX),
            ),
        )
        assertNull(results[0].unitPrice)
        assertFalse(results[0].comparable)
        assertFalse(results[0].isCheapest)
        assertNull(results[0].percentMoreThanCheapest)
        assertTrue(results[1].comparable)
        assertTrue(results[2].comparable)
        assertTrue(results[2].isCheapest)
        assertEquals(100.0 / 9.0, results[1].percentMoreThanCheapest!!, delta)
        assertFalse(results[3].comparable)
        assertFalse(results[3].isCheapest)
    }

    @Test
    fun tiesAreAllCheapest() {
        val results = PackComparison.compare(
            listOf(
                PackOption("A", 50.0, 500.0, UnitKey.G),
                PackOption("B", 100.0, 1.0, UnitKey.KG),
            ),
        )
        assertTrue(results.all { it.isCheapest })
        assertTrue(results.all { it.percentMoreThanCheapest == 0.0 })
    }

    @Test
    fun freeOptionIsCheapestAndOthersHaveNoPercent() {
        val results = PackComparison.compare(
            listOf(
                PackOption("Free", 0.0, 1.0, UnitKey.PCS),
                PackOption("Paid", 10.0, 1.0, UnitKey.PCS),
            ),
        )
        assertTrue(results[0].isCheapest)
        assertEquals(0.0, results[0].percentMoreThanCheapest!!, delta)
        assertFalse(results[1].isCheapest)
        assertNull(results[1].percentMoreThanCheapest)
    }

    @Test
    fun allInvalidOptionsAreIncomparable() {
        val results = PackComparison.compare(listOf(PackOption("Bad", -1.0, 1.0, UnitKey.KG)))
        assertFalse(results[0].comparable)
        assertFalse(results[0].isCheapest)
        assertNull(results[0].unitPrice)
    }
}
