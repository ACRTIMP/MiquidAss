package com.forgetwolf.miquidass.hook.cards

/** Numeric equality is a last guard, never the proof of template/role eligibility. */
internal object CardBudgetPolicy {
    fun replacement(original: Int, normal: Int, target: Int, eligible: Boolean): Int? =
        if (eligible && original == normal && target > 0) target else null
}
