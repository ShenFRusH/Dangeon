package com.example.gl

import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process
import android.util.Log
import com.example.model.PerfMetricsSnapshot

/**
 * Lightweight zero-allocation device telemetry reader:
 * - Thermal status via PowerManager.currentThermalStatus (API 29+)
 * - Power save mode via PowerManager.isPowerSaveMode
 * - Used JVM heap in MB
 * - Rolling GC count per minute via Debug.getRuntimeStat("art.gc.gc-count")
 */
class DeviceTelemetry(context: Context) {
    private val powerManager: PowerManager? =
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val runtime = Runtime.getRuntime()

    var thermalStatusCode: Int = 0
        private set
    var thermalStatusLabel: String = "N/A"
        private set
    var isPowerSaveMode: Boolean = false
        private set
    var usedMemMb: Float = 0f
        private set
    var gcPerMin: Float = 0f
        private set

    private var lastSampleMs: Long = 0L
    private var lastGcCount: Long = -1L
    private val gcWindowCounts = IntArray(WINDOW_SLOTS)
    private val gcWindowMs = LongArray(WINDOW_SLOTS)
    private var gcWindowHead = 0
    private var gcWindowLen = 0

    fun sampleIfDue(nowMs: Long, minIntervalMs: Long = 1000L) {
        if (lastSampleMs != 0L && nowMs - lastSampleMs < minIntervalMs) return
        val dtMs = if (lastSampleMs == 0L) 0L else (nowMs - lastSampleMs).coerceAtLeast(1L)
        lastSampleMs = nowMs

        isPowerSaveMode = try {
            powerManager?.isPowerSaveMode == true
        } catch (_: Throwable) {
            false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalStatusCode = try {
                powerManager?.currentThermalStatus ?: 0
            } catch (_: Throwable) {
                0
            }
            thermalStatusLabel = thermalLabel(thermalStatusCode)
        } else {
            thermalStatusCode = 0
            thermalStatusLabel = "N/A"
        }

        usedMemMb = try {
            ((runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)) / (1024f * 1024f)
        } catch (_: Throwable) {
            0f
        }

        val curGc = try {
            Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: -1L
        } catch (_: Throwable) {
            -1L
        }
        if (lastGcCount >= 0L && curGc >= lastGcCount && dtMs > 0L) {
            val delta = (curGc - lastGcCount).toInt().coerceAtLeast(0)
            gcWindowCounts[gcWindowHead] = delta
            gcWindowMs[gcWindowHead] = dtMs
            gcWindowHead = (gcWindowHead + 1) % WINDOW_SLOTS
            if (gcWindowLen < WINDOW_SLOTS) gcWindowLen++

            var sumGc = 0
            var sumMs = 0L
            for (i in 0 until gcWindowLen) {
                sumGc += gcWindowCounts[i]
                sumMs += gcWindowMs[i]
            }
            gcPerMin = if (sumMs > 0L) sumGc * (60_000f / sumMs) else 0f
        }
        lastGcCount = curGc
    }

    private fun thermalLabel(code: Int): String = when (code) {
        PowerManager.THERMAL_STATUS_NONE -> "NONE"
        PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
        PowerManager.THERMAL_STATUS_MODERATE -> "MOD"
        PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
        PowerManager.THERMAL_STATUS_CRITICAL -> "CRIT"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERG"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUT"
        else -> "T$code"
    }

    companion object {
        private const val WINDOW_SLOTS = 60
    }
}

/**
 * 10-minute soak-test logger writing one compact Logcat line every 10 seconds (tag: GameSoak).
 */
class SoakTestLogger(
    private val durationMs: Long = DURATION_MS,
    private val logIntervalMs: Long = LOG_INTERVAL_MS
) {
    @Volatile var active: Boolean = false
        private set
    private var startMs: Long = 0L
    private var lastLogMs: Long = 0L
    var elapsedSec: Int = 0
        private set

    fun start(nowMs: Long) {
        active = true
        startMs = nowMs
        lastLogMs = nowMs - logIntervalMs
        elapsedSec = 0
        Log.i(TAG, "START duration=${durationMs / 1000}s interval=${logIntervalMs / 1000}s")
    }

    fun stop(reason: String = "manual") {
        if (!active) return
        active = false
        Log.i(TAG, "STOP reason=$reason elapsed=${elapsedSec}s")
    }

    fun tick(nowMs: Long, snapshot: () -> PerfMetricsSnapshot) {
        if (!active) return
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        elapsedSec = (elapsed / 1000L).toInt()
        if (nowMs - lastLogMs >= logIntervalMs) {
            lastLogMs = nowMs
            val pm = snapshot()
            Log.i(
                TAG,
                "t=%ds mode=%s fps=%d/%d simHz=%d sim=%.2fms(%d) hud=%.2fms ren=%.2fms wait=%.2fms avg=%.2fms p95=%.2fms therm=%s(%d) mem=%.1fMB gc/m=%.1f dc=%d".format(
                    elapsedSec,
                    pm.activeQualityMode,
                    pm.fps,
                    pm.targetFps,
                    pm.simHz,
                    pm.simMs,
                    pm.simSteps,
                    pm.hudBuildMs,
                    pm.renderCpuMs,
                    pm.waitMs,
                    pm.frameAvgMs,
                    pm.frameP95Ms,
                    pm.thermalStatusLabel,
                    pm.thermalStatusCode,
                    pm.usedMemMb,
                    pm.gcPerMin,
                    pm.totalDrawCalls
                )
            )
        }
        if (elapsed >= durationMs) {
            stop("complete")
        }
    }

    companion object {
        const val TAG = "GameSoak"
        const val DURATION_MS = 10L * 60L * 1000L
        const val LOG_INTERVAL_MS = 10_000L
    }
}

/**
 * Android Dynamic Performance Framework (ADPF) wrapper (API 31+).
 * Creates a hint session for the GL thread and reports actual work duration every frame.
 * Every API call is guarded with try/catch for vendor/emulator safety.
 */
class AdpfHintHelper(context: Context) {
    private val appContext = context.applicationContext
    private var session: PerformanceHintManager.Session? = null
    private var currentTargetNs: Long = 0L
    private var disabledByError = false

    fun update(enabled: Boolean, targetFrameNs: Long, actualWorkNs: Long) {
        if (!enabled || disabledByError || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            if (!enabled) close()
            return
        }
        try {
            val safeTarget = targetFrameNs.coerceAtLeast(1_000_000L)
            var activeSession = session
            if (activeSession == null) {
                val mgr = appContext.getSystemService(Context.PERFORMANCE_HINT_SERVICE) as? PerformanceHintManager
                if (mgr == null) {
                    disabledByError = true
                    return
                }
                activeSession = mgr.createHintSession(intArrayOf(Process.myTid()), safeTarget)
                if (activeSession == null) {
                    disabledByError = true
                    return
                }
                session = activeSession
                currentTargetNs = safeTarget
            } else if (currentTargetNs != safeTarget) {
                activeSession.updateTargetWorkDuration(safeTarget)
                currentTargetNs = safeTarget
            }
            activeSession.reportActualWorkDuration(actualWorkNs.coerceAtLeast(1L))
        } catch (_: Throwable) {
            disabledByError = true
            close()
        }
    }

    fun close() {
        val s = session ?: return
        session = null
        currentTargetNs = 0L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                s.close()
            } catch (_: Throwable) {
                // Ignore close failures on vendor implementations
            }
        }
    }
}
