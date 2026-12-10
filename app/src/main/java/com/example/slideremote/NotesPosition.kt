package com.example.slideremote

/** 位置は直線：各スライドが clicks+1 個の状態を持ち、最後に「おわり」が1つ。純粋な計算のみ */
class NotesPosition(clicks: List<Int>) {
    /** 各スライドの最初の状態の位置 */
    private val starts: IntArray
    val last: Int // おわり の位置

    init {
        var p = 0
        starts = IntArray(clicks.size) { val s = p; p += clicks[it].coerceAtLeast(0) + 1; s }
        last = p
    }

    val slideCount get() = starts.size

    /** 最後のスライドの最初 */
    val lastSlide get() = starts.lastOrNull() ?: 0

    fun clamp(pos: Int) = pos.coerceIn(0, last)

    /** 位置 -> スライド番号（0始まり）。おわり は -1 */
    fun slideAt(pos: Int): Int {
        val p = clamp(pos)
        if (p >= last) return -1
        var lo = 0
        var hi = starts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= p) lo = mid else hi = mid - 1
        }
        return lo
    }

    fun next(pos: Int) = clamp(pos + 1)
    fun prev(pos: Int) = clamp(pos - 1)

    /** 次のスライドの最初へ（最後のスライドからは おわり へ） */
    fun nextSlide(pos: Int): Int {
        val s = slideAt(pos)
        return if (s < 0) last else if (s + 1 < starts.size) starts[s + 1] else last
    }

    /** 前のスライドの最初へ（おわり のときは最後のスライド） */
    fun prevSlide(pos: Int): Int {
        val s = slideAt(pos)
        return when {
            s < 0 -> starts.lastOrNull() ?: 0
            s > 0 -> starts[s - 1]
            else -> 0
        }
    }
}
