package com.ftapps.pathayam.domain.cleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class CleanupPlannerTest {

    private val now = Instant.parse("2026-11-26T10:00:00Z")

    @Test
    fun activityCutoffIsNinetyDaysBack() {
        assertEquals(Instant.parse("2026-08-28T10:00:00Z"), CleanupPlanner.activityCutoff(now))
        assertEquals(90L, CleanupPlanner.ACTIVITY_DAYS)
    }

    @Test
    fun expiredBinItemsBoundary() {
        val items = listOf(
            BinItem("exact", now.minus(Duration.ofDays(30))),
            BinItem("older", now.minus(Duration.ofDays(45))),
            BinItem("almost", now.minus(Duration.ofDays(30)).plusMillis(1)),
            BinItem("fresh", now.minus(Duration.ofHours(1))),
            BinItem("future", now.plusSeconds(60)),
        )
        assertEquals(listOf("exact", "older"), CleanupPlanner.expiredBinItems(items, now, 30))
        assertEquals(listOf("exact", "older", "almost", "fresh"), CleanupPlanner.expiredBinItems(items, now, 0))
        assertEquals(emptyList<String>(), CleanupPlanner.expiredBinItems(emptyList(), now, 7))
    }

    @Test
    fun shouldRunRespectsMinimumGap() {
        assertTrue(CleanupPlanner.shouldRun(null, now))
        assertFalse(CleanupPlanner.shouldRun(now.minus(Duration.ofHours(11)), now))
        assertFalse(CleanupPlanner.shouldRun(now.minus(Duration.ofHours(12)).plusMillis(1), now))
        assertTrue(CleanupPlanner.shouldRun(now.minus(Duration.ofHours(12)), now))
        assertTrue(CleanupPlanner.shouldRun(now.minus(Duration.ofDays(3)), now))
        assertFalse(CleanupPlanner.shouldRun(now.minus(Duration.ofHours(2)), now, minHours = 3))
        assertTrue(CleanupPlanner.shouldRun(now.minus(Duration.ofHours(3)), now, minHours = 3))
        assertFalse(CleanupPlanner.shouldRun(now, now))
    }

    @Test
    fun shouldRunWhenLastRunIsInTheFuture() {
        assertTrue(CleanupPlanner.shouldRun(now.plus(Duration.ofDays(1)), now))
    }

    @Test
    fun billImageCutoffGoesBackWholeMonthsAndForeverKeepsAll() {
        assertEquals(Instant.parse("2026-08-26T10:00:00Z"), CleanupPlanner.billImageCutoff(now, 3))
        assertEquals(Instant.parse("2025-11-26T10:00:00Z"), CleanupPlanner.billImageCutoff(now, 12))
        assertEquals(Instant.parse("2026-02-28T10:00:00Z"), CleanupPlanner.billImageCutoff(Instant.parse("2026-05-31T10:00:00Z"), 3))
        assertEquals(null, CleanupPlanner.billImageCutoff(now, 0))
    }
}
