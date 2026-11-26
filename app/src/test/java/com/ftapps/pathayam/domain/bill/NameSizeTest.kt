package com.ftapps.pathayam.domain.bill

import com.ftapps.pathayam.domain.units.Measure
import com.ftapps.pathayam.domain.units.UnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameSizeTest {

    @Test
    fun findsSizeWrittenInName() {
        assertEquals(Measure(100.0, UnitKey.G), NameSize.sizeIn("Amul Butter 100g"))
        assertEquals(Measure(250.0, UnitKey.G), NameSize.sizeIn("Chilli 250 g"))
        assertEquals(Measure(1.5, UnitKey.L), NameSize.sizeIn("Sunflower Oil 1,5 Ltr"))
        assertEquals(Measure(500.0, UnitKey.ML), NameSize.sizeIn("FRSH MLK 500ML"))
        assertEquals(Measure(200.0, UnitKey.G), NameSize.sizeIn("Dal 200 grm"))
    }

    @Test
    fun ignoresTextWithoutWeightOrVolume() {
        assertNull(NameSize.sizeIn("Marie Biscuit"))
        assertNull(NameSize.sizeIn("Eggs 6 pcs"))
        assertNull(NameSize.sizeIn("Model G5"))
    }

    @Test
    fun readUnitIsKept() {
        assertEquals(LineQuantity(2.0, UnitKey.KG), NameSize.lineQuantity("Onion", 2.0, UnitKey.KG, UnitKey.G))
    }

    @Test
    fun sizeInNameConvertsToItemUnit() {
        assertEquals(LineQuantity(200.0, UnitKey.G), NameSize.lineQuantity("Amul Butter 100g", 2.0, null, UnitKey.G))
        val kilos = NameSize.lineQuantity("Chilli 250 g", 1.0, null, UnitKey.KG)
        assertEquals(UnitKey.KG, kilos.unit)
        assertEquals(0.25, kilos.quantity, 1e-9)
    }

    @Test
    fun sizeOfOtherKindIsKeptSoMismatchIsFlagged() {
        assertEquals(LineQuantity(500.0, UnitKey.ML), NameSize.lineQuantity("Milk 500ml", 1.0, null, UnitKey.KG))
    }

    @Test
    fun weightItemWithoutSizeFallsBackToPieces() {
        assertEquals(LineQuantity(1.0, UnitKey.PCS), NameSize.lineQuantity("Amul Butter", 1.0, null, UnitKey.G))
    }

    @Test
    fun countedItemKeepsItsUnit() {
        assertEquals(LineQuantity(3.0, UnitKey.PACKET), NameSize.lineQuantity("Maggi 70g", 3.0, null, UnitKey.PACKET))
    }

    @Test
    fun newProductTakesSizeFromName() {
        assertEquals(LineQuantity(250.0, UnitKey.G), NameSize.lineQuantity("Chilli 250 g", 1.0, null, null))
        assertEquals(LineQuantity(1.0, UnitKey.PCS), NameSize.lineQuantity("Soap", 1.0, null, null))
    }
}
