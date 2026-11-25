package com.ftapps.pathayam.data

import android.util.LruCache
import kotlinx.coroutines.tasks.await

object ThumbCache {
    private val cache = object : LruCache<String, ByteArray>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    private fun key(hid: String, itemId: String, version: Long) = "$hid/$itemId/$version"

    fun peek(hid: String, itemId: String, version: Long): ByteArray? = cache.get(key(hid, itemId, version))

    suspend fun load(hid: String, itemId: String, version: Long): ByteArray? {
        val k = key(hid, itemId, version)
        cache.get(k)?.let { return it }
        val bytes = runCatching { Fs.thumbs(hid).document(itemId).get().await().blobBytes("data") }.getOrNull()
        if (bytes != null) cache.put(k, bytes)
        return bytes
    }

    fun put(hid: String, itemId: String, version: Long, bytes: ByteArray) {
        cache.put(key(hid, itemId, version), bytes)
    }
}
