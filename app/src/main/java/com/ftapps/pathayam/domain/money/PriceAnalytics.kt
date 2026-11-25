package com.ftapps.pathayam.domain.money

import java.time.LocalDate

data class PricePoint(
    val itemId: String,
    val shopId: String?,
    val date: LocalDate,
    val amount: Double,
    val quantity: Double,
    val perUnit: Double?,
    val basis: String?,
    val mrp: Double?,
    val purchaseId: String?,
)

data class ShopPrice(val shopId: String?, val latest: PricePoint)

data class PriceRise(val itemId: String, val previous: PricePoint, val latest: PricePoint, val percent: Double)

data class PaidMore(val itemId: String, val previous: PricePoint, val current: PricePoint, val percent: Double)

object PriceAnalytics {
    fun shopComparison(points: List<PricePoint>): List<ShopPrice> {
        val ordered = chronological(points)
        val referenceBasis = ordered.lastOrNull { it.perUnit != null }?.basis
        val comparable = if (ordered.any { it.perUnit != null }) {
            ordered.filter { it.perUnit == null || it.basis == referenceBasis }
        } else {
            ordered
        }
        val latestPerShop = LinkedHashMap<String?, PricePoint>()
        for (point in comparable) latestPerShop[point.shopId] = point
        return latestPerShop.map { (shopId, point) -> ShopPrice(shopId, point) }
            .sortedWith(compareBy(nullsLast()) { it.latest.perUnit })
    }

    fun priceRises(points: List<PricePoint>, monthStart: LocalDate): List<PriceRise> {
        val rises = ArrayList<PriceRise>()
        for ((itemId, itemPoints) in chronological(points).groupBy { it.itemId }) {
            val priced = itemPoints.filter { it.perUnit != null }
            val latest = priced.lastOrNull { !it.date.isBefore(monthStart) } ?: continue
            val previous = priced.lastOrNull {
                it.date.isBefore(monthStart) && it.basis == latest.basis && it.perUnit!! > 0.0
            } ?: continue
            val percent = percentChange(previous.perUnit!!, latest.perUnit!!)
            if (percent > 0.0) rises.add(PriceRise(itemId, previous, latest, percent))
        }
        return rises.sortedByDescending { it.percent }
    }

    fun paidMore(points: List<PricePoint>, since: LocalDate): List<PaidMore> {
        val result = ArrayList<PaidMore>()
        for ((itemId, itemPoints) in chronological(points).groupBy { it.itemId }) {
            val priced = itemPoints.filter { it.perUnit != null }
            for ((index, current) in priced.withIndex()) {
                if (current.date.isBefore(since)) continue
                val previous = priced.subList(0, index).lastOrNull { it.basis == current.basis } ?: continue
                val before = previous.perUnit!!
                if (before <= 0.0) continue
                val percent = percentChange(before, current.perUnit!!)
                if (percent > 0.0) result.add(PaidMore(itemId, previous, current, percent))
            }
        }
        return result.sortedWith(
            compareByDescending<PaidMore> { it.current.date }.thenByDescending { it.percent },
        )
    }

    private fun chronological(points: List<PricePoint>): List<PricePoint> =
        points.withIndex()
            .sortedWith(compareBy<IndexedValue<PricePoint>> { it.value.date }.thenBy { it.index })
            .map { it.value }

    private fun percentChange(before: Double, after: Double): Double = (after - before) / before * 100.0
}
