package com.keyif.tv.domain.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoundedLruCacheTest {

    @Test
    fun `evicts least recently used entry when exceeding maxEntries`() {
        val cache = BoundedLruCache<String, Int>(maxEntries = 3)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.put("c", 3)

        // Touch "a" so "b" becomes least recently used
        assertEquals(1, cache.get("a"))

        cache.put("d", 4)

        assertEquals(3, cache.size())
        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a"))
        assertEquals(3, cache.get("c"))
        assertEquals(4, cache.get("d"))
    }

    @Test
    fun `trimTo reduces size to target keeping most recent entries`() {
        val cache = BoundedLruCache<Int, String>(maxEntries = 10)
        for (i in 1..6) {
            cache.put(i, "v$i")
        }
        cache.trimTo(2)
        assertEquals(2, cache.size())
        assertNull(cache.get(1))
        assertNull(cache.get(4))
        assertEquals("v5", cache.get(5))
        assertEquals("v6", cache.get(6))
    }

    @Test
    fun `clear empties cache completely`() {
        val cache = BoundedLruCache<String, String>(maxEntries = 4)
        cache.put("x", "1")
        cache.put("y", "2")
        cache.clear()
        assertEquals(0, cache.size())
        assertNull(cache.get("x"))
    }
}
