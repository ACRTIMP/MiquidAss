package com.forgetwolf.miquidass.hook.diagnostics

/** One process-wide candidate MOVE capture. Only metadata strings/IDs, no host/event references. */
internal class P0FirstDragTrace {
    private val ring = ArrayDeque<Pair<Int, String>>(32)
    private var selected: Int? = null
    private var lines = 0
    private var released = false
    private var tail = 16
    private var moveEnded = false
    val exhausted: Boolean get() = lines >= 128 || (released && tail == 0)

    private fun emit(detail: String, sink: (String) -> Unit) {
        if (lines >= 128) return
        val last = lines == 127; lines++
        try { sink(if (last) "event=diag.limit bucket=first_drag capture-limit=128"
            else "bucket=first_drag $detail") }
        catch (_: Exception) { } catch (_: LinkageError) { }
    }
    fun record(owner: Int, detail: String, sink: (String) -> Unit) {
        if (exhausted) return
        if (selected == null) {
            if (ring.size == 32) ring.removeFirst()
            ring.addLast(owner to detail)
        } else if (selected == owner) {
            emit(detail, sink)
            if (released && --tail == 0) emit("event=drag_capture_end owner=$owner reason=tail_limit", sink)
        }
    }
    fun begin(owner: Int, detail: String, sink: (String) -> Unit) {
        if (selected != null || exhausted) return
        selected = owner
        emit("event=drag_capture_begin owner=$owner source=candidate_move $detail", sink)
        ring.filter { it.first == owner }.forEach { emit("event=drag_history ${it.second}", sink) }
        ring.clear()
    }
    fun moveExit(owner: Int, completed: Boolean, sink: (String) -> Unit) {
        if (selected != owner || moveEnded || exhausted) return
        moveEnded = true
        emit("event=first_move_exit owner=$owner completed=$completed", sink)
        if (!completed) end(owner, "host_throw", sink)
    }
    fun end(owner: Int, reason: String, sink: (String) -> Unit) {
        if (selected != owner || released || exhausted) return
        emit("event=touch_end owner=$owner reason=$reason tailEvents=16", sink)
        released = true
    }
    companion object { val process by lazy { P0FirstDragTrace() } }
}
