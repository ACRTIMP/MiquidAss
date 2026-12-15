package com.forgetwolf.miquidass.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.forgetwolf.miquidass.BuildConfig
import com.forgetwolf.miquidass.config.SettingsState
import com.forgetwolf.miquidass.config.NotificationCardStyle
import com.forgetwolf.miquidass.legacy.LegacyCardSupport

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: SettingsState, onTopDownChanged: (Boolean) -> Unit,
    onNativeChanged: (Boolean) -> Unit, onWallpaperFixChanged: (Boolean) -> Unit,
    onDisableScrollChanged: (Boolean) -> Unit, onLockscreenWhiteTextFixChanged: (Boolean) -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("MiquidAss") }) }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("让通知回到熟悉的位置。", style = MaterialTheme.typography.headlineMedium)
            Text("${BuildConfig.VERSION_NAME} · 实验版本", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(state.connection, style = MaterialTheme.typography.titleMedium)
                    Text(state.sync, style = MaterialTheme.typography.bodyMedium)
                    Text(if (state.hasScope) "作用域包含系统界面；这不代表 hook 已生效。"
                        else "请在 ${state.managerName ?: "框架管理器"} 中启用模块，并勾选系统界面作用域。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("通知", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                SettingSwitch("锁屏通知从上向下排列", "实验性：当前支持 Android 17 清单模式。使用当前时钟的布局边界；其他排列模式由系统处理。",
                    state.settings.topDown, true, onTopDownChanged)
                val nativeDescription = when (state.notificationCardStyle) {
                    NotificationCardStyle.NATIVE -> LegacyCardSupport.REASON
                    NotificationCardStyle.CLASSIC -> "当前为经典通知样式，仅原生样式可用。已保存的开关选择会保留。"
                    NotificationCardStyle.UNKNOWN -> "暂时无法确认通知样式，请先在系统设置中选择原生通知，再返回此页面。已保存的选择会保留。"
                }
                SettingSwitch("恢复澎湃 3 原生通知", nativeDescription,
                    state.settings.legacyNative, state.notificationCardStyle == NotificationCardStyle.NATIVE, onNativeChanged)
                SettingSwitch("关闭澎湃 4 锁屏通知滚动",
                    "仅关闭普通锁屏通知列表的滚动；通知栏仍由系统处理。默认关闭，切换后需重启 SystemUI。",
                    state.settings.disableKeyguardScroll, true, onDisableScrollChanged)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("修复白字", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                SettingSwitch("锁屏白字",
                    "实验性：修复退出 AOD 后部分原生分组通知（如 USB）正文残留白字。仅原生通知样式、浅色模式且非玻璃材质时生效。独立于通知排列，默认关闭；切换后需重启 SystemUI。",
                    state.settings.lockscreenWhiteTextFix, true, onLockscreenWhiteTextFixChanged)
                SettingSwitch("切换白字",
                    "待实现：处理锁屏与 AOD 切换时，文字先变白、背景尚未变暗的短暂错位。",
                    false, false, {})
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("锁屏壁纸", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                SettingSwitch("修复重启 SystemUI 后首次 AOD 壁纸丢失",
                    "实验性：条件就绪后补一次壁纸显示请求。默认关闭，切换后需重启 SystemUI；可能出现短暂闪烁。",
                    state.settings.wallpaperFix, true, onWallpaperFixChanged)
            }
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("测试前", style = MaterialTheme.typography.titleMedium)
                    Text("保存开关后，请自行重启 SystemUI 再验收。应用不会自动安装、重启或修改系统通知样式。",
                        style = MaterialTheme.typography.bodyMedium)
                    Text("恢复方式：关闭开关并重启 SystemUI；也可在框架中停用模块。",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("经典与原生样式共享排列策略。原生通知恢复仅针对系统原生样式；特殊功能卡片由系统处理。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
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
