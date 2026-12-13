package com.markduenas.android.apigen

import com.markduenas.android.apigen.calculation.PiDigitCache
import com.markduenas.android.apigen.io.PiDataUnavailableException
import com.markduenas.android.apigen.io.PiDigitSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Deterministic fake: digit at index i is i % 10. */
class FakeDigitSource(private val total: Int = 1_000_000) : PiDigitSource {
    override suspend fun initialize() {}
    override suspend fun readDigits(offset: Int, length: Int): String {
        val end = minOf(offset + length, total)
        return buildString { for (i in offset until end) append(i % 10) }
    }
    override fun getTotalDigits() = total
    override fun clearCache() {}
}

/** Wraps [FakeDigitSource] and records how the cache uses it. */
class CountingDigitSource(total: Int = 1_000_000) : PiDigitSource {
    private val inner = FakeDigitSource(total)
    var reads = 0
    var clears = 0
    val preloads = mutableListOf<Pair<Int, Int>>()
    override suspend fun initialize() = inner.initialize()
    override suspend fun readDigits(offset: Int, length: Int): String { reads++; return inner.readDigits(offset, length) }
    override fun getTotalDigits() = inner.getTotalDigits()
    override fun clearCache() { clears++ }
    override suspend fun preloadWindow(centerOffset: Int, windowSize: Int) { preloads += centerOffset to windowSize }
}

/** Suspends inside every read and records the most reads that were in flight at once. */
class SlowDigitSource(total: Int = 1_000_000) : PiDigitSource {
    private val inner = FakeDigitSource(total)
    private var inFlight = 0
    var maxInFlight = 0
    override suspend fun initialize() = inner.initialize()
    override suspend fun readDigits(offset: Int, length: Int): String {
        inFlight++
        maxInFlight = maxOf(maxInFlight, inFlight)
        try {
            delay(10)
            return inner.readDigits(offset, length)
        } finally {
            inFlight--
        }
    }
    override fun getTotalDigits() = inner.getTotalDigits()
    override fun clearCache() {}
}

class PiDigitCacheTest {
    @Test
    fun requestLargerThanWindowReturnsEverything() = runTest {
        val cache = PiDigitCache(FakeDigitSource())
        val digits = cache.getDigits(0, 1_000_000)
        assertEquals(1_000_000, digits.length)
        assertEquals('9', digits.last())
    }

    @Test
    fun requestIsClampedToAvailableDigits() = runTest {
        val cache = PiDigitCache(FakeDigitSource(total = 25_000))
        assertEquals(25_000, cache.getDigits(0, 1_000_000).length)
        assertEquals(5_000, cache.getDigits(20_000, 50_000).length)
    }

    @Test
    fun requestStartingPastEndIsEmpty() = runTest {
        val cache = PiDigitCache(FakeDigitSource(total = 25_000))
        assertEquals("", cache.getDigits(30_000, 20_000))
    }

    @Test
    fun smallWindowedReadsStillWork() = runTest {
        val cache = PiDigitCache(FakeDigitSource())
        assertEquals("0123456789", cache.getDigits(0, 10))
        assertEquals("5678", cache.getDigits(500_005, 4))
        assertEquals("0123", cache.getDigits(0, 4)) // back to the start after window moved
    }

    @Test
    fun invalidArgumentsReturnEmpty() = runTest {
        val cache = PiDigitCache(FakeDigitSource())
        assertEquals("", cache.getDigits(-1, 10))
        assertEquals("", cache.getDigits(0, 0))
    }

    @Test
    fun initFailureSurfacesInsteadOfGeneratingDigits() = runTest {
        val source = object : PiDigitSource by FakeDigitSource() {
            override suspend fun initialize() = throw RuntimeException("no file")
        }
        assertFailsWith<PiDataUnavailableException> { PiDigitCache(source).getDigits(0, 100) }
    }

    @Test
    fun readFailureSurfacesInsteadOfGeneratingDigits() = runTest {
        val source = object : PiDigitSource by FakeDigitSource() {
            override suspend fun readDigits(offset: Int, length: Int): String = throw RuntimeException("io")
        }
        assertFailsWith<PiDataUnavailableException> { PiDigitCache(source).getDigits(0, 100) }
        assertFailsWith<PiDataUnavailableException> { PiDigitCache(source).getDigits(0, 50_000) }
    }

    @Test
    fun initIsRetriedAfterFailure() = runTest {
        var failures = 1
        val source = object : PiDigitSource by FakeDigitSource() {
            override suspend fun initialize() {
                if (failures-- > 0) throw RuntimeException("transient")
            }
        }
        val cache = PiDigitCache(source)
        assertFailsWith<PiDataUnavailableException> { cache.getDigits(0, 10) }
        assertEquals("0123456789", cache.getDigits(0, 10))
    }

    @Test
    fun readsInsideTheWindowAreServedFromMemory() = runTest {
        val source = CountingDigitSource()
        val cache = PiDigitCache(source)
        cache.getDigits(0, 10)
        cache.getDigits(100, 10)
        cache.getDigits(9_000, 500)
        assertEquals(1, source.reads)
        cache.getDigits(20_000, 10)
        assertEquals(2, source.reads)
    }

    @Test
    fun readAcrossTheWindowEdgeReturnsTheRightDigits() = runTest {
        val cache = PiDigitCache(FakeDigitSource())
        cache.getDigits(0, 10) // window now covers the first 10,000 digits
        assertEquals("5678901234", cache.getDigits(9_995, 10))
    }

    @Test
    fun lastDigitsAreClampedToTheEndOfTheFile() = runTest {
        val cache = PiDigitCache(FakeDigitSource(total = 25_000))
        assertEquals("56789", cache.getDigits(24_995, 10))
        assertEquals("", cache.getDigits(25_000, 10))
    }

    @Test
    fun availableCountComesFromTheSourceOnceLoaded() = runTest {
        val cache = PiDigitCache(FakeDigitSource(total = 25_000))
        cache.getDigits(0, 1)
        assertEquals(25_000, cache.getAvailableDigitCount())
    }

    @Test
    fun clearCacheDropsTheWindowAndTheSourceCache() = runTest {
        val source = CountingDigitSource()
        val cache = PiDigitCache(source)
        cache.getDigits(0, 10)
        cache.clearCache()
        assertEquals(1, source.clears)
        assertEquals("0123456789", cache.getDigits(0, 10))
        assertEquals(2, source.reads)
    }

    @Test
    fun preloadRangeWarmsTheSourceAndTheWindow() = runTest {
        val source = CountingDigitSource()
        val cache = PiDigitCache(source)
        cache.preloadRange(50_000, 100)
        assertEquals(listOf(50_000 to 100), source.preloads)
        assertEquals(1, source.reads)
        assertEquals("0123", cache.getDigits(50_000, 4))
        assertEquals(1, source.reads)
    }

    @Test
    fun concurrentReadsAllGetTheirOwnDigits() = runTest {
        val cache = PiDigitCache(FakeDigitSource())
        val starts = (0 until 50).map { it * 19_997 }
        val results = starts.map { start -> async { cache.getDigits(start, 5) } }.awaitAll()
        starts.zip(results).forEach { (start, digits) ->
            val expected = buildString { for (i in start until start + 5) append(i % 10) }
            assertEquals(expected, digits, "start $start")
        }
    }

    @Test
    fun overlappingRequestsReadTheSourceOneAtATime() = runTest {
        val source = SlowDigitSource()
        val cache = PiDigitCache(source)
        // Each start is outside the previous window, so every request has to read the source,
        // and the suspending read lets the requests overlap. The odd stride gives each request
        // different expected digits, so a request that got another one's digits would fail.
        val starts = (0 until 10).map { it * 50_003 }
        val results = starts.map { start -> async { cache.getDigits(start, 5) } }.awaitAll()
        assertEquals(1, source.maxInFlight, "source reads overlapped, so the cache's lock is missing")
        starts.zip(results).forEach { (start, digits) ->
            val expected = buildString { for (i in start until start + 5) append(i % 10) }
            assertEquals(expected, digits, "start $start")
        }
    }
}
