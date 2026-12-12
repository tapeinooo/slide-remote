package com.example.slideremote

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * スライドショー（HTML）の BGM と同じ計算。PC からは何も返ってこないので、送れたキーから推測する。
 * HTML 側：始まり 0.3・オン、「-」で -0.1（下限 0.05）、「=」で +0.1（上限 1）、M でオン/オフ。
 */
data class BgmLevel(val volume: Double = START, val on: Boolean = true) {
    fun apply(key: Byte): BgmLevel = when (key) {
        HidKeyboard.KEY_M -> copy(on = !on)
        HidKeyboard.KEY_MINUS -> copy(volume = maxOf(MIN, volume - STEP))
        HidKeyboard.KEY_EQUAL -> copy(volume = minOf(MAX, volume + STEP))
        else -> this
    }

    val percent: Int get() = Math.round(volume * 100).toInt()

    companion object {
        const val START = 0.3
        const val STEP = 0.1
        const val MIN = 0.05
        const val MAX = 1.0

        /** ボタン1回で送る回数（HTML の1段は細かいので、2段ずつ動かす） */
        const val KEYS_PER_TAP = 2
    }
}

class BgmTracker(app: Context) {
    private val prefs = app.getSharedPreferences("bgm", Context.MODE_PRIVATE)
    private val _level = MutableStateFlow(
        BgmLevel(
            java.lang.Double.longBitsToDouble(prefs.getLong("vol", java.lang.Double.doubleToLongBits(BgmLevel.START))),
            prefs.getBoolean("on", true),
        ),
    )
    val level: StateFlow<BgmLevel> = _level

    fun onSent(key: Byte) = set(_level.value.apply(key))

    /** スライドショーを開き直したときなどに、始まりの状態へ戻す */
    fun reset() = set(BgmLevel())

    private fun set(l: BgmLevel) {
        if (l == _level.value) return
        _level.value = l
        prefs.edit().putLong("vol", java.lang.Double.doubleToRawLongBits(l.volume)).putBoolean("on", l.on).apply()
    }
}
