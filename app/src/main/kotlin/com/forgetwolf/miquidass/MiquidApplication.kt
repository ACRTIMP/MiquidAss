package com.forgetwolf.miquidass

import android.app.Application
import com.forgetwolf.miquidass.config.SettingsRepository

class MiquidApplication : Application() {
    lateinit var settings: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        settings.start()
    }
}
