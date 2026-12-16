package com.tombstone

import android.app.Application

class TombstoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.channels(this)
    }
}
