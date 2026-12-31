package com.forgetwolf.miquidass.hook.placement.anchor

import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Rolling quota, never a process-lifetime stop; no host objects or notification content. */
internal class NativeMotionTraceBuffer(private val capacity: Int = 128, private val perSecond: Int = 12) {
    private val lines = ArrayDeque<String>()
    private var window = Long.MIN_VALUE
    private var used = 0
    private var dropped = 0
    private var sequence = 0L
    init { require(capacity > 0 && perSecond > 0) }
    @Synchronized fun offer(now: Long, event: String, detail: String): String? {
        val second = now / 1000
        if (second != window) { window = second; used = 0 }
        if (used >= perSecond) { dropped++; return null }
        used++
        val line = "rev=native2 domain=NATIVE_MOTION t=$now seq=${++sequence} suppressed=$dropped event=$event $detail"
        dropped = 0
        if (lines.size == capacity) lines.removeFirst()
        lines.addLast(line)
        return line
    }
    @Synchronized fun snapshot(): String = lines.joinToString("\n", postfix = "\n")
}

/** Main thread only submits bounded strings. One delayed writer, no queued snapshot per event. */
internal class NativeMotionTrace : AutoCloseable {
    private val buffer = NativeMotionTraceBuffer()
    private val writer = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "MiquidAssMotionTrace").apply { isDaemon = true }
    }
    private val lock = Any()
    private var destination: File? = null
    private var dirty = false
    private var pending = false
    @Volatile private var closed = false
    private val nextObservation = HashMap<String, Long>()
    fun bind(context: Context) = H4FailureIsolation.attempt {
        val first = synchronized(lock) {
            if (destination == null && !closed) {
                destination = File(context.cacheDir, "miquidass-native-motion.log")
                true
            } else false
        }
        if (first) record("file", "path=${synchronized(lock) { destination }}")
    }
    fun observe(source: String, action: () -> Unit) {
        H4FailureIsolation.attempt({ record("snapshot-error", "source=$source error=${it.javaClass.simpleName}") }) {
            val now = SystemClock.uptimeMillis()
            if (!closed && now >= (nextObservation[source] ?: 0L)) { nextObservation[source] = now + 150; action() }
        }
    }
    fun record(event: String, detail: String) {
        H4FailureIsolation.attempt {
            if (closed) return@attempt
            val line = buffer.offer(SystemClock.uptimeMillis(), event, detail.take(6000)) ?: return@attempt
            Log.i("MiquidAssMotion", line)
            schedule()
        }
    }
    private fun schedule(): Unit = synchronized(lock) {
        dirty = true
        if (!closed && destination != null && !pending) {
            pending = true
            writer.schedule({
                try {
                    val file = synchronized(lock) { dirty = false; destination }
                    if (file != null) {
                        val atomic = AtomicFile(file)
                        var stream: java.io.FileOutputStream? = null
                        try {
                            stream = atomic.startWrite()
                            stream.write(("pid=${Process.myPid()}\n" + buffer.snapshot()).toByteArray(Charsets.UTF_8))
                            atomic.finishWrite(stream)
                        } catch (error: Exception) { atomic.failWrite(stream) }
                    }
                } finally {
                    synchronized(lock) { pending = false; if (dirty && !closed) schedule() }
                }
            }, 1, TimeUnit.SECONDS)
        }
    }
    override fun close() {
        synchronized(lock) { closed = true }
        // Previously scheduled final snapshot may finish; never wait on the SystemUI thread.
        writer.shutdown()
    }
}
