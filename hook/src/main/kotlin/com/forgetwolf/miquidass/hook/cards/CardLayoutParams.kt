package com.forgetwolf.miquidass.hook.cards

import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RelativeLayout

/** Only the fields the card adapters actually write; never clone/downgrade a host LP subclass. */
internal object CardLayoutParams {
    private val startMargin by lazy {
        ViewGroup.MarginLayoutParams::class.java.getDeclaredField("startMargin").apply { isAccessible = true }
    }
    private val endMargin by lazy {
        ViewGroup.MarginLayoutParams::class.java.getDeclaredField("endMargin").apply { isAccessible = true }
    }

    enum class Kind { WIDTH, HEIGHT, START, END, TOP, BOTTOM, GRAVITY, RULE }

    data class Field(val kind: Kind, val rule: Int = 0) {
        fun read(lp: ViewGroup.LayoutParams): Int = when (kind) {
            Kind.WIDTH -> lp.width
            Kind.HEIGHT -> lp.height
            // getMarginStart() substitutes leftMargin for an undefined start. Preserve the raw
            // sentinel so LTR/RTL can resolve again from the host's latest physical margins.
            Kind.START -> startMargin.getInt(lp as ViewGroup.MarginLayoutParams)
            Kind.END -> endMargin.getInt(lp as ViewGroup.MarginLayoutParams)
            Kind.TOP -> (lp as ViewGroup.MarginLayoutParams).topMargin
            Kind.BOTTOM -> (lp as ViewGroup.MarginLayoutParams).bottomMargin
            Kind.GRAVITY -> (lp as FrameLayout.LayoutParams).gravity
            Kind.RULE -> (lp as RelativeLayout.LayoutParams).getRule(rule)
        }
        fun write(lp: ViewGroup.LayoutParams, value: Int) {
            when (kind) {
                Kind.WIDTH -> lp.width = value
                Kind.HEIGHT -> lp.height = value
                Kind.START -> (lp as ViewGroup.MarginLayoutParams).marginStart = value
                Kind.END -> (lp as ViewGroup.MarginLayoutParams).marginEnd = value
                Kind.TOP -> (lp as ViewGroup.MarginLayoutParams).topMargin = value
                Kind.BOTTOM -> (lp as ViewGroup.MarginLayoutParams).bottomMargin = value
                Kind.GRAVITY -> (lp as FrameLayout.LayoutParams).gravity = value
                Kind.RULE -> (lp as RelativeLayout.LayoutParams).addRule(rule, value)
            }
        }
    }

    class Editor(private val lp: ViewGroup.LayoutParams) {
        private val writes = linkedMapOf<Field, Int>()
        fun size(width: Int? = null, height: Int? = null) {
            width?.let { writes[Field(Kind.WIDTH)] = it }
            height?.let { writes[Field(Kind.HEIGHT)] = it }
        }
        fun margins(start: Int? = null, top: Int? = null, bottom: Int? = null, end: Int? = null) {
            if (lp !is ViewGroup.MarginLayoutParams) return
            start?.let { writes[Field(Kind.START)] = it }
            end?.let { writes[Field(Kind.END)] = it }
            top?.let { writes[Field(Kind.TOP)] = it }
            bottom?.let { writes[Field(Kind.BOTTOM)] = it }
        }
        fun frameGravity(value: Int) {
            if (lp is FrameLayout.LayoutParams) writes[Field(Kind.GRAVITY)] = value
        }
        fun relativeRule(verb: Int, value: Int = RelativeLayout.TRUE) {
            if (lp is RelativeLayout.LayoutParams) writes[Field(Kind.RULE, verb)] = value
        }
        fun commit(fields: CardFields<Field>): Boolean {
            // Resolve all access before mutating anything (including hidden raw margin access).
            val changes = writes.map { (field, after) -> Triple(field, field.read(lp), after) }
                .filter { (_, before, after) -> before != after }
            changes.forEach { (field, before, after) ->
                fields.applied(field, before, after)
                field.write(lp, after)
            }
            return changes.isNotEmpty()
        }
    }
}
