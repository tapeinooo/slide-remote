package com.example.slideremote

import android.app.Application

/** HidController と NotesStore を Activity の作り直しをまたいで保持する */
class SlideRemoteApp : Application() {
    lateinit var controller: HidController
        private set
    lateinit var notes: NotesStore
        private set

    override fun onCreate() {
        super.onCreate()
        controller = HidController(this)
        notes = NotesStore(this)
        // 送れたキーでカンペの位置を動かす（B・F・Esc は動かさない）
        controller.onKeySent = { key ->
            when (key) {
                HidKeyboard.KEY_RIGHT -> notes.next()
                HidKeyboard.KEY_LEFT -> notes.prev()
                HidKeyboard.KEY_HOME, HidKeyboard.KEY_F5 -> notes.toStart()
                HidKeyboard.KEY_END -> notes.toLastSlide()
            }
        }
    }
}
