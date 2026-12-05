package com.forgetwolf.miquidass.hook.scroll.p0

/** Attempt quotas are independent of values and are reserved BEFORE host reflection. */
internal class P0PhaseDiagnostics {
    private val counts = mutableMapOf<String, Int>()
    fun sample(enabled: Boolean, reason: String, fields: () -> Map<String, String>): String {
        val limit = when (reason) { "A_unready" -> 64; "W_branch_not_intrinsic", "no_op" -> 32; else -> 0 }
        if (!enabled || limit == 0) return "phaseContext=off"
        val count = counts[reason] ?: 0
        if (count >= limit) return "phaseContext=limit"
        counts[reason] = count + 1
        return try {
            "phaseContext=sample phaseAt=update_exit phaseSample=${count + 1} " +
                fields().entries.joinToString(" ") { (k, v) -> "$k=${safe(v)}" }
        } catch (_: Exception) { "phaseContext=unknown phaseAt=update_exit" }
        catch (_: LinkageError) { "phaseContext=unknown phaseAt=update_exit" }
    }
    private fun safe(value: String): String =
        if (value.length <= 64 && value.matches(Regex("[A-Za-z0-9_.:+-]+"))) value else "unknown"
}
