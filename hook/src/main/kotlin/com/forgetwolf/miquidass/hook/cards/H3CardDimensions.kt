package com.forgetwolf.miquidass.hook.cards

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.WeakHashMap

/** Resolve module-owned H3 resources using the host display/configuration. */
internal data class H3CardDimensions(
    val icon: Int, val iconPadding: Int, val start: Int, val contentStart: Int,
    val header: Int, val line: Int, val single: Int, val double: Int, val contentTop: Int,
    val button: Int, val arrowPadding: Int, val numberPadding: Int,
    val contentEnd: Int, val contentMargin: Int, val headerlessMinimum: Int, val textTop: Int,
) {
    companion object {
        private const val PACKAGE = "com.forgetwolf.miquidass"
        private val cache = WeakHashMap<Resources, Pair<Configuration, H3CardDimensions>>()

        @Synchronized fun read(context: Context): H3CardDimensions {
            val config = Configuration(context.resources.configuration)
            cache[context.resources]?.takeIf { it.first == config }?.let { return it.second }
            val resources = context.createPackageContext(PACKAGE, 0)
                .createConfigurationContext(config).resources
            fun dimen(name: String): Int {
                val id = resources.getIdentifier("h3_$name", "dimen", PACKAGE)
                require(id != 0) { "Missing H3 resource $name" }
                return resources.getDimensionPixelSize(id)
            }
            fun retained(name: String): Int {
                val id = context.resources.getIdentifier(name, "dimen", "android")
                return if (id != 0) context.resources.getDimensionPixelSize(id) else dimen(name)
            }
            val result = H3CardDimensions(dimen("notification_icon_size"), dimen("notification_icon_padding"),
                dimen("notification_icon_start"), dimen("notification_content_start"),
                dimen("notification_header_height"), dimen("notification_line_height"),
                dimen("notification_margin_oneline"), dimen("notification_margin_twoline"),
                dimen("notification_content_top"), dimen("notification_button_size"),
                dimen("notification_button_icon_padding"), dimen("notification_button_number_padding"),
                dimen("notification_content_end"), dimen("notification_content_margin"),
                retained("notification_headerless_min_height"), retained("notification_text_margin_top"))
            cache[context.resources] = config to result
            return result
        }
    }
}
