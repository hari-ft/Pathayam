package com.ftapps.pathayam.domain.units

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PricePerUnitTest {

    private val delta = 1e-9

    private fun assertPrice(expected: Double, basis: PriceBasis, unit: UnitKey, actual: UnitPrice?) {
        requireNotNull(actual)
        assertEquals(expected, actual.value, delta)
        assertEquals(basis, actual.basis)
        assertEquals(unit, actual.unit)
    }

    @Test
    fun weightIsPerKg() {
        assertPrice(120.0, PriceBasis.PER_KG, UnitKey.KG, PricePerUnit.of(60.0, 500.0, UnitKey.G))
        assertPrice(55.0, PriceBasis.PER_KG, UnitKey.KG, PricePerUnit.of(275.0, 5.0, UnitKey.KG))
    }

    @Test
    fun volumeIsPerLitre() {
        assertPrice(60.0, PriceBasis.PER_LITRE, UnitKey.L, PricePerUnit.of(30.0, 500.0, UnitKey.ML))
        assertPrice(180.0, PriceBasis.PER_LITRE, UnitKey.L, PricePerUnit.of(360.0, 2.0, UnitKey.L))
    }

    @Test
    fun piecesAndDozen() {
        assertPrice(5.0, PriceBasis.PER_PIECE, UnitKey.PCS, PricePerUnit.of(30.0, 6.0, UnitKey.PCS))
        assertPrice(6.0, PriceBasis.PER_PIECE, UnitKey.PCS, PricePerUnit.of(72.0, 1.0, UnitKey.DOZEN))
        assertPrice(5.0, PriceBasis.PER_PIECE, UnitKey.PCS, PricePerUnit.of(30.0, 0.5, UnitKey.DOZEN))
    }

    @Test
    fun containerWithPackSizeConverts() {
        assertPrice(100.0, PriceBasis.PER_KG, UnitKey.KG, PricePerUnit.of(100.0, 2.0, UnitKey.PACK, 500.0, UnitKey.G))
        assertPrice(50.0, PriceBasis.PER_LITRE, UnitKey.L, PricePerUnit.of(50.0, 1.0, UnitKey.BOTTLE, 1.0, UnitKey.L))
        assertPrice(2.0, PriceBasis.PER_PIECE, UnitKey.PCS, PricePerUnit.of(40.0, 2.0, UnitKey.BOX, 10.0, UnitKey.PCS))
        assertPrice(2.5, PriceBasis.PER_PIECE, UnitKey.PCS, PricePerUnit.of(30.0, 1.0, UnitKey.BOX, 1.0, UnitKey.DOZEN))
        assertPrice(200.0, PriceBasis.PER_LITRE, UnitKey.L, PricePerUnit.of(80.0, 2.0, UnitKey.TIN, 200.0, UnitKey.ML))
    }

    @Test
    fun containerWithoutPackSizeIsPerUnit() {
        assertPrice(10.0, PriceBasis.PER_UNIT, UnitKey.PACKET, PricePerUnit.of(30.0, 3.0, UnitKey.PACKET))
        assertPrice(20.0, PriceBasis.PER_UNIT, UnitKey.BUNCH, PricePerUnit.of(20.0, 1.0, UnitKey.BUNCH, 500.0, null))
        assertPrice(20.0, PriceBasis.PER_UNIT, UnitKey.BUNCH, PricePerUnit.of(20.0, 1.0, UnitKey.BUNCH, null, UnitKey.G))
    }

    @Test
    fun containerOfContainersIsPerInnerUnit() {
        assertPrice(5.0, PriceBasis.PER_UNIT, UnitKey.PACKET, PricePerUnit.of(50.0, 1.0, UnitKey.BOX, 10.0, UnitKey.PACKET))
    }

    @Test
    fun packSizeIgnoredForDirectUnits() {
        assertPrice(100.0, PriceBasis.PER_KG, UnitKey.KG, PricePerUnit.of(100.0, 1.0, UnitKey.KG, 500.0, UnitKey.G))
    }

    @Test
    fun invalidInputsReturnNull() {
        assertNull(PricePerUnit.of(10.0, 0.0, UnitKey.KG))
        assertNull(PricePerUnit.of(10.0, -1.0, UnitKey.KG))
        assertNull(PricePerUnit.of(-1.0, 1.0, UnitKey.KG))
        assertNull(PricePerUnit.of(Double.NaN, 1.0, UnitKey.KG))
        assertNull(PricePerUnit.of(10.0, 1.0, UnitKey.PACK, 0.0, UnitKey.G))
        assertNull(PricePerUnit.of(10.0, 1.0, UnitKey.PACK, -5.0, UnitKey.G))
    }

    @Test
    fun zeroPriceIsAllowed() {
        assertPrice(0.0, PriceBasis.PER_KG, UnitKey.KG, PricePerUnit.of(0.0, 1.0, UnitKey.KG))
    }

    @Test
    fun comparableRules() {
        val perKgA = PricePerUnit.of(100.0, 1.0, UnitKey.KG)!!
        val perKgB = PricePerUnit.of(60.0, 500.0, UnitKey.G)!!
        val perLitre = PricePerUnit.of(60.0, 1.0, UnitKey.L)!!
        val perPiece = PricePerUnit.of(60.0, 1.0, UnitKey.DOZEN)!!
        val packetA = PricePerUnit.of(10.0, 1.0, UnitKey.PACKET)!!
        val packetB = PricePerUnit.of(25.0, 2.0, UnitKey.PACKET)!!
        val box = PricePerUnit.of(25.0, 2.0, UnitKey.BOX)!!
        assertTrue(PricePerUnit.comparable(perKgA, perKgB))
        assertFalse(PricePerUnit.comparable(perKgA, perLitre))
        assertFalse(PricePerUnit.comparable(perKgA, perPiece))
        assertTrue(PricePerUnit.comparable(packetA, packetB))
        assertFalse(PricePerUnit.comparable(packetA, box))
        assertFalse(PricePerUnit.comparable(packetA, perPiece))
    }
}
