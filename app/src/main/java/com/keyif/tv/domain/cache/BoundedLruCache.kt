package com.keyif.tv.domain.cache

/**
 * Thread-safe bounded access-order LRU cache tailored for memory-constrained Android TV devices.
 */
class BoundedLruCache<K : Any, V : Any>(
    private val maxEntries: Int
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val map = object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    operator fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V): V? = map.put(key, value)

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun trimTo(targetSize: Int) {
        val clamped = targetSize.coerceAtLeast(0)
        if (map.size <= clamped) return
        val iterator = map.entries.iterator()
        while (map.size > clamped && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
        }
    }

    @Synchronized
    fun size(): Int = map.size
}
