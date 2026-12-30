package com.forgetwolf.miquidass.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.forgetwolf.miquidass.BuildConfig
import com.forgetwolf.miquidass.R
import com.forgetwolf.miquidass.config.SettingsState
import com.forgetwolf.miquidass.config.NotificationCardStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: SettingsState, onTopDownChanged: (Boolean) -> Unit,
    onNativeChanged: (Boolean) -> Unit, onWallpaperFixChanged: (Boolean) -> Unit,
    onDisableScrollChanged: (Boolean) -> Unit, onLockscreenWhiteTextFixChanged: (Boolean) -> Unit,
    onHideLockscreenFingerprintChanged: (Boolean) -> Unit,
    onNativeMotionExperimentChanged: (Boolean) -> Unit) {
    var showOther by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showOther) { showOther = false }
    Scaffold(topBar = {
        if (showOther) {
            Surface {
                Column(Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { showOther = false }) {
                        Text(stringResource(R.string.back))
                    }
                    Text(stringResource(R.string.other_title), style = MaterialTheme.typography.titleLarge)
                }
            }
        } else {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    FilledTonalButton(onClick = { showOther = true },
                        modifier = Modifier.padding(end = 12.dp)) {
                        Text(stringResource(R.string.other_title))
                    }
                }
            )
        }
    }) { insets ->
        // Each page keeps its own scroll position across navigation and recreation.
        val mainScroll = rememberScrollState()
        val otherScroll = rememberScrollState()
        Column(Modifier.fillMaxSize().padding(insets)
            .verticalScroll(if (showOther) otherScroll else mainScroll)
            .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (showOther) {
                OtherSettings(state, onWallpaperFixChanged, onLockscreenWhiteTextFixChanged, onHideLockscreenFingerprintChanged, onNativeMotionExperimentChanged)
            } else {
                Text(stringResource(R.string.home_headline), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.experimental_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                FrameworkStatus(state)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle(stringResource(R.string.section_notifications))
                    SettingSwitch(stringResource(R.string.top_down_title), stringResource(R.string.top_down_description),
                        state.settings.topDown, true, onTopDownChanged)
                    val nativeDescription = when (state.notificationCardStyle) {
                        NotificationCardStyle.NATIVE -> R.string.native_cards_description
                        NotificationCardStyle.CLASSIC -> R.string.native_cards_classic_description
                        NotificationCardStyle.UNKNOWN -> R.string.native_cards_unknown_description
                    }
                    SettingSwitch(stringResource(R.string.native_cards_title), stringResource(nativeDescription),
                        state.settings.legacyNative, state.notificationCardStyle == NotificationCardStyle.NATIVE, onNativeChanged)
                    SettingSwitch(stringResource(R.string.disable_scroll_title), stringResource(R.string.disable_scroll_description),
                        state.settings.disableKeyguardScroll, true, onDisableScrollChanged)
                }
                Text(stringResource(R.string.notification_scope_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FrameworkStatus(state: SettingsState) {
    val manager = state.managerName ?: stringResource(R.string.framework_manager)
    val connection = if (state.connection == R.string.framework_connected)
        stringResource(state.connection, manager, state.managerApiVersion) else stringResource(state.connection)
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(connection, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(state.sync), style = MaterialTheme.typography.bodyMedium)
            Text(if (state.hasScope) stringResource(R.string.scope_present)
                else stringResource(R.string.scope_missing, manager),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OtherSettings(state: SettingsState, onWallpaperFixChanged: (Boolean) -> Unit,
                          onLockscreenWhiteTextFixChanged: (Boolean) -> Unit,
                          onHideLockscreenFingerprintChanged: (Boolean) -> Unit,
                          onNativeMotionExperimentChanged: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(stringResource(R.string.section_fingerprint))
        SettingSwitch(stringResource(R.string.hide_fingerprint_title), stringResource(R.string.hide_fingerprint_description),
            state.settings.hideLockscreenFingerprint, true, onHideLockscreenFingerprintChanged)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(stringResource(R.string.section_white_text))
        SettingSwitch(stringResource(R.string.lockscreen_white_text_title),
            stringResource(R.string.lockscreen_white_text_description),
            state.settings.lockscreenWhiteTextFix, true, onLockscreenWhiteTextFixChanged)
        SettingSwitch(stringResource(R.string.transition_white_text_title),
            stringResource(R.string.transition_white_text_description), false, false, {})
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(stringResource(R.string.section_wallpaper))
        SettingSwitch(stringResource(R.string.wallpaper_fix_title), stringResource(R.string.wallpaper_fix_description),
            state.settings.wallpaperFix, true, onWallpaperFixChanged)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(stringResource(R.string.section_experiments))
        SettingSwitch(stringResource(R.string.native_motion_experiment_title),
            stringResource(R.string.native_motion_experiment_description),
            state.settings.nativeMotionExperiment, true, onNativeMotionExperimentChanged)
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.usage_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.usage_restart), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.usage_recovery), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SettingSwitch(title: String, description: String, checked: Boolean, enabled: Boolean,
                          onCheckedChange: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled,
        role = Role.Switch, onValueChange = onCheckedChange)) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}
