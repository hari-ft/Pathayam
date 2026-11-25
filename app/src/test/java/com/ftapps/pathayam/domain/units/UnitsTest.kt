package com.ftapps.pathayam.domain.units

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitsTest {

    private val delta = 1e-9

    @Test
    fun unitKeyKindsAndKeys() {
        assertEquals(12, UnitKey.entries.size)
        assertEquals("L", UnitKey.L.key)
        assertEquals(UnitKind.WEIGHT, UnitKey.G.kind)
        assertEquals(UnitKind.VOLUME, UnitKey.ML.kind)
        assertEquals(UnitKind.COUNT, UnitKey.DOZEN.kind)
        assertEquals(UnitKind.COUNT, UnitKey.BUNCH.kind)
    }

    @Test
    fun fromKeyIsCaseInsensitive() {
        assertEquals(UnitKey.L, UnitKey.fromKey("L"))
        assertEquals(UnitKey.L, UnitKey.fromKey("l"))
        assertEquals(UnitKey.KG, UnitKey.fromKey("KG"))
        assertEquals(UnitKey.PACKET, UnitKey.fromKey("Packet"))
        assertEquals(UnitKey.ML, UnitKey.fromKey(" ml "))
        assertNull(UnitKey.fromKey("kgs"))
        assertNull(UnitKey.fromKey(""))
    }

    @Test
    fun everyKeyRoundTripsThroughFromKey() {
        UnitKey.entries.forEach { assertEquals(it, UnitKey.fromKey(it.key)) }
    }

    @Test
    fun convertSameUnitIsIdentity() {
        UnitKey.entries.forEach { assertEquals(3.5, Units.convert(3.5, it, it)!!, delta) }
    }

    @Test
    fun convertWeightAndVolume() {
        assertEquals(500.0, Units.convert(0.5, UnitKey.KG, UnitKey.G)!!, delta)
        assertEquals(0.25, Units.convert(250.0, UnitKey.G, UnitKey.KG)!!, delta)
        assertEquals(1500.0, Units.convert(1.5, UnitKey.L, UnitKey.ML)!!, delta)
        assertEquals(0.2, Units.convert(200.0, UnitKey.ML, UnitKey.L)!!, delta)
    }

    @Test
    fun convertMismatchReturnsNull() {
        assertNull(Units.convert(1.0, UnitKey.KG, UnitKey.L))
        assertNull(Units.convert(1.0, UnitKey.G, UnitKey.ML))
        assertNull(Units.convert(1.0, UnitKey.PCS, UnitKey.DOZEN))
        assertNull(Units.convert(1.0, UnitKey.PACK, UnitKey.PACKET))
        assertNull(Units.convert(1.0, UnitKey.PCS, UnitKey.KG))
    }

    @Test
    fun compatibleUnits() {
        assertTrue(Units.compatible(UnitKey.KG, UnitKey.G))
        assertTrue(Units.compatible(UnitKey.ML, UnitKey.L))
        assertTrue(Units.compatible(UnitKey.BOX, UnitKey.BOX))
        assertFalse(Units.compatible(UnitKey.KG, UnitKey.ML))
        assertFalse(Units.compatible(UnitKey.PCS, UnitKey.DOZEN))
        assertFalse(Units.compatible(UnitKey.BOTTLE, UnitKey.L))
    }

    @Test
    fun parseUnitAliases() {
        val expected = mapOf(
            UnitKey.KG to listOf("kg", "kgs", "kilo", "kilos", "kilogram", "kilograms", "KG", "Kg."),
            UnitKey.G to listOf("g", "gm", "gms", "gr", "gram", "grams", "GMS", "gm."),
            UnitKey.L to listOf("l", "L", "lt", "ltr", "ltrs", "litre", "litres", "liter", "liters", "Ltr."),
            UnitKey.ML to listOf("ml", "mls", "millilitre", "millilitres", "ML"),
            UnitKey.PCS to listOf("pc", "pcs", "piece", "pieces", "nos", "no", "ea", "each", "Nos."),
            UnitKey.PACKET to listOf("pkt", "pkts", "packet", "packets", "Pkt."),
            UnitKey.PACK to listOf("pack", "packs", "pk"),
            UnitKey.BOTTLE to listOf("btl", "bottle", "bottles"),
            UnitKey.BOX to listOf("box", "boxes"),
            UnitKey.TIN to listOf("tin", "tins", "can", "cans"),
            UnitKey.BUNCH to listOf("bunch", "bunches", "kattu"),
            UnitKey.DOZEN to listOf("dozen", "doz", "dz", "Doz."),
        )
        expected.forEach { (unit, aliases) ->
            aliases.forEach { assertEquals("alias $it", unit, Units.parseUnit(it)) }
        }
    }

    @Test
    fun parseUnitRejectsUnknown() {
        assertNull(Units.parseUnit(""))
        assertNull(Units.parseUnit("..."))
        assertNull(Units.parseUnit("bag"))
        assertNull(Units.parseUnit("kgg"))
    }

    @Test
    fun parseQuantityForms() {
        assertEquals(2.0, Units.parseQuantity("2")!!, delta)
        assertEquals(1.5, Units.parseQuantity("1.5")!!, delta)
        assertEquals(0.5, Units.parseQuantity(".5")!!, delta)
        assertEquals(0.5, Units.parseQuantity("1/2")!!, delta)
        assertEquals(1.5, Units.parseQuantity("1 1/2")!!, delta)
        assertEquals(0.5, Units.parseQuantity("½")!!, delta)
        assertEquals(1.5, Units.parseQuantity("1½")!!, delta)
        assertEquals(2.25, Units.parseQuantity("2 ¼")!!, delta)
        assertEquals(1000.0, Units.parseQuantity("1,000")!!, delta)
        assertEquals(1234567.5, Units.parseQuantity("1,234,567.5")!!, delta)
        assertNull(Units.parseQuantity("1/0"))
        assertNull(Units.parseQuantity("1,00"))
        assertNull(Units.parseQuantity("abc"))
        assertNull(Units.parseQuantity(""))
    }

    @Test
    fun parseMeasureForms() {
        assertEquals(Measure(500.0, UnitKey.G), Units.parseMeasure("500g"))
        assertEquals(Measure(1.5, UnitKey.KG), Units.parseMeasure("1.5 kg"))
        assertEquals(Measure(0.5, UnitKey.KG), Units.parseMeasure("1/2 kg"))
        assertEquals(Measure(0.5, UnitKey.KG), Units.parseMeasure("½ kg"))
        assertEquals(Measure(2.0, null), Units.parseMeasure("2"))
        assertEquals(Measure(2.0, UnitKey.PCS), Units.parseMeasure("2 pcs"))
        assertEquals(Measure(1000.0, UnitKey.G), Units.parseMeasure("1,000 g"))
        assertEquals(Measure(1.0, UnitKey.L), Units.parseMeasure("1L"))
        assertEquals(Measure(2.0, UnitKey.KG), Units.parseMeasure(" 2 Kgs. "))
        assertEquals(Measure(1.5, UnitKey.KG), Units.parseMeasure("1 1/2 kg"))
        assertEquals(Measure(3.0, UnitKey.BUNCH), Units.parseMeasure("3 kattu"))
    }

    @Test
    fun parseMeasureRejectsBadInput() {
        assertNull(Units.parseMeasure(""))
        assertNull(Units.parseMeasure("kg"))
        assertNull(Units.parseMeasure("2 bags"))
        assertNull(Units.parseMeasure("rice"))
        assertNull(Units.parseMeasure("2 kg rice"))
    }

    @Test
    fun formatTrimsTrailingZeros() {
        assertEquals("2", Units.format(2.0))
        assertEquals("1.25", Units.format(1.25))
        assertEquals("0.5", Units.format(0.5))
        assertEquals("0.333", Units.format(1.0 / 3.0))
        assertEquals("0.667", Units.format(2.0 / 3.0))
        assertEquals("1000", Units.format(1000.0))
        assertEquals("0", Units.format(0.0))
        assertEquals("0", Units.format(0.0001))
        assertEquals("1", Units.format(0.9999))
        assertEquals("0.3", Units.format(0.1 + 0.2))
        assertEquals("-1.5", Units.format(-1.5))
    }
}
