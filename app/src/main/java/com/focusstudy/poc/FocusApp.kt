package com.focusstudy.poc

import android.app.Application

class FocusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        SessionEngine.init(this)
    }
}
