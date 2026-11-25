package com.ftapps.pathayam.domain.bill

import kotlin.math.abs

object BillRows {

    fun build(lines: List<OcrLine>): List<String> {
        val pieces = lines.filter { it.text.isNotBlank() }
        if (pieces.isEmpty()) return emptyList()
        val heights = pieces.map { (it.bottom - it.top).coerceAtLeast(1) }.sorted()
        val tolerance = heights[heights.size / 2] * 0.5
        val rows = mutableListOf<MutableList<OcrLine>>()
        pieces.sortedWith(compareBy<OcrLine>({ it.page }, { centre(it) }, { it.left })).forEach { line ->
            val target = rows
                .filter { row -> row.first().page == line.page && row.none { overlaps(it, line) } }
                .map { row -> row to verticalDistance(row, line) }
                .filter { it.second <= tolerance }
                .minByOrNull { it.second }
                ?.first
            if (target != null) target += line else rows += mutableListOf(line)
        }
        return rows
            .sortedWith(compareBy<List<OcrLine>>({ it.first().page }, { row -> row.map(::centre).average() }))
            .map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text.trim() } }
    }

    private fun centre(line: OcrLine): Double = (line.top + line.bottom) / 2.0

    private fun verticalDistance(row: List<OcrLine>, line: OcrLine): Double {
        val nearest = row.sortedWith(
            compareBy<OcrLine>({ horizontalGap(it, line) }, { abs(centre(it) - centre(line)) })
        ).first()
        return abs(centre(nearest) - centre(line))
    }

    private fun horizontalGap(a: OcrLine, b: OcrLine): Int =
        maxOf(0, maxOf(a.left, b.left) - minOf(a.right, b.right))

    private fun overlaps(a: OcrLine, b: OcrLine): Boolean {
        val overlap = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val narrower = minOf(a.right - a.left, b.right - b.left).coerceAtLeast(1)
        return overlap > narrower * 0.3
    }
}
