package com.ftapps.pathayam.domain.backup

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class BackupRetentionTest {

    private val base = Instant.parse("2026-01-01T00:00:00Z")

    private fun nameAt(days: Long, household: String = "home") =
        BackupFormat.fileName(household, base.plusSeconds(days * 86_400))

    @Test
    fun keepsNewestTenByParsedTime() {
        val names = (0L until 13L).map { nameAt(it) }.shuffled(java.util.Random(4))
        val deleted = BackupRetention.namesToDelete(names)
        assertEquals(setOf(nameAt(0), nameAt(1), nameAt(2)), deleted.toSet())
        assertEquals(listOf(nameAt(2), nameAt(1), nameAt(0)), deleted)
    }

    @Test
    fun nothingToDeleteAtOrBelowLimit() {
        assertEquals(emptyList<String>(), BackupRetention.namesToDelete((0L until 10L).map { nameAt(it) }))
        assertEquals(emptyList<String>(), BackupRetention.namesToDelete(emptyList()))
    }

    @Test
    fun ignoresNonMatchingNames() {
        val names = listOf("readme.txt", nameAt(1), "pathayam-x-bad.zip", nameAt(2), nameAt(3))
        assertEquals(listOf(nameAt(1)), BackupRetention.namesToDelete(names, keep = 2))
    }

    @Test
    fun ordersByTimeNotBySlug() {
        val older = nameAt(1, "zzz")
        val newer = nameAt(2, "aaa")
        assertEquals(listOf(older), BackupRetention.namesToDelete(listOf(newer, older), keep = 1))
    }

    @Test
    fun customAndZeroKeep() {
        val names = (0L until 4L).map { nameAt(it) }
        assertEquals(listOf(nameAt(1), nameAt(0)), BackupRetention.namesToDelete(names, keep = 2))
        assertEquals(4, BackupRetention.namesToDelete(names, keep = 0).size)
        assertEquals(4, BackupRetention.namesToDelete(names, keep = -1).size)
    }
}
