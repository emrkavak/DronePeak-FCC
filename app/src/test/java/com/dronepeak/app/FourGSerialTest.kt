package com.dronepeak.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FourGSerialTest {

    @Test
    fun `accepts a full 1581 factory serial`() {
        assertEquals("1581ABCDEFGHIJKL", FourGSerial.normalize("1581ABCDEFGHIJKL"))
    }

    @Test
    fun `trims and uppercases before validating`() {
        assertEquals("1581ABCDEFGHIJKL", FourGSerial.normalize("  1581abcdefghijkl  "))
    }

    @Test
    fun `rejects a short WA model code`() {
        assertNull(FourGSerial.normalize("WA341"))
    }

    @Test
    fun `rejects a serial that is too short`() {
        assertNull(FourGSerial.normalize("1581ABCDEFGHIJK"))
    }

    @Test
    fun `rejects non-alphanumeric characters`() {
        assertNull(FourGSerial.normalize("1581ABCD-EFGHIJK"))
    }

    @Test
    fun `rejects a blank value`() {
        assertNull(FourGSerial.normalize("   "))
    }
}
