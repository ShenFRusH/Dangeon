package com.example.game

/**
 * User-selectable rendering & pacing quality preset (persisted in DevTuningRepository).
 */
enum class QualityMode(val storageKey: String) {
    MAX("max"),
    ECO("eco"),
    AUTO("auto");

    companion object {
        fun fromStorageKey(key: String?): QualityMode =
            entries.firstOrNull { it.storageKey == key } ?: MAX
    }
}

/**
 * Preferred MSAA sample count passed to MsaaEglConfigChooser when launching the GL surface.
 */
enum class MsaaMode(val samples: Int) {
    OFF(0),
    X2(2),
    X4(4);

    companion object {
        fun fromSamples(samples: Int): MsaaMode =
            entries.firstOrNull { it.samples == samples } ?: X4
    }
}

/**
 * Effective runtime parameters derived from the active [QualityMode] and thermal state.
 */
data class EffectiveQualityProfile(
    val activeMode: QualityMode,
    val targetFps: Int,
    val msaaSamples: Int,
    val renderScale: Float,
    val shadowEveryOtherFrame: Boolean,
    val fogSingleLayer: Boolean
) {
    companion object {
        val MAX = EffectiveQualityProfile(
            activeMode = QualityMode.MAX,
            targetFps = 60,
            msaaSamples = 4,
            renderScale = 1.0f,
            shadowEveryOtherFrame = false,
            fogSingleLayer = false
        )

        val ECO = EffectiveQualityProfile(
            activeMode = QualityMode.ECO,
            targetFps = 30,
            msaaSamples = 0,
            renderScale = 0.75f,
            shadowEveryOtherFrame = true,
            fogSingleLayer = true
        )

        fun forMode(mode: QualityMode): EffectiveQualityProfile = when (mode) {
            QualityMode.ECO -> ECO
            QualityMode.MAX, QualityMode.AUTO -> MAX
        }
    }
}

/**
 * Fixed-timestep accumulator running simulation at [simHz] (default 60 Hz).
 * Executes up to [maxStepsPerFrame] steps per render frame and discards excess accumulated time
 * so game speed stays independent of FPS without spiraling on slow frames.
 */
class FixedTimestepAccumulator(
    val simHz: Int = Level1Config.SIM_HZ,
    val maxStepsPerFrame: Int = Level1Config.MAX_SIM_STEPS_PER_FRAME
) {
    val fixedDt: Float = 1f / simHz.coerceAtLeast(1)
    private var accumulatorSec: Float = 0f

    fun reset() {
        accumulatorSec = 0f
    }

    /**
     * Advances the accumulator by [frameDeltaSec] and returns how many fixed steps to execute.
     * Any remainder beyond [maxStepsPerFrame] * [fixedDt] is discarded.
     */
    fun consumeSteps(frameDeltaSec: Float): Int {
        val clampedDt = frameDeltaSec.coerceIn(0f, 0.25f)
        accumulatorSec += clampedDt
        var steps = 0
        while (accumulatorSec + 1e-6f >= fixedDt && steps < maxStepsPerFrame) {
            accumulatorSec -= fixedDt
            steps++
        }
        if (steps == maxStepsPerFrame && accumulatorSec >= fixedDt) {
            accumulatorSec = 0f
        }
        return steps
    }

    /** Leftover fractional time in seconds (0..fixedDt). */
    fun remainderSec(): Float = accumulatorSec
}

/**
 * Pure state machine implementing the «Авто» quality mode hysteresis:
 * - Starts at MAX.
 * - Immediately switches to ECO when thermal status >= THERMAL_STATUS_MODERATE (2)
 *   OR power-save mode is active.
 * - Switches back to MAX only after remaining continuously at thermal status <= THERMAL_STATUS_LIGHT (1)
 *   and power-save off for [recoveryHoldMs] (60 seconds).
 */
class ThermalQualityController(
    private val recoveryHoldMs: Long = RECOVERY_HOLD_MS
) {
    companion object {
        const val THERMAL_STATUS_NONE = 0
        const val THERMAL_STATUS_LIGHT = 1
        const val THERMAL_STATUS_MODERATE = 2
        const val RECOVERY_HOLD_MS = 60_000L
    }

    private var autoEcoActive: Boolean = false
    private var coolSinceMs: Long = -1L

    fun reset() {
        autoEcoActive = false
        coolSinceMs = -1L
    }

    fun isAutoEcoActive(): Boolean = autoEcoActive

    fun resolve(
        requestedMode: QualityMode,
        thermalStatusCode: Int,
        isPowerSaveMode: Boolean,
        nowMs: Long
    ): EffectiveQualityProfile {
        return when (requestedMode) {
            QualityMode.MAX -> {
                reset()
                EffectiveQualityProfile.MAX
            }
            QualityMode.ECO -> {
                reset()
                EffectiveQualityProfile.ECO
            }
            QualityMode.AUTO -> {
                val shouldThrottle = thermalStatusCode >= THERMAL_STATUS_MODERATE || isPowerSaveMode
                val isCool = thermalStatusCode <= THERMAL_STATUS_LIGHT && !isPowerSaveMode
                if (shouldThrottle) {
                    autoEcoActive = true
                    coolSinceMs = -1L
                } else if (autoEcoActive && isCool) {
                    if (coolSinceMs < 0L) {
                        coolSinceMs = nowMs
                    } else if (nowMs - coolSinceMs >= recoveryHoldMs) {
                        autoEcoActive = false
                        coolSinceMs = -1L
                    }
                } else if (autoEcoActive) {
                    coolSinceMs = -1L
                }
                if (autoEcoActive) EffectiveQualityProfile.ECO else EffectiveQualityProfile.MAX
            }
        }
    }
}
