package com.example.dns

import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer

class DnsCache(private val maxEntries: Int = 2048) {

    data class Key(val domain: String, val qtype: Int)

    data class Entry(
        val responseBytes: ByteArray,
        val action: FilterAction,
        val layer: FilterLayer,
        val category: DomainCategory,
        val expiresAtMs: Long
    )

    private val map = object : LinkedHashMap<Key, Entry>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(domain: String, qtype: Int, nowMs: Long = System.currentTimeMillis()): Entry? {
        val key = Key(domain, qtype)
        val entry = map[key] ?: return null
        if (nowMs >= entry.expiresAtMs) {
            map.remove(key)
            return null
        }
        return entry
    }

    @Synchronized
    fun put(
        domain: String,
        qtype: Int,
        responseBytes: ByteArray,
        action: FilterAction,
        layer: FilterLayer,
        category: DomainCategory,
        ttlSeconds: Long,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val clampedTtlMs = ttlSeconds.coerceIn(15L, 3600L) * 1000L
        map[Key(domain, qtype)] = Entry(
            responseBytes = responseBytes.copyOf(),
            action = action,
            layer = layer,
            category = category,
            expiresAtMs = nowMs + clampedTtlMs
        )
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}
