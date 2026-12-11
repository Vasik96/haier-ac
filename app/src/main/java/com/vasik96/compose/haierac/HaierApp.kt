package com.vasik96.compose.haierac

import android.app.Application
import android.content.Context
import com.vasik96.compose.haierac.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the app-wide singletons. */
class HaierApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings by lazy { SettingsRepository(this, appScope) }

    override fun onCreate() {
        super.onCreate()
        settings // start reading the settings right away, so the first frame has the theme
    }
}

val Context.app: HaierApp get() = applicationContext as HaierApp
