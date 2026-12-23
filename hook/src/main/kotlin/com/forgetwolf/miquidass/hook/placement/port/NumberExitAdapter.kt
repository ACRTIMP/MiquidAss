package com.forgetwolf.miquidass.hook.placement.port

import android.view.MotionEvent
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.engine.BaseHook.ArgumentScope

/** Transfer an animation coordinate to a new native input, without writing a mode enum. */
internal class NumberExitAdapter(private val engine: BaseHook, private val access: HostAccess) {
    private class Ticket(val owner: KeyguardPlacementOwner, val scroller: Any, val top: Int,
                         val over: Float, val motion: NumberExitPolicy.Motion) {
        var consumed = false
        val cancelPermission = NumberExitPolicy.CancelPermission()
    }
    private val updates = ThreadLocal<MutableList<Ticket?>>()
    private val scrollFrames = ThreadLocal<MutableList<Ticket?>>()
    private val cancelFrames = ThreadLocal<MutableList<Ticket?>>()
    private val scope = KeyguardPlacementScope(access)
    private var active: Ticket? = null // At most one main-thread animation, ends on crossing own=0.
    private var generation = 0L
    var ready = false; private set
    private fun int(o: Any, name: String) = (access.call(o, name) as Number).toInt()
    private fun over(stack: Any, top: Boolean) = (stack.javaClass.getMethod("getCurrentOverScrollAmount",
        Boolean::class.javaPrimitiveType).invoke(stack, top) as Number).toFloat()
    private fun invalidate() { generation++; active = null }
    private fun number(owner: KeyguardPlacementOwner) =
        (access.value(access.call(owner.vm, "getCurrentsStackState")) as Enum<*>).name == "NUMBER"
    private fun eligible(t: Ticket): Boolean = t.owner.stillSelected() && scope.rejection(t.owner) == null &&
        access.call(t.owner.stack, "getOverScroller") === t.scroller && int(t.owner.stack, "getTopPadding") == t.top &&
        access.number(t.owner.bounds, "top") == t.top.toFloat() && over(t.owner.stack, false) == 0f
    private fun valid(t: Ticket): Boolean = active === t && eligible(t) &&
        access.field(t.scroller, "usingFolme") == true &&
        (access.field(access.field(t.scroller, "folmeScroller"), "finalY") as Number).toInt() == t.motion.end

    fun enterUpdate() {
        invalidate()
        (updates.get() ?: mutableListOf<Ticket?>().also(updates::set)).add(null)
    }

    fun prepare(owner: KeyguardPlacementOwner, own: Int, top: Int, encoded: Float) {
        if (!ready || own > 0 || !number(owner)) return
        val frames = updates.get() ?: return
        if (frames.isEmpty()) return
        val os = over(owner.stack, true)
        // Static default NUMBER has a negative coordinate but no touch overscroll to project.
        if (!os.isFinite() || os <= 0f) return
        val raw = (top.toLong() - own.toLong()).toInt().toFloat() - encoded
        if (!raw.isFinite() || raw.toDouble() !in 0.0..Int.MAX_VALUE.toDouble()) return
        val motion = NumberExitPolicy.click(os, raw.toInt()) ?: return
        val t = Ticket(owner, access.call(owner.stack, "getOverScroller"), top, os, motion)
        if (eligible(t) && int(owner.stack, "getOwnScrollY") == own) frames[frames.lastIndex] = t
    }

    private fun publish(t: Ticket) {
        val epoch = generation
        if (!valid(t)) return
        val own = int(t.owner.stack, "getOwnScrollY")
        val value = access.number(access.field(t.scroller, "folmeScroller"), "scrollY")
        if (!value.isFinite()) { invalidate(); return }
        val curr = value.toInt()
        if (own != curr || own !in t.motion.start..t.motion.end) { invalidate(); return }
        val expected = NumberExitPolicy.topForAnimation(own)
        if (generation != epoch || active !== t) return
        if (over(t.owner.stack, true) != expected)
            t.owner.stack.javaClass.getMethod("setOverScrollAmount", Float::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).invoke(t.owner.stack, expected, true, false)
        if (active === t && own >= 0) active = null // Native positive frames preserve the now-zero OS.
    }

    fun leaveUpdate(completed: Boolean) {
        val frames = updates.get() ?: return
        val t = frames.removeAt(frames.lastIndex)
        if (frames.isEmpty()) updates.remove()
        if (t != null && active === t) {
            if (completed) publish(t) else invalidate()
        }
    }

    private fun installCancelHandoff(loader: ClassLoader): AutoCloseable? =
        engine.transaction("placement.number-exit-cancel") {
            val nssl = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
            val scroller = loader.loadClass("com.miui.systemui.notification.widget.OverScroller")
            val folme = loader.loadClass("com.miui.systemui.notification.widget.FolmeScroller")
            val integer = Int::class.javaPrimitiveType!!
            val bool = Boolean::class.javaPrimitiveType!!
            val intercept = nssl.getDeclaredMethod("onInterceptTouchEventScroll", MotionEvent::class.java)
            val spring = scroller.getDeclaredMethod("springBack", integer, integer, integer)
            check(intercept.returnType == bool && spring.returnType == bool &&
                folme.getDeclaredField("isAnimating").type == bool)
            observe(intercept, "cancel-scope") { chain, phase ->
                if (phase == "before") {
                    // Empty frames mask unrelated nesting and remain paired when another
                    // hook replaces the host body. Failed eligibility reads also fail open.
                    val frames = cancelFrames.get() ?: mutableListOf<Ticket?>().also(cancelFrames::set)
                    frames.add(null)
                    if ((chain.getArg(0) as MotionEvent).actionMasked != MotionEvent.ACTION_CANCEL) {
                        invalidate()
                    } else {
                        val t = active
                        if (t != null && t.owner.stack === chain.thisObject && valid(t))
                            frames[frames.lastIndex] = t
                    }
                } else {
                    cancelFrames.get()?.let {
                        if (it.isNotEmpty()) it.removeAt(it.lastIndex)
                        if (it.isEmpty()) cancelFrames.remove()
                    }
                }
            }
            replace(spring, "cancel-spring-handoff") { chain ->
                val t = cancelFrames.get()?.lastOrNull()
                if (t == null || chain.thisObject !== t.scroller || !valid(t)) null
                else {
                    val epoch = generation
                    val own = int(t.owner.stack, "getOwnScrollY")
                    val range = int(t.owner.stack, "getScrollRange")
                    val folme = access.field(t.scroller, "folmeScroller")
                    val paired = NumberExitPolicy.cancelKeepsClick(t.motion, own,
                        access.number(folme, "scrollY"), over(t.owner.stack, true),
                        over(t.owner.stack, false), range, access.field(folme, "isAnimating") == true)
                    if (chain.getArg(0) != int(t.owner.stack, "getScrollX") ||
                        chain.getArg(1) != own || chain.getArg(2) != range || !paired ||
                        generation != epoch || !valid(t) ||
                        int(t.owner.stack, "getOwnScrollY") != own ||
                        int(t.owner.stack, "getScrollRange") != range ||
                        !t.cancelPermission.consume()) null
                    else {
                        // The host springBack cancels Folme inside its body. Only skip this
                        // competing operation; CANCEL still clears drag/pointer/tracker.
                        t.owner.report("numberExit outcome=cancel-spring-handed-off")
                        BaseHook.Replacement(false)
                    }
                }
            }
        }

    fun install(loader: ClassLoader, owner: (Any) -> KeyguardPlacementOwner?): AutoCloseable? =
        engine.transaction("placement.number-exit") {
            val nssl = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
            val scroller = loader.loadClass("com.miui.systemui.notification.widget.OverScroller")
            val integer = Int::class.javaPrimitiveType!!; val bool = Boolean::class.javaPrimitiveType!!
            val float = Float::class.javaPrimitiveType!!
            val start = scroller.getDeclaredMethod("startFolmeScroll", integer, integer, integer, integer,
                loader.loadClass("miuix.animation.utils.EaseManager\$EaseStyle"))
            val abort = scroller.getDeclaredMethod("abortAnimation")
            val custom = nssl.getDeclaredMethod("customOverScrollBy", integer, integer, integer, integer)
            val setter = nssl.getDeclaredMethod("setOverScrollAmount", float, bool, bool, bool, bool)
            val up = nssl.getDeclaredMethod("overScrollUp", integer, integer)
            val writeOwn = nssl.getDeclaredMethod("setOwnScrollY", bool, bool, bool, integer)
            val touch = nssl.getDeclaredMethod("onScrollTouch", MotionEvent::class.java)
            val collector = loader.loadClass("com.miui.systemui.notification.view.viewbinder.NotificationContainerViewBinder\$listenForClickShowList\$\$inlined\$map\$1\$2")
            val id = collector.getDeclaredField("\$r8\$classId").apply { isAccessible = true }
            val emit = collector.getDeclaredMethod("emit", Any::class.java, loader.loadClass("kotlin.coroutines.Continuation"))
            val folme = loader.loadClass("com.miui.systemui.notification.widget.FolmeScroller")
            check(start.returnType == Void.TYPE && setter.returnType == Void.TYPE && up.returnType == float &&
                custom.returnType == Void.TYPE && writeOwn.returnType == Void.TYPE &&
                nssl.getDeclaredMethod("setOverScrollAmount", float, bool, bool).returnType == Void.TYPE &&
                nssl.getDeclaredMethod("getCurrentOverScrollAmount", bool).returnType == float &&
                scroller.getDeclaredField("usingFolme").type == bool &&
                scroller.getDeclaredField("folmeScroller").type == folme &&
                folme.getDeclaredField("finalY").type == integer && folme.getDeclaredField("scrollY").type == float)

            observe(abort, "abort") { _, phase -> if (phase == "before") invalidate() }
            observe(touch, "input") { _, phase -> if (phase == "before") invalidate() }
            observe(emit, "screen") { chain, phase ->
                if (phase == "before" && id.getInt(chain.thisObject) == 7) invalidate()
            }
            scopedArguments(start, "click-start", { chain ->
                invalidate()
                val epoch = generation
                val t = updates.get()?.lastOrNull()
                if (t == null || t.consumed || chain.thisObject !== t.scroller || !eligible(t) ||
                    int(t.owner.stack, "getOwnScrollY") != 0 || over(t.owner.stack, true) != t.over ||
                    chain.getArg(1) != 0 || chain.getArg(2) != t.motion.end || generation != epoch)
                    ArgumentScope<Pair<Ticket, Long>?>(null, null)
                else {
                    t.consumed = true
                    ArgumentScope(arrayOf(chain.getArg(0), t.motion.start, t.motion.delta, chain.getArg(3), chain.getArg(4)), t to epoch)
                }
            }, { _, call, completed ->
                if (call != null && completed && eligible(call.first) && generation == call.second) {
                    active = call.first
                    call.first.owner.report("numberExit outcome=click-start start=${call.first.motion.start} end=${call.first.motion.end}")
                }
            })
            observe(custom, "animation-frame") { chain, phase ->
                if (phase == "before") {
                    val previous = active
                    val t = previous?.takeIf { it.owner.stack === chain.thisObject && valid(it) }
                    if (previous != null && previous.owner.stack === chain.thisObject && t == null) invalidate()
                    (scrollFrames.get() ?: mutableListOf<Ticket?>().also(scrollFrames::set)).add(t)
                } else {
                    val frames = scrollFrames.get()
                    val t = if (frames.isNullOrEmpty()) null else frames.removeAt(frames.lastIndex)
                    if (frames.isNullOrEmpty()) scrollFrames.remove()
                    if (t != null && active === t) { if (phase == "after") publish(t) else invalidate() }
                }
            }
            arguments(setter, "top-projection") { chain ->
                val t = scrollFrames.get()?.lastOrNull()
                if (t != null && chain.thisObject === t.owner.stack && chain.getArg(1) == true &&
                    chain.getArg(2) == false && valid(t))
                    arrayOf(NumberExitPolicy.topForAnimation(int(t.owner.stack, "getOwnScrollY")),
                        chain.getArg(1), chain.getArg(2), chain.getArg(3), chain.getArg(4))
                else null
            }
            observe(up, "touch-coordinate") { chain, phase ->
                if (phase == "before" && (chain.getArg(0) as Int) > 0) {
                    val stack = requireNotNull(chain.thisObject)
                    val injector = access.field(access.call(stack, "getNsslInjector"), "nsslControllerInjector")
                    val vm = access.lazy(access.field(injector, "notifContainerViewModel"))
                    val selected = owner(access.lazy(access.field(vm, "notifContainerRefactor")))
                    if (selected != null && selected.stack === stack && number(selected) &&
                        scope.rejection(selected) == null && selected.stillSelected() &&
                        NumberExitPolicy.normalizeForUp(chain.getArg(0) as Int, int(stack, "getOwnScrollY"),
                            over(stack, true), over(stack, false), access.call(access.call(stack, "getOverScroller"), "isFinished") == true)) {
                        // max(oldOwn,0)==0 already: rows keep the same raw position. Publish the
                        // canonical touch own once; native overScrollUp then consumes current OS.
                        writeOwn.invoke(stack, false, false, true, 0)
                        selected.report("numberExit outcome=touch-coordinate-transferred")
                    }
                }
            }
        }?.let { installed ->
            ready = true
            // Unsupported CANCEL hooks retain the existing exit adapter.
            val cancel = installCancelHandoff(loader)
            AutoCloseable {
                ready = false; invalidate()
                try { cancel?.close() } finally {
                    try { installed.close() } finally {
                        updates.remove(); scrollFrames.remove(); cancelFrames.remove()
                    }
                }
            }
        }
}
