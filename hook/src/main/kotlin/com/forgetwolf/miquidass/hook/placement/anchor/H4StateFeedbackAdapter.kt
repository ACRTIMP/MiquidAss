package com.forgetwolf.miquidass.hook.placement.anchor

import android.os.Handler
import android.os.Looper
import android.view.View
import com.forgetwolf.miquidass.hook.compat.HostAccess
import com.forgetwolf.miquidass.hook.engine.BaseHook
import com.forgetwolf.miquidass.hook.placement.port.KeyguardPlacementOwner

/** Event-driven continuation of H4's mode refresh after screen/click position adaptation. */
internal class H4StateFeedbackAdapter(
    private val engine: BaseHook,
    private val access: HostAccess,
    private val select: (Any) -> KeyguardPlacementOwner?,
) {
    private data class Owner(val vm: Any, val refactor: Any, val stack: View, val source: Any)
    private val policy = H4StateFeedbackPolicy()
    private val main = Handler(Looper.getMainLooper())
    private val dispatchLock = Any()
    private var closed = true
    private var queued = false
    private var reports = 0
    private val dispatch = Runnable {
        synchronized(dispatchLock) { queued = false }
        try { refresh() }
        catch (error: Exception) { engine.failure("h4-feedback.refresh", error) }
        catch (error: LinkageError) { engine.failure("h4-feedback.refresh-link", error) }
    }

    private fun source(vm: Any): Any = access.field(
        access.call(access.field(vm, "notificationInteractor"), "isInFullAod"), "\$\$delegate_0")

    private fun owner(vm: Any): Owner {
        val refactor = access.lazy(access.field(vm, "notifContainerRefactor"))
        val stack = access.lazy(access.field(refactor, "nssl")) as View
        val injector = access.field(access.call(stack, "getNsslInjector"), "nsslControllerInjector")
        check(access.lazy(access.field(injector, "notifContainerViewModel")) === vm)
        return Owner(vm, refactor, stack, source(vm))
    }

    private fun sameOwner(expected: Owner): Boolean {
        val refactor = access.lazy(access.field(expected.vm, "notifContainerRefactor"))
        if (refactor !== expected.refactor || access.lazy(access.field(refactor, "nssl")) !== expected.stack)
            return false
        val injector = access.field(access.call(expected.stack, "getNsslInjector"), "nsslControllerInjector")
        return access.lazy(access.field(injector, "notifContainerViewModel")) === expected.vm &&
            source(expected.vm) === expected.source && expected.stack.isAttachedToWindow
    }

    @Synchronized private fun report(ticket: H4StateFeedbackPolicy.Ticket, outcome: String) {
        if (reports++ < 128) H4FailureIsolation.attempt {
            engine.log("anchor.h4 feedback token=${ticket.id} vm=${System.identityHashCode((ticket.owner as Owner).vm)} expected=${ticket.expectedFullAod} $outcome")
        }
    }

    /** Official screen events can precede showing=true; registration only proves owner identity. */
    fun beginScreen(vm: Any, screenOn: Boolean): H4StateFeedbackPolicy.Ticket? {
        synchronized(dispatchLock) { if (closed) return null }
        val previous = policy.current()
        val ticket = policy.beginResolvingOwner(!screenOn) { owner(vm) }
        if (previous != null) report(previous, "outcome=cancel reason=newer-screen")
        report(ticket, "outcome=begin event=screen")
        return ticket
    }

    fun screenCompleted(ticket: H4StateFeedbackPolicy.Ticket?, completed: Boolean) {
        if (ticket == null) return
        if (policy.current() !== ticket) {
            report(ticket, "outcome=ignored reason=stale-completion")
            return
        }
        policy.complete(ticket, completed)
        report(ticket, "outcome=host-completed success=$completed")
        schedule()
    }

    fun clickCompleted(vm: Any) {
        synchronized(dispatchLock) { if (closed) return }
        // This callback follows an eligible, successfully adapted awake click. Its newer
        // intent supersedes an older screen obligation; late screen completions carry old tokens.
        val previous = policy.current()
        val ticket = policy.begin(owner(vm), false)
        if (previous != null) report(previous, "outcome=cancel reason=newer-click")
        policy.complete(ticket, true)
        report(ticket, "outcome=host-completed event=click")
        schedule()
    }

    /** Existing geometry/showing callbacks signal readiness; no extra collector or polling. */
    fun inputsPublished(vm: Any) {
        val current = policy.current() ?: return
        if ((current.owner as Owner).vm === vm) schedule()
    }

    private fun published(material: Any) {
        val current = policy.current() ?: return
        // Host publication has no module token. Match source identity and re-read on main;
        // never attach an old callback's boolean to a newer event.
        if (access.field(material, "_enterFullAod") === (current.owner as Owner).source) schedule()
    }

    private fun schedule() = synchronized(dispatchLock) {
        if (!closed && !queued && policy.current() != null) {
            queued = true
            // Queue behind the host call/producer return, not behind a fixed duration.
            if (!main.post(dispatch)) {
                queued = false
                engine.failure("h4-feedback.main-delivery", IllegalStateException("Main handler rejected continuation"))
            }
        }
    }

    private fun refresh() {
        synchronized(dispatchLock) { if (closed) return }
        check(Looper.myLooper() == Looper.getMainLooper())
        val ticket = policy.current() ?: return
        val expected = ticket.owner as Owner
        if (!sameOwner(expected)) {
            policy.cancel(ticket)
            report(ticket, "outcome=cancel reason=owner-changed")
            return
        }
        val fullAod = access.value(expected.source) as Boolean
        val selected = select(expected.vm)
        val eligible = selected != null && selected.refactor === expected.refactor &&
            selected.stack === expected.stack && selected.stillSelected()
        if (!policy.reserve(ticket, fullAod, eligible)) {
            report(ticket, "outcome=waiting current=$fullAod geometry=$eligible")
            return
        }
        var accepted = false
        try {
            val output = access.field(expected.vm, "_updateCurrentStackStatus")
            val emit = output.javaClass.getMethod("tryEmit", Any::class.java)
            val loader = requireNotNull(expected.vm.javaClass.classLoader)
            val unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null)
            if (selected!!.stillSelected() && sameOwner(expected) &&
                access.value(expected.source) == ticket.expectedFullAod && policy.current() === ticket)
                accepted = emit.invoke(output, unit) == true
        } finally {
            policy.submitted(ticket, accepted)
            report(ticket, "outcome=${if (accepted) "request-accepted" else "request-not-accepted"} current=$fullAod")
            // A rejected request waits for another real host event. No self-retry.
        }
    }

    fun install(loader: ClassLoader): AutoCloseable? {
        val panel = loader.loadClass("com.android.keyguard.panel.KeyguardPanelViewController")
        val controller = loader.loadClass("com.android.systemui.statusbar.notification.fullaod.NotifiFullAodController")
        val showingConsumer = loader.loadClass("com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel\$notifCountChanged\$2\$1")
        check(showingConsumer.getDeclaredField("this\$0").type.name ==
            "com.miui.systemui.notification.view.viewmodel.NotificationContainerViewModel")
        check(showingConsumer.getDeclaredField("Z\$0").type == Boolean::class.javaPrimitiveType)
        val handle = engine.transaction("placement.h4-state-feedback") {
            after(panel.getDeclaredMethod("linkageViewAnim\$default", panel, Boolean::class.javaPrimitiveType,
                String::class.java, Int::class.javaPrimitiveType), "panel-phase-published") { chain, original ->
                if (policy.current() != null) {
                    val full = access.field(requireNotNull(chain.getArg(0)), "notifiFullAodController")
                    published(access.lazy(access.field(full, "mNotificationMaterialStateInteractor")))
                }
                original
            }
            after(controller.getDeclaredMethod("resetRowFullAodStyle"), "phase-reset") { chain, original ->
                if (policy.current() != null)
                    published(access.lazy(access.field(requireNotNull(chain.thisObject), "mNotificationMaterialStateInteractor")))
                original
            }
            // This eager VM flatMap receives bridged showing changes. Bounds can arrive
            // BEFORE this bridge; observing only bounds and phase would miss that ordering.
            after(showingConsumer.getDeclaredMethod("invokeSuspend", Any::class.java), "showing-ready") { chain, original ->
                if (policy.current() != null) inputsPublished(access.field(requireNotNull(chain.thisObject), "this\$0"))
                original
            }
        } ?: return null
        synchronized(dispatchLock) { closed = false }
        return AutoCloseable {
            synchronized(dispatchLock) {
                closed = true
                main.removeCallbacks(dispatch)
                queued = false
                policy.clear()
            }
            handle.close()
        }
    }
}
