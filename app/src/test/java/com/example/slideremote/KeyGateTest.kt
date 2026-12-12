package com.example.slideremote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyGateTest {
    private val r = HidKeyboard.KEY_RIGHT
    private val up = HidKeyboard.KEY_EQUAL

    @Test fun ignoresSameKeyWithin300ms() {
        val g = KeyGate()
        assertTrue(g.accept(r, 1000))
        assertFalse(g.accept(r, 1100))
        assertFalse(g.accept(r, 1300))
        // 捨てた入力では待ち時間が延びない
        assertTrue(g.accept(r, 1301))
        assertFalse(g.accept(r, 1500))
    }

    @Test fun otherKeyIsNotIgnored() {
        val g = KeyGate()
        assertTrue(g.accept(r, 1000))
        assertTrue(g.accept(up, 1050))
        assertFalse(g.accept(up, 1100))
    }
}
