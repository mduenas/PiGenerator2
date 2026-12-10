package com.markduenas.android.apigen

import com.markduenas.android.apigen.data.MemorizationMode
import com.markduenas.android.apigen.io.PiDataUnavailableException
import com.markduenas.android.apigen.memorization.MemorizationGame
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MemorizationGameTest {
    private val piPrefix = "3.14159265358979323846264338327950288419716939937510"

    /**
     * Simulates PiCalculator.getDigitsString / one_million.txt layout:
     * index 0 = '3', index 1 = '.', index 2.. = decimal digits of pi (followed by deterministic digits).
     */
    private fun piGame(availableDecimalDigits: Int = 1_000_000): MemorizationGame {
        val totalChars = MemorizationGame.DECIMAL_PREFIX_LENGTH + availableDecimalDigits
        return MemorizationGame(
            digitProvider = { start, length ->
                buildString {
                    val end = minOf(start + length, totalChars)
                    for (i in start until end) {
                        val ch = if (i < piPrefix.length) {
                            piPrefix[i]
                        } else {
                            ('0' + ((i - MemorizationGame.DECIMAL_PREFIX_LENGTH) % 10))
                        }
                        append(ch)
                    }
                }
            },
            availableDigits = { totalChars }
        )
    }

    @Test
    fun defaultsTo100DecimalDigitsStartingAtFirstDecimal() = runTest {
        val g = piGame()
        g.startSession(MemorizationMode.PRACTICE)
        val state = g.gameState.value
        assertEquals(100, state.targetDigits.length)
        assertTrue(state.targetDigits.startsWith("1415926535"))
    }

    @Test
    fun firstExpectedDigitAfterThreePointIsOneNotThree() = runTest {
        val g = piGame()
        g.startSession(MemorizationMode.PRACTICE, digitCount = 5)

        // Tapping leading '3' is wrong because "π = 3." is already shown
        assertFalse(g.submitAnswer("3"))
        assertEquals(0, g.gameState.value.currentPosition)
        assertEquals(0, g.gameState.value.correctAnswers)
        assertEquals(1, g.gameState.value.totalAttempts)

        // Expected sequence is 1, 4, 1, 5, 9
        for (expected in listOf("1", "4", "1", "5", "9")) {
            assertTrue(g.submitAnswer(expected))
        }

        val state = g.gameState.value
        assertTrue(state.isComplete)
        assertFalse(state.isActive)
        assertEquals(5, state.currentPosition)
        assertEquals(5, state.correctAnswers)
        assertEquals(6, state.totalAttempts)
        assertEquals(5f / 6f, g.stats.value.averageAccuracy)
    }

    @Test
    fun hintsMatchDecimalDigitsAndHandleOutOfBounds() = runTest {
        val g = piGame()
        g.startSession(MemorizationMode.PRACTICE, digitCount = 5)
        assertEquals("1", g.getHint(0))
        assertEquals("4", g.getHint(1))
        assertEquals("1", g.getHint(2))
        assertEquals("5", g.getHint(3))
        assertEquals("9", g.getHint(4))
        assertEquals("", g.getHint(-1))
        assertEquals("", g.getHint(5))
    }

    @Test
    fun nonZeroStartDigitOffsetsPastDecimalPrefix() = runTest {
        val g = piGame()
        // Decimal digits: 0='1', 1='4', 2='1', 3='5', 4='9', 5='2', 6='6', 7='5', 8='3', 9='5'
        g.startSession(MemorizationMode.PRACTICE, startDigit = 5, digitCount = 5)
        assertEquals(5, g.gameState.value.startDigit)
        assertEquals("26535", g.gameState.value.targetDigits)
        assertEquals("2", g.getHint(0))
        assertFalse(g.submitAnswer("1"))
        assertTrue(g.submitAnswer("2"))
    }

    @Test
    fun negativeStartDigitIsClampedToZero() = runTest {
        val g = piGame()
        g.startSession(MemorizationMode.PRACTICE, startDigit = -5, digitCount = 5)
        assertEquals(0, g.gameState.value.startDigit)
        assertEquals("14159", g.gameState.value.targetDigits)
    }

    @Test
    fun supportsSessionsLongerThan100Digits() = runTest {
        val g = piGame()
        for (count in MemorizationGame.DIGIT_COUNT_OPTIONS) {
            g.resetGame()
            g.startSession(MemorizationMode.PRACTICE, digitCount = count)
            assertEquals(count, g.gameState.value.targetDigits.length)
            assertTrue(g.gameState.value.targetDigits.startsWith("14159"))
        }
    }

    @Test
    fun digitCountIsClampedToAvailableDecimalDigits() = runTest {
        val g = piGame(availableDecimalDigits = 300)
        g.startSession(MemorizationMode.PRACTICE, startDigit = 100, digitCount = 1000)
        assertEquals(200, g.gameState.value.targetDigits.length)
    }

    @Test
    fun nonPositiveDigitCountIsClampedToOne() = runTest {
        val g = piGame()
        g.startSession(MemorizationMode.PRACTICE, digitCount = 0)
        assertEquals("1", g.gameState.value.targetDigits)
    }

    @Test
    fun sessionRunsPast100DigitsAndCompletes() = runTest {
        val g = piGame()
        g.startSession(MemorizationMode.PRACTICE, digitCount = 250)
        val targets = g.gameState.value.targetDigits
        assertEquals(250, targets.length)
        for (ch in targets) {
            assertTrue(g.submitAnswer(ch.toString()))
        }
        val state = g.gameState.value
        assertTrue(state.isComplete)
        assertFalse(state.isActive)
        assertEquals(250, state.correctAnswers)
        assertEquals(250, g.stats.value.personalBest)
        assertTrue(g.stats.value.achievementsUnlocked.any { it.threshold == 250 })
    }

    @Test
    fun testModeEndsOnFirstMistakeIncludingLeadingThree() = runTest {
        val g = piGame()
        g.startSession(MemorizationMode.TEST, digitCount = 500)
        assertFalse(g.submitAnswer("3"))
        assertTrue(g.gameState.value.isComplete)
        assertFalse(g.gameState.value.isActive)
    }

    @Test
    fun missingPiDataReportsErrorInsteadOfCrashing() = runTest {
        val g = MemorizationGame(
            digitProvider = { _, _ -> throw PiDataUnavailableException("gone") },
            availableDigits = { 1_000_002 }
        )
        g.startSession(MemorizationMode.PRACTICE)
        assertNotNull(g.gameState.value.errorMessage)
        assertFalse(g.gameState.value.isActive)
        assertEquals("", g.gameState.value.targetDigits)
    }

    /**
     * Synthetic source with the same layout as the pi file: "3." followed by [available] decimals,
     * where decimal position j is (j % 10). Used by tests that don't depend on the real pi digits.
     */
    private fun game(available: Int = 1_000_000): MemorizationGame {
        val totalChars = MemorizationGame.DECIMAL_PREFIX_LENGTH + available
        return MemorizationGame(
            digitProvider = { start, length ->
                buildString {
                    for (i in start until minOf(start + length, totalChars)) {
                        append(
                            when (i) {
                                0 -> '3'
                                1 -> '.'
                                else -> '0' + ((i - MemorizationGame.DECIMAL_PREFIX_LENGTH) % 10)
                            }
                        )
                    }
                }
            },
            availableDigits = { totalChars }
        )
    }

    /** A game over the real layout of the pi file: "3." then the decimals. */
    private fun knownPiGame() = MemorizationGame(
        digitProvider = KnownPiDigits.provider(),
        availableDigits = { KnownPiDigits.FILE_PREFIX.length }
    )

    /** The decimal digits a session from the start of pi should ask for (after the displayed "3."). */
    private fun piFromStart(count: Int) = KnownPiDigits.FIRST_1000_DECIMALS.take(count)

    @Test
    fun sessionFromTheStartOfPiHasTheRequestedNumberOfDigits() = runTest {
        val g = knownPiGame()
        for (count in MemorizationGame.DIGIT_COUNT_OPTIONS) {
            g.resetGame()
            g.startSession(MemorizationMode.PRACTICE, digitCount = count)
            assertEquals(piFromStart(count), g.gameState.value.targetDigits, "$count digits")
        }
    }

    @Test
    fun recitingAThousandDigitsUnlocksPiLegend() = runTest {
        val g = knownPiGame()
        g.startSession(MemorizationMode.PRACTICE, digitCount = 1000)
        piFromStart(1000).forEach { assertTrue(g.submitAnswer(it.toString())) }
        assertTrue(g.gameState.value.isComplete)
        assertEquals(1000, g.stats.value.personalBest)
        assertEquals(
            listOf(10, 50, 100, 250, 500, 1000),
            g.stats.value.achievementsUnlocked.map { it.threshold }
        )
    }

    @Test
    fun sessionCanStartPartWayIntoPi() = runTest {
        val g = game()
        g.startSession(MemorizationMode.PRACTICE, startDigit = 5, digitCount = 3)
        val state = g.gameState.value
        assertEquals("567", state.targetDigits)
        assertEquals(5, state.startDigit)
        assertTrue(state.isActive)
        assertNull(state.errorMessage)
    }

    @Test
    fun practiceModeWrongAnswerKeepsPositionAndSessionGoing() = runTest {
        val g = game()
        g.startSession(MemorizationMode.PRACTICE, digitCount = 10)
        assertFalse(g.submitAnswer("9"))
        var state = g.gameState.value
        assertEquals(0, state.currentPosition)
        assertEquals(1, state.totalAttempts)
        assertEquals(0, state.correctAnswers)
        assertEquals(false, state.lastAnswerCorrect)
        assertEquals("9", state.lastAnswer)
        assertTrue(state.isActive)

        assertTrue(g.submitAnswer("0"))
        state = g.gameState.value
        assertEquals(1, state.currentPosition)
        assertEquals(2, state.totalAttempts)
        assertEquals(true, state.lastAnswerCorrect)
    }

    @Test
    fun answersAreIgnoredWhenNoSessionIsActive() = runTest {
        val g = game()
        assertFalse(g.submitAnswer("0"))
        g.startSession(MemorizationMode.PRACTICE, digitCount = 2)
        g.endSession()
        assertFalse(g.submitAnswer("0"))
        assertEquals(0, g.gameState.value.totalAttempts)
    }

    @Test
    fun endingASessionTwiceCountsItOnce() = runTest {
        val g = game()
        g.startSession(MemorizationMode.PRACTICE)
        g.endSession()
        g.endSession()
        assertEquals(1, g.stats.value.totalSessions)
    }

    @Test
    fun statsAverageAccuracyAcrossSessions() = runTest {
        val g = game()
        // Session 1: 4 right of 5 attempts = 0.8
        g.startSession(MemorizationMode.PRACTICE, digitCount = 4)
        g.submitAnswer("0"); g.submitAnswer("1"); g.submitAnswer("x"); g.submitAnswer("2"); g.submitAnswer("3")
        // Session 2: 1 right of 1 attempt = 1.0, so the average is (0.8 + 1.0) / 2 = 0.9
        g.startSession(MemorizationMode.PRACTICE, digitCount = 1)
        g.submitAnswer("0")

        val stats = g.stats.value
        assertEquals(2, stats.totalSessions)
        assertEquals(5, stats.totalDigitsMemorized)
        assertEquals(4, stats.personalBest)
        assertEquals(0.9f, stats.averageAccuracy, 1e-6f)
    }

    @Test
    fun sessionWithNoAttemptsLeavesAccuracyUnchanged() = runTest {
        val g = game()
        g.startSession(MemorizationMode.PRACTICE, digitCount = 1)
        g.submitAnswer("0") // 1 of 1
        g.startSession(MemorizationMode.PRACTICE)
        g.endSession() // no attempts
        assertEquals(2, g.stats.value.totalSessions)
        assertEquals(1.0f, g.stats.value.averageAccuracy, 1e-6f)
    }

    @Test
    fun achievementsAreNotAwardedTwice() = runTest {
        val g = game()
        repeat(2) {
            g.startSession(MemorizationMode.PRACTICE, digitCount = 10)
            repeat(10) { i -> g.submitAnswer((i % 10).toString()) }
        }
        assertEquals(listOf(10), g.stats.value.achievementsUnlocked.map { it.threshold })
        assertEquals("First Steps", g.stats.value.achievementsUnlocked.single().title)
    }

    @Test
    fun hintShowsTheDigitAtAPositionOrNothingPastTheEnd() = runTest {
        val g = game()
        g.startSession(MemorizationMode.PRACTICE, startDigit = 3, digitCount = 4)
        assertEquals("3", g.getHint(0))
        assertEquals("6", g.getHint(3))
        assertEquals("", g.getHint(4))
    }

    @Test
    fun eachDigitHasItsOwnColourAndOthersAreGray() {
        val g = game()
        val colours = (0..9).map { g.getColorForDigit(it) }
        assertEquals(10, colours.toSet().size)
        assertTrue(colours.all { Regex("#[0-9A-F]{6}").matches(it) })
        assertEquals("#808080", g.getColorForDigit(10))
        assertEquals("#808080", g.getColorForDigit(-1))
    }
}
