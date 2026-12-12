package com.example.slideremote

/** 連打よけ：同じキーを、前に受け付けてから INTERVAL_MS 以内に押したら捨てる（別のキーは捨てない） */
class KeyGate {
    private val last = HashMap<Byte, Long>()

    fun accept(key: Byte, now: Long): Boolean {
        val l = last[key]
        if (l != null && now - l <= INTERVAL_MS) return false
        last[key] = now
        return true
    }

    companion object { const val INTERVAL_MS = 300L }
}
