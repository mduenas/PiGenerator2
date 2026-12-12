package com.markduenas.android.apigen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Guards the reference digits the other tests compare against. */
class KnownPiDigitsTest {
    private val decimals = KnownPiDigits.FIRST_1000_DECIMALS

    @Test
    fun hasExactlyOneThousandDecimalDigits() {
        assertEquals(1000, decimals.length)
        assertTrue(decimals.all { it.isDigit() })
    }

    @Test
    fun matchesWellKnownLandmarks() {
        assertEquals("14159265358979323846", decimals.take(20))
        assertEquals(31, decimals.indexOf('0')) // first zero is the 32nd decimal
        assertEquals(761, decimals.indexOf("999999")) // Feynman point starts at the 762nd decimal
        assertEquals("1989", decimals.takeLast(4))
    }
}
