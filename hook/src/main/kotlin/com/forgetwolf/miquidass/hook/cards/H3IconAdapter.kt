package com.forgetwolf.miquidass.hook.cards

import android.graphics.Rect
import android.view.View
import android.widget.ImageView
import com.forgetwolf.miquidass.hook.compat.HostAccess

/** Restore H3 small/app padding semantics after the H4 synchronous or async adjustment. */
internal class H3IconAdapter(private val access: HostAccess, private val state: CardViewState) {
    fun apply(icon: View, d: H3CardDimensions) {
        if (icon.javaClass.name != "com.android.internal.widget.NotificationRowIconView") return
        if (access.nullableField(icon, "mAppIcon") != null) {
            // This is the selected template's H3 resource padding, not an arbitrary fallback.
            state.field(icon, "mOriginalPadding", Rect(d.iconPadding, d.iconPadding, d.iconPadding, d.iconPadding))
            state.edit(icon) { it.setPadding(0, 0, 0, 0) }
        } else if (icon.background != null || access.nullableField(icon, "mOriginalBackground") != null) {
            // H4 additionally strips standalone adaptive small icons; H3 did not.
            state.iconStyle(icon as ImageView) {
                for (name in listOf("restoreBackground", "restoreColors")) {
                    icon.javaClass.getDeclaredMethod(name).apply { isAccessible = true }.invoke(icon)
                }
            }
            state.edit(icon) { it.setPadding(d.iconPadding, d.iconPadding, d.iconPadding, d.iconPadding) }
        } else {
            // SystemUI may replace the drawable and clear its background without updating
            // framework mAppIcon. Preserve that full-size result and the host's tint.
            // nullableField still throws on a missing field; it does not turn ROM mismatch
            // into a successful no-background classification.
            state.edit(icon) { it.setPadding(0, 0, 0, 0) }
        }
    }
}
