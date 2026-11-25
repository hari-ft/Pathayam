package com.ftapps.pathayam.data.backup

import java.time.Instant
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupValuesTest {
    private class FakeTimestamp(val instant: Instant)
    private class FakeBlob

    private val platform: (Any) -> Any? = { value ->
        when (value) {
            is FakeTimestamp -> value.instant
            else -> BackupValues.Skip
        }
    }

    @Test
    fun stripsPiiKeysAtEveryLevel() {
        val result = BackupValues.fromStore(
            mapOf(
                "name" to "Rice",
                "mobile" to "+919999999999",
                "Email" to "a@b.c",
                "phoneNumber" to "123",
                "meta" to mapOf("ownerEmail" to "x@y.z", "note" to "keep"),
                "rows" to listOf(mapOf("phone" to "1", "qty" to 2)),
            ),
            platform,
        )
        assertEquals(setOf("name", "meta", "rows"), result.keys)
        assertEquals(mapOf("note" to "keep"), result["meta"])
        assertEquals(listOf(mapOf("qty" to 2L)), result["rows"])
    }

    @Test
    fun normalisesNumbersAndTimes() {
        val instant = Instant.parse("2026-01-02T03:04:05Z")
        val result = BackupValues.fromStore(
            mapOf(
                "int" to 3,
                "float" to 1.5f,
                "double" to 2.25,
                "date" to Date.from(instant),
                "ts" to FakeTimestamp(instant),
                "flag" to true,
                "none" to null,
            ),
            platform,
        )
        assertEquals(3L, result["int"])
        assertEquals(1.5, result["float"])
        assertEquals(2.25, result["double"])
        assertEquals(instant, result["date"])
        assertEquals(instant, result["ts"])
        assertEquals(true, result["flag"])
        assertTrue(result.containsKey("none"))
    }

    @Test
    fun skipsUnknownPlatformValues() {
        val result = BackupValues.fromStore(
            mapOf("blob" to FakeBlob(), "list" to listOf(1, FakeBlob(), "a"), "keep" to "x"),
            platform,
        )
        assertFalse(result.containsKey("blob"))
        assertEquals(listOf(1L, "a"), result["list"])
        assertEquals("x", result["keep"])
    }

    @Test
    fun toStoreMapsInstantsRecursively() {
        val instant = Instant.parse("2026-05-06T07:08:09Z")
        val result = BackupValues.toStore(
            mapOf("at" to instant, "nested" to mapOf("list" to listOf(instant)), "email" to "drop", "n" to 4L),
        ) { "T${it.epochSecond}" }
        assertEquals("T${instant.epochSecond}", result["at"])
        assertEquals(mapOf("list" to listOf("T${instant.epochSecond}")), result["nested"])
        assertFalse(result.containsKey("email"))
        assertEquals(4L, result["n"])
    }

    @Test
    fun chunkRespectsOpAndByteLimits() {
        val byOps = BackupValues.chunk((1..9).toList(), maxOps = 4, maxBytes = 1000) { 1 }
        assertEquals(listOf(4, 4, 1), byOps.map { it.size })
        val byBytes = BackupValues.chunk(listOf(30, 30, 50, 10, 100), maxOps = 400, maxBytes = 60) { it }
        assertEquals(listOf(listOf(30, 30), listOf(50, 10), listOf(100)), byBytes)
        assertTrue(BackupValues.chunk(emptyList<Int>(), 4, 10) { it }.isEmpty())
    }

    @Test
    fun safeIdRejectsPathsAndReservedNames() {
        assertTrue(BackupValues.isSafeId("abc123"))
        assertFalse(BackupValues.isSafeId(""))
        assertFalse(BackupValues.isSafeId("a/b"))
        assertFalse(BackupValues.isSafeId(".."))
        assertFalse(BackupValues.isSafeId("__name__"))
    }
}
