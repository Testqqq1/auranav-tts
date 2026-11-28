package com.example

import android.app.Application
import com.example.ai.configureAppCheck

/**
 * Application entry point ensuring Firebase and App Check are initialized
 * even when the process is started directly by [com.example.tts.AuraNavTtsService]
 * without launching [MainActivity].
 */
class AuraNavApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        configureAppCheck(this, null)
    }
}
