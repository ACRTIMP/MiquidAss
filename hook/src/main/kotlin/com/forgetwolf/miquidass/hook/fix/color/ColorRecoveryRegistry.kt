package com.forgetwolf.miquidass.hook.fix.color

import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Actual host paint operations, not a color-equality guess or a copy of binding state. */
internal class ColorRecoveryRegistry {
    class Root(val slot: String, root: Any, wrapper: Any) {
        val root = WeakReference(root)
        val wrapper = WeakReference(wrapper)
    }
    class Record(controller: Any, entry: Any, sbn: Any) {
        val controller = WeakReference(controller)
        val entry = WeakReference(entry)
        val sbn = WeakReference(sbn)
        val roots = mutableListOf<Root>()
        var submitted = false
            internal set
        var submitting = false
            internal set
    }
    private val rows = WeakHashMap<Any, Record>()

    @Synchronized fun hasRecords() = rows.isNotEmpty()

    @Synchronized fun painted(row: Any, controller: Any, entry: Any, sbn: Any, slot: String, root: Any, wrapper: Any): Boolean {
        val old = rows[row]
        val record = if (old?.controller?.get() === controller && old.entry.get() === entry && old.sbn.get() === sbn) old
            else Record(controller, entry, sbn).also { rows[row] = it }
        record.roots.removeAll { it.root.get() == null || it.wrapper.get() == null }
        if (record.roots.any { it.slot == slot && it.root.get() === root && it.wrapper.get() === wrapper }) return false
        record.roots.removeAll { it.slot == slot }
        record.roots += Root(slot, root, wrapper)
        return true
    }

    @Synchronized fun candidates(controller: Any): List<Pair<Any, Record>> =
        rows.entries.filter { it.value.controller.get() === controller }.map { it.key to it.value }

    @Synchronized fun submit(row: Any, record: Record): Boolean {
        if (rows[row] !== record || record.submitted) return false
        record.submitted = true
        record.submitting = true
        return true
    }

    @Synchronized fun release(row: Any, record: Record) {
        if (rows[row] === record) { record.submitted = false; record.submitting = false }
    }

    @Synchronized fun submissionReturned(row: Any, record: Record) {
        if (rows[row] === record) record.submitting = false
    }

    /** The request itself cancels the previous host task; that is not cancellation of our new work. */
    @Synchronized fun cancelled(row: Any, entry: Any): Boolean {
        val record = rows[row]?.takeIf { it.entry.get() === entry && it.submitted && !it.submitting } ?: return false
        record.submitted = false
        return true
    }

    @Synchronized fun discard(row: Any, record: Record) {
        if (rows[row] === record) rows.remove(row)
    }

    /** H4 bind flags: contracted=1, expanded=2, heads-up=4. Unknown slots stay pending. */
    private fun covered(slot: String, flags: Int): Boolean {
        val flag = when (slot) { "Contracted" -> 1; "Expanded" -> 2; "HeadsUp" -> 4; else -> return false }
        return flags and flag != 0
    }

    /**
     * Called before the active host completion dispatches onNotificationUpdated (which may paint
     * again). A partial bind only settles its own slots; the remaining obligation can be submitted
     * again at the next real publication. The caller validates the task and normal-style phase.
     */
    @Synchronized fun completed(row: Any, entry: Any, sbn: Any, flags: Int): Boolean {
        val record = rows[row]?.takeIf { it.entry.get() === entry && it.sbn.get() === sbn } ?: return false
        val removed = record.roots.removeAll { covered(it.slot, flags) }
        if (record.roots.isEmpty()) rows.remove(row)
        else { record.submitted = false; record.submitting = false }
        return removed
    }

    @Synchronized fun failed(row: Any, entry: Any): Boolean {
        val record = rows[row]?.takeIf { it.entry.get() === entry && it.submitted } ?: return false
        record.submitted = false
        return true
    }

    @Synchronized fun clear() = rows.clear()
}
