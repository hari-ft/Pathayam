package com.ftapps.pathayam.domain.text

import java.math.BigDecimal
import java.math.RoundingMode

object Money {

    fun toPaise(amount: Double): Long {
        require(!amount.isNaN() && !amount.isInfinite()) { "Amount must be finite" }
        return BigDecimal.valueOf(amount).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    fun fromPaise(paise: Long): Double = BigDecimal.valueOf(paise, 2).toDouble()
}
