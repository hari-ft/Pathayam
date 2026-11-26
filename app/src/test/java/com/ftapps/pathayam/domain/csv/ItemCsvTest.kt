package com.ftapps.pathayam.domain.csv

import com.ftapps.pathayam.domain.units.UnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemCsvTest {

    private val fullRow = ItemCsvRow(
        name = "Basmati rice, aged",
        category = "Grocery",
        subcategory = "Rice",
        quantity = 2.5,
        unit = UnitKey.KG,
        packSize = 500.0,
        packUnit = UnitKey.G,
        location = "Kitchen \"top\" shelf",
        notes = "Buy from\nthe big shop",
        onBuyList = true,
        neededQuantity = 1.25,
        urgent = true,
        favourite = false,
        archived = false,
        usualShop = "Supermarket",
        lastPrice = 145.5,
    )

    private val minimalRow = ItemCsvRow(
        name = "Milk",
        category = null,
        subcategory = null,
        quantity = 0.0,
        unit = UnitKey.L,
        packSize = null,
        packUnit = null,
        location = null,
        notes = null,
        onBuyList = false,
        neededQuantity = null,
        urgent = false,
        favourite = true,
        archived = true,
        usualShop = null,
        lastPrice = null,
    )

    @Test
    fun headerLayout() {
        assertEquals(16, ItemCsv.HEADER.size)
        assertEquals("name", ItemCsv.HEADER.first())
        assertEquals("last_price", ItemCsv.HEADER.last())
    }

    @Test
    fun exportWritesHeaderAndRows() {
        val text = ItemCsv.export(listOf(minimalRow))
        val lines = text.split("\r\n")
        assertEquals(ItemCsv.HEADER.joinToString(","), lines[0])
        assertEquals("Milk,,,0,L,,,,,no,,no,yes,yes,,", lines[1])
        assertEquals("", lines[2])
    }

    @Test
    fun exportWithNoRowsIsHeaderOnly() {
        assertEquals(ItemCsv.HEADER.joinToString(",") + "\r\n", ItemCsv.export(emptyList()))
    }

    @Test
    fun exportThenImportRoundTrips() {
        val rows = listOf(fullRow, minimalRow, fullRow.copy(name = "അരി", unit = UnitKey.DOZEN, quantity = 0.333))
        val result = ItemCsv.import(ItemCsv.export(rows))
        assertTrue(result.errors.isEmpty())
        assertEquals(rows, result.rows.map { it.copy(lineNumber = 0, filled = emptySet()) })
    }

    @Test
    fun everyUnitRoundTrips() {
        val rows = UnitKey.entries.map { minimalRow.copy(name = it.key, unit = it, packUnit = it, packSize = 1.0) }
        assertEquals(rows, ItemCsv.import(ItemCsv.export(rows)).rows.map { it.copy(lineNumber = 0, filled = emptySet()) })
    }

    @Test
    fun onlyNameRequiredAndDefaultsApplied() {
        val result = ItemCsv.import("Name\nSugar\n")
        assertTrue(result.errors.isEmpty())
        val row = result.rows.single()
        assertEquals("Sugar", row.name)
        assertEquals(0.0, row.quantity, 0.0)
        assertEquals(UnitKey.PCS, row.unit)
        assertNull(row.category)
        assertNull(row.packSize)
        assertNull(row.packUnit)
        assertFalse(row.onBuyList)
        assertFalse(row.urgent)
        assertNull(row.lastPrice)
    }

    @Test
    fun headerIsCaseInsensitiveOrderIndependentAndIgnoresUnknownColumns() {
        val text = "﻿UNIT,Colour,Quantity,NAME,Pack Size,pack-unit,On_Buy_List\r\nkgs,red,3,Atta,5,KG,Yes\r\n"
        val result = ItemCsv.import(text)
        assertTrue(result.errors.isEmpty())
        val row = result.rows.single()
        assertEquals("Atta", row.name)
        assertEquals(3.0, row.quantity, 0.0)
        assertEquals(UnitKey.KG, row.unit)
        assertEquals(5.0, row.packSize!!, 0.0)
        assertEquals(UnitKey.KG, row.packUnit)
        assertTrue(row.onBuyList)
    }

    @Test
    fun booleanWords() {
        val trueValues = listOf("true", "TRUE", "yes", "Y", "y", "1")
        val falseValues = listOf("false", "No", "n", "0", "", "  ")
        trueValues.forEach {
            assertTrue(it, ItemCsv.import("name,urgent\nx,$it\n").rows.single().urgent)
        }
        falseValues.forEach {
            assertFalse(it, ItemCsv.import("name,urgent\nx,$it\n").rows.single().urgent)
        }
    }

    @Test
    fun missingHeaderWhenEmptyOrNoNameColumn() {
        assertEquals(listOf(CsvRowError(1, CsvError.MISSING_HEADER)), ItemCsv.import("").errors)
        val noName = ItemCsv.import("title,unit\nRice,kg\n")
        assertEquals(listOf(CsvRowError(1, CsvError.MISSING_HEADER)), noName.errors)
        assertTrue(noName.rows.isEmpty())
    }

    @Test
    fun rowErrorsAreReportedWithLineNumbersAndGoodRowsKept() {
        val text = listOf(
            "name,quantity,unit,urgent,last_price,pack_unit",
            "Rice,2,kg,no,50,",
            ",1,kg,no,,",
            "Sugar,two,kg,no,,",
            "Oil,1,barrel,no,,",
            "Salt,1,kg,maybe,,",
            "Dal,1,kg,no,-5,",
            "Ghee,1,tin,no,,jar",
            "",
            "Tea,0.25,kg,y,120.5,",
        ).joinToString("\n")
        val result = ItemCsv.import(text)
        assertEquals(listOf("Rice", "Tea"), result.rows.map { it.name })
        assertEquals(
            listOf(
                CsvRowError(3, CsvError.MISSING_NAME),
                CsvRowError(4, CsvError.BAD_NUMBER),
                CsvRowError(5, CsvError.UNKNOWN_UNIT),
                CsvRowError(6, CsvError.BAD_BOOLEAN),
                CsvRowError(7, CsvError.BAD_NUMBER),
                CsvRowError(8, CsvError.UNKNOWN_UNIT),
            ),
            result.errors,
        )
    }

    @Test
    fun blankRowsAreSkippedWithoutErrors() {
        val result = ItemCsv.import("name,quantity\n,\n  ,  \nRice,1\n")
        assertTrue(result.errors.isEmpty())
        assertEquals(1, result.rows.size)
    }

    @Test
    fun shortRowsTreatMissingCellsAsBlank() {
        val result = ItemCsv.import("name,quantity,unit,urgent\nRice\n")
        val row = result.rows.single()
        assertEquals(UnitKey.PCS, row.unit)
        assertFalse(row.urgent)
    }

    @Test
    fun valuesAreTrimmedAndUnitAliasesAccepted() {
        val row = ItemCsv.import("name,unit,location,quantity\n  Rice  , Kgs. ,  ,1,000\n").rows.single()
        assertEquals("Rice", row.name)
        assertEquals(UnitKey.KG, row.unit)
        assertNull(row.location)
        assertEquals(1.0, row.quantity, 0.0)
    }

    @Test
    fun duplicateHeaderUsesFirstColumn() {
        val row = ItemCsv.import("name,quantity,quantity\nRice,2,9\n").rows.single()
        assertEquals(2.0, row.quantity, 0.0)
    }
}
