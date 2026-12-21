package com.example.gl

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import com.example.model.PerfMetricsSnapshot

/**
 * Zero-allocation OpenGL ES 2.0 frame & stage profiler:
 * - Rolling 120-frame window for avg and P95 frame times
 * - Per-stage CPU timing (`System.nanoTime()`)
 * - Per-stage draw calls & triangle counts
 * - Visible objects & active dynamic light counts
 * - ART GC count & allocation rate (KB/s)
 * - Compact Logcat summary every 2000 ms
 */
class PerfProfiler {
    companion object {
        const val STAGE_PREP = 0
        const val STAGE_SHADOW = 1
        const val STAGE_OPAQUE = 2
        const val STAGE_ACTORS = 3
        const val STAGE_TRANSPARENT = 4
        const val STAGE_FOG = 5
        const val STAGE_OVERLAYS = 6
        const val STAGE_COUNT = 7
        private const val WINDOW_FRAMES = 120
        private const val TAG = "GamePerf"
    }

    private val frameTimesMs = FloatArray(WINDOW_FRAMES)
    private val sortedScratch = FloatArray(WINDOW_FRAMES)
    private var frameWriteIdx = 0
    private var frameSampleCount = 0

    private val stageNs = LongArray(STAGE_COUNT)
    private val stageAvgMs = FloatArray(STAGE_COUNT)
    private val stageDrawCalls = IntArray(STAGE_COUNT)
    private val stageTris = IntArray(STAGE_COUNT)

    private var frameStartNs = 0L
    private var activeStage = -1
    private var activeStageStartNs = 0L

    var visibleObjects: Int = 0
    var activeDynamicLights: Int = 0
    var currentFps: Int = 60
        private set
    var avgFrameMs: Float = 16.6f
        private set
    var p95FrameMs: Float = 16.6f
        private set

    // Step A diagnostic breakdown (v1.2.10)
    var simMs: Float = 0f
    var simSteps: Int = 0
    var hudBuildMs: Float = 0f
    var renderCpuMs: Float = 0f
    var waitMs: Float = 0f
    var thermalStatusCode: Int = 0
    var thermalStatusLabel: String = "N/A"
    var usedMemMb: Float = 0f
    var gcPerMin: Float = 0f
    var targetFps: Int = 60
    var simHz: Int = 60
    var activeQualityMode: String = "max"
    var soakActive: Boolean = false
    var soakElapsedSec: Int = 0

    private var lastGcCount: Long = -1L
    private var lastAllocBytes: Long = -1L
    private var lastGcSampleMs: Long = 0L
    private var gcCountDeltaWindow: Int = 0
    private var allocRateKBPerSec: Float = 0f
    private var lastLogMs: Long = 0L

    fun beginFrame(nowMs: Long) {
        frameStartNs = System.nanoTime()
        activeStage = -1
        for (i in 0 until STAGE_COUNT) {
            stageNs[i] = 0L
            stageDrawCalls[i] = 0
            stageTris[i] = 0
        }
        visibleObjects = 0
        activeDynamicLights = 0
        sampleGcStatsIfDue(nowMs)
    }

    fun beginStage(stage: Int) {
        val nowNs = System.nanoTime()
        if (activeStage >= 0) {
            stageNs[activeStage] += (nowNs - activeStageStartNs).coerceAtLeast(0L)
        }
        activeStage = stage
        activeStageStartNs = nowNs
    }

    fun endCurrentStage() {
        if (activeStage >= 0) {
            val nowNs = System.nanoTime()
            stageNs[activeStage] += (nowNs - activeStageStartNs).coerceAtLeast(0L)
            activeStage = -1
        }
    }

    fun recordDraw(stage: Int, drawCalls: Int, triangles: Int) {
        val s = if (stage in 0 until STAGE_COUNT) stage else STAGE_OPAQUE
        stageDrawCalls[s] += drawCalls
        stageTris[s] += triangles
    }

    fun recordCurrentStageDraw(drawCalls: Int, triangles: Int) {
        val s = if (activeStage in 0 until STAGE_COUNT) activeStage else STAGE_OPAQUE
        stageDrawCalls[s] += drawCalls
        stageTris[s] += triangles
    }

    fun endFrame(nowMs: Long, logcatEnabled: Boolean = true) {
        endCurrentStage()
        val elapsedNs = (System.nanoTime() - frameStartNs).coerceAtLeast(1L)
        val ms = elapsedNs / 1_000_000f
        renderCpuMs = renderCpuMs * 0.86f + ms * 0.14f

        frameTimesMs[frameWriteIdx] = ms
        frameWriteIdx = (frameWriteIdx + 1) % WINDOW_FRAMES
        if (frameSampleCount < WINDOW_FRAMES) frameSampleCount++

        var sum = 0f
        for (i in 0 until frameSampleCount) {
            val v = frameTimesMs[i]
            sum += v
            sortedScratch[i] = v
        }
        avgFrameMs = if (frameSampleCount > 0) sum / frameSampleCount else ms
        // Zero-allocation insertion sort on small 120-float scratch array
        for (i in 1 until frameSampleCount) {
            val key = sortedScratch[i]
            var j = i - 1
            while (j >= 0 && sortedScratch[j] > key) {
                sortedScratch[j + 1] = sortedScratch[j]
                j--
            }
            sortedScratch[j + 1] = key
        }
        val p95Idx = ((frameSampleCount - 1) * 95 / 100).coerceIn(0, (frameSampleCount - 1).coerceAtLeast(0))
        p95FrameMs = if (frameSampleCount > 0) sortedScratch[p95Idx] else ms
        currentFps = if (avgFrameMs > 0.01f) (1000f / avgFrameMs).toInt().coerceIn(0, 240) else 60

        val alpha = 0.14f
        for (i in 0 until STAGE_COUNT) {
            val sampleMs = stageNs[i] / 1_000_000f
            stageAvgMs[i] = stageAvgMs[i] * (1f - alpha) + sampleMs * alpha
        }

        if (logcatEnabled) {
            if (lastLogMs == 0L) {
                lastLogMs = nowMs
            } else if (nowMs - lastLogMs >= 2000L) {
                lastLogMs = nowMs
                val totalDc = totalDrawCalls()
                val totalTri = totalTriangles()
                Log.i(
                    TAG,
                    "FPS=%d/%d simHz=%d avg=%.2fms p95=%.2fms sim=%.2f(%d) hud=%.2f ren=%.2f wait=%.2f therm=%s mem=%.1fMB gc/m=%.1f DC=%d Tri=%d Vis=%d L=%d GC+%d alloc=%.1fKB/s | prep=%.2f sh=%.2f(%d) opq=%.2f(%d) act=%.2f(%d) trn=%.2f(%d) fog=%.2f(%d) ovl=%.2f(%d)".format(
                        currentFps, targetFps, simHz, avgFrameMs, p95FrameMs, simMs, simSteps, hudBuildMs, renderCpuMs, waitMs,
                        thermalStatusLabel, usedMemMb, gcPerMin,
                        totalDc, totalTri, visibleObjects, activeDynamicLights,
                        gcCountDeltaWindow, allocRateKBPerSec,
                        stageAvgMs[STAGE_PREP],
                        stageAvgMs[STAGE_SHADOW], stageDrawCalls[STAGE_SHADOW],
                        stageAvgMs[STAGE_OPAQUE], stageDrawCalls[STAGE_OPAQUE],
                        stageAvgMs[STAGE_ACTORS], stageDrawCalls[STAGE_ACTORS],
                        stageAvgMs[STAGE_TRANSPARENT], stageDrawCalls[STAGE_TRANSPARENT],
                        stageAvgMs[STAGE_FOG], stageDrawCalls[STAGE_FOG],
                        stageAvgMs[STAGE_OVERLAYS], stageDrawCalls[STAGE_OVERLAYS]
                    )
                )
            }
        }
    }

    fun totalDrawCalls(): Int {
        var s = 0
        for (i in 0 until STAGE_COUNT) s += stageDrawCalls[i]
        return s
    }

    fun totalTriangles(): Int {
        var s = 0
        for (i in 0 until STAGE_COUNT) s += stageTris[i]
        return s
    }

    fun buildSnapshot(): PerfMetricsSnapshot = PerfMetricsSnapshot(
        fps = currentFps,
        frameAvgMs = avgFrameMs,
        frameP95Ms = p95FrameMs,
        prepMs = stageAvgMs[STAGE_PREP],
        shadowMs = stageAvgMs[STAGE_SHADOW],
        opaqueMs = stageAvgMs[STAGE_OPAQUE],
        actorsMs = stageAvgMs[STAGE_ACTORS],
        transparentMs = stageAvgMs[STAGE_TRANSPARENT],
        fogMs = stageAvgMs[STAGE_FOG],
        overlaysMs = stageAvgMs[STAGE_OVERLAYS],
        shadowDrawCalls = stageDrawCalls[STAGE_SHADOW],
        shadowTris = stageTris[STAGE_SHADOW],
        opaqueDrawCalls = stageDrawCalls[STAGE_OPAQUE],
        opaqueTris = stageTris[STAGE_OPAQUE],
        actorsDrawCalls = stageDrawCalls[STAGE_ACTORS],
        actorsTris = stageTris[STAGE_ACTORS],
        transparentDrawCalls = stageDrawCalls[STAGE_TRANSPARENT],
        transparentTris = stageTris[STAGE_TRANSPARENT],
        fogDrawCalls = stageDrawCalls[STAGE_FOG],
        fogTris = stageTris[STAGE_FOG],
        overlaysDrawCalls = stageDrawCalls[STAGE_OVERLAYS],
        overlaysTris = stageTris[STAGE_OVERLAYS],
        totalDrawCalls = totalDrawCalls(),
        totalTriangles = totalTriangles(),
        visibleObjects = visibleObjects,
        activeDynamicLights = activeDynamicLights,
        gcCountDelta = gcCountDeltaWindow,
        allocRateKBPerSec = allocRateKBPerSec,
        simMs = simMs,
        simSteps = simSteps,
        hudBuildMs = hudBuildMs,
        renderCpuMs = renderCpuMs,
        waitMs = waitMs,
        thermalStatusCode = thermalStatusCode,
        thermalStatusLabel = thermalStatusLabel,
        usedMemMb = usedMemMb,
        gcPerMin = gcPerMin,
        targetFps = targetFps,
        simHz = simHz,
        activeQualityMode = activeQualityMode,
        soakActive = soakActive,
        soakElapsedSec = soakElapsedSec
    )

    private fun sampleGcStatsIfDue(nowMs: Long) {
        if (lastGcSampleMs == 0L) {
            lastGcSampleMs = nowMs
            lastGcCount = readRuntimeStatLong("art.gc.gc-count")
            lastAllocBytes = readRuntimeStatLong("art.gc.bytes-allocated")
            return
        }
        val dtMs = nowMs - lastGcSampleMs
        if (dtMs < 1000L) return
        val curGc = readRuntimeStatLong("art.gc.gc-count")
        val curAlloc = readRuntimeStatLong("art.gc.bytes-allocated")
        if (lastGcCount >= 0L && curGc >= lastGcCount) {
            gcCountDeltaWindow = (curGc - lastGcCount).toInt()
        }
        if (lastAllocBytes >= 0L && curAlloc >= lastAllocBytes && dtMs > 0L) {
            val bytesPerSec = (curAlloc - lastAllocBytes).toFloat() / (dtMs / 1000f)
            allocRateKBPerSec = bytesPerSec / 1024f
        }
        lastGcCount = curGc
        lastAllocBytes = curAlloc
        lastGcSampleMs = nowMs
    }

    private fun readRuntimeStatLong(key: String): Long = try {
        Debug.getRuntimeStat(key)?.toLongOrNull() ?: -1L
    } catch (_: Throwable) {
        -1L
    }
}
