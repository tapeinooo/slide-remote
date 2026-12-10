package com.example.slideremote

/** 再接続の待ち時間：1,2,4,8秒、以降は10秒 */
object ReconnectPolicy {
    const val MAX_MS = 10_000L

    /** attempt は 0 始まり */
    fun delayMs(attempt: Int): Long {
        if (attempt < 0) return 1_000L
        if (attempt >= 4) return MAX_MS
        return 1_000L shl attempt
    }
}
