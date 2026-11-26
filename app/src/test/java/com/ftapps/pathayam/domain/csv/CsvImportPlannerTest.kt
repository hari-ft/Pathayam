package com.ftapps.pathayam.domain.csv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvImportPlannerTest {

    private fun rows(text: String) = ItemCsv.import(text).rows

    @Test
    fun filledColumnsOnlyListPresentNonEmptyValues() {
        val row = rows("name,quantity,location\nRice,,Shelf").single()
        assertEquals(setOf("name", "location"), row.filled)
        assertEquals(2, row.lineNumber)
    }

    @Test
    fun existingItemGetsQuantityConvertedToItsUnit() {
        val plan = CsvImportPlanner.plan(rows("name,quantity,unit\nSugar,500,g"), listOf(CsvExisting("s", "sugar", "kg")))
        val update = plan.updates.single()
        assertEquals("s", update.existingId)
        assertEquals(0.5, update.row.quantity, 1e-9)
        assertTrue("quantity" in update.row.filled)
        assertTrue(plan.creates.isEmpty())
    }

    @Test
    fun existingItemWithIncompatibleUnitIsReportedAndSkipped() {
        val plan = CsvImportPlanner.plan(rows("name,quantity,unit\nMilk,2,packet"), listOf(CsvExisting("m", "milk", "L")))
        assertTrue(plan.updates.isEmpty())
        assertEquals(listOf(CsvRowError(2, CsvError.UNIT_MISMATCH)), plan.errors)
    }

    @Test
    fun missingQuantityColumnLeavesQuantityUntouchedForExisting() {
        val plan = CsvImportPlanner.plan(rows("name,location\nRice,Top shelf"), listOf(CsvExisting("r", "rice", "kg")))
        val row = plan.updates.single().row
        assertFalse("quantity" in row.filled)
        assertFalse("on_buy_list" in row.filled)
        assertFalse("archived" in row.filled)
        assertEquals("Top shelf", row.location)
    }

    @Test
    fun duplicateNewRowsAreMergedAndSummed() {
        val plan = CsvImportPlanner.plan(rows("name,quantity,unit,urgent\nDal,1,kg,no\ndal,250,g,yes"), emptyList())
        val created = plan.creates.single()
        assertEquals(1.25, created.quantity, 1e-9)
        assertEquals("kg", created.unit.key)
        assertTrue(created.urgent)
    }

    @Test
    fun newRowsWithIncompatibleUnitsReportTheOddRow() {
        val plan = CsvImportPlanner.plan(rows("name,quantity,unit\nOil,1,L\nOil,1,kg"), emptyList())
        assertEquals(1.0, plan.creates.single().quantity, 1e-9)
        assertEquals(listOf(CsvRowError(3, CsvError.UNIT_MISMATCH)), plan.errors)
    }

    @Test
    fun neededQuantityStaysNullWhenNotGiven() {
        val plan = CsvImportPlanner.plan(rows("name,on_buy_list\nSoap,yes"), emptyList())
        assertNull(plan.creates.single().neededQuantity)
        assertTrue(plan.creates.single().onBuyList)
        assertEquals(1, plan.size)
    }
}
