package com.forgetwolf.miquidass.hook.cards

import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

/** One input for the host's existing consumers. Never save a historical screen position. */
internal class TemplateHeaderGeometry(private val access: HostAccess) {
    data class Plan(val owner: Any, val row: Any, val field: Field, val refresh: Method, val target: Int)
    private data class Entry(val owner: WeakReference<Any>, val row: WeakReference<Any>,
                             val field: Field, val refresh: Method, val value: CardProperty<Int>)
    private val saved = WeakHashMap<View, Entry>()

    fun prepare(owner: Any, row: Any, d: H3CardDimensions): Plan {
        var type: Class<*>? = owner.javaClass
        while (type != null && type.simpleName != "NotificationTemplateViewWrapper") type = type.superclass
        val template = requireNotNull(type) { "missing-template-wrapper" }
        val field = template.getDeclaredField("mFullHeaderTranslation").apply { isAccessible = true }
        require(field.type == Int::class.javaPrimitiveType) { "invalid-header-translation-type" }
        field.getInt(owner)
        val refresh = template.getDeclaredMethod("setHeaderVisibleAmount", Float::class.javaPrimitiveType!!)
            .apply { isAccessible = true }
        amount(row) // Resolve the current host input before any layout/field mutation.
        return Plan(owner, row, field, refresh,
            CardBodySpacing.hiddenTranslation(d.contentMargin, d.contentTop))
    }

    private fun amount(row: Any): Float = (access.call(row, "getHeaderVisibleAmount") as Number).toFloat()
        .also { require(it.isFinite()) { "invalid-header-visible-amount" } }

    fun apply(root: View, plan: Plan) {
        saved[root]?.takeIf { it.owner.get() !== plan.owner }?.let { restore(root) }
        val before = plan.field.getInt(plan.owner)
        if (before != plan.target) {
            val old = saved[root]
            val property = old?.value ?: CardProperty(before, plan.target)
            if (old != null) property.applied(before, plan.target)
            // Register first: a failed set/readback still has a conditional rollback obligation.
            saved[root] = Entry(WeakReference(plan.owner), WeakReference(plan.row), plan.field, plan.refresh, property)
            plan.field.setInt(plan.owner, plan.target)
            check(plan.field.getInt(plan.owner) == plan.target) { "header-translation-write-not-retained" }
        }
        // Host owns alpha, mHeaderTranslation and root.translationY, including canHide=false.
        plan.refresh.invoke(plan.owner, amount(plan.row))
    }

    fun restore(root: View) {
        val entry = saved[root] ?: return
        val owner = entry.owner.get()
        val row = entry.row.get()
        if (owner == null || row == null) { saved.remove(root); return }
        entry.value.restore(entry.field.getInt(owner)) { entry.field.setInt(owner, it) }
        // Read today's amount; no old Y/alpha or old animation endpoint is replayed.
        entry.refresh.invoke(owner, amount(row))
        saved.remove(root)
    }

    /** Bounded existing diagnostics; readback is evidence, not proof about every optimized caller. */
    fun describe(root: View, plan: Plan): String = try {
        val getter = plan.field.declaringClass.getDeclaredMethod("getHeaderTranslation", Boolean::class.javaPrimitiveType!!)
            .apply { isAccessible = true }
        "target=${plan.target} field=${plan.field.getInt(plan.owner)} " +
            "canHide=${access.field(plan.owner, "mCanHideHeader")} amount=${amount(plan.row)} " +
            "fullResult=${getter.invoke(plan.owner, true)} currentResult=${getter.invoke(plan.owner, false)} " +
            "current=${access.field(plan.owner, "mHeaderTranslation")} rootY=${root.translationY}"
    } catch (error: Exception) {
        "outcome=unavailable error=${error.javaClass.simpleName}"
    } catch (error: LinkageError) {
        "outcome=unavailable error=${error.javaClass.simpleName}"
    }
}
