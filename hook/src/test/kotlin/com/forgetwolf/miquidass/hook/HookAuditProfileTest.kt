package com.forgetwolf.miquidass.hook

import org.junit.Assert.*
import org.junit.Test

class HookAuditProfileTest {
    @Test fun causalControlsCannotInstallWallpaperRepairOrOptionalCardFeatures() {
        for (profile in HookAuditProfile.entries.filter { it != HookAuditProfile.NORMAL }) {
            assertFalse(profile.otherFeatures)
        }
        assertTrue(HookAuditProfile.NORMAL.otherFeatures)
    }

    @Test fun entryAndPlacementControlsExcludeExternalDiagnosticHooks() {
        assertFalse(HookAuditProfile.ENTRY_ONLY.placement)
        assertFalse(HookAuditProfile.ENTRY_ONLY.diagnostics)
        assertTrue(HookAuditProfile.PLACEMENT_ONLY.placement)
        assertFalse(HookAuditProfile.PLACEMENT_ONLY.diagnostics)
        assertFalse(HookAuditProfile.DIAGNOSTICS_ONLY.placement)
        assertTrue(HookAuditProfile.DIAGNOSTICS_ONLY.diagnostics)
        assertTrue(HookAuditProfile.PLACEMENT_DIAGNOSTICS.placement)
        assertTrue(HookAuditProfile.PLACEMENT_DIAGNOSTICS.diagnostics)
    }
}
