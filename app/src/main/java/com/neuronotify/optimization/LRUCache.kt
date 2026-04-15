package com.neuronotify.optimization

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe LRU cache with TTL support.
 * Used across the engine to avoid repeated DB/network calls:
 * - Priority scores (avoid DB hit per notification)
 * - App overrides (avoid DB hit per notification)
 * - User preferences (singleton, changes rarely)
 * - Decision cache (deduplicate identical notifications)
 * - Tone directive cache (reuse if context hasn't changed)
 */
class LRUCache<K, V>(
    private val maxSize: Int,
    private val ttlMs: Long = 60_000L // Default: 1 minute
) {
    private data class Entry<V>(val value: V, val insertedAt: Long)

    private val map = ConcurrentHashMap<K, Entry<V>>()
    private val accessOrder = LinkedHashMap<K, Long>(maxSize, 0.75f, true)

    fun get(key: K): V? {
        val entry = map[key] ?: return null
        if (System.currentTimeMillis() - entry.insertedAt > ttlMs) {
            remove(key)
            return null
        }
        synchronized(accessOrder) { accessOrder[key] = System.currentTimeMillis() }
        return entry.value
    }

    fun put(key: K, value: V) {
        evictIfNeeded()
        map[key] = Entry(value, System.currentTimeMillis())
        synchronized(accessOrder) { accessOrder[key] = System.currentTimeMillis() }
    }

    fun remove(key: K) {
        map.remove(key)
        synchronized(accessOrder) { accessOrder.remove(key) }
    }

    fun clear() {
        map.clear()
        synchronized(accessOrder) { accessOrder.clear() }
    }

    fun size(): Int = map.size

    private fun evictIfNeeded() {
        while (map.size >= maxSize) {
            val oldest = synchronized(accessOrder) {
                accessOrder.entries.firstOrNull()?.key
            } ?: break
            remove(oldest)
        }
    }
}
