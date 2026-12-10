package com.example.slideremote

import android.app.Application

/** HidController を Activity の作り直しをまたいで保持する */
class SlideRemoteApp : Application() {
    lateinit var controller: HidController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = HidController(this)
    }
}
