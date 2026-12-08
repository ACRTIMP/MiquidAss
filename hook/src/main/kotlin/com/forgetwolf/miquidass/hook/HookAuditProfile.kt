package com.forgetwolf.miquidass.hook

/** Build-time isolation for causal audits. All variants use the same feature implementations. */
internal enum class HookAuditProfile {
    NORMAL, ENTRY_ONLY, DIAGNOSTICS_ONLY, PLACEMENT_ONLY, PLACEMENT_DIAGNOSTICS;

    val diagnostics: Boolean get() = this != ENTRY_ONLY && this != PLACEMENT_ONLY
    val placement: Boolean get() = this == NORMAL || this == PLACEMENT_ONLY || this == PLACEMENT_DIAGNOSTICS
    // In audit builds the repair must not even install observers: enabled=false is not an off baseline.
    val otherFeatures: Boolean get() = this == NORMAL

    companion object {
        fun parse(value: String): HookAuditProfile = entries.single { it.name == value }
    }
}
