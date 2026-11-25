package com.ftapps.pathayam.domain.money

object TripSummaryCalculator {
    data class PlannedItem(val itemId: String, val name: String)

    data class TripLine(
        val itemId: String?,
        val name: String,
        val planned: Boolean,
        val amount: Double,
        val quantity: Double,
        val mrp: Double?,
        val perUnit: Double?,
        val previousPerUnit: Double?,
    )

    data class TripSummary(
        val plannedBought: List<TripLine>,
        val plannedMissed: List<PlannedItem>,
        val unplannedBought: List<TripLine>,
        val totalPaid: Double,
        val savedVsMrp: Double,
        val costlierThanLast: List<TripLine>,
    )

    fun summarise(buyListBefore: List<PlannedItem>, lines: List<TripLine>, totalPaid: Double): TripSummary {
        val boughtIds = lines.mapNotNull { it.itemId }.toSet()
        return TripSummary(
            plannedBought = lines.filter { it.planned },
            plannedMissed = buyListBefore.filter { it.itemId !in boughtIds },
            unplannedBought = lines.filterNot { it.planned },
            totalPaid = totalPaid,
            savedVsMrp = lines.sumOf { savedAgainstMrp(it.mrp, it.quantity, it.amount) },
            costlierThanLast = lines.filter { line ->
                val now = line.perUnit
                val before = line.previousPerUnit
                now != null && before != null && now > before
            },
        )
    }
}

object RunningTotal {
    data class Entry(val neededQuantity: Double, val lastPerUnitInItemUnit: Double?)

    data class Result(val total: Double, val unknownCount: Int)

    fun of(entries: List<Entry>): Result {
        var total = 0.0
        var unknown = 0
        for (entry in entries) {
            val price = entry.lastPerUnitInItemUnit
            if (price == null) {
                unknown++
            } else {
                val quantity = if (entry.neededQuantity <= 0.0) 1.0 else entry.neededQuantity
                total += quantity * price
            }
        }
        return Result(total, unknown)
    }
}
