package com.example.slideremote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyGateTest {
    @Test fun ignoresWithin300ms() {
        val g = KeyGate()
        assertTrue(g.accept(1000))
        assertFalse(g.accept(1100))
        assertFalse(g.accept(1300))
        // 捨てた入力では待ち時間が延びない
        assertTrue(g.accept(1301))
        assertFalse(g.accept(1500))
    }
}
