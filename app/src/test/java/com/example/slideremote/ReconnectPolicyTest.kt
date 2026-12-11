package com.example.slideremote

import org.junit.Assert.assertEquals
import org.junit.Test

class ReconnectPolicyTest {
    @Test fun backoffSequence() {
        val expected = listOf(1000L, 2000L, 4000L, 8000L, 10000L, 10000L, 10000L)
        assertEquals(expected, (0..6).map { ReconnectPolicy.delayMs(it) })
    }

    @Test fun hugeAttemptIsCapped() {
        assertEquals(10_000L, ReconnectPolicy.delayMs(1000))
    }

    @Test
    fun unstableBacksOffTo30s() {
        org.junit.Assert.assertEquals(
            listOf(3_000L, 6_000L, 12_000L, 20_000L, 30_000L, 30_000L),
            (1..6).map { ReconnectPolicy.unstableDelayMs(it) },
        )
    }
}
