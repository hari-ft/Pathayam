package com.ftapps.pathayam.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PriceAnalyticsTest {

    private fun p(
        item: String = "rice",
        shop: String? = "s1",
        date: String,
        perUnit: Double?,
        basis: String? = "kg",
        amount: Double = 0.0,
    ) = PricePoint(item, shop, LocalDate.parse(date), amount, 1.0, perUnit, basis, null, null)

    @Test
    fun shopComparisonTakesLatestPerShopSortedCheapestFirst() {
        val a1 = p(shop = "a", date = "2026-01-01", perUnit = 50.0)
        val a2 = p(shop = "a", date = "2026-02-01", perUnit = 70.0)
        val b1 = p(shop = "b", date = "2026-01-15", perUnit = 60.0)
        val c1 = p(shop = null, date = "2026-01-20", perUnit = 55.0)
        val d1 = p(shop = "d", date = "2026-01-21", perUnit = null)
        val result = PriceAnalytics.shopComparison(listOf(a2, d1, b1, a1, c1))
        assertEquals(listOf(null, "b", "a", "d"), result.map { it.shopId })
        assertSame(a2, result[2].latest)
        assertSame(d1, result[3].latest)
    }

    @Test
    fun shopComparisonUsesLaterOfSameDayPoints() {
        val first = p(shop = "a", date = "2026-01-01", perUnit = 50.0)
        val second = p(shop = "a", date = "2026-01-01", perUnit = 52.0)
        assertSame(second, PriceAnalytics.shopComparison(listOf(first, second)).single().latest)
    }

    @Test
    fun shopComparisonComparesOnlyLatestBasis() {
        val oldPiece = p(shop = "a", date = "2026-01-01", perUnit = 10.0, basis = "piece")
        val kgA = p(shop = "a", date = "2025-12-01", perUnit = 80.0)
        val kgB = p(shop = "b", date = "2026-02-01", perUnit = 90.0)
        val pieceOnly = p(shop = "c", date = "2026-01-05", perUnit = 5.0, basis = "piece")
        val result = PriceAnalytics.shopComparison(listOf(oldPiece, kgA, kgB, pieceOnly))
        assertEquals(listOf("a", "b"), result.map { it.shopId })
        assertSame(kgA, result[0].latest)
    }

    @Test
    fun shopComparisonEmpty() {
        assertTrue(PriceAnalytics.shopComparison(emptyList()).isEmpty())
    }

    @Test
    fun chartSeriesKeepsOnlyLatestBasisInDateOrder() {
        val kgLate = p(date = "2026-03-01", perUnit = 90.0)
        val piece = p(date = "2026-02-01", perUnit = 10.0, basis = "piece")
        val kgEarly = p(date = "2026-01-01", perUnit = 80.0)
        val unpriced = p(date = "2026-02-15", perUnit = null)
        assertEquals(listOf(80.0, 90.0), PriceAnalytics.chartSeries(listOf(kgLate, piece, unpriced, kgEarly)))
        assertEquals("kg", PriceAnalytics.referenceBasis(listOf(kgLate, piece, kgEarly)))
    }

    @Test
    fun chartSeriesEmptyWithoutPerUnit() {
        assertTrue(PriceAnalytics.chartSeries(listOf(p(date = "2026-01-01", perUnit = null))).isEmpty())
    }

    @Test
    fun priceRisesComparesLatestThisMonthWithLatestBefore() {
        val start = LocalDate.parse("2026-03-01")
        val points = listOf(
            p(item = "rice", date = "2026-01-10", perUnit = 40.0),
            p(item = "rice", date = "2026-02-20", perUnit = 50.0),
            p(item = "rice", date = "2026-03-02", perUnit = 52.0),
            p(item = "rice", date = "2026-03-15", perUnit = 60.0),
            p(item = "dal", date = "2026-02-01", perUnit = 100.0),
            p(item = "dal", date = "2026-03-01", perUnit = 125.0),
            p(item = "oil", date = "2026-02-01", perUnit = 200.0),
            p(item = "oil", date = "2026-03-05", perUnit = 180.0),
            p(item = "salt", date = "2026-03-05", perUnit = 20.0),
            p(item = "milk", date = "2026-02-01", perUnit = 30.0),
        )
        val rises = PriceAnalytics.priceRises(points, start)
        assertEquals(listOf("dal", "rice"), rises.map { it.itemId })
        assertEquals(25.0, rises[0].percent, 1e-9)
        assertEquals(20.0, rises[1].percent, 1e-9)
        assertEquals(50.0, rises[1].previous.perUnit!!, 0.0)
        assertEquals(60.0, rises[1].latest.perUnit!!, 0.0)
    }

    @Test
    fun priceRisesNeedsSameBasis() {
        val start = LocalDate.parse("2026-03-01")
        val points = listOf(
            p(item = "egg", date = "2026-02-01", perUnit = 6.0, basis = "piece"),
            p(item = "egg", date = "2026-02-10", perUnit = 1.0, basis = "kg"),
            p(item = "egg", date = "2026-03-03", perUnit = 7.5, basis = "piece"),
        )
        val rise = PriceAnalytics.priceRises(points, start).single()
        assertEquals(25.0, rise.percent, 1e-9)
        assertEquals("piece", rise.previous.basis)
    }

    @Test
    fun priceRisesSkipsNullPerUnitAndZeroPrevious() {
        val start = LocalDate.parse("2026-03-01")
        val points = listOf(
            p(item = "a", date = "2026-02-01", perUnit = 0.0),
            p(item = "a", date = "2026-03-02", perUnit = 5.0),
            p(item = "b", date = "2026-02-01", perUnit = 10.0),
            p(item = "b", date = "2026-03-02", perUnit = 12.0),
            p(item = "b", date = "2026-03-03", perUnit = null),
        )
        val rise = PriceAnalytics.priceRises(points, start).single()
        assertEquals("b", rise.itemId)
        assertEquals(20.0, rise.percent, 1e-9)
    }

    @Test
    fun paidMoreComparesWithImmediatelyPreviousSameBasis() {
        val since = LocalDate.parse("2026-03-01")
        val points = listOf(
            p(item = "rice", date = "2026-02-01", perUnit = 40.0),
            p(item = "rice", date = "2026-03-05", perUnit = 50.0),
            p(item = "rice", date = "2026-03-10", perUnit = 45.0),
            p(item = "rice", date = "2026-03-20", perUnit = 54.0),
            p(item = "rice", date = "2026-03-21", perUnit = 3.0, basis = "piece"),
            p(item = "dal", date = "2026-01-01", perUnit = 80.0),
            p(item = "dal", date = "2026-02-15", perUnit = 100.0),
            p(item = "tea", date = "2026-03-02", perUnit = 300.0),
        )
        val result = PriceAnalytics.paidMore(points, since)
        assertEquals(2, result.size)
        assertEquals("2026-03-20", result[0].current.date.toString())
        assertEquals(45.0, result[0].previous.perUnit!!, 0.0)
        assertEquals(20.0, result[0].percent, 1e-9)
        assertEquals("2026-03-05", result[1].current.date.toString())
        assertEquals(40.0, result[1].previous.perUnit!!, 0.0)
        assertEquals(25.0, result[1].percent, 1e-9)
    }

    @Test
    fun paidMoreIncludesPointOnSinceDate() {
        val since = LocalDate.parse("2026-03-01")
        val points = listOf(
            p(date = "2026-02-28", perUnit = 10.0),
            p(date = "2026-03-01", perUnit = 11.0),
        )
        assertEquals(10.0, PriceAnalytics.paidMore(points, since).single().percent, 1e-9)
    }

    @Test
    fun paidMoreIgnoresEqualPrices() {
        val since = LocalDate.parse("2026-03-01")
        val points = listOf(p(date = "2026-02-01", perUnit = 10.0), p(date = "2026-03-02", perUnit = 10.0))
        assertTrue(PriceAnalytics.paidMore(points, since).isEmpty())
    }
}
