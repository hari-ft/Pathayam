package com.ftapps.pathayam.data

object OpBatches {
    fun <T> split(core: List<T>, extra: List<T>, limit: Int, size: (T) -> Int): List<List<T>> {
        val coreSize = core.sumOf { size(it) }
        check(coreSize <= limit) { "Too many writes for one batch: $coreSize" }
        val batches = mutableListOf<MutableList<T>>()
        var current = core.toMutableList()
        var used = coreSize
        extra.forEach { op ->
            val opSize = size(op)
            check(opSize <= limit) { "Write too large for one batch: $opSize" }
            if (used + opSize > limit) {
                batches += current
                current = mutableListOf()
                used = 0
            }
            current += op
            used += opSize
        }
        if (current.isNotEmpty() || batches.isEmpty()) batches += current
        return batches
    }
}
