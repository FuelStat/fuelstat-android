package org.fuelstat.android

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.data.ThemeMode
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.lock.AppLock
import org.fuelstat.android.lock.AppLockHost
import org.fuelstat.android.ui.FuelstatAppRoot

/** The only activity. [FragmentActivity] because BiometricPrompt (app lock) needs one. */
class MainActivity : FragmentActivity() {
    private val container get() = (application as FuelstatApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val appLock = AppLock(this, container)
        // After a rotation the same intent comes again; its link was already handled.
        if (savedInstanceState == null) handleLink(intent)
        setContent {
            val mode by container.settings.themeMode.collectAsStateWithLifecycle()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // The status bar icons follow the theme of the app, which may differ from the system.
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            FuelstatTheme(darkTheme = dark) {
                AppLockHost(appLock) { FuelstatAppRoot(container) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent)
    }

    private fun handleLink(intent: Intent?) {
        intent?.data?.let { container.pendingLink.value = it.toString() }
    }
}
