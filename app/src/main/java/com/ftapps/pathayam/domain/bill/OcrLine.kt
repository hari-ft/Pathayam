package com.ftapps.pathayam.domain.bill

data class OcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val page: Int = 0,
)
