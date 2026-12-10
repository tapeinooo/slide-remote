package com.example.slideremote

/** 連打よけ：前に受け付けてから INTERVAL_MS 以内の入力を捨てる */
class KeyGate {
    private var last: Long? = null

    fun accept(now: Long): Boolean {
        val l = last
        if (l != null && now - l <= INTERVAL_MS) return false
        last = now
        return true
    }

    companion object { const val INTERVAL_MS = 300L }
}
