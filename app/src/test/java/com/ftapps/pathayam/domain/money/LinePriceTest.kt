package com.ftapps.pathayam.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinePriceTest {

    @Test
    fun unitPriceIsAmountDividedByQuantity() {
        assertEquals(70.0, LinePrice.unitPrice(210.0, 3.0)!!, 0.0)
        assertEquals(33.33, LinePrice.unitPrice(100.0, 3.0)!!, 0.0)
        assertEquals(240.0, LinePrice.unitPrice(120.0, 0.5)!!, 0.0)
    }

    @Test
    fun unitPriceIsMissingForZeroOrBadInput() {
        assertNull(LinePrice.unitPrice(210.0, 0.0))
        assertNull(LinePrice.unitPrice(210.0, -1.0))
        assertNull(LinePrice.unitPrice(-5.0, 2.0))
        assertNull(LinePrice.unitPrice(Double.NaN, 2.0))
    }

    @Test
    fun mrpDifferenceIsPositiveWhenPaidBelowMrp() {
        assertEquals(10.0, LinePrice.mrpDifference(80.0, 70.0)!!, 0.0)
        assertEquals(-5.0, LinePrice.mrpDifference(80.0, 85.0)!!, 0.0)
        assertEquals(0.0, LinePrice.mrpDifference(80.0, 80.001)!!, 0.0)
    }

    @Test
    fun mrpDifferenceIsMissingWithoutMrpOrUnitPrice() {
        assertNull(LinePrice.mrpDifference(null, 70.0))
        assertNull(LinePrice.mrpDifference(80.0, null))
        assertNull(LinePrice.mrpDifference(0.0, 70.0))
    }

    @Test
    fun quantityOfOneIsDetected() {
        assertFalse(LinePrice.differsFromQuantityOfOne(1.0))
        assertTrue(LinePrice.differsFromQuantityOfOne(3.0))
        assertTrue(LinePrice.differsFromQuantityOfOne(0.5))
    }
}
