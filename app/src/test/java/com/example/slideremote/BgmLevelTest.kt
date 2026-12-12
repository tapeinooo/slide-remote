package com.example.slideremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BgmLevelTest {
    private fun run(vararg keys: Byte) = keys.fold(BgmLevel()) { l, k -> l.apply(k) }
    private val up = HidKeyboard.KEY_EQUAL
    private val down = HidKeyboard.KEY_MINUS

    @Test fun startsAt30On() = assertEquals(30, BgmLevel().percent)

    @Test fun upAndDownLikeHtml() {
        assertEquals(50, run(up, up).percent)
        assertEquals(100, run(*ByteArray(12) { up }).percent)
        // 下限 5%。そこから上げると 15・25…（HTML と同じずれ方）
        assertEquals(5, run(down, down, down, down).percent)
        assertEquals(25, run(down, down, down, down, up, up).percent)
    }

    @Test fun mToggles() {
        assertFalse(run(HidKeyboard.KEY_M).on)
        assertEquals(true, run(HidKeyboard.KEY_M, HidKeyboard.KEY_M).on)
        assertEquals(30, run(HidKeyboard.KEY_M, HidKeyboard.KEY_RIGHT).percent)
    }
}
