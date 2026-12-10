package com.example.slideremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HidKeyboardTest {
    @Test fun usages() {
        assertEquals(0x4F, HidKeyboard.KEY_RIGHT.toInt())
        assertEquals(0x50, HidKeyboard.KEY_LEFT.toInt())
        assertEquals(0x05, HidKeyboard.KEY_B.toInt())
    }

    @Test fun pressReportBytes() {
        assertArrayEquals(byteArrayOf(0, 0, 0x4F, 0, 0, 0, 0, 0), HidKeyboard.pressReport(HidKeyboard.KEY_RIGHT))
        assertEquals(8, HidKeyboard.pressReport(HidKeyboard.KEY_B).size)
    }

    @Test fun releaseIsZeros() {
        assertArrayEquals(ByteArray(8), HidKeyboard.releaseReport())
    }

    @Test fun descriptorShape() {
        val d = HidKeyboard.DESCRIPTOR
        assertEquals(65, d.size)
        assertEquals(0x85, d[6].toInt() and 0xFF)
        assertEquals(1, d[7].toInt())
        assertEquals(0xC0, d.last().toInt() and 0xFF)
    }
}
