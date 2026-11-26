package com.ftapps.pathayam.domain.bulk

import com.ftapps.pathayam.domain.units.UnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkPlannerTest {

    private fun line(name: String, quantity: Double?, unit: UnitKey?) = BulkLine(name, name, quantity, unit)

    @Test
    fun duplicateNewNamesAreSummedIntoOneEntry() {
        val plan = BulkPlanner.plan(listOf(line("Rice", 1.0, UnitKey.KG), line("rice", 500.0, UnitKey.G)), emptyList())
        assertEquals(1, plan.size)
        assertNull(plan[0].existingId)
        assertEquals(1.5, plan[0].quantity, 1e-9)
        assertEquals("kg", plan[0].unit)
        assertFalse(plan[0].mismatch)
        assertEquals(2, plan[0].lines.size)
    }

    @Test
    fun missingQuantityCountsAsOne() {
        val plan = BulkPlanner.plan(listOf(line("Eggs", null, null), line("Eggs", 2.0, null)), emptyList())
        assertEquals(3.0, plan.single().quantity, 1e-9)
        assertEquals("pcs", plan.single().unit)
    }

    @Test
    fun existingItemConvertsToItsUnit() {
        val targets = listOf(BulkTarget("a", "sugar", "kg"))
        val plan = BulkPlanner.plan(listOf(line("Sugar", 250.0, UnitKey.G), line("Sugar", 1.0, UnitKey.KG)), targets)
        assertEquals("a", plan.single().existingId)
        assertEquals(1.25, plan.single().quantity, 1e-9)
        assertEquals("kg", plan.single().unit)
        assertFalse(plan.single().mismatch)
    }

    @Test
    fun incompatibleUnitIsFlaggedAsMismatch() {
        val targets = listOf(BulkTarget("a", "milk", "L"))
        val plan = BulkPlanner.plan(listOf(line("Milk", 2.0, UnitKey.PACKET)), targets)
        assertTrue(plan.single().mismatch)
    }

    @Test
    fun newItemWithMixedIncompatibleUnitsIsMismatch() {
        val plan = BulkPlanner.plan(listOf(line("Oil", 1.0, UnitKey.L), line("Oil", 1.0, UnitKey.KG)), emptyList())
        assertTrue(plan.single().mismatch)
    }

    @Test
    fun activeItemPreferredOverArchivedWithSameName() {
        val targets = listOf(BulkTarget("old", "salt", "pcs", archived = true), BulkTarget("new", "salt", "pcs"))
        val plan = BulkPlanner.plan(listOf(line("Salt", 1.0, null)), targets)
        assertEquals("new", plan.single().existingId)
    }

    @Test
    fun differentNamesStaySeparateInOrder() {
        val plan = BulkPlanner.plan(listOf(line("Tea", 1.0, null), line("Coffee", 1.0, null), line("Tea", 1.0, null)), emptyList())
        assertEquals(listOf("Tea", "Coffee"), plan.map { it.name })
        assertEquals(2.0, plan[0].quantity, 1e-9)
    }
}
