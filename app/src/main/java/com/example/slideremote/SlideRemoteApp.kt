package com.example.slideremote

import android.app.Application
import android.content.Intent
import android.os.Handler
import android.os.Looper

/** HidController と NotesStore を Activity の作り直しをまたいで保持する */
class SlideRemoteApp : Application() {
    lateinit var controller: HidController
        private set
    lateinit var notes: NotesStore
        private set
    lateinit var bgm: BgmTracker
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val leaveTask = Runnable { shutdown() }

    /** 画面が出た：開始して、離れても登録が消えないようにする */
    fun enter() {
        handler.removeCallbacks(leaveTask)
        try {
            startForegroundService(Intent(this, KeepService::class.java))
        } catch (_: RuntimeException) {
        }
        controller.start()
    }

    /** 画面を離れた：10分戻らなければ終わる */
    fun leave() {
        controller.note("画面を離れた")
        handler.removeCallbacks(leaveTask)
        handler.postDelayed(leaveTask, 10 * 60_000L)
    }

    fun shutdown() {
        handler.removeCallbacks(leaveTask)
        controller.stop()
        stopService(Intent(this, KeepService::class.java))
    }

    override fun onCreate() {
        super.onCreate()
        controller = HidController(this)
        notes = NotesStore(this)
        bgm = BgmTracker(this)
        // 送れたキーでカンペの位置を動かす（B・F・Esc は動かさない）
        controller.onKeySent = { key ->
            bgm.onSent(key)
            when (key) {
                HidKeyboard.KEY_RIGHT -> notes.next()
                HidKeyboard.KEY_LEFT -> notes.prev()
                HidKeyboard.KEY_HOME, HidKeyboard.KEY_F5 -> notes.toStart()
                HidKeyboard.KEY_END -> notes.toLastSlide()
            }
        }
    }
}
