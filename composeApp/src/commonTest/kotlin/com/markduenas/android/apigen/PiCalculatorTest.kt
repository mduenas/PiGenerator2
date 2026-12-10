package com.markduenas.android.apigen

import com.markduenas.android.apigen.calculation.PiCalculator
import com.markduenas.android.apigen.data.PiAlgorithm
import com.markduenas.android.apigen.data.PiCalculationProgress
import com.markduenas.android.apigen.data.PiCalculationResult
import com.markduenas.android.apigen.io.PiDataUnavailableException
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PiCalculatorTest {
    private val known = KnownPiDigits.FILE_PREFIX

    private fun calculator(content: String = known) =
        PiCalculator(digitProvider = KnownPiDigits.provider(content), availableDigits = { content.length })

    private suspend fun calculate(
        digits: Int,
        algorithm: PiAlgorithm,
        content: String = known,
        onProgress: ((PiCalculationProgress) -> Unit)? = null
    ): PiCalculationResult = calculator(content).calculatePi(digits, algorithm, onProgress).single()

    @Test
    fun everyAlgorithmProducesTheFirst1000DigitsOfPi() = runTest {
        for (algorithm in PiAlgorithm.entries) {
            val result = calculate(1000, algorithm)
            assertEquals(known, result.digits, "$algorithm")
        }
    }

    @Test
    fun everyAlgorithmReturnsExactlyTheRequestedDigitCount() = runTest {
        // Counts that are not multiples of the AGM progress chunk (count / 20) are the interesting ones.
        val counts = listOf(1, 2, 7, 19, 20, 21, 45, 123, 999)
        for (algorithm in PiAlgorithm.entries) {
            for (count in counts) {
                val result = calculate(count, algorithm)
                assertEquals("3." + KnownPiDigits.FIRST_1000_DECIMALS.take(count), result.digits, "$algorithm, $count digits")
            }
        }
    }

    @Test
    fun oneDigitIsThreePointOne() = runTest {
        for (algorithm in PiAlgorithm.entries) {
            assertEquals("3.1", calculate(1, algorithm).digits, "$algorithm")
        }
    }

    @Test
    fun zeroOrNegativeDigitCountGivesOnlyTheIntegerPart() = runTest {
        for (algorithm in PiAlgorithm.entries) {
            assertEquals("3.", calculate(0, algorithm).digits, "$algorithm")
            assertEquals("3.", calculate(-5, algorithm).digits, "$algorithm")
        }
    }

    @Test
    fun requestsBeyondTheAvailableDigitsAreClamped() = runTest {
        for (algorithm in PiAlgorithm.entries) {
            assertEquals(known, calculate(5_000, algorithm).digits, "$algorithm")
        }
    }

    @Test
    fun largeCountsStayFastAndCorrect() = runTest {
        // Same layout as the bundled file: "3." then one million decimals (here decimal i is i % 10).
        val millionDigits = "3." + CharArray(1_000_000) { '0' + it % 10 }.concatToString()
        for (algorithm in PiAlgorithm.entries) {
            val digits = calculate(10_000, algorithm, content = millionDigits).digits
            assertEquals(10_002, digits.length, "$algorithm")
            assertEquals("3.0123", digits.take(6), "$algorithm")
            assertEquals("6789", digits.takeLast(4), "$algorithm")
        }
    }

    @Test
    fun resultCarriesRequestedPrecisionAndAlgorithm() = runTest {
        val result = calculate(50, PiAlgorithm.SPIGOT)
        assertEquals(50, result.precision)
        assertEquals(PiAlgorithm.SPIGOT, result.algorithm)
        assertTrue(result.isComplete)
        assertTrue(result.calculationTimeMs >= 0)
    }

    @Test
    fun digitByDigitAlgorithmsReportProgressForEveryDigit() = runTest {
        for (algorithm in listOf(PiAlgorithm.MACHIN, PiAlgorithm.SPIGOT)) {
            val updates = mutableListOf<PiCalculationProgress>()
            val result = calculate(30, algorithm) { updates += it }
            assertEquals((1..30).toList(), updates.map { it.currentDigits }, "$algorithm")
            assertTrue(updates.all { it.targetDigits == 30 }, "$algorithm")
            assertEquals(result.digits, updates.last().currentResult, "$algorithm")
            assertEquals(0L, updates.last().estimatedTimeRemainingMs, "$algorithm")
            assertEquals("3.14159", updates[4].currentResult, "$algorithm")
        }
    }

    @Test
    fun agmProgressRisesInChunksAndEndsAtTheTarget() = runTest {
        val updates = mutableListOf<PiCalculationProgress>()
        val result = calculate(123, PiAlgorithm.AGM_FFT) { updates += it }
        val reached = updates.map { it.currentDigits }
        assertEquals(reached.sorted(), reached)
        assertEquals(123, reached.last())
        assertEquals(result.digits, updates.last().currentResult)
        assertEquals(0L, updates.last().estimatedTimeRemainingMs)
    }

    @Test
    fun cancellingStopsTheCalculationWithoutAResult() = runTest {
        val updates = mutableListOf<PiCalculationProgress>()
        val results = mutableListOf<PiCalculationResult>()
        val job = launch {
            calculator().calculatePi(1000, PiAlgorithm.MACHIN) { updates += it }.collect { results += it }
        }
        advanceTimeBy(501) // Machin shows one digit every 50 ms: ten digits so far
        job.cancel()
        advanceUntilIdle()

        assertEquals(10, updates.size)
        assertEquals("3.1415926535", updates.last().currentResult)
        assertTrue(results.isEmpty())
    }

    @Test
    fun missingPiDataSurfacesInsteadOfProducingDigits() = runTest {
        val broken = PiCalculator(
            digitProvider = { _, _ -> throw PiDataUnavailableException("gone") },
            availableDigits = { 1_000_002 }
        )
        for (algorithm in PiAlgorithm.entries) {
            assertFailsWith<PiDataUnavailableException> { broken.calculatePi(10, algorithm).single() }
        }
    }
}
