package com.ftapps.pathayam.domain.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupFormatTest {

    private val created = Instant.parse("2026-03-04T05:06:07Z")
    private val manifest = BackupManifest(1, created, "Our Home", 3, "1.2.0")

    private fun archive(
        household: Map<String, Any?> = mapOf("name" to "Our Home"),
        collections: Map<String, List<BackupDoc>> = emptyMap(),
        thumbs: Map<String, ByteArray> = emptyMap(),
    ) = BackupArchive(manifest, household, collections, thumbs)

    private fun bytesOf(archive: BackupArchive): ByteArray =
        ByteArrayOutputStream().also { BackupFormat.write(archive, it) }.toByteArray()

    private fun roundTrip(archive: BackupArchive): BackupArchive =
        BackupFormat.read(ByteArrayInputStream(bytesOf(archive)))

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, text) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun expectProblem(problem: BackupProblem, block: () -> Unit) {
        try {
            block()
            fail("Expected $problem")
        } catch (e: BackupFormatException) {
            assertEquals(problem, e.problem)
            assertEquals(problem.name, e.message)
        }
    }

    @Test
    fun allScalarTypesRoundTripExactly() {
        val fields = mapOf<String, Any?>(
            "nothing" to null,
            "yes" to true,
            "no" to false,
            "long" to 42L,
            "bigLong" to Long.MAX_VALUE,
            "negLong" to Long.MIN_VALUE,
            "wholeDouble" to 2.0,
            "fraction" to 0.1,
            "negDouble" to -123.456,
            "tinyDouble" to 1.0E-300,
            "nan" to Double.NaN,
            "inf" to Double.POSITIVE_INFINITY,
            "text" to "Rice \"basmati\" \\ 5kg അ",
            "empty" to "",
            "when" to Instant.parse("2025-12-31T23:59:59.123Z"),
            "epoch" to Instant.EPOCH,
        )
        val read = roundTrip(archive(collections = mapOf("items" to listOf(BackupDoc("a1", fields)))))
        val readFields = read.collections.getValue("items").single().fields
        assertEquals(fields.keys, readFields.keys)
        for ((key, value) in fields) {
            val actual = readFields[key]
            if (value == null) {
                assertNull(key, actual)
            } else {
                assertEquals(key, value::class, actual!!::class)
                assertEquals(key, value, actual)
            }
        }
        assertTrue(readFields["wholeDouble"] is Double)
        assertTrue(readFields["long"] is Long)
    }

    @Test
    fun intIsReadBackAsLong() {
        val read = roundTrip(archive(household = mapOf("count" to 7, "list" to listOf(1, 2))))
        assertEquals(7L, read.household["count"])
        assertEquals(listOf(1L, 2L), read.household["list"])
    }

    @Test
    fun nestedListsAndMapsRoundTrip() {
        val nested = mapOf<String, Any?>(
            "lines" to listOf(
                mapOf("qty" to 2.5, "unit" to "kg", "at" to Instant.ofEpochMilli(1000L)),
                listOf(1L, null, "x", listOf(true, 3.0)),
                emptyList<Any?>(),
                emptyMap<String, Any?>(),
            ),
            "deep" to mapOf("a" to mapOf("b" to mapOf("c" to 9L))),
        )
        val read = roundTrip(archive(household = nested))
        assertEquals(nested, read.household)
    }

    @Test
    fun mapsWithDollarKeysRoundTrip() {
        val tricky = mapOf<String, Any?>(
            "ts" to mapOf("\$ts" to 5L),
            "d" to mapOf("\$d" to "not a double"),
            "m" to mapOf("\$m" to mapOf("\$ts" to 1L)),
            "mixed" to mapOf("\$x" to 1L, "plain" to 2.0),
            "inList" to listOf(mapOf("\$ts" to 3L)),
        )
        val read = roundTrip(archive(household = tricky))
        assertEquals(tricky, read.household)
    }

    @Test
    fun collectionsManifestAndThumbsRoundTrip() {
        val items = listOf(
            BackupDoc("i1", mapOf("name" to "Rice", "stock" to 2.0)),
            BackupDoc("i2", mapOf("name" to "Dal", "stock" to 0L)),
        )
        val shops = listOf(BackupDoc("s1", mapOf("name" to "Kada")))
        val thumbA = byteArrayOf(0, 1, 2, -1, -128, 127, 82, 73, 70, 70)
        val thumbB = ByteArray(5000) { (it % 251).toByte() }
        val read = roundTrip(
            archive(
                collections = mapOf("items" to items, "shops" to shops, "empty" to emptyList()),
                thumbs = mapOf("i1" to thumbA, "i2" to thumbB),
            ),
        )
        assertEquals(manifest, read.manifest)
        assertEquals(items, read.collections["items"])
        assertEquals(shops, read.collections["shops"])
        assertEquals(emptyList<BackupDoc>(), read.collections["empty"])
        assertEquals(setOf("i1", "i2"), read.thumbs.keys)
        assertArrayEquals(thumbA, read.thumbs["i1"])
        assertArrayEquals(thumbB, read.thumbs["i2"])
    }

    @Test
    fun zipHasExpectedEntries() {
        val bytes = bytesOf(archive(thumbs = mapOf("abc" to byteArrayOf(1))))
        val names = java.util.zip.ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        assertEquals(listOf("manifest.json", "data.json", "thumbs/abc.webp"), names)
    }

    @Test
    fun readManifestOnly() {
        val bytes = bytesOf(archive(thumbs = mapOf("t" to ByteArray(10))))
        assertEquals(manifest, BackupFormat.readManifest(ByteArrayInputStream(bytes)))
    }

    @Test
    fun unsupportedValueIsRejectedOnWrite() {
        try {
            bytesOf(archive(household = mapOf("bad" to java.time.LocalDate.of(2026, 1, 1))))
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("LocalDate"))
        }
    }

    @Test
    fun missingManifestIsNotABackup() {
        val bytes = zipOf("data.json" to "{\"household\":{},\"collections\":{}}")
        expectProblem(BackupProblem.NOT_A_BACKUP) { BackupFormat.read(ByteArrayInputStream(bytes)) }
        expectProblem(BackupProblem.NOT_A_BACKUP) { BackupFormat.readManifest(ByteArrayInputStream(bytes)) }
    }

    @Test
    fun emptyOrNonZipInputIsNotABackup() {
        expectProblem(BackupProblem.NOT_A_BACKUP) { BackupFormat.read(ByteArrayInputStream(ByteArray(0))) }
        expectProblem(BackupProblem.NOT_A_BACKUP) {
            BackupFormat.read(ByteArrayInputStream("hello, this is plain text".toByteArray()))
        }
    }

    @Test
    fun newerVersionIsRejected() {
        val manifestJson = "{\"formatVersion\":2,\"createdAt\":0,\"householdName\":\"H\",\"itemCount\":0,\"appVersion\":\"9\"}"
        val bytes = zipOf("manifest.json" to manifestJson, "data.json" to "{\"household\":{},\"collections\":{}}")
        expectProblem(BackupProblem.NEWER_VERSION) { BackupFormat.read(ByteArrayInputStream(bytes)) }
        expectProblem(BackupProblem.NEWER_VERSION) { BackupFormat.readManifest(ByteArrayInputStream(bytes)) }
    }

    @Test
    fun handWrittenCurrentVersionIsRead() {
        val manifestJson = "{\"formatVersion\":1,\"createdAt\":1000,\"householdName\":\"H\",\"itemCount\":1,\"appVersion\":\"1\"}"
        val data = "{\"household\":{\"n\":3},\"collections\":{\"items\":[{\"id\":\"x\",\"fields\":{\"p\":{\"\$d\":2}}}]}}"
        val read = BackupFormat.read(ByteArrayInputStream(zipOf("manifest.json" to manifestJson, "data.json" to data)))
        assertEquals(Instant.ofEpochMilli(1000), read.manifest.createdAt)
        assertEquals(3L, read.household["n"])
        assertEquals(2.0, read.collections.getValue("items").single().fields["p"])
    }

    @Test
    fun malformedManifestIsCorrupt() {
        val bytes = zipOf("manifest.json" to "{not json", "data.json" to "{}")
        expectProblem(BackupProblem.CORRUPT) { BackupFormat.read(ByteArrayInputStream(bytes)) }
        val missingField = zipOf("manifest.json" to "{\"formatVersion\":1}", "data.json" to "{}")
        expectProblem(BackupProblem.CORRUPT) { BackupFormat.read(ByteArrayInputStream(missingField)) }
    }

    @Test
    fun malformedOrMissingDataIsCorrupt() {
        val good = String(
            java.util.zip.ZipInputStream(ByteArrayInputStream(bytesOf(archive()))).use { zip ->
                zip.nextEntry
                zip.readBytes()
            },
        )
        expectProblem(BackupProblem.CORRUPT) {
            BackupFormat.read(ByteArrayInputStream(zipOf("manifest.json" to good)))
        }
        expectProblem(BackupProblem.CORRUPT) {
            BackupFormat.read(ByteArrayInputStream(zipOf("manifest.json" to good, "data.json" to "[1,2")))
        }
        expectProblem(BackupProblem.CORRUPT) {
            BackupFormat.read(ByteArrayInputStream(zipOf("manifest.json" to good, "data.json" to "{\"household\":{}}")))
        }
        expectProblem(BackupProblem.CORRUPT) {
            BackupFormat.read(
                ByteArrayInputStream(
                    zipOf("manifest.json" to good, "data.json" to "{\"household\":{\"v\":1.5},\"collections\":{}}"),
                ),
            )
        }
    }

    @Test
    fun truncatedZipIsCorrupt() {
        val noise = ByteArray(4000).also { java.util.Random(1).nextBytes(it) }
        val bytes = bytesOf(archive(thumbs = mapOf("t" to noise)))
        val manifestEnd = 200
        val truncated = bytes.copyOf(manifestEnd)
        try {
            BackupFormat.read(ByteArrayInputStream(truncated))
            fail("Expected failure")
        } catch (e: BackupFormatException) {
            assertTrue(e.problem == BackupProblem.CORRUPT || e.problem == BackupProblem.NOT_A_BACKUP)
        }
        val cutInData = bytes.copyOf(bytes.size - 3000)
        expectProblem(BackupProblem.CORRUPT) { BackupFormat.read(ByteArrayInputStream(cutInData)) }
    }

    @Test
    fun fileNameFormat() {
        assertEquals(
            "pathayam-our-home-20260304-050607.zip",
            BackupFormat.fileName("Our Home", created),
        )
        assertEquals(
            "pathayam-hari-s-flat-2b-20260304-050607.zip",
            BackupFormat.fileName("  Hari's  Flat #2B!! ", created),
        )
        assertEquals(
            "pathayam-household-20260304-050607.zip",
            BackupFormat.fileName("വീട്", created),
        )
        assertEquals("pathayam-household-20260304-050607.zip", BackupFormat.fileName("", created))
    }

    @Test
    fun fileNameSlugIsCappedAtThirtyChars() {
        val name = BackupFormat.fileName("a".repeat(29) + " bcdef", created)
        assertEquals("pathayam-" + "a".repeat(29) + "-20260304-050607.zip", name)
        val slug = BackupFormat.fileName("x".repeat(80), created).removePrefix("pathayam-").substringBefore("-2026")
        assertEquals(30, slug.length)
    }

    @Test
    fun fileNameUsesUtc() {
        val time = Instant.parse("2026-12-31T23:30:00Z")
        assertEquals("pathayam-h-20261231-233000.zip", BackupFormat.fileName("H", time))
    }

    @Test
    fun timeFromFileNameRoundTrips() {
        for (name in listOf("Our Home", "2024 flat-9", "", "x".repeat(50))) {
            assertEquals(created, BackupFormat.timeFromFileName(BackupFormat.fileName(name, created)))
        }
        val withMillis = Instant.parse("2026-03-04T05:06:07.999Z")
        assertEquals(created, BackupFormat.timeFromFileName(BackupFormat.fileName("h", withMillis)))
    }

    @Test
    fun timeFromFileNameRejectsOtherNames() {
        assertNull(BackupFormat.timeFromFileName("notes.txt"))
        assertNull(BackupFormat.timeFromFileName("pathayam-home-20260304-050607.zip.bak"))
        assertNull(BackupFormat.timeFromFileName("pathayam-home-20261304-050607.zip"))
        assertNull(BackupFormat.timeFromFileName("pathayam-home-20260230-050607.zip"))
        assertNull(BackupFormat.timeFromFileName("pathayam-home-20260304-250607.zip"))
        assertNull(BackupFormat.timeFromFileName("pathayam-Home-20260304-050607.zip"))
        assertNull(BackupFormat.timeFromFileName("pathayam-20260304-050607.zip"))
    }
}
