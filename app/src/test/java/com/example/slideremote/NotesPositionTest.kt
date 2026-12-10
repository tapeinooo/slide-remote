package com.example.slideremote

import org.junit.Assert.assertEquals
import org.junit.Test

class NotesPositionTest {
    // クリック数 2,0,1 -> 状態 3+1+2 = 6、おわり は 6
    private val p = NotesPosition(listOf(2, 0, 1))

    @Test fun slideAtMapsPositions() {
        assertEquals(listOf(0, 0, 0, 1, 2, 2, -1), (0..6).map { p.slideAt(it) })
        assertEquals(6, p.last)
    }

    @Test fun nextPrevClamp() {
        assertEquals(0, p.prev(0))
        assertEquals(6, p.next(6))
        assertEquals(1, p.next(0))
        assertEquals(5, p.prev(6))
    }

    @Test fun nextPrevSymmetry() {
        for (i in 1 until p.last) assertEquals(i, p.prev(p.next(i)))
    }

    @Test fun slideJumps() {
        assertEquals(3, p.nextSlide(1))
        assertEquals(4, p.nextSlide(3))
        assertEquals(6, p.nextSlide(5))
        assertEquals(6, p.nextSlide(6))
        assertEquals(0, p.prevSlide(2))
        assertEquals(0, p.prevSlide(3).let { p.prevSlide(it) })
        assertEquals(3, p.prevSlide(4))
        assertEquals(4, p.prevSlide(6))
    }

    @Test fun emptyDeckIsJustEnd() {
        val e = NotesPosition(emptyList())
        assertEquals(0, e.last)
        assertEquals(-1, e.slideAt(0))
    }
}
