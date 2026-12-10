package com.forgetwolf.miquidass.config

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.forgetwolf.miquidass.core.Configuration
import com.forgetwolf.miquidass.core.SettingsSnapshot
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class NotificationCardStyle { NATIVE, CLASSIC, UNKNOWN }

data class SettingsState(
    val settings: SettingsSnapshot = SettingsSnapshot(),
    val connection: String = "等待框架连接",
    val sync: String = "配置保存在本机",
    val hasScope: Boolean = false,
    val notificationCardStyle: NotificationCardStyle = NotificationCardStyle.UNKNOWN,
)

/** App owns writes; SystemUI only reads the framework's remote snapshot on startup. */
class SettingsRepository(context: Context) : XposedServiceHelper.OnServiceListener {
    private val resolver = context.applicationContext.contentResolver
    private val styleKey = "status_bar_notification_style"
    private var observingStyle = false
    private val styleObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { refreshNotificationStyle() }
    }
    private val local = context.createDeviceProtectedStorageContext()
        .getSharedPreferences(Configuration.GROUP, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var service: XposedService? = null
    private val mutable = MutableStateFlow(SettingsState(settings = SettingsSnapshot.decode(local.all)))
    val state = mutable.asStateFlow()

    fun start() = XposedServiceHelper.registerListener(this)

    /** Observe only while the settings page is visible; read this app user's setting. */
    fun startObservingNotificationStyle() {
        if (!observingStyle) {
            try {
                resolver.registerContentObserver(Settings.System.getUriFor(styleKey), false, styleObserver)
                observingStyle = true
            } catch (_: Exception) {
                // A page resume still refreshes the value if observation is unavailable.
            }
        }
        refreshNotificationStyle()
    }

    fun stopObservingNotificationStyle() {
        if (observingStyle) {
            try { resolver.unregisterContentObserver(styleObserver) }
            catch (_: Exception) { /* Keep page shutdown independent of the provider. */ }
            observingStyle = false
        }
    }

    private fun readNotificationStyle(): NotificationCardStyle = try {
        // No fallback to 0: the system default also depends on ROM/optimization settings.
        when (Settings.System.getInt(resolver, styleKey)) {
            1 -> NotificationCardStyle.NATIVE
            0 -> NotificationCardStyle.CLASSIC
            else -> NotificationCardStyle.UNKNOWN
        }
    } catch (_: Exception) { NotificationCardStyle.UNKNOWN }

    private fun refreshNotificationStyle() {
        scope.launch {
            mutex.withLock {
                mutable.value = mutable.value.copy(notificationCardStyle = readNotificationStyle())
            }
        }
    }

    fun setTopDown(enabled: Boolean) = update { it.copy(topDown = enabled) }

    fun setDisableKeyguardScroll(enabled: Boolean) = update { it.copy(disableKeyguardScroll = enabled) }

    fun setWallpaperFix(enabled: Boolean) = update { it.copy(wallpaperFix = enabled) }

    fun setLockscreenWhiteTextFix(enabled: Boolean) = update { it.copy(lockscreenWhiteTextFix = enabled) }

    fun setLegacyNative(enabled: Boolean) = update(requireNativeStyle = true) { it.copy(legacyNative = enabled) }

    private fun update(requireNativeStyle: Boolean = false, transform: (SettingsSnapshot) -> SettingsSnapshot) {
        scope.launch {
            mutex.withLock {
                if (requireNativeStyle) {
                    val style = readNotificationStyle()
                    mutable.value = mutable.value.copy(notificationCardStyle = style)
                    if (style != NotificationCardStyle.NATIVE) return@withLock
                }
                val next = transform(mutable.value.settings)
                val saved = local.edit().putInt(Configuration.SCHEMA, Configuration.VERSION)
                    .putBoolean(Configuration.TOP_DOWN, next.topDown)
                    .putBoolean(Configuration.DISABLE_KEYGUARD_SCROLL, next.disableKeyguardScroll)
                    .putBoolean(Configuration.WALLPAPER_FIX, next.wallpaperFix)
                    .putBoolean(Configuration.LOCKSCREEN_WHITE_TEXT_FIX, next.lockscreenWhiteTextFix)
                    .putBoolean(Configuration.LEGACY_NATIVE, next.legacyNative).commit()
                if (!saved) {
                    mutable.value = mutable.value.copy(sync = "本地保存失败，设置未更改")
                    return@withLock
                }
                mutable.value = mutable.value.copy(settings = next)
                publish()
            }
        }
    }

    override fun onServiceBind(service: XposedService) {
        scope.launch {
            mutex.withLock {
                this@SettingsRepository.service = service
                publish()
            }
        }
    }

    override fun onServiceDied(service: XposedService) {
        scope.launch {
            mutex.withLock {
                if (this@SettingsRepository.service === service) {
                    this@SettingsRepository.service = null
                    mutable.value = mutable.value.copy(connection = "框架连接已断开", sync = "保留本地配置，等待重新同步", hasScope = false)
                }
            }
        }
    }

    private fun publish() {
        val current = service ?: run {
            mutable.value = mutable.value.copy(sync = "已保存本地；框架连接后自动同步")
            return
        }
        try {
            val settings = mutable.value.settings
            val saved = current.getRemotePreferences(Configuration.GROUP).edit()
                .putInt(Configuration.SCHEMA, Configuration.VERSION)
                .putBoolean(Configuration.TOP_DOWN, settings.topDown)
                .putBoolean(Configuration.DISABLE_KEYGUARD_SCROLL, settings.disableKeyguardScroll)
                .putBoolean(Configuration.WALLPAPER_FIX, settings.wallpaperFix)
                .putBoolean(Configuration.LOCKSCREEN_WHITE_TEXT_FIX, settings.lockscreenWhiteTextFix)
                .putBoolean(Configuration.LEGACY_NATIVE, settings.legacyNative).commit()
            check(saved) { "Remote preference commit failed" }
            mutable.value = mutable.value.copy(
                connection = "${current.frameworkName} · API ${current.apiVersion}",
                hasScope = "com.android.systemui" in current.scope,
                sync = "配置已同步；重启 SystemUI 后读取新设置",
            )
        } catch (_: Exception) {
            mutable.value = mutable.value.copy(connection = "框架配置服务暂不可用", sync = "本地配置已保留；同步未完成", hasScope = false)
        }
    }
}
