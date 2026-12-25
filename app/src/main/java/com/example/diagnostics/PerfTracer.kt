package com.example.diagnostics

import android.os.SystemClock
import android.util.Log
import java.util.Locale

/**
 * Default-OFF lightweight performance benchmark tracer for real-device measurement
 * (filter via `adb logcat -s HuanyuPerf`). When disabled, every check short-circuits
 * on a single volatile boolean read with zero string formatting or allocations.
 */
object PerfTracer {

    private const val TAG = "HuanyuPerf"

    @Volatile
    var enabled: Boolean = false

    fun nowMs(): Long = if (enabled) SystemClock.elapsedRealtime() else 0L

    fun record(event: String, startMs: Long = 0L, detail: () -> String = { "" }) {
        if (!enabled) return
        val elapsedPart = if (startMs > 0L) {
            " elapsedMs=${(SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)}"
        } else {
            ""
        }
        val extra = detail()
        val extraPart = if (extra.isNotEmpty()) " $extra" else ""
        runCatching { Log.i(TAG, "event=$event$elapsedPart$extraPart") }
    }

    fun formatThroughputMbPerSec(bytes: Long, elapsedMs: Long): String {
        if (bytes <= 0L || elapsedMs <= 0L) return "0.0"
        val mb = bytes / (1024.0 * 1024.0)
        val sec = elapsedMs / 1000.0
        return String.format(Locale.US, "%.1f", mb / sec)
    }
}
