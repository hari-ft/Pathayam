package com.ftapps.pathayam.domain.text

import java.time.LocalDate

object DuplicateKey {

    fun forPurchase(date: LocalDate, totalPaise: Long, shopId: String): String = "$date|$totalPaise|$shopId"
}
