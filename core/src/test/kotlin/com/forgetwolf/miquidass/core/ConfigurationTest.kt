package com.forgetwolf.miquidass.core

import org.junit.Assert.*
import org.junit.Test

class ConfigurationTest {
    private val enabled = SettingsSnapshot(topDown = true)
    @Test fun scrollOptOutIsAdditiveAndDoesNotResetExistingFeatures() {
        val existing = mapOf(Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true,
            Configuration.LEGACY_NATIVE to true, Configuration.WALLPAPER_FIX to true)
        assertEquals(SettingsSnapshot(true, true, true, false), SettingsSnapshot.decode(existing))
        assertEquals(SettingsSnapshot(true, true, true, true), SettingsSnapshot.decode(existing +
            (Configuration.DISABLE_KEYGUARD_SCROLL to true)))
        assertFalse(SettingsSnapshot.decode(existing + (Configuration.DISABLE_KEYGUARD_SCROLL to "true")).disableKeyguardScroll)
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(999, true, true, true, true))
    }
    @Test fun additiveWallpaperSettingPreservesExistingPreferences() {
        assertEquals(SettingsSnapshot(true, true, false), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true, Configuration.LEGACY_NATIVE to true,
        )))
        assertEquals(SettingsSnapshot(true, true, true), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true,
            Configuration.LEGACY_NATIVE to true, Configuration.WALLPAPER_FIX to true,
        )))
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(999, true, true, true))
        assertFalse(SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.WALLPAPER_FIX to "true",
        )).wallpaperFix)
    }
    @Test fun unknownConfigurationSchemaDisablesModifications() {
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(999, true, true))
        assertEquals(enabled, SettingsSnapshot.decode(1, true, false))
    }

    @Test fun malformedOrMissingPreferenceValuesNeverEnableFeatures() {
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(emptyMap<String, Any>()))
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to "1", Configuration.TOP_DOWN to true,
        )))
        assertEquals(SettingsSnapshot(), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.TOP_DOWN to "true",
        )))
    }

    @Test fun whiteTextRecoveryIsOptInForExistingConfigurations() {
        val existing = mapOf(Configuration.SCHEMA to 1, Configuration.TOP_DOWN to true,
            Configuration.LEGACY_NATIVE to true, Configuration.WALLPAPER_FIX to true,
            Configuration.DISABLE_KEYGUARD_SCROLL to true)
        assertEquals(SettingsSnapshot(true, true, true, true), SettingsSnapshot.decode(existing))
        assertEquals(SettingsSnapshot(true, true, true, true, true), SettingsSnapshot.decode(existing +
            (Configuration.LOCKSCREEN_WHITE_TEXT_FIX to true)))
    }

    @Test fun whiteTextRecoveryCanBeEnabledWithoutPlacementOrLegacyCards() {
        assertEquals(SettingsSnapshot(lockscreenWhiteTextFix = true), SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.LOCKSCREEN_WHITE_TEXT_FIX to true,
        )))
    }

    @Test fun invalidWhiteTextPreferenceDoesNotEnableRecovery() {
        assertFalse(SettingsSnapshot.decode(mapOf(
            Configuration.SCHEMA to 1, Configuration.LOCKSCREEN_WHITE_TEXT_FIX to "true",
        )).lockscreenWhiteTextFix)
        assertFalse(SettingsSnapshot.decode(999, false, false, false, false, true).lockscreenWhiteTextFix)
    }
}
