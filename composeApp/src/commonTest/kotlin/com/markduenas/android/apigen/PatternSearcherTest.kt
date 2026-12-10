package com.markduenas.android.apigen

import com.markduenas.android.apigen.data.PatternType
import com.markduenas.android.apigen.patterns.PatternSearcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PatternSearcherTest {
    // 1,000,000 digits of "0" with markers planted past the old 10,000-digit limit.
    private val digits = CharArray(1_000_000) { '1' }.also {
        "98765".forEachIndexed { i, c -> it[500_000 + i] = c }
        "98765".forEachIndexed { i, c -> it[999_995 + i] = c }
    }.concatToString()

    private val searcher = PatternSearcher(digitProvider = { digits })

    @Test
    fun findsPatternsBeyondFirstTenThousandDigits() = runTest {
        val result = searcher.searchPattern("98765", PatternType.CUSTOM)
        assertEquals(listOf(500_000, 999_995), result.positions)
    }

    @Test
    fun overlappingMatchesAreAllReported() = runTest {
        val result = searcher.searchPattern("11", PatternType.CUSTOM)
        assertTrue(result.positions.size > 900_000)
    }

    @Test
    fun noMatchGivesEmptyPositions() = runTest {
        assertTrue(searcher.searchPattern("55555", PatternType.CUSTOM).positions.isEmpty())
    }

    @Test
    fun statisticsCoverAllDigits() = runTest {
        val stats = searcher.getPatternStatistics("98765")
        assertEquals(2, stats.occurrences)
        assertEquals(499_995.0, stats.averageDistance)
        assertEquals(2.0 / 1_000_000, stats.actualProbability)
    }

    @Test
    fun phoneNumberStripsFormatting() = runTest {
        val result = searcher.searchPhoneNumber("(98) 765")
        assertEquals(listOf(500_000, 999_995), result.positions)
    }

    @Test
    fun famousSequencesAreSearchedInOrderAndFindTheFeynmanPoint() = runTest {
        val pi = PatternSearcher(digitProvider = { KnownPiDigits.FILE_PREFIX })
        val results = pi.getFamousSequences()
        assertEquals(listOf("999999", "123456", "314159", "271828", "161803", "000000"), results.map { it.pattern })
        assertTrue(results.all { it.patternType == PatternType.FAMOUS_SEQUENCE })

        val feynman = results.first().positions
        assertEquals(1, feynman.size)
        assertEquals("999999", KnownPiDigits.FILE_PREFIX.substring(feynman[0], feynman[0] + 6))
    }

    @Test
    fun birthdayIsFoundInItsZeroPaddedForm() = runTest {
        // 01/02/2005 -> "01022005", "010205", "122005", "125"; only "010205" is in these digits.
        val planted = CharArray(1_000) { '1' }.also { "010205".forEachIndexed { i, c -> it[400 + i] = c } }.concatToString()
        val result = PatternSearcher(digitProvider = { planted }).searchBirthday(month = 1, day = 2, year = 2005)
        assertEquals("010205", result.pattern)
        assertEquals(listOf(400), result.positions)
        assertEquals(PatternType.BIRTHDAY, result.patternType)
    }

    @Test
    fun birthdayNotInPiGivesEmptyResult() = runTest {
        val result = PatternSearcher(digitProvider = { "1".repeat(1_000) }).searchBirthday(month = 12, day = 25, year = 2023)
        assertTrue(result.positions.isEmpty())
        assertEquals(PatternType.BIRTHDAY, result.patternType)
    }

    @Test
    fun phoneNumberPatternIsDigitsOnly() = runTest {
        val result = searcher.searchPhoneNumber("98-765")
        assertEquals("98765", result.pattern)
        assertEquals(PatternType.PHONE_NUMBER, result.patternType)
    }

    @Test
    fun statisticsForASingleOccurrenceHaveNoAverageDistance() = runTest {
        val stats = PatternSearcher(digitProvider = { KnownPiDigits.FILE_PREFIX }).getPatternStatistics("999999")
        assertEquals(1, stats.occurrences)
        assertEquals(0.0, stats.averageDistance)
        assertEquals(1e-6, stats.theoreticalProbability, 1e-15)
        assertEquals(1.0 / KnownPiDigits.FILE_PREFIX.length, stats.actualProbability, 1e-15)
    }

    @Test
    fun statisticsForAMissingPatternAreZero() = runTest {
        val stats = searcher.getPatternStatistics("55555")
        assertEquals(0, stats.occurrences)
        assertTrue(stats.positions.isEmpty())
        assertEquals(0.0, stats.averageDistance)
        assertEquals(0.0, stats.actualProbability)
        assertEquals(1e-5, stats.theoreticalProbability, 1e-15)
    }
}
