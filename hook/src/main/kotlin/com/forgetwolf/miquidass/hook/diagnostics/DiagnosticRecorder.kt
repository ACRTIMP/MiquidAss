package com.forgetwolf.miquidass.hook.diagnostics

/** Finite per-process capture. Never collect notification contents or run a polling timer. */
class DiagnosticRecorder(private val limit: Int = 600, private val sink: (String) -> Unit) {
    private val previous = mutableMapOf<String, String>()
    private var count = 0
    @Volatile var exhausted = false
        private set

    @Synchronized fun record(event: String, payload: String, deduplicate: Boolean = false) {
        if (exhausted) return
        if (deduplicate && previous[event] == payload) return
        if (count >= limit) {
            exhausted = true
            sink("capture-limit=$limit; further diagnostic records suppressed until SystemUI restarts")
            return
        }
        if (deduplicate) previous[event] = payload
        sink("seq=${++count} event=$event $payload")
    }
}
