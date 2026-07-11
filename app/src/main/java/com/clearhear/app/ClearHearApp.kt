package com.clearhear.app

import android.app.Application

class ClearHearApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.load(this)
    }
}
