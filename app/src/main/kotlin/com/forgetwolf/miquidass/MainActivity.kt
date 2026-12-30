package com.forgetwolf.miquidass

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgetwolf.miquidass.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        (application as MiquidApplication).settings.startObservingNotificationStyle()
    }

    override fun onStop() {
        (application as MiquidApplication).settings.stopObservingNotificationStyle()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as MiquidApplication).settings
        setContent {
            val context = LocalContext.current
            val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) {
                SettingsScreen(
                    state = repository.state.collectAsStateWithLifecycle().value,
                    onTopDownChanged = repository::setTopDown,
                    onNativeChanged = repository::setLegacyNative,
                    onWallpaperFixChanged = repository::setWallpaperFix,
                    onDisableScrollChanged = repository::setDisableKeyguardScroll,
                    onLockscreenWhiteTextFixChanged = repository::setLockscreenWhiteTextFix,
                    onHideLockscreenFingerprintChanged = repository::setHideLockscreenFingerprint,
                    onNativeMotionExperimentChanged = repository::setNativeMotionExperiment,
                )
            }
        }
    }
}
