package com.ftapps.pathayam.domain.pack

import com.ftapps.pathayam.domain.units.PricePerUnit
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.UnitPrice

data class PackOption(
    val label: String,
    val price: Double,
    val quantity: Double,
    val unit: UnitKey,
    val packSize: Double? = null,
    val packUnit: UnitKey? = null,
)

data class PackResult(
    val option: PackOption,
    val unitPrice: UnitPrice?,
    val isCheapest: Boolean,
    val comparable: Boolean,
    val percentMoreThanCheapest: Double?,
)

object PackComparison {

    fun compare(options: List<PackOption>): List<PackResult> {
        val priced = options.map { option ->
            option to PricePerUnit.of(option.price, option.quantity, option.unit, option.packSize, option.packUnit)
        }
        val anchor = priced.firstNotNullOfOrNull { it.second }
        val inGroup = priced.map { (_, unitPrice) ->
            unitPrice != null && anchor != null && PricePerUnit.comparable(anchor, unitPrice)
        }
        val cheapest = priced.filterIndexed { index, _ -> inGroup[index] }
            .mapNotNull { it.second?.value }
            .minOrNull()
        return priced.mapIndexed { index, (option, unitPrice) ->
            val comparable = inGroup[index]
            val value = unitPrice?.value
            PackResult(
                option = option,
                unitPrice = unitPrice,
                isCheapest = comparable && value == cheapest,
                comparable = comparable,
                percentMoreThanCheapest = if (comparable && value != null && cheapest != null) {
                    percentAbove(value, cheapest)
                } else {
                    null
                },
            )
        }
    }

    private fun percentAbove(value: Double, cheapest: Double): Double? = when {
        value == cheapest -> 0.0
        cheapest == 0.0 -> null
        else -> (value - cheapest) / cheapest * 100.0
    }
}
