package com.localmind.departmentai.domain.dsa

/**
 * Thread-safe O(1) Least-Recently-Used (LRU) cache backed by a LinkedHashMap in access-order mode.
 * Used to cache tokenized queries and top-K retrieval results so repeated questions skip disk I/O.
 */
class LruQueryCache<K, V>(private val maxEntries: Int = 64) {

    init {
        require(maxEntries > 0) { "maxEntries must be > 0" }
    }

    private val map = object : LinkedHashMap<K, V>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V) {
        map[key] = value
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}
