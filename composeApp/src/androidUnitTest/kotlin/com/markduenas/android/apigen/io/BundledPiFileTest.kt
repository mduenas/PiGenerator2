package com.markduenas.android.apigen.io

import com.markduenas.android.apigen.KnownPiDigits
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Checks the pi digits the app ships with. Unit tests run from the composeApp module folder. */
class BundledPiFileTest {
    private val content = File("src/androidMain/assets/one_million.txt").readText()

    @Test
    fun bundledFileStartsWithTheKnownDigitsOfPi() {
        assertTrue(content.startsWith(KnownPiDigits.FILE_PREFIX), "first digits: ${content.take(40)}")
    }

    @Test
    fun bundledFileIsCompleteAndClean() {
        assertNull(PiDataValidation.problemWith(content))
    }
}
