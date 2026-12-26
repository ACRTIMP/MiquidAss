package com.forgetwolf.miquidass.hook.placement.port

import android.view.MotionEvent
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope

/** No authorization survives the Java UP call. Other starts invalidate even equal endpoints. */
internal class NumberHandoffAdapter(private val engine: BaseHook, private val access: HostAccess) {
    private class Gesture(val stack: Any, val up: Boolean) {
        var ticket: Ticket? = null
        var ending = false
        var superseded = false
    }
    private class Ticket(val owner: KeyguardPlacementOwner, val scroller: Any, val top: Int, val over: Float,
                         val motion: NumberHandoff.Motion) {
        val lease = NumberHandoff.Lease()
        var consumed = false
    }
    private val gestures = ThreadLocal<MutableList<Gesture>>()
    private val updates = ThreadLocal<MutableList<Ticket?>>()
    private val scope = KeyguardPlacementScope(access)
    private var installed = false
    private fun current() = gestures.get()?.lastOrNull()
    private fun int(o: Any, name: String) = (access.call(o, name) as Number).toInt()
    private fun fieldInt(o: Any, name: String) = (access.field(o, name) as Number).toInt()
    private fun over(stack: Any, top: Boolean) = (stack.javaClass.getMethod("getCurrentOverScrollAmount",
        Boolean::class.javaPrimitiveType).invoke(stack, top) as Number).toFloat()
    private fun changed(scroller: Any) {
        gestures.get()?.forEach { it.ticket?.takeIf { t -> t.scroller === scroller }?.lease?.changed() }
    }

    fun enterUpdate() {
        current()?.ticket?.lease?.changed()
        (updates.get() ?: mutableListOf<Ticket?>().also(updates::set)).add(null)
    }

    fun prepare(owner: KeyguardPlacementOwner, own: Int, top: Int, argument: Float) {
        if (!installed) return
        val g = current() ?: return
        if (!g.up || g.superseded || g.stack !== owner.stack || g.ticket != null) return
        val stack = owner.stack
        val overMethod = stack.javaClass.getMethod("getCurrentOverScrollAmount", Boolean::class.javaPrimitiveType)
        val over = (overMethod.invoke(stack, true) as Number).toFloat()
        // Only transfer a real touch overscroll animation, not a static NUMBER baseline.
        if (!over.isFinite() || over <= 0f) return
        val bottom = (overMethod.invoke(stack, false) as Number).toFloat()
        if (bottom != 0f) return
        val raw = (top.toLong() - own.toLong()).toInt().toFloat() - argument
        if (!raw.isFinite() || raw.toDouble() !in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) return
        val end = own.coerceAtLeast(0).toLong() + raw.toInt()
        if (end !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) return
        val motion = NumberHandoff.motion(own, over, end.toInt()) ?: return
        if (int(stack, "getOwnScrollY") != own || int(stack, "getTopPadding") != top || !owner.stillSelected()) return
        val ticket = Ticket(owner, access.call(stack, "getOverScroller"), top, over, motion)
        val frames = updates.get() ?: return
        if (frames.isEmpty()) return
        frames[frames.lastIndex] = ticket
        g.ticket = ticket
    }

    private fun valid(t: Ticket): Boolean = current()?.ticket === t && current()?.superseded == false &&
        t.owner.stillSelected() && scope.rejection(t.owner) == null &&
        (access.value(access.call(t.owner.vm, "getCurrentsStackState")) as Enum<*>).name == "NUMBER" &&
        access.call(t.owner.stack, "getOverScroller") === t.scroller &&
        int(t.owner.stack, "getTopPadding") == t.top &&
        access.number(t.owner.bounds, "top") == t.top.toFloat() &&
        access.field(t.scroller, "usingFolme") == true &&
        fieldInt(access.field(t.scroller, "folmeScroller"), "finalY") == t.motion.end

    fun leaveUpdate(completed: Boolean) {
        val frames = updates.get() ?: return
        val t = frames.removeAt(frames.lastIndex)
        if (frames.isEmpty()) updates.remove()
        if (t == null || !completed || !t.consumed || !t.lease.ready() || !valid(t)) return
        val stack = t.owner.stack
        val own = int(stack, "getOwnScrollY")
        val folme = access.field(t.scroller, "folmeScroller")
        val curr = access.number(folme, "scrollY").toInt()
        if (own > 0 || own != curr || own !in minOf(t.motion.start, t.motion.end)..maxOf(t.motion.start, t.motion.end)) return
        if (t.motion.start == t.motion.end && own != t.motion.end) return
        // Cancel the old top animation explicitly after the synchronous host frame. In the
        // zero-distance branch that frame only writes own, so this also publishes its OS pair.
        stack.javaClass.getMethod("setOverScrollAmount", Float::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            .invoke(stack, -own.toFloat(), true, false)
        val over = stack.javaClass.getMethod("getCurrentOverScrollAmount", Boolean::class.javaPrimitiveType)
        if ((over.invoke(stack, true) as Number).toFloat() != -own.toFloat() ||
            (over.invoke(stack, false) as Number).toFloat() != 0f || !valid(t)) return
        if (t.lease.commit()) t.owner.report("numberHandoff outcome=committed start=${t.motion.start} end=${t.motion.end} own=$own")
    }

    fun install(loader: ClassLoader): AutoCloseable? = engine.transaction("placement.number-handoff") {
        val nssl = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
        val scroller = loader.loadClass("com.miui.systemui.notification.widget.OverScroller")
        val integer = Int::class.javaPrimitiveType!!
        val bool = Boolean::class.javaPrimitiveType!!
        val float = Float::class.javaPrimitiveType!!
        val touch = nssl.getDeclaredMethod("onScrollTouch", MotionEvent::class.java)
        val end = nssl.getDeclaredMethod("endDrag\$1")
        val setter = nssl.getDeclaredMethod("setOverScrollAmount", float, bool, bool)
        val start = scroller.getDeclaredMethod("startFolmeScroll", integer, integer, integer, integer,
            loader.loadClass("miuix.animation.utils.EaseManager\$EaseStyle"))
        val abort = scroller.getDeclaredMethod("abortAnimation")
        val collector = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$listenForClickShowList\$\$inlined\$map\$1\$2")
        val classId = collector.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
        val emit = collector.getDeclaredMethod("emit", Any::class.java, loader.loadClass("kotlin.coroutines.Continuation"))
        val folme = loader.loadClass("com.miui.systemui.notification.widget.FolmeScroller")
        check(nssl.getDeclaredMethod("getCurrentOverScrollAmount", bool).returnType == float)
        check(nssl.getMethod("getOverScroller").returnType == scroller)
        check(scroller.getDeclaredField("folmeScroller").type == folme &&
            scroller.getDeclaredField("usingFolme").type == bool &&
            folme.getDeclaredField("finalY").type == integer && folme.getDeclaredField("scrollY").type == float)
        check(start.returnType == Void.TYPE && end.returnType == Void.TYPE && setter.returnType == Void.TYPE)
        observe(touch, "up-scope") { chain, phase ->
            if (phase == "before") {
                val frames = gestures.get() ?: mutableListOf<Gesture>().also(gestures::set)
                // A nested gesture cannot revive the enclosing gesture's cleanup authorization.
                frames.forEach { it.superseded = true; it.ticket?.lease?.changed() }
                frames.add(Gesture(requireNotNull(chain.thisObject),
                    (chain.getArg(0) as MotionEvent).actionMasked == MotionEvent.ACTION_UP))
            } else {
                gestures.get()?.let { if (it.isNotEmpty()) it.removeAt(it.lastIndex); if (it.isEmpty()) gestures.remove() }
            }
        }
        observe(abort, "abort-generation") { chain, phase ->
            if (phase == "before") changed(requireNotNull(chain.thisObject))
        }
        observe(emit, "screen-invalidation") { chain, phase ->
            if (phase == "before" && classId.getInt(chain.thisObject) == 7)
                gestures.get()?.forEach { it.superseded = true; it.ticket?.lease?.changed() }
        }
        scopedArguments(start, "paired-start", { chain ->
            val self = requireNotNull(chain.thisObject)
            changed(self)
            val t = updates.get()?.lastOrNull()
            if (t == null || t.scroller !== self || t.consumed || current()?.ticket !== t || current()?.superseded != false ||
                !t.owner.stillSelected() || scope.rejection(t.owner) != null ||
                int(t.owner.stack, "getTopPadding") != t.top ||
                int(t.owner.stack, "getOwnScrollY") != 0 ||
                over(t.owner.stack, true) != t.over || over(t.owner.stack, false) != 0f ||
                chain.getArg(1) != 0 || chain.getArg(2) != t.motion.end) {
                ArgumentScope<Pair<Ticket, Long>?>(null, null)
            } else {
                t.consumed = true
                val generation = t.lease.changed()
                ArgumentScope(arrayOf(chain.getArg(0), t.motion.start, t.motion.delta, chain.getArg(3), chain.getArg(4)), t to generation)
            }
        }, { _, call, completed -> call?.let { (t, generation) -> t.lease.started(generation, completed) } })
        observe(end, "end-scope") { chain, phase ->
            current()?.takeIf { it.stack === chain.thisObject }?.let {
                if (phase == "before" && it.ending) it.ticket?.lease?.changed()
                it.ending = phase == "before"
            }
        }
        replace(setter, "top-cleanup") { chain ->
            val g = current()
            val t = g?.ticket
            if (g?.up == true && g.ending && g.stack === chain.thisObject && t != null &&
                chain.getArg(0) == 0f && chain.getArg(1) == true && chain.getArg(2) == true &&
                t.lease.valid() && valid(t) &&
                int(g.stack, "getOwnScrollY") == access.number(access.field(t.scroller, "folmeScroller"), "scrollY").toInt() &&
                over(g.stack, true) == -int(g.stack, "getOwnScrollY").toFloat() && over(g.stack, false) == 0f &&
                t.lease.valid()) {
                t.owner.report("numberHandoff outcome=top-cleanup-handed-off")
                BaseHook.Replacement(null)
            } else null
        }
    }?.let { handle ->
        installed = true
        AutoCloseable { installed = false; handle.close(); gestures.remove(); updates.remove() }
    }
}
