package com.ftapps.pathayam.domain.money

import kotlin.math.abs
import kotlin.math.roundToLong

object LinePrice {
    private const val EPSILON = 0.005

    fun unitPrice(amount: Double, quantity: Double): Double? {
        if (!amount.isFinite() || !quantity.isFinite() || quantity <= 0 || amount < 0) return null
        return round2(amount / quantity)
    }

    fun mrpDifference(mrp: Double?, unitPrice: Double?): Double? {
        if (mrp == null || unitPrice == null || !mrp.isFinite() || mrp <= 0) return null
        val difference = round2(mrp - unitPrice)
        return if (abs(difference) < EPSILON) 0.0 else difference
    }

    fun differsFromQuantityOfOne(quantity: Double): Boolean = abs(quantity - 1.0) > 1e-9

    private fun round2(value: Double): Double = (value * 100).roundToLong() / 100.0
}
