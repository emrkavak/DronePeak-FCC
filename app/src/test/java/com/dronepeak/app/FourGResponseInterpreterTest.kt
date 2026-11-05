package com.dronepeak.app

import org.junit.Assert.assertTrue
import org.junit.Test

class FourGResponseInterpreterTest {

    @Test
    fun `accepted response is reported as accepted`() {
        val text = FourGResponseInterpreter.describe(byteArrayOf(0, 0, 0))
        assertTrue(text.contains("ACCEPTED"))
    }

    @Test
    fun `unavailable LTE response is reported as refused`() {
        val text = FourGResponseInterpreter.describe(byteArrayOf(3, 3, 3))
        assertTrue(text.contains("REFUSED"))
        assertTrue(text.contains("LTE"))
    }

    @Test
    fun `invalid response is reported as invalid`() {
        val text = FourGResponseInterpreter.describe(byteArrayOf(9, 9, 9))
        assertTrue(text.contains("invalid", ignoreCase = true))
    }

    @Test
    fun `missing response is reported as unknown`() {
        val text = FourGResponseInterpreter.describe(null)
        assertTrue(text.contains("no response", ignoreCase = true))
        assertTrue(text.contains("unknown", ignoreCase = true))
    }

    @Test
    fun `empty response is reported as a protocol change`() {
        val text = FourGResponseInterpreter.describe(ByteArray(0))
        assertTrue(text.contains("empty", ignoreCase = true))
        assertTrue(text.contains("protocol", ignoreCase = true))
    }

    @Test
    fun `other response is shown as hex`() {
        val text = FourGResponseInterpreter.describe(byteArrayOf(0x01, 0x02, 0x0A))
        assertTrue(text.contains("4G request answered"))
        assertTrue(text.contains("01 02 0a"))
    }
}
