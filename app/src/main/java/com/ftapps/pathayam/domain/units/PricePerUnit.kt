package com.ftapps.pathayam.domain.units

enum class PriceBasis { PER_KG, PER_LITRE, PER_PIECE, PER_UNIT }

data class UnitPrice(val value: Double, val basis: PriceBasis, val unit: UnitKey)

object PricePerUnit {

    private const val PIECES_PER_DOZEN = 12.0

    fun of(
        price: Double,
        quantity: Double,
        unit: UnitKey,
        packSize: Double? = null,
        packUnit: UnitKey? = null,
    ): UnitPrice? {
        if (price.isNaN() || price.isInfinite() || price < 0.0) return null
        if (quantity.isNaN() || quantity.isInfinite() || quantity <= 0.0) return null
        if (unit.isContainer) return containerPrice(price, quantity, unit, packSize, packUnit)
        return directPrice(price, quantity, unit)
    }

    fun comparable(a: UnitPrice, b: UnitPrice): Boolean {
        if (a.basis != b.basis) return false
        return a.basis != PriceBasis.PER_UNIT || a.unit == b.unit
    }

    private fun containerPrice(
        price: Double,
        quantity: Double,
        unit: UnitKey,
        packSize: Double?,
        packUnit: UnitKey?,
    ): UnitPrice? {
        if (packSize == null || packUnit == null) return UnitPrice(price / quantity, PriceBasis.PER_UNIT, unit)
        if (packSize.isNaN() || packSize.isInfinite() || packSize <= 0.0) return null
        val totalInPackUnit = quantity * packSize
        if (packUnit.isContainer) return UnitPrice(price / totalInPackUnit, PriceBasis.PER_UNIT, packUnit)
        return directPrice(price, totalInPackUnit, packUnit)
    }

    private fun directPrice(price: Double, quantity: Double, unit: UnitKey): UnitPrice? = when (unit) {
        UnitKey.KG, UnitKey.G -> Units.convert(quantity, unit, UnitKey.KG)
            ?.let { UnitPrice(price / it, PriceBasis.PER_KG, UnitKey.KG) }
        UnitKey.L, UnitKey.ML -> Units.convert(quantity, unit, UnitKey.L)
            ?.let { UnitPrice(price / it, PriceBasis.PER_LITRE, UnitKey.L) }
        UnitKey.PCS -> UnitPrice(price / quantity, PriceBasis.PER_PIECE, UnitKey.PCS)
        UnitKey.DOZEN -> UnitPrice(price / (quantity * PIECES_PER_DOZEN), PriceBasis.PER_PIECE, UnitKey.PCS)
        else -> UnitPrice(price / quantity, PriceBasis.PER_UNIT, unit)
    }
}
