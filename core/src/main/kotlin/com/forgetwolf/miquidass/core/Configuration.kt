package com.forgetwolf.miquidass.core

/** Shared wire format. Never import Android, Compose or host classes here. */
object Configuration {
    const val GROUP = "miquidass_settings"
    const val SCHEMA = "schema_version"
    const val VERSION = 1
    const val TOP_DOWN = "top_down_notifications"
    const val WALLPAPER_FIX = "wallpaper_target_fix"
    const val DISABLE_KEYGUARD_SCROLL = "disable_keyguard_scroll"
    const val LEGACY_NATIVE = "legacy_native_cards"
    const val LOCKSCREEN_WHITE_TEXT_FIX = "lockscreen_white_text_fix"
}

data class SettingsSnapshot(
    val topDown: Boolean = false,
    val legacyNative: Boolean = false,
    val wallpaperFix: Boolean = false,
    val disableKeyguardScroll: Boolean = false,
    val lockscreenWhiteTextFix: Boolean = false,
) {
    companion object {
        fun decode(values: Map<String, *>): SettingsSnapshot = decode(
            values[Configuration.SCHEMA] as? Int ?: 0,
            values[Configuration.TOP_DOWN] as? Boolean ?: false,
            values[Configuration.LEGACY_NATIVE] as? Boolean ?: false,
            values[Configuration.WALLPAPER_FIX] as? Boolean ?: false,
            values[Configuration.DISABLE_KEYGUARD_SCROLL] as? Boolean ?: false,
            values[Configuration.LOCKSCREEN_WHITE_TEXT_FIX] as? Boolean ?: false,
        )

        fun decode(version: Int, topDown: Boolean, legacyNative: Boolean, wallpaperFix: Boolean = false,
                   disableKeyguardScroll: Boolean = false, lockscreenWhiteTextFix: Boolean = false): SettingsSnapshot =
            if (version == Configuration.VERSION) SettingsSnapshot(topDown, legacyNative, wallpaperFix, disableKeyguardScroll, lockscreenWhiteTextFix)
            else SettingsSnapshot()
    }
}
