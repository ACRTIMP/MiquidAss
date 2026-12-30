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
    const val NATIVE_MOTION_EXPERIMENT = "native_motion_experiment"
    const val HIDE_LOCKSCREEN_FINGERPRINT = "hide_lockscreen_fingerprint"
}

data class SettingsSnapshot(
    val topDown: Boolean = false,
    val legacyNative: Boolean = false,
    val wallpaperFix: Boolean = false,
    val disableKeyguardScroll: Boolean = false,
    val lockscreenWhiteTextFix: Boolean = false,
    val hideLockscreenFingerprint: Boolean = false,
    val nativeMotionExperiment: Boolean = false,
) {
    /** Shared Boolean payload for both local storage and framework publication. */
    fun booleans(): Map<String, Boolean> = mapOf(
        Configuration.TOP_DOWN to topDown,
        Configuration.LEGACY_NATIVE to legacyNative,
        Configuration.WALLPAPER_FIX to wallpaperFix,
        Configuration.DISABLE_KEYGUARD_SCROLL to disableKeyguardScroll,
        Configuration.LOCKSCREEN_WHITE_TEXT_FIX to lockscreenWhiteTextFix,
        Configuration.HIDE_LOCKSCREEN_FINGERPRINT to hideLockscreenFingerprint,
        Configuration.NATIVE_MOTION_EXPERIMENT to nativeMotionExperiment,
    )

    companion object {
        fun decode(values: Map<String, *>): SettingsSnapshot = decode(
            version = values[Configuration.SCHEMA] as? Int ?: 0,
            topDown = values[Configuration.TOP_DOWN] as? Boolean ?: false,
            legacyNative = values[Configuration.LEGACY_NATIVE] as? Boolean ?: false,
            wallpaperFix = values[Configuration.WALLPAPER_FIX] as? Boolean ?: false,
            disableKeyguardScroll = values[Configuration.DISABLE_KEYGUARD_SCROLL] as? Boolean ?: false,
            lockscreenWhiteTextFix = values[Configuration.LOCKSCREEN_WHITE_TEXT_FIX] as? Boolean ?: false,
            hideLockscreenFingerprint = values[Configuration.HIDE_LOCKSCREEN_FINGERPRINT] as? Boolean ?: false,
            nativeMotionExperiment = values[Configuration.NATIVE_MOTION_EXPERIMENT] as? Boolean ?: false,
        )

        fun decode(version: Int, topDown: Boolean, legacyNative: Boolean, wallpaperFix: Boolean = false,
                   disableKeyguardScroll: Boolean = false, lockscreenWhiteTextFix: Boolean = false,
                   hideLockscreenFingerprint: Boolean = false, nativeMotionExperiment: Boolean = false): SettingsSnapshot =
            if (version == Configuration.VERSION) SettingsSnapshot(topDown = topDown, legacyNative = legacyNative, wallpaperFix = wallpaperFix,
                disableKeyguardScroll = disableKeyguardScroll, lockscreenWhiteTextFix = lockscreenWhiteTextFix,
                hideLockscreenFingerprint = hideLockscreenFingerprint, nativeMotionExperiment = nativeMotionExperiment)
            else SettingsSnapshot()
    }
}
