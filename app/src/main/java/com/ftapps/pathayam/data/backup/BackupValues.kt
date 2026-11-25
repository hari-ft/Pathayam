package com.ftapps.pathayam.data.backup

import java.time.Instant
import java.util.Date
import java.util.Locale

object BackupValues {
    object Skip

    private val piiMarkers = listOf("mobile", "email", "phone")

    fun isPiiKey(key: String): Boolean {
        val lower = key.lowercase(Locale.ROOT)
        return piiMarkers.any { lower.contains(it) }
    }

    fun fromStore(fields: Map<String, Any?>, platform: (Any) -> Any? = { Skip }): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        for ((key, value) in fields) {
            if (isPiiKey(key)) continue
            val converted = convert(value, platform)
            if (converted !== Skip) result[key] = converted
        }
        return result
    }

    private fun convert(value: Any?, platform: (Any) -> Any?): Any? = when (value) {
        null -> null
        is Boolean -> value
        is String -> value
        is Int -> value.toLong()
        is Long -> value
        is Short -> value.toLong()
        is Byte -> value.toLong()
        is Float -> value.toDouble()
        is Double -> value
        is Instant -> value
        is Date -> value.toInstant()
        is Map<*, *> -> {
            val inner = LinkedHashMap<String, Any?>()
            for ((key, item) in value) {
                if (key !is String || isPiiKey(key)) continue
                val converted = convert(item, platform)
                if (converted !== Skip) inner[key] = converted
            }
            inner
        }
        is List<*> -> value.map { convert(it, platform) }.filter { it !== Skip }
        else -> {
            val mapped = platform(value)
            if (mapped === Skip || mapped == null) Skip else convert(mapped, platform)
        }
    }

    fun toStore(fields: Map<String, Any?>, instant: (Instant) -> Any): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        for ((key, value) in fields) {
            if (isPiiKey(key)) continue
            result[key] = restore(value, instant)
        }
        return result
    }

    private fun restore(value: Any?, instant: (Instant) -> Any): Any? = when (value) {
        is Instant -> instant(value)
        is Map<*, *> -> {
            val inner = LinkedHashMap<String, Any?>()
            for ((key, item) in value) {
                if (key is String && !isPiiKey(key)) inner[key] = restore(item, instant)
            }
            inner
        }
        is List<*> -> value.map { restore(it, instant) }
        else -> value
    }

    fun estimateSize(value: Any?): Int = when (value) {
        null -> 1
        is Boolean -> 1
        is Long, is Double, is Int -> 8
        is String -> value.length * 2 + 1
        is Instant -> 8
        is ByteArray -> value.size
        is Map<*, *> -> value.entries.sumOf { (key, item) -> (key?.toString()?.length ?: 0) + 1 + estimateSize(item) } + 32
        is List<*> -> value.sumOf { estimateSize(it) } + 8
        else -> 16
    }

    fun <T> chunk(items: List<T>, maxOps: Int, maxBytes: Int, sizeOf: (T) -> Int): List<List<T>> {
        require(maxOps > 0 && maxBytes > 0)
        val chunks = ArrayList<List<T>>()
        var current = ArrayList<T>()
        var bytes = 0
        for (item in items) {
            val size = sizeOf(item)
            if (current.isNotEmpty() && (current.size >= maxOps || bytes + size > maxBytes)) {
                chunks.add(current)
                current = ArrayList()
                bytes = 0
            }
            current.add(item)
            bytes += size
        }
        if (current.isNotEmpty()) chunks.add(current)
        return chunks
    }

    fun isSafeId(id: String): Boolean =
        id.isNotEmpty() && id.length <= 1500 && !id.contains('/') && id != "." && id != ".." && !(id.startsWith("__") && id.endsWith("__"))
}
