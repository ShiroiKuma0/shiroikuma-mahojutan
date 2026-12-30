package dev.spiegl.flyingcarpet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class FileToSendUnitTest {
    private val untouched = { fail("the stream must not be read"); false }

    @Test
    fun theProvidersSizeIsTaken() {
        assertEquals(105_948L, sizeToSend(105_948, 105_948, untouched))
        assertEquals(105_948L, sizeToSend(105_948, -1, untouched))
    }

    @Test
    fun aMissingSizeComesFromTheOpenedFile() {
        assertEquals(105_948L, sizeToSend(null, 105_948, untouched))
        assertEquals(105_948L, sizeToSend(-1, 105_948, untouched))
    }

    @Test
    fun aReportedZeroDoesNotHideAFullFile() =
        assertEquals(105_948L, sizeToSend(0, 105_948, untouched))

    @Test
    fun anEmptyFileIsStillSentAsEmpty() {
        assertEquals(0L, sizeToSend(0, 0, untouched))
        assertEquals(0L, sizeToSend(null, 0, untouched))
        assertEquals(0L, sizeToSend(0, -1) { true })
    }

    @Test
    fun aPipeWithoutASizeIsUnknownAndNotZero() {
        assertNull(sizeToSend(null, -1) { false })
        assertNull(sizeToSend(0, -1) { false })
    }
}
