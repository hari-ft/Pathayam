package com.ftapps.pathayam.domain.bill

import org.junit.Assert.assertEquals
import org.junit.Test

class BillRowsTest {

    @Test
    fun joinsSplitColumnsOnTheSameRow() {
        val lines = listOf(
            OcrLine("28.00", 400, 101, 460, 121),
            OcrLine("TATA SALT 1KG", 10, 100, 200, 120),
            OcrLine("1", 300, 102, 320, 122),
            OcrLine("SUGAR 1 KG", 10, 130, 180, 150),
            OcrLine("90.00", 400, 131, 460, 151),
            OcrLine("2", 300, 129, 320, 149),
        )
        assertEquals(listOf("TATA SALT 1KG 1 28.00", "SUGAR 1 KG 2 90.00"), BillRows.build(lines))
    }

    @Test
    fun toleratesSlightSkew() {
        val lines = listOf(
            OcrLine("Onion", 0, 100, 120, 120),
            OcrLine("1.250", 250, 106, 320, 126),
            OcrLine("50.00", 500, 112, 570, 132),
            OcrLine("Tomato", 0, 130, 120, 150),
            OcrLine("0.512", 250, 136, 320, 156),
            OcrLine("15.36", 500, 142, 570, 162),
            OcrLine("Potato", 0, 160, 120, 180),
            OcrLine("2.000", 250, 166, 320, 186),
            OcrLine("60.00", 500, 172, 570, 192),
        )
        assertEquals(
            listOf("Onion 1.250 50.00", "Tomato 0.512 15.36", "Potato 2.000 60.00"),
            BillRows.build(lines),
        )
    }

    @Test
    fun ordersPagesAndKeepsThemApart() {
        val lines = listOf(
            OcrLine("Total 503", 10, 100, 200, 120, page = 1),
            OcrLine("Bread", 10, 500, 100, 520, page = 0),
            OcrLine("45", 300, 500, 340, 520, page = 0),
            OcrLine("Milk", 10, 100, 100, 120, page = 0),
            OcrLine("54", 300, 101, 340, 121, page = 0),
        )
        assertEquals(listOf("Milk 54", "Bread 45", "Total 503"), BillRows.build(lines))
    }

    @Test
    fun keepsStackedLinesInTheSameColumnSeparate() {
        val lines = listOf(
            OcrLine("DOLO 650 TABLET", 10, 100, 200, 120),
            OcrLine("1 x 30.91", 12, 112, 150, 132),
        )
        assertEquals(listOf("DOLO 650 TABLET", "1 x 30.91"), BillRows.build(lines))
    }

    @Test
    fun ignoresBlankPiecesAndEmptyInput() {
        assertEquals(emptyList<String>(), BillRows.build(emptyList()))
        assertEquals(listOf("Milk"), BillRows.build(listOf(OcrLine("Milk", 0, 0, 50, 20), OcrLine("  ", 60, 0, 80, 20))))
    }
}
