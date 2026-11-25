package com.ftapps.pathayam.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpBatchesTest {
    private val one: (Int) -> Int = { 1 }

    @Test
    fun everythingFitsInOneBatch() {
        val batches = OpBatches.split(List(10) { it }, List(5) { 100 + it }, 450, one)
        assertEquals(1, batches.size)
        assertEquals(15, batches.first().size)
    }

    @Test
    fun coreStaysTogetherInFirstBatchAndExtrasOverflow() {
        val core = List(300) { it }
        val extra = List(400) { 1000 + it }
        val batches = OpBatches.split(core, extra, 450, one)
        assertEquals(2, batches.size)
        assertTrue(batches.first().containsAll(core))
        assertEquals(450, batches.first().size)
        assertEquals(250, batches[1].size)
        assertEquals(core + extra, batches.flatten())
    }

    @Test
    fun manyExtrasSpreadAcrossBatches() {
        val batches = OpBatches.split(List(1) { it }, List(1000) { it }, 450, one)
        assertEquals(3, batches.size)
        assertTrue(batches.all { it.size <= 450 })
    }

    @Test
    fun sizesAreRespected() {
        val batches = OpBatches.split(listOf(2, 2), listOf(2, 2, 2), 6, { it })
        assertEquals(listOf(listOf(2, 2, 2), listOf(2, 2)), batches)
    }

    @Test(expected = IllegalStateException::class)
    fun oversizedCoreIsRejected() {
        OpBatches.split(List(451) { it }, emptyList(), 450, one)
    }

    @Test
    fun emptyInputGivesOneEmptyBatch() {
        assertEquals(listOf(emptyList<Int>()), OpBatches.split(emptyList<Int>(), emptyList(), 450, one))
    }
}
