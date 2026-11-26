package com.ftapps.pathayam.domain.bill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillMatcherTest {

    @Test
    fun normalizeDropsSizesNumbersAndPunctuation() {
        assertEquals("tata salt", BillMatcher.normalize("TATA SALT 1KG"))
        assertEquals("amul butter", BillMatcher.normalize("Amul Butter - 500 gm"))
        assertEquals("pepsi", BillMatcher.normalize("Pepsi 200ml x2"))
        assertEquals("coconut oil", BillMatcher.normalize("Coconut Oil 1 L (2)"))
    }

    @Test
    fun normalizeExpandsAbbreviations() {
        assertEquals("tomato ketchup", BillMatcher.normalize("TOM KETCHUP 1KG"))
        assertEquals("chicken masala powder", BillMatcher.normalize("CHKN MASALA PWD 100G"))
        assertEquals("fresh milk", BillMatcher.normalize("FRSH MLK 500ML"))
        assertEquals("surf detergent powder", BillMatcher.normalize("SURF DTRGNT PWD"))
        assertEquals("marie biscuit", BillMatcher.normalize("Marie Bisc"))
    }

    @Test
    fun similarityIgnoresWordOrder() {
        assertEquals(1.0, BillMatcher.similarity("DAL TOOR 1KG", "Toor Dal"), 1e-9)
        assertTrue(BillMatcher.similarity("Tomato Onion", "Onion Tomato") > 0.99)
    }

    @Test
    fun similarityIsBounded() {
        val score = BillMatcher.similarity("Britannia Good Day", "Sugar")
        assertTrue(score in 0.0..0.5)
        assertEquals(0.0, BillMatcher.similarity("", "Sugar"), 0.0)
    }

    @Test
    fun abbreviationsMatchFullNames() {
        val candidates = listOf(
            MatchCandidate("1", "Fresh Milk", false),
            MatchCandidate("2", "Chicken", false),
            MatchCandidate("3", "Potato", false),
        )
        val result = BillMatcher.match("FRSH MLK 500ML", emptyMap(), candidates)
        assertEquals("1", result.itemId)
        assertEquals(MatchSource.ALL_ITEMS, result.source)
        assertEquals("2", BillMatcher.match("CHKN 1KG", emptyMap(), candidates).itemId)
    }

    @Test
    fun brandAndProductMatchGenericItem() {
        val candidates = listOf(
            MatchCandidate("atta", "Atta", false),
            MatchCandidate("sugar", "Sugar", false),
            MatchCandidate("butter", "Amul Butter", false),
        )
        val atta = BillMatcher.match("AASHIRVAAD ATTA 5KG", emptyMap(), candidates)
        assertEquals("atta", atta.itemId)
        assertEquals(MatchSource.ALL_ITEMS, atta.source)
        val butter = BillMatcher.match("AMUL BUTTER 100G", emptyMap(), candidates)
        assertEquals("butter", butter.itemId)
        assertEquals(1.0, butter.confidence, 1e-9)
    }

    @Test
    fun buyListIsPreferredOverAllItems() {
        val candidates = listOf(
            MatchCandidate("sachet", "Tomato Ketchup Sachet", false),
            MatchCandidate("ketchup", "Ketchup", true),
        )
        val result = BillMatcher.match("TOM KETCHUP 1KG", emptyMap(), candidates)
        assertEquals("ketchup", result.itemId)
        assertEquals(MatchSource.BUY_LIST, result.source)
    }

    @Test
    fun clearlyBetterItemBeatsWeakBuyListMatch() {
        val candidates = listOf(
            MatchCandidate("milk", "Milk", true),
            MatchCandidate("bikis", "Milk Bikis Biscuit", false),
        )
        val result = BillMatcher.match("MILK BIKIS BISC 100G", emptyMap(), candidates)
        assertEquals("bikis", result.itemId)
        assertEquals(MatchSource.ALL_ITEMS, result.source)
    }

    @Test
    fun learnedMatchOverridesFuzzyMatch() {
        val candidates = listOf(
            MatchCandidate("mixture", "Haldiram Mixture", false),
            MatchCandidate("spl", "Special Rice", true),
        )
        val learned = mapOf(BillMatcher.normalize("SPL MIX 200G") to "mixture")
        val result = BillMatcher.match("SPL MIX 200G", learned, candidates)
        assertEquals(MatchResult("mixture", 1.0, MatchSource.LEARNED), result)
    }

    @Test
    fun weakBuyListMatchLosesToMuchBetterItem() {
        val candidates = listOf(
            MatchCandidate("milk", "Amul Milk", true),
            MatchCandidate("butter", "Amul Butter", false),
        )
        val result = BillMatcher.match("AMUL BUTTER 100G", emptyMap(), candidates)
        assertEquals("butter", result.itemId)
        assertEquals(MatchSource.ALL_ITEMS, result.source)
    }

    @Test
    fun buyListMatchWinsWhenBestOverallIsBelowThreshold() {
        val candidates = listOf(
            MatchCandidate("milk", "Amul Milk", true),
            MatchCandidate("cheese", "Amul Cheese Slices Pack", false),
        )
        val result = BillMatcher.match("AMUL MILK TAAZA 500ML", emptyMap(), candidates)
        assertEquals("milk", result.itemId)
        assertEquals(MatchSource.BUY_LIST, result.source)
    }

    @Test
    fun learnKeyKeepsSizesInOneForm() {
        assertEquals("amul butter 100g", BillMatcher.learnKey("Amul Butter 100 gm"))
        assertEquals("coconut oil 1000ml", BillMatcher.learnKey("COCONUT OIL 1 LTR"))
        assertEquals("atta 1500g", BillMatcher.learnKey("Atta 1.5kg"))
        assertEquals("tomato ketchup", BillMatcher.learnKey("TOM KETCHUP"))
    }

    @Test
    fun learnedMatchesTellSizesApart() {
        val candidates = listOf(
            MatchCandidate("small", "Amul Butter Small", false),
            MatchCandidate("big", "Amul Butter Big", false),
        )
        val learned = mapOf(
            BillMatcher.learnKey("AMUL BUTTER 100G") to "small",
            BillMatcher.learnKey("AMUL BUTTER 500G") to "big",
        )
        assertEquals("big", BillMatcher.match("AMUL BUTTER 500 GM", learned, candidates).itemId)
        assertEquals("small", BillMatcher.match("Amul Butter 100g", learned, candidates).itemId)
    }

    @Test
    fun learnedMatchForMissingItemIsIgnored() {
        val candidates = listOf(MatchCandidate("rice", "Sona Masoori Rice", true))
        val learned = mapOf(BillMatcher.normalize("SONA MASOORI RICE 5KG") to "deleted")
        val result = BillMatcher.match("SONA MASOORI RICE 5KG", learned, candidates)
        assertEquals("rice", result.itemId)
        assertEquals(MatchSource.BUY_LIST, result.source)
    }

    @Test
    fun noMatchReportsBestScore() {
        val candidates = listOf(
            MatchCandidate("milk", "Milk", true),
            MatchCandidate("sugar", "Sugar", false),
        )
        val result = BillMatcher.match("PHENYL FLOOR CLEANER", emptyMap(), candidates)
        assertNull(result.itemId)
        assertEquals(MatchSource.NONE, result.source)
        assertTrue(result.confidence < 0.55)
        assertEquals(MatchResult(null, 0.0, MatchSource.NONE), BillMatcher.match("Anything", emptyMap(), emptyList()))
    }

    @Test
    fun rankOrdersByScoreAndHonoursLimit() {
        val candidates = listOf(
            MatchCandidate("1", "Sugar", false),
            MatchCandidate("2", "Toor Dal", false),
            MatchCandidate("3", "Moong Dal", false),
            MatchCandidate("4", "Dal Makhani Mix", false),
        )
        val ranked = BillMatcher.rank("TOOR DAL 1KG", candidates, limit = 2)
        assertEquals(2, ranked.size)
        assertEquals("2", ranked[0].first.itemId)
        assertTrue(ranked[0].second >= ranked[1].second)
    }
}
