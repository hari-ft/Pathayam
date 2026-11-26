package com.ftapps.pathayam.domain.units

import org.junit.Assert.assertEquals
import org.junit.Test

class QuantityWritesTest {

    @Test
    fun plusOnPositiveStockIncrements() {
        assertEquals(QuantityWrite.Increment(1.0), QuantityWrites.forDelta(2.0, 1.0))
    }

    @Test
    fun plusOnZeroStockIncrementsSoTwoPhonesBothCount() {
        assertEquals(QuantityWrite.Increment(1.0), QuantityWrites.forDelta(0.0, 1.0))
    }

    @Test
    fun minusThatWouldReachZeroAssignsZero() {
        assertEquals(QuantityWrite.Assign(0.0), QuantityWrites.forDelta(1.0, -1.0))
        assertEquals(QuantityWrite.Assign(0.0), QuantityWrites.forDelta(0.5, -1.0))
    }

    @Test
    fun minusThatStaysPositiveIncrements() {
        assertEquals(QuantityWrite.Increment(-1.0), QuantityWrites.forDelta(3.0, -1.0))
    }

    @Test
    fun plusOnStoredNegativeAssignsFromZero() {
        assertEquals(QuantityWrite.Assign(1.0), QuantityWrites.forDelta(-2.0, 1.0))
    }

    @Test
    fun minusOnStoredNegativeAssignsZero() {
        assertEquals(QuantityWrite.Assign(0.0), QuantityWrites.forDelta(-1.0, -1.0))
    }

    @Test
    fun targetUsesDifferenceFromShownStock() {
        assertEquals(QuantityWrite.Increment(3.0), QuantityWrites.forTarget(2.0, 5.0))
        assertEquals(QuantityWrite.Assign(0.0), QuantityWrites.forTarget(2.0, 0.0))
        assertEquals(QuantityWrite.Assign(4.0), QuantityWrites.forTarget(-3.0, 4.0))
    }
}
