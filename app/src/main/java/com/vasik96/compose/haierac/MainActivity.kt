package com.vasik96.compose.haierac

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vasik96.compose.haierac.ui.AppRoot
import com.vasik96.compose.haierac.ui.HonViewModel
import com.vasik96.compose.haierac.ui.Phase
import com.vasik96.compose.haierac.ui.theme.HaierACTheme
import com.vasik96.compose.haierac.ui.theme.isDark

class MainActivity : ComponentActivity() {
    private val viewModel: HonViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        keepSplashUntilReady()
        setContent {
            val settings by app.settings.state.collectAsStateWithLifecycle()
            val s = settings ?: return@setContent
            HaierACTheme(themeMode = s.themeMode, dynamicColor = s.dynamicColor) {
                // System bar icons follow the app theme, not the system one.
                val dark = s.themeMode.isDark()
                LaunchedEffect(dark) {
                    val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                AppRoot(viewModel)
            }
        }
    }

    /**
     * Keeps the system splash screen until the theme and the saved account (with its cached data)
     * are read, so the first frame already shows the controls instead of a blank screen and a spinner.
     * Never longer than [SPLASH_MAX_MS].
     */
    private fun keepSplashUntilReady() {
        val start = SystemClock.uptimeMillis()
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = app.settings.state.value != null && viewModel.state.value.phase != Phase.Starting
                if (ready || SystemClock.uptimeMillis() - start > SPLASH_MAX_MS) {
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
                return false
            }
        })
    }

    private companion object {
        const val SPLASH_MAX_MS = 1_000L
    }
}
