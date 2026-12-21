package com.example.game

import com.example.model.ArmorClass
import com.example.model.AudioEvent
import com.example.model.GearItem
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Pure audio-event buffering and ambience helper extracted from [DungeonSimulation].
 *
 * Contract:
 * - Accepts explicit inputs (gear, braziers, listener) and never reads simulation fields directly.
 * - Thread-safety: NOT thread-safe on its own; callers invoke buffering under the simulation step
 *   owner and dispatch flushed events via [flushTo] without holding locks whenever possible.
 */
class AudioDispatcher {
    internal val eventQueue = ArrayList<AudioEvent>(8)
    internal val scaledQueue = ArrayList<Pair<AudioEvent, Float>>(8)

    var torchCrackleTimer: Float = 0.7f
    var currentTorchLoopGain: Float = 0f
    var windAmbientTimer: Float = 2.5f
    var ambientEmberTimer: Float = 0.12f

    fun reset() {
        eventQueue.clear()
        scaledQueue.clear()
        torchCrackleTimer = 0.7f
        currentTorchLoopGain = 0f
        windAmbientTimer = 2.5f
        ambientEmberTimer = 0.12f
    }

    fun enqueue(event: AudioEvent) {
        eventQueue.add(event)
    }

    fun enqueueScaled(event: AudioEvent, gainScale: Float) {
        scaledQueue.add(event to gainScale)
    }

    /**
     * Appends armor movement jingle events based on equipped armor, helm, and offhand weight.
     */
    fun emitArmorJingles(
        equippedArmor: GearItem?,
        equippedHelm: GearItem?,
        equippedOffhand: GearItem?,
        intensity: Float
    ) {
        var lightGain = 0f
        var chainGain = 0f
        var plateGain = 0f
        equippedArmor?.armorClass?.let { cls ->
            when (cls) {
                ArmorClass.LIGHT -> lightGain += 0.58f
                ArmorClass.MEDIUM -> chainGain += 0.68f
                ArmorClass.HEAVY -> plateGain += 0.78f
            }
        }
        equippedHelm?.armorClass?.let { cls ->
            when (cls) {
                ArmorClass.LIGHT -> lightGain += 0.20f
                ArmorClass.MEDIUM -> chainGain += 0.24f
                ArmorClass.HEAVY -> plateGain += 0.30f
            }
        }
        if (equippedOffhand != null) {
            lightGain += 0.16f
            val id = equippedOffhand.id
            if (id.contains("kite", ignoreCase = true) ||
                id.contains("heater", ignoreCase = true) ||
                id.contains("tower", ignoreCase = true)
            ) {
                plateGain += 0.22f
            }
        }
        if (lightGain > 0.01f) scaledQueue.add(AudioEvent.ARMOR_JINGLE_LIGHT to (lightGain * intensity).coerceIn(0.15f, 1.0f))
        if (chainGain > 0.01f) scaledQueue.add(AudioEvent.ARMOR_JINGLE_CHAIN to (chainGain * intensity).coerceIn(0.15f, 1.0f))
        if (plateGain > 0.01f) scaledQueue.add(AudioEvent.ARMOR_JINGLE_PLATE to (plateGain * intensity).coerceIn(0.15f, 1.0f))
    }

    /**
     * Computes smooth distance-attenuated looping torch gain (0.0..0.85) from active hero torch
     * and lit braziers.
     */
    fun computeTorchLoopGain(
        heroX: Float,
        heroZ: Float,
        heroTorchActive: Boolean,
        braziers: List<BrazierLight>
    ): Float {
        var nearestDist = if (heroTorchActive) 0f else Float.MAX_VALUE
        for (i in braziers.indices) {
            val b = braziers[i]
            if (!b.lit) continue
            val d = hypot(b.x - heroX, b.z - heroZ)
            if (d < nearestDist) nearestDist = d
        }
        return if (nearestDist < 9.5f) {
            val falloff = (1f - nearestDist / 9.5f).coerceIn(0f, 1f)
            (falloff * sqrt(falloff) * 0.85f).coerceIn(0f, 0.85f)
        } else {
            0f
        }
    }

    /**
     * Dispatches all queued events to [listener] and clears internal buffers.
     */
    fun flushTo(listener: DungeonSimulation.Listener?) {
        if (listener == null) {
            eventQueue.clear()
            scaledQueue.clear()
            return
        }
        for (i in eventQueue.indices) {
            listener.onAudio(eventQueue[i])
        }
        eventQueue.clear()
        for (i in scaledQueue.indices) {
            val pair = scaledQueue[i]
            listener.onAudioScaled(pair.first, pair.second)
        }
        scaledQueue.clear()
    }

    companion object {
        /**
         * Aligns swing audio peak with blade contact window.
         */
        fun computeSwingAudioDelay(
            dur: Float,
            delayFrac: Float,
            contactFrac: Float,
            swingAudio: AudioEvent
        ): Float {
            val peakOffset = when (swingAudio) {
                AudioEvent.SWING_SWORD, AudioEvent.SLASH -> 0.082f
                AudioEvent.SWING_SABER -> 0.071f
                AudioEvent.SWING_THRUST -> 0.023f
                AudioEvent.SWING_AXE -> 0.135f
                AudioEvent.SWING_MACE -> 0.131f
                AudioEvent.SWING_HALBERD -> 0.143f
                else -> 0.06f
            }
            val minDelay = (dur * delayFrac * 0.58f).coerceAtLeast(0f)
            val maxDelay = (dur * contactFrac).coerceAtLeast(minDelay)
            return (maxDelay - peakOffset).coerceIn(minDelay, maxDelay)
        }
    }
}
