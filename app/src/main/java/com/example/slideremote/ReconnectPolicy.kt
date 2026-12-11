package com.example.slideremote

/** 再接続の待ち時間：1,2,4,8秒、以降は10秒 */
object ReconnectPolicy {
    /** これより短く切れたら「すぐ切れた」とみなす */
    const val STABLE_MS = 10_000L

    /** つながってもすぐ切れるとき：PC側からの接続とぶつからないよう長めに待つ（n は続けて切れた回数、1から） */
    fun unstableDelayMs(n: Int): Long = longArrayOf(3_000, 6_000, 12_000, 20_000, 30_000)[(n - 1).coerceIn(0, 4)]

    const val MAX_MS = 10_000L

    /** attempt は 0 始まり */
    fun delayMs(attempt: Int): Long {
        if (attempt < 0) return 1_000L
        if (attempt >= 4) return MAX_MS
        return 1_000L shl attempt
    }
}
