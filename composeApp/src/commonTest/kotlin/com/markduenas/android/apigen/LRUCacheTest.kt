package com.markduenas.android.apigen

import com.markduenas.android.apigen.io.LRUCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LRUCacheTest {
    @Test
    fun storesAndReturnsValues() {
        val cache = LRUCache<Int, String>(3)
        cache.put(1, "a")
        assertEquals("a", cache.get(1))
        assertTrue(cache.contains(1))
        assertNull(cache.get(2))
        assertFalse(cache.contains(2))
    }

    @Test
    fun oldestEntryIsDroppedWhenFull() {
        val cache = LRUCache<Int, String>(2)
        cache.put(1, "a")
        cache.put(2, "b")
        cache.put(3, "c")
        assertFalse(cache.contains(1))
        assertEquals("b", cache.get(2))
        assertEquals("c", cache.get(3))
    }

    @Test
    fun clearEmptiesTheCache() {
        val cache = LRUCache<Int, String>(2)
        cache.put(1, "a")
        cache.put(2, "b")
        cache.clear()
        assertFalse(cache.contains(1))
        assertFalse(cache.contains(2))
    }
}
