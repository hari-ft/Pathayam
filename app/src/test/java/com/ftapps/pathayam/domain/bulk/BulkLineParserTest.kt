package com.ftapps.pathayam.domain.bulk

import com.ftapps.pathayam.domain.units.UnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkLineParserTest {

    private fun single(text: String): BulkLine {
        val lines = BulkLineParser.parse(text)
        assertEquals("lines for '$text'", 1, lines.size)
        return lines[0]
    }

    private fun check(text: String, name: String, quantity: Double?, unit: UnitKey?) {
        val line = single(text)
        assertEquals("name for '$text'", name, line.name)
        if (quantity == null) {
            assertNull("quantity for '$text'", line.quantity)
        } else {
            assertEquals("quantity for '$text'", quantity, line.quantity!!, 1e-9)
        }
        assertEquals("unit for '$text'", unit, line.unit)
    }

    @Test
    fun emptyAndBlankInput() {
        assertTrue(BulkLineParser.parse("").isEmpty())
        assertTrue(BulkLineParser.parse("\n  \n\t\n").isEmpty())
    }

    @Test
    fun oneItemPerLineWithMixedLineEndings() {
        val lines = BulkLineParser.parse("rice\r\nsugar\n\noil\rsalt")
        assertEquals(listOf("Rice", "Sugar", "Oil", "Salt"), lines.map { it.name })
    }

    @Test
    fun rawKeepsOriginalTrimmedLine() {
        assertEquals("- 2 kg rice", single("  - 2 kg rice  ").raw)
    }

    @Test
    fun plainNameIsCapitalised() {
        check("rice", "Rice", null, null)
        check("toor dal", "Toor dal", null, null)
        check("iPhone charger", "IPhone charger", null, null)
        check("Basmati RICE", "Basmati RICE", null, null)
    }

    @Test
    fun quantityAtStart() {
        check("2 kg rice", "Rice", 2.0, UnitKey.KG)
        check("500g sugar", "Sugar", 500.0, UnitKey.G)
        check("1/2 kg tomato", "Tomato", 0.5, UnitKey.KG)
        check("½ kg onion", "Onion", 0.5, UnitKey.KG)
        check("3 eggs", "Eggs", 3.0, null)
        check("1.5 L milk", "Milk", 1.5, UnitKey.L)
        check("2 pkt bread", "Bread", 2.0, UnitKey.PACKET)
    }

    @Test
    fun quantityAtEnd() {
        check("rice 2kg", "Rice", 2.0, UnitKey.KG)
        check("rice - 2 kg", "Rice", 2.0, UnitKey.KG)
        check("Rice: 2 kg", "Rice", 2.0, UnitKey.KG)
        check("milk 2 packet", "Milk", 2.0, UnitKey.PACKET)
        check("Coconut oil 1 ltr", "Coconut oil", 1.0, UnitKey.L)
        check("bananas 1 dozen", "Bananas", 1.0, UnitKey.DOZEN)
        check("curry leaves 2 kattu", "Curry leaves", 2.0, UnitKey.BUNCH)
        check("atta 1,000 g", "Atta", 1000.0, UnitKey.G)
        check("atta 1 1/2 kg", "Atta", 1.5, UnitKey.KG)
        check("soap 3", "Soap", 3.0, null)
        check("soap, 3 nos", "Soap", 3.0, UnitKey.PCS)
    }

    @Test
    fun multiplierForms() {
        check("rice x2", "Rice", 2.0, null)
        check("rice x 2", "Rice", 2.0, null)
        check("rice × 3", "Rice", 3.0, null)
        check("2x rice", "Rice", 2.0, null)
        check("2 x rice", "Rice", 2.0, null)
        check("rice (2)", "Rice", 2.0, null)
        check("rice (2 kg)", "Rice", 2.0, UnitKey.KG)
    }

    @Test
    fun nonQuantityWordsStayInName() {
        check("Dal (toor)", "Dal (toor)", null, null)
        check("7up", "7up", null, null)
        check("A2 milk", "A2 milk", null, null)
        check("rice 2 bags", "Rice 2 bags", null, null)
        check("box", "Box", null, null)
        check("2 kg", "2 kg", null, null)
    }

    @Test
    fun bulletsAreStripped() {
        check("- rice", "Rice", null, null)
        check("* rice", "Rice", null, null)
        check("• rice", "Rice", null, null)
        check("· rice", "Rice", null, null)
        check("➤ rice", "Rice", null, null)
        check("1. rice", "Rice", null, null)
        check("12) rice", "Rice", null, null)
        check("1 - rice", "Rice", null, null)
        check("3. 2 kg rice", "Rice", 2.0, UnitKey.KG)
        check("- 1.5 kg sugar", "Sugar", 1.5, UnitKey.KG)
    }

    @Test
    fun checkboxesAreStripped() {
        check("[ ] rice", "Rice", null, null)
        check("[x] rice", "Rice", null, null)
        check("[X] rice 2kg", "Rice", 2.0, UnitKey.KG)
        check("☐ rice", "Rice", null, null)
        check("✅ rice", "Rice", null, null)
        check("✔ rice", "Rice", null, null)
        check("✔️ rice", "Rice", null, null)
        check("- [ ] rice", "Rice", null, null)
    }

    @Test
    fun emojiAreStripped() {
        check("🍚 rice 2kg", "Rice", 2.0, UnitKey.KG)
        check("tomato 🍅 1 kg", "Tomato", 1.0, UnitKey.KG)
        check("👍🏽 milk", "Milk", null, null)
        check("🧑‍🍳 cook book", "Cook book", null, null)
        check("onion ❤️", "Onion", null, null)
    }

    @Test
    fun whatsappExportPrefixesAreStripped() {
        check("[26/11/26, 9:15 am] Amma: rice 2 kg", "Rice", 2.0, UnitKey.KG)
        check("[26/11/26, 9:15 am] Amma: rice 2 kg", "Rice", 2.0, UnitKey.KG)
        check("[26/11/2026, 21:15:02] Amma: 1 kg sugar", "Sugar", 1.0, UnitKey.KG)
        check("26/11/2026, 21:15 - Amma: milk 2 packet", "Milk", 2.0, UnitKey.PACKET)
        check("26/11/26, 9:15 pm - Achan K: - eggs x12", "Eggs", 12.0, null)
    }

    @Test
    fun whatsappPrefixWithNothingAfterIsSkipped() {
        assertTrue(BulkLineParser.parse("[26/11/26, 9:15 am] Amma: ").isEmpty())
    }

    @Test
    fun headingLinesAreSkipped() {
        val lines = BulkLineParser.parse("Vegetables:\n- tomato 1 kg\nGrocery 🛒:\n- rice 5kg")
        assertEquals(listOf("Tomato", "Rice"), lines.map { it.name })
        assertEquals(5.0, lines[1].quantity!!, 1e-9)
    }

    @Test
    fun onlyMarkersOrEmojiAreSkipped() {
        assertTrue(BulkLineParser.parse("-\n✅\n[ ]\n🍅🍅").isEmpty())
    }

    @Test
    fun capitalisesNonLatinNamesSafely() {
        check("അരി 2 kg", "അരി", 2.0, UnitKey.KG)
    }

    @Test
    fun fullWhatsappListExample() {
        val text = """
            [26/11/26, 9:15 am] Amma: Things to buy:
            1. Rice 5 kg
            2. Sugar - 1 kg
            3. Milk 2 packet
            4. Eggs x12
            5. 1/2 kg tomato
            6. Coriander (1)
        """.trimIndent()
        val lines = BulkLineParser.parse(text)
        assertEquals(listOf("Rice", "Sugar", "Milk", "Eggs", "Tomato", "Coriander"), lines.map { it.name })
        assertEquals(listOf(5.0, 1.0, 2.0, 12.0, 0.5, 1.0), lines.map { it.quantity })
        assertEquals(
            listOf(UnitKey.KG, UnitKey.KG, UnitKey.PACKET, null, UnitKey.KG, null),
            lines.map { it.unit },
        )
    }
}
