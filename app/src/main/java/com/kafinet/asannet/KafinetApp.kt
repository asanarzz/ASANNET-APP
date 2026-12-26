package com.kafinet.asannet

import android.app.Application

class KafinetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeManager.applySavedTheme(this)
        NotificationHelper.createChannel(this)
        ContentCheckWorker.schedule(this)
        CloseButtonInjector.install(this)
        UsageTracker.install(this)
    }
}
