package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import com.example.R
import com.example.model.AudioEvent
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Procedural dark-medieval sound effects engine (SFX only — no music or ambient loops).
 * Synthesizes 32 kHz mono 16-bit WAV clips on a background daemon thread into a versioned
 * cache directory and reuses cached files on subsequent launches.
 */
class SoundSynth(context: Context) {
    private val sampleRate = 32000
    private val invSr = 1.0 / sampleRate.toDouble()
    private val appContext = context.applicationContext
    private val appCacheDir = context.cacheDir

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(16)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundVariants = ConcurrentHashMap<AudioEvent, IntArray>()
    private val lastVariantIdx = ConcurrentHashMap<AudioEvent, Int>()
    private val loadedIds = ConcurrentHashMap<Int, Boolean>()

    private val torchLock = Any()
    private var torchPlayer: MediaPlayer? = null
    private var lastTorchGain = 0f

    @Volatile
    private var released: Boolean = false

    @Volatile
    var enabled: Boolean = true

    @Volatile
    var volume: Float = 0.85f

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (!released && status == 0) {
                loadedIds[sampleId] = true
            }
        }

        Thread({
            if (released) return@Thread
            try {
                // Remove legacy cache directories to keep storage clean.
                for (oldName in listOf("iron_vow_sfx", "iron_vow_sfx_v2", "iron_vow_sfx_v3", "iron_vow_sfx_v4", "iron_vow_sfx_v5")) {
                    val legacyDir = File(appCacheDir, oldName)
                    if (legacyDir.exists()) legacyDir.deleteRecursively()
                }
                val dir = File(appCacheDir, CACHE_DIR_NAME).apply { mkdirs() }
                for (event in AudioEvent.entries) {
                    if (released) break
                    if (event == AudioEvent.TORCH_CRACKLE) continue
                    val count = variantCount(event)
                    val ids = IntArray(count)
                    var anyLoaded = false
                    for (variant in 0 until count) {
                        if (released) break
                        val suffix = if (count == 1) "" else "_$variant"
                        val file = File(dir, "${event.name.lowercase()}$suffix.wav")
                        if (!file.exists() || file.length() <= 44L) {
                            val pcm = synthesize(event, variant)
                            if (released) break
                            writeWav(file, pcm)
                        }
                        if (released) break
                        val id = soundPool.load(file.absolutePath, 1)
                        ids[variant] = id
                        if (id != 0) anyLoaded = true
                    }
                    if (!released && anyLoaded) {
                        soundVariants[event] = ids
                    }
                }
            } catch (_: Exception) {
                // Stay silently resilient if cache or decoder is unavailable.
            }
        }, "iron-vow-sfx-loader").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
            start()
        }
    }

    fun play(event: AudioEvent, pitchJitter: Float = 0.06f, gainScale: Float = 1f) {
        if (released || !enabled || volume <= 0.01f || gainScale <= 0.01f) return
        val ids = soundVariants[event] ?: return
        val id = pickLoadedVariant(event, ids)
        if (id == 0) return
        val effJitter = if (pitchJitter == 0.06f) defaultPitchJitter(event) else pitchJitter
        val jitter = if (effJitter > 0f) (Random.nextFloat() * 2f - 1f) * effJitter else 0f
        val rate = (1f + jitter).coerceIn(0.65f, 1.45f)
        val gain = (volume * eventGain(event) * gainScale).coerceIn(0f, 1f)
        if (gain <= 0.005f) return
        try {
            soundPool.play(id, gain, gain, eventPriority(event), 0, rate)
        } catch (_: Exception) {
            // Ignore races against release().
        }
    }

    private fun pickLoadedVariant(event: AudioEvent, ids: IntArray): Int {
        if (ids.size == 1) {
            val id = ids[0]
            return if (id != 0 && loadedIds[id] == true) id else 0
        }
        val prev = lastVariantIdx[event] ?: -1
        val start = Random.nextInt(ids.size)
        var fallback = 0
        var fallbackIdx = -1
        for (offset in ids.indices) {
            val idx = (start + offset) % ids.size
            val id = ids[idx]
            if (id != 0 && loadedIds[id] == true) {
                if (idx != prev) {
                    lastVariantIdx[event] = idx
                    return id
                }
                fallback = id
                fallbackIdx = idx
            }
        }
        if (fallback != 0) lastVariantIdx[event] = fallbackIdx
        return fallback
    }

    private fun variantCount(event: AudioEvent): Int = when (event) {
        AudioEvent.TORCH_CRACKLE,
        AudioEvent.ARMOR_JINGLE_LIGHT,
        AudioEvent.ARMOR_JINGLE_CHAIN,
        AudioEvent.ARMOR_JINGLE_PLATE -> 3
        else -> 1
    }

    private fun defaultPitchJitter(event: AudioEvent): Float = when (event) {
        AudioEvent.TORCH_CRACKLE -> 0.11f
        AudioEvent.ARMOR_JINGLE_LIGHT,
        AudioEvent.ARMOR_JINGLE_CHAIN,
        AudioEvent.ARMOR_JINGLE_PLATE -> 0.09f
        else -> 0.06f
    }

    fun updateTorchLoop(distanceGain: Float) {
        if (released) return
        val effective = if (enabled) (distanceGain * volume).coerceIn(0f, 1f) else 0f
        synchronized(torchLock) {
            if (released) return
            if (effective <= 0.01f) {
                lastTorchGain = 0f
                val mp = torchPlayer ?: return
                try {
                    if (mp.isPlaying) mp.pause()
                } catch (_: Exception) {
                    // Ignore state race.
                }
                return
            }
            val mp = torchPlayer ?: try {
                MediaPlayer.create(appContext, R.raw.torch_fire_loop)?.apply {
                    isLooping = true
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                }.also { torchPlayer = it }
            } catch (_: Exception) {
                null
            } ?: return
            try {
                if (kotlin.math.abs(effective - lastTorchGain) >= 0.015f || !mp.isPlaying) {
                    mp.setVolume(effective, effective)
                    lastTorchGain = effective
                }
                if (!mp.isPlaying) mp.start()
            } catch (_: Exception) {
                // Ignore transient MediaPlayer state errors.
            }
        }
    }

    fun pauseTorchLoop() {
        synchronized(torchLock) {
            lastTorchGain = 0f
            val mp = torchPlayer ?: return
            try {
                if (mp.isPlaying) mp.pause()
            } catch (_: Exception) {
                // Ignore state race.
            }
        }
    }

    fun release() {
        released = true
        soundVariants.clear()
        lastVariantIdx.clear()
        loadedIds.clear()
        synchronized(torchLock) {
            val mp = torchPlayer
            torchPlayer = null
            lastTorchGain = 0f
            try {
                mp?.stop()
            } catch (_: Exception) {
                // Ignore if never started.
            }
            try {
                mp?.release()
            } catch (_: Exception) {
                // Ignore already-released player.
            }
        }
        try {
            soundPool.release()
        } catch (_: Exception) {
            // Ignore already-released pool.
        }
    }

    private fun eventGain(event: AudioEvent): Float = when (event) {
        AudioEvent.STEP_BARE -> 0.44f
        AudioEvent.STEP_LIGHT -> 0.50f
        AudioEvent.STEP_MEDIUM -> 0.58f
        AudioEvent.STEP_HEAVY -> 0.66f
        AudioEvent.ARMOR_JINGLE_LIGHT -> 0.26f
        AudioEvent.ARMOR_JINGLE_CHAIN -> 0.32f
        AudioEvent.ARMOR_JINGLE_PLATE -> 0.38f
        AudioEvent.TORCH_CRACKLE -> 0.28f
        AudioEvent.STAMINA_EMPTY -> 0.46f
        AudioEvent.DASH -> 0.58f
        AudioEvent.SWING_SWORD, AudioEvent.SWING_THRUST, AudioEvent.SWING_SABER -> 0.64f
        AudioEvent.SLASH -> 0.64f
        AudioEvent.SWING_AXE, AudioEvent.SWING_MACE, AudioEvent.SWING_HALBERD -> 0.78f
        AudioEvent.FLASK, AudioEvent.FLASK_OPEN, AudioEvent.FLASK_GULP -> 0.70f
        AudioEvent.FLASK_EXHALE -> 0.54f
        AudioEvent.COIN -> 0.58f
        AudioEvent.PICKUP_IRON -> 0.64f
        AudioEvent.PICKUP_SUPPLY -> 0.60f
        AudioEvent.LOOT_GEAR -> 0.70f
        AudioEvent.HIT_ARMOR -> 0.84f
        AudioEvent.HIT_FLESH, AudioEvent.HIT_SWORD, AudioEvent.HIT_SABER -> 0.92f
        AudioEvent.HIT_AXE, AudioEvent.HIT_MACE, AudioEvent.HIT_HALBERD -> 0.98f
        AudioEvent.CRATE_BREAK, AudioEvent.BARREL_BREAK -> 0.92f
        AudioEvent.HIT_CRIT, AudioEvent.SHIELD_BASH, AudioEvent.BOSS_SLAM -> 1.0f
        AudioEvent.PLAYER_HURT, AudioEvent.ENEMY_DIE -> 0.92f
        AudioEvent.WHIRLWIND, AudioEvent.CROSSBOW, AudioEvent.WAR_CRY -> 0.88f
        AudioEvent.ANVIL -> 0.82f
        AudioEvent.HIT_METAL_ENV -> 0.80f
        AudioEvent.HIT_STONE -> 0.80f
        AudioEvent.HIT_WOOD_ENV -> 0.78f
        AudioEvent.STAIRS -> 0.80f
        AudioEvent.LEVEL_UP -> 0.82f
        AudioEvent.WIND_AMBIENT -> 0.34f
        AudioEvent.STEP_MUD_LEAVES -> 0.56f
        AudioEvent.HOUND_BARK -> 0.78f
        AudioEvent.HOUND_LEAP -> 0.70f
        AudioEvent.SHOVEL_HIT -> 0.86f
        AudioEvent.GATE_BREAK -> 0.98f
        AudioEvent.CHEST_OPEN -> 0.82f
        AudioEvent.TORCH_EQUIP -> 0.68f
    }

    private fun eventPriority(event: AudioEvent): Int = when (event) {
        AudioEvent.STEP_BARE, AudioEvent.STEP_LIGHT, AudioEvent.STEP_MEDIUM, AudioEvent.STEP_HEAVY,
        AudioEvent.STEP_MUD_LEAVES, AudioEvent.WIND_AMBIENT,
        AudioEvent.ARMOR_JINGLE_LIGHT, AudioEvent.ARMOR_JINGLE_CHAIN, AudioEvent.ARMOR_JINGLE_PLATE,
        AudioEvent.TORCH_CRACKLE -> 0
        AudioEvent.HIT_CRIT, AudioEvent.PLAYER_HURT, AudioEvent.BOSS_SLAM, AudioEvent.SHIELD_BASH,
        AudioEvent.GATE_BREAK -> 2
        else -> 1
    }

    private fun synthesize(event: AudioEvent, variant: Int = 0): ShortArray {
        val rng = Random(event.ordinal * 7919 + variant * 104729 + 421)
        val buf = when (event) {
            // --- Heavy muffled footsteps on damp dungeon flagstone ---
            AudioEvent.STEP_BARE -> synthStepBare(rng)
            AudioEvent.STEP_LIGHT -> synthStepLight(rng)
            AudioEvent.STEP_MEDIUM -> synthStepMedium(rng)
            AudioEvent.STEP_HEAVY -> synthStepHeavy(rng)
            AudioEvent.ARMOR_JINGLE_LIGHT -> synthArmorJingleLight(rng)
            AudioEvent.ARMOR_JINGLE_CHAIN -> synthArmorJingleChain(rng)
            AudioEvent.ARMOR_JINGLE_PLATE -> synthArmorJinglePlate(rng)

            // --- Weapon swings ---
            AudioEvent.SLASH -> synthSwingSword(rng, 0.20f, 0.96)
            AudioEvent.SWING_SWORD -> synthSwingSword(rng, 0.19f, 1.02)
            AudioEvent.SWING_THRUST -> synthSwingThrust(rng)
            AudioEvent.SWING_SABER -> synthSwingSaber(rng)
            AudioEvent.SWING_AXE -> synthSwingHeavy(rng, 0.30f, lowPeak = 440.0, grit = 0.30, subFreq = 92.0)
            AudioEvent.SWING_MACE -> synthSwingHeavy(rng, 0.29f, lowPeak = 310.0, grit = 0.14, subFreq = 76.0)
            AudioEvent.SWING_HALBERD -> synthSwingHalberd(rng)

            // --- Deep weighty weapon impacts & armor ---
            AudioEvent.HIT_FLESH -> synthHitFlesh(rng)
            AudioEvent.HIT_SWORD -> synthHitBlade(rng, sliceFreq = 1980.0, ringFreq = 1320.0, dur = 0.22f, weight = 0.98)
            AudioEvent.HIT_SABER -> synthHitBlade(rng, sliceFreq = 2550.0, ringFreq = 1680.0, dur = 0.19f, weight = 0.84)
            AudioEvent.HIT_AXE -> synthHitAxe(rng)
            AudioEvent.HIT_MACE -> synthHitMace(rng)
            AudioEvent.HIT_HALBERD -> synthHitHalberd(rng)
            AudioEvent.HIT_ARMOR -> synthHitArmor(rng)
            AudioEvent.HIT_CRIT -> synthHitCrit(rng)

            // --- Destructible props & environment ---
            AudioEvent.CRATE_BREAK -> synthCrateBreak(rng)
            AudioEvent.BARREL_BREAK -> synthBarrelBreak(rng)
            AudioEvent.HIT_STONE -> synthHitStone(rng)
            AudioEvent.HIT_METAL_ENV -> synthHitMetalEnv(rng)
            AudioEvent.HIT_WOOD_ENV -> synthHitWoodEnv(rng)
            AudioEvent.TORCH_CRACKLE -> synthTorchCrackle(rng)

            // --- Healing flask & exhaustion ---
            AudioEvent.FLASK -> synthFlaskGulp(rng, 0.92)
            AudioEvent.FLASK_OPEN -> synthFlaskOpen(rng)
            AudioEvent.FLASK_GULP -> synthFlaskGulp(rng, 0.94)
            AudioEvent.FLASK_EXHALE -> synthFlaskExhale(rng)
            AudioEvent.STAMINA_EMPTY -> synthStaminaEmpty(rng)

            // --- Combat skills & movement ---
            AudioEvent.SHIELD_BASH -> synthShieldBash(rng)
            AudioEvent.WHIRLWIND -> synthWhirlwind(rng)
            AudioEvent.CROSSBOW -> synthCrossbow(rng)
            AudioEvent.WAR_CRY -> synthWarCry(rng)
            AudioEvent.DASH -> synthDash(rng)
            AudioEvent.PLAYER_HURT -> synthPlayerHurt(rng)
            AudioEvent.ENEMY_DIE -> synthEnemyDie(rng)
            AudioEvent.BOSS_SLAM -> synthBossSlam(rng)

            // --- Grim grounded pickups & world interactions ---
            AudioEvent.COIN -> synthCoin(rng)
            AudioEvent.PICKUP_IRON -> synthPickupIron(rng)
            AudioEvent.PICKUP_SUPPLY -> synthPickupSupply(rng)
            AudioEvent.LOOT_GEAR -> synthLootGear(rng)
            AudioEvent.LEVEL_UP -> synthLevelUp(rng)
            AudioEvent.ANVIL -> synthAnvil(rng)
            AudioEvent.STAIRS -> synthStairs(rng)
            AudioEvent.WIND_AMBIENT -> synthWindAmbient(rng)
            AudioEvent.STEP_MUD_LEAVES -> synthStepMudLeaves(rng)
            AudioEvent.HOUND_BARK -> synthHoundBark(rng)
            AudioEvent.HOUND_LEAP -> synthHoundLeap(rng)
            AudioEvent.SHOVEL_HIT -> synthShovelHit(rng)
            AudioEvent.GATE_BREAK -> synthGateBreak(rng)
            AudioEvent.CHEST_OPEN -> synthChestOpen(rng)
            AudioEvent.TORCH_EQUIP -> synthTorchEquip(rng)
        }
        return finalizePcm(buf)
    }

    // =========================================================================
    // Heavy Muffled Footsteps & Modular Armor Jingles
    // =========================================================================

    private fun synthStepBare(rng: Random): DoubleArray {
        val out = alloc(0.18f)
        val osc = PhaseOsc()
        val thudLp = Biquad().setLP(sampleRate, 340.0, 0.85)
        val slapBp = Biquad().setBP(sampleRate, 620.0, 1.3)
        for (i in out.indices) {
            val t = i * invSr
            val sub = osc.sin(74.0 * exp(-t * 20.0) + 36.0) * exp(-t * 26.0) * 0.92
            val n = rng.white()
            val body = thudLp.process(n) * exp(-t * 34.0) * 0.56
            val slap = slapBp.process(n) * exp(-abs(t - 0.015) * 95.0) * 0.28
            out[i] = sub + body + slap
        }
        applyStoneRoom(out, mix = 0.16)
        return out
    }

    private fun synthStepLight(rng: Random): DoubleArray {
        val out = alloc(0.21f)
        val osc = PhaseOsc()
        val subLp = Biquad().setLP(sampleRate, 280.0, 0.9)
        val soleBp = Biquad().setBP(sampleRate, 460.0, 1.45)
        val tapBp = Biquad().setBP(sampleRate, 1080.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val heel = osc.sin(88.0 * exp(-t * 18.0) + 40.0) * exp(-t * 24.0) * 1.05
            val weight = subLp.process(n) * exp(-t * 30.0) * 0.65
            val sole = soleBp.process(n) * exp(-t * 38.0) * 0.62
            val toe = tapBp.process(n) * exp(-abs(t - 0.036) * 85.0) * 0.24
            out[i] = heel + weight + sole + toe
        }
        applyStoneRoom(out, mix = 0.18)
        return out
    }

    private fun synthStepMedium(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val osc = PhaseOsc()
        val subLp = Biquad().setLP(sampleRate, 250.0, 0.95)
        val soleBp = Biquad().setBP(sampleRate, 390.0, 1.4)
        val gritBp = Biquad().setBP(sampleRate, 920.0, 1.7)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val heel = osc.sin(84.0 * exp(-t * 17.0) + 34.0) * exp(-t * 20.0) * 1.18
            val weight = subLp.process(n) * exp(-t * 25.0) * 0.72
            val sole = soleBp.process(n) * exp(-t * 32.0) * 0.64
            val grit = gritBp.process(n) * exp(-abs(t - 0.028) * 70.0) * 0.26
            out[i] = heel + weight + sole + grit
        }
        applyStoneRoom(out, mix = 0.22)
        return out
    }

    private fun synthStepHeavy(rng: Random): DoubleArray {
        val out = alloc(0.29f)
        val osc = PhaseOsc()
        val osc2 = PhaseOsc()
        val subLp = Biquad().setLP(sampleRate, 210.0, 1.0)
        val stoneBp = Biquad().setBP(sampleRate, 520.0, 1.45)
        val gritBp = Biquad().setBP(sampleRate, 1340.0, 1.55)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val sub = osc.sin(76.0 * exp(-t * 16.0) + 29.0) * exp(-t * 17.0) * 1.35
            val cavity = osc2.sin(148.0 * exp(-t * 24.0) + 58.0) * exp(-t * 28.0) * 0.44
            val weight = subLp.process(n) * exp(-t * 22.0) * 0.80
            val clack = stoneBp.process(n) * exp(-t * 38.0) * 0.56
            val grit = gritBp.process(n) * exp(-abs(t - 0.036) * 58.0) * 0.28
            out[i] = sub + cavity + weight + clack + grit
        }
        // Heavy iron-shod sabaton contact on stone (tight damped iron clack, never ringing)
        addDampedPlateKnock(out, 0.002f, 0.024f, 460.0, 0.28, rng)
        applyStoneRoom(out, mix = 0.26)
        return out
    }

    private fun synthArmorJingleLight(rng: Random): DoubleArray {
        // Supple oiled leather & quilted gambeson shifting right after heel strike (no ringing metal)
        val out = alloc(0.25f)
        val lead = 0.018
        val clothBp = Biquad().setBP(sampleRate, 780.0 + rng.nextDouble() * 260.0, 1.15)
        val highClothBp = Biquad().setBP(sampleRate, 1650.0 + rng.nextDouble() * 320.0, 1.4)
        val creakBp = Biquad()
        val creakBase = 270.0 + rng.nextDouble() * 75.0
        var smooth = 0.0
        for (i in out.indices) {
            val t = i * invSr - lead
            if (t <= 0.0) continue
            val u = (t / 0.22).coerceIn(0.0, 1.0)
            val n = rng.white()
            smooth = smooth * 0.72 + n * 0.28
            // Soft double-phase stride rustle (initial flex + settling rub)
            val primary = exp(-t * 20.0) * (t / 0.018).coerceAtMost(1.0)
            val secondary = exp(-abs(t - 0.105) * 28.0) * 0.58
            val env = primary + secondary
            val sweep = sin(PI * u.pow(0.75))
            if (i and 15 == 0) creakBp.setBP(sampleRate, creakBase + 190.0 * sweep, 3.4)
            val creak = creakBp.process(smooth) * (0.45 + 0.55 * sweep) * 0.62
            val cloth = clothBp.process(n) * 0.52 + highClothBp.process(n) * 0.16
            out[i] = (creak + cloth) * env
        }
        // 1-2 tiny muffled brass strap/buckle ticks
        addDampedContact(out, 0.036f + rng.nextFloat() * 0.022f, 0.009f, 2250.0 + rng.nextDouble() * 650.0, 3.6, 0.20, rng)
        if (rng.nextFloat() < 0.65f) {
            addDampedContact(out, 0.112f + rng.nextFloat() * 0.028f, 0.008f, 2500.0 + rng.nextDouble() * 700.0, 3.8, 0.13, rng)
        }
        return out
    }

    private fun synthArmorJingleChain(rng: Random): DoubleArray {
        // Riveted mail/scale over padded gambeson: dense dry metallic whisper/rustle (zero sleigh bells)
        val out = alloc(0.27f)
        val lead = 0.016
        val padBp = Biquad().setBP(sampleRate, 460.0 + rng.nextDouble() * 140.0, 1.1)
        val gritBp = Biquad().setBP(sampleRate, 2150.0 + rng.nextDouble() * 380.0, 1.5)
        for (i in out.indices) {
            val t = i * invSr - lead
            if (t <= 0.0) continue
            val n = rng.white()
            val p1 = exp(-t * 22.0) * (t / 0.014).coerceAtMost(1.0)
            val p2 = exp(-abs(t - 0.112) * 26.0) * 0.56
            val env = p1 + p2
            out[i] = (padBp.process(n) * 0.42 + gritBp.process(n) * 0.14) * env
        }
        // Primary heel-jolt ring cluster (heavily damped by wool gambeson in 7-14 ms)
        val primaryCount = 11 + rng.nextInt(4)
        repeat(primaryCount) {
            val at = 0.016f + rng.nextFloat() * 0.058f
            val dur = 0.007f + rng.nextFloat() * 0.007f
            val freq = 2900.0 + rng.nextDouble() * 3700.0
            val q = 3.2 + rng.nextDouble() * 2.2
            val amp = 0.28 + rng.nextDouble() * 0.24
            addDampedContact(out, at, dur, freq, q, amp, rng)
        }
        // Secondary settling shift cluster
        val settleCount = 6 + rng.nextInt(4)
        repeat(settleCount) {
            val at = 0.088f + rng.nextFloat() * 0.082f
            val dur = 0.008f + rng.nextFloat() * 0.008f
            val freq = 2650.0 + rng.nextDouble() * 3350.0
            val q = 3.0 + rng.nextDouble() * 2.0
            val amp = 0.16 + rng.nextDouble() * 0.16
            addDampedContact(out, at, dur, freq, q, amp, rng)
        }
        applyStoneRoom(out, mix = 0.10)
        return out
    }

    private fun synthArmorJinglePlate(rng: Random): DoubleArray {
        // Articulated steel plate over mail & leather: heavy dull clacks + dry sliding steel (never chimes)
        val out = alloc(0.30f)
        val lead = 0.020
        val leatherBp = Biquad().setBP(sampleRate, 360.0 + rng.nextDouble() * 110.0, 1.25)
        val scrapeBp = Biquad()
        val scrapeBase = 1620.0 + rng.nextDouble() * 360.0
        for (i in out.indices) {
            val t = i * invSr - lead
            if (t <= 0.0) continue
            val n = rng.white()
            val bodyEnv = exp(-t * 17.0) * (t / 0.014).coerceAtMost(1.0) + exp(-abs(t - 0.12) * 24.0) * 0.45
            val scrapeEnv = exp(-abs(t - 0.044) * 38.0) * 0.72 + exp(-abs(t - 0.118) * 42.0) * 0.36
            if (i and 15 == 0) {
                scrapeBp.setBP(sampleRate, scrapeBase + 480.0 * sin(t * 28.0), 2.5)
            }
            out[i] = leatherBp.process(n) * bodyEnv * 0.38 + scrapeBp.process(n) * scrapeEnv * 0.28
        }
        // Strapped pauldron/tasset/cuisse damped iron knocks (in-phase inertia + secondary settle)
        addDampedPlateKnock(out, 0.022f + rng.nextFloat() * 0.010f, 0.026f, 295.0 + rng.nextDouble() * 85.0, 0.52, rng)
        addDampedPlateKnock(out, 0.058f + rng.nextFloat() * 0.016f, 0.022f, 430.0 + rng.nextDouble() * 120.0, 0.34, rng)
        addDampedPlateKnock(out, 0.116f + rng.nextFloat() * 0.026f, 0.020f, 335.0 + rng.nextDouble() * 110.0, 0.24, rng)
        // Quiet underlying mail voiders & strap settle
        val mailCount = 6 + rng.nextInt(3)
        repeat(mailCount) {
            val at = 0.024f + rng.nextFloat() * 0.140f
            val freq = 2900.0 + rng.nextDouble() * 2500.0
            addDampedContact(out, at, 0.008f + rng.nextFloat() * 0.005f, freq, 3.6, 0.10 + rng.nextDouble() * 0.09, rng)
        }
        applyStoneRoom(out, mix = 0.14)
        return out
    }

    // =========================================================================
    // Swings
    // =========================================================================

    private fun synthSwingSword(rng: Random, dur: Float, pitchScale: Double): DoubleArray {
        val out = alloc(dur)
        val bp = Biquad()
        val highBp = Biquad().setBP(sampleRate, 2900.0 * pitchScale, 3.2)
        val edge = PhaseOsc()
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u).pow(1.45) * (1.0 - 0.32 * u)
            val fc = (380.0 + 1050.0 * sin(PI * u.pow(0.75))) * pitchScale
            if (i and 7 == 0) bp.setBP(sampleRate, fc, 2.2)
            val n = rng.white()
            val whoosh = bp.process(n) * 1.15
            val airEdge = highBp.process(n) * 0.22
            val sing = edge.sin((1650.0 + 480.0 * sin(PI * u)) * pitchScale) * 0.045
            out[i] = (whoosh + airEdge + sing) * env
        }
        return out
    }

    private fun synthSwingThrust(rng: Random): DoubleArray {
        val out = alloc(0.145f)
        val bp = Biquad()
        val hp = Biquad().setHP(sampleRate, 2200.0, 1.0)
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val attack = (u / 0.16).coerceAtMost(1.0)
            val env = attack * exp(-(u - 0.16).coerceAtLeast(0.0) * 5.2)
            val fc = 950.0 + 2050.0 * exp(-abs(u - 0.22) * 8.0)
            if (i and 7 == 0) bp.setBP(sampleRate, fc, 3.0)
            val n = rng.white()
            val zip = bp.process(n) * 1.25
            val snap = hp.process(n) * exp(-u * 14.0) * 0.42
            out[i] = (zip + snap) * env
        }
        return out
    }

    private fun synthSwingSaber(rng: Random): DoubleArray {
        val out = alloc(0.165f)
        val bp = Biquad()
        val edge = PhaseOsc()
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.82)).pow(1.3)
            val fc = 640.0 + 1850.0 * sin(PI * u.pow(0.7))
            if (i and 7 == 0) bp.setBP(sampleRate, fc, 2.7)
            val n = rng.white()
            val whip = bp.process(n) * 1.2
            val shimmer = edge.sin(2400.0 + 750.0 * sin(PI * u)) * 0.06
            out[i] = (whip + shimmer) * env
        }
        return out
    }

    private fun synthSwingHeavy(
        rng: Random,
        dur: Float,
        lowPeak: Double,
        grit: Double,
        subFreq: Double
    ): DoubleArray {
        val out = alloc(dur)
        val bp = Biquad()
        val gritBp = Biquad().setBP(sampleRate, 1350.0, 1.5)
        val sub = PhaseOsc()
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.88)).pow(1.55)
            val fc = 120.0 + (lowPeak - 120.0) * sin(PI * u.pow(0.78))
            if (i and 7 == 0) bp.setBP(sampleRate, fc, 1.05)
            val n = rng.white()
            val roar = bp.process(n) * 1.25
            val wind = sub.sin(subFreq * (0.78 + 0.55 * sin(PI * u))) * 0.28
            val edgeGrit = gritBp.process(n) * grit
            out[i] = (roar + wind + edgeGrit) * env
        }
        return out
    }

    private fun synthSwingHalberd(rng: Random): DoubleArray {
        val out = alloc(0.31f)
        val lowBp = Biquad()
        val tipBp = Biquad()
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.9)).pow(1.45)
            val swell = sin(PI * u.pow(0.72))
            if (i and 7 == 0) {
                lowBp.setBP(sampleRate, 165.0 + 390.0 * swell, 1.15)
                tipBp.setBP(sampleRate, 680.0 + 1320.0 * swell, 2.3)
            }
            val n = rng.white()
            out[i] = (lowBp.process(n) * 0.95 + tipBp.process(n) * 0.72) * env
        }
        return out
    }

    // =========================================================================
    // Impacts & Armor
    // =========================================================================

    private fun synthHitFlesh(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val osc = PhaseOsc()
        val subLp = Biquad().setLP(sampleRate, 260.0, 0.9)
        val midBp = Biquad().setBP(sampleRate, 410.0, 1.25)
        val tearBp = Biquad().setBP(sampleRate, 1380.0, 1.6)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = osc.sin(112.0 * exp(-t * 22.0) + 33.0) * exp(-t * 19.0) * 1.28
            val punch = subLp.process(n) * exp(-t * 24.0) * 0.78
            val crunch = midBp.process(n) * exp(-t * 28.0) * 0.72
            val tear = tearBp.process(n) * exp(-t * 48.0) * 0.32
            out[i] = thud + punch + crunch + tear
        }
        applyStoneRoom(out, mix = 0.18)
        return out
    }

    private fun synthHitBlade(
        rng: Random,
        sliceFreq: Double,
        ringFreq: Double,
        dur: Float,
        weight: Double
    ): DoubleArray {
        val out = alloc(dur)
        val osc = PhaseOsc()
        val ring = PhaseOsc()
        val sliceBp = Biquad()
        val meatBp = Biquad().setBP(sampleRate, 440.0, 1.15)
        val subLp = Biquad().setLP(sampleRate, 220.0, 0.95)
        for (i in out.indices) {
            val t = i * invSr
            val u = i.toDouble() / out.size
            if (i and 7 == 0) {
                sliceBp.setBP(sampleRate, sliceFreq * (1.0 - 0.44 * u), 1.9)
            }
            val n = rng.white()
            val thud = osc.sin(118.0 * exp(-t * 24.0) + 34.0) * exp(-t * 20.0) * weight * 1.15
            val body = subLp.process(n) * exp(-t * 24.0) * 0.65
            val slice = sliceBp.process(n) * exp(-t * 36.0) * 0.88
            val meat = meatBp.process(n) * exp(-t * 28.0) * 0.64
            val glint = ring.sin(ringFreq) * exp(-t * 44.0) * 0.12
            out[i] = thud + body + slice + meat + glint
        }
        applyStoneRoom(out, mix = 0.20)
        return out
    }

    private fun synthHitAxe(rng: Random): DoubleArray {
        val out = alloc(0.30f)
        val sub = PhaseOsc()
        val crunchBp = Biquad().setBP(sampleRate, 520.0, 1.15)
        val biteBp = Biquad().setBP(sampleRate, 1380.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = sub.sin(102.0 * exp(-t * 18.0) + 29.0) * exp(-t * 14.5) * 1.40
            val crunch = crunchBp.process(n) * exp(-t * 21.0) * 1.05
            val bite = biteBp.process(n) * exp(-t * 38.0) * 0.56
            out[i] = thud + crunch + bite
        }
        addWoodSnap(out, 0.012f, 0.048f, 960.0, 0.36, rng)
        addMetalClink(out, 0.002f, 0.10f, 760.0, 1220.0, 0.16, rng)
        applyStoneRoom(out, mix = 0.22)
        return out
    }

    private fun synthHitMace(rng: Random): DoubleArray {
        val out = alloc(0.32f)
        val sub = PhaseOsc()
        val iron = PhaseOsc()
        val boneBp = Biquad().setBP(sampleRate, 400.0, 1.25)
        val crackBp = Biquad().setBP(sampleRate, 920.0, 2.0)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val boom = sub.sin(88.0 * exp(-t * 17.0) + 26.0) * exp(-t * 13.0) * 1.48
            val knock = iron.sin(285.0 * exp(-t * 26.0) + 165.0) * exp(-t * 30.0) * 0.42
            val bone = boneBp.process(n) * exp(-t * 20.0) * 0.98
            val crack = crackBp.process(n) * exp(-t * 42.0) * 0.48
            out[i] = boom + knock + bone + crack
        }
        addWoodSnap(out, 0.018f, 0.044f, 780.0, 0.32, rng)
        applyStoneRoom(out, mix = 0.24)
        return out
    }

    private fun synthHitHalberd(rng: Random): DoubleArray {
        val out = alloc(0.30f)
        val sub = PhaseOsc()
        val tearBp = Biquad().setBP(sampleRate, 1180.0, 1.6)
        val midBp = Biquad().setBP(sampleRate, 460.0, 1.15)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = sub.sin(98.0 * exp(-t * 19.0) + 30.0) * exp(-t * 15.5) * 1.32
            val mid = midBp.process(n) * exp(-t * 20.0) * 0.88
            val tear = tearBp.process(n) * exp(-t * 32.0) * 0.72
            out[i] = thud + mid + tear
        }
        addMetalClink(out, 0.001f, 0.14f, 1080.0, 1740.0, 0.22, rng)
        applyStoneRoom(out, mix = 0.22)
        return out
    }

    private fun synthHitArmor(rng: Random): DoubleArray {
        val out = alloc(0.30f)
        val sub = PhaseOsc()
        val scrapeBp = Biquad().setBP(sampleRate, 2650.0, 1.9)
        val bodyBp = Biquad().setBP(sampleRate, 780.0, 1.4)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = sub.sin(106.0 * exp(-t * 24.0) + 38.0) * exp(-t * 22.0) * 0.88
            out[i] = thud + scrapeBp.process(n) * exp(-t * 54.0) * 0.56 +
                bodyBp.process(n) * exp(-t * 34.0) * 0.52
        }
        addMetalPartial(out, 0.0f, 760.0, 18.0, 0.44)
        addMetalPartial(out, 0.0f, 1210.0, 15.0, 0.36)
        addMetalPartial(out, 0.0f, 1820.0, 19.0, 0.26)
        addMetalPartial(out, 0.0f, 2580.0, 26.0, 0.16)
        applyStoneRoom(out, mix = 0.20)
        return out
    }

    private fun synthHitStone(rng: Random): DoubleArray {
        val out = alloc(0.28f)
        val flintBp = Biquad().setBP(sampleRate, 2850.0, 2.2)
        val gritBp = Biquad().setBP(sampleRate, 1320.0, 1.45)
        val thudOsc = PhaseOsc()
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = thudOsc.sin(128.0 * exp(-t * 24.0) + 46.0) * exp(-t * 26.0) * 0.82
            val flint = flintBp.process(n) * exp(-t * 64.0) * 0.78
            val grit = gritBp.process(n) * exp(-t * 24.0) * 0.52
            out[i] = thud + flint + grit
        }
        addMetalPartial(out, 0.0f, 2180.0, 30.0, 0.24)
        addMetalPartial(out, 0.0f, 3260.0, 38.0, 0.16)
        addWoodSnap(out, 0.018f, 0.025f, 2400.0, 0.28, rng)
        addWoodSnap(out, 0.072f, 0.022f, 1980.0, 0.18, rng)
        addWoodSnap(out, 0.132f, 0.020f, 2620.0, 0.12, rng)
        applyStoneRoom(out, mix = 0.22)
        return out
    }

    private fun synthHitWoodEnv(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val body = PhaseOsc()
        val thudBp = Biquad().setBP(sampleRate, 560.0, 1.45)
        for (i in out.indices) {
            val t = i * invSr
            val knock = body.sin(168.0 * exp(-t * 24.0) + 64.0) * exp(-t * 22.0) * 0.92
            val crack = thudBp.process(rng.white()) * exp(-t * 30.0) * 0.68
            out[i] = knock + crack
        }
        addWoodSnap(out, 0.004f, 0.036f, 1480.0, 0.48, rng)
        addWoodSnap(out, 0.024f, 0.028f, 1940.0, 0.26, rng)
        applyStoneRoom(out, mix = 0.16)
        return out
    }

    private fun synthHitMetalEnv(rng: Random): DoubleArray {
        val out = alloc(0.38f)
        val strikeBp = Biquad().setBP(sampleRate, 2450.0, 2.0)
        val bodyBp = Biquad().setBP(sampleRate, 680.0, 1.5)
        val sub = PhaseOsc()
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            out[i] = sub.sin(112.0 * exp(-t * 24.0) + 42.0) * exp(-t * 20.0) * 0.65 +
                strikeBp.process(n) * exp(-t * 52.0) * 0.66 +
                bodyBp.process(n) * exp(-t * 28.0) * 0.52
        }
        addMetalPartial(out, 0.0f, 520.0, 9.5, 0.50)
        addMetalPartial(out, 0.0f, 965.0, 11.5, 0.38)
        addMetalPartial(out, 0.0f, 1580.0, 16.0, 0.26)
        addMetalPartial(out, 0.0f, 2320.0, 22.0, 0.16)
        applyStoneRoom(out, mix = 0.24)
        return out
    }

    private fun synthHitCrit(rng: Random): DoubleArray {
        val out = alloc(0.36f)
        val sub = PhaseOsc()
        val crunchBp = Biquad().setBP(sampleRate, 640.0, 1.15)
        val ripBp = Biquad().setBP(sampleRate, 2100.0, 1.75)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val punch = sub.sin(114.0 * exp(-t * 19.0) + 27.0) * exp(-t * 12.0) * 1.52
            val crunch = crunchBp.process(n) * exp(-t * 18.0) * 1.05
            val rip = ripBp.process(n) * exp(-t * 32.0) * 0.66
            out[i] = punch + crunch + rip
        }
        addWoodSnap(out, 0.008f, 0.052f, 1280.0, 0.42, rng)
        addMetalPartial(out, 0.0f, 980.0, 16.0, 0.24)
        addMetalPartial(out, 0.0f, 1640.0, 19.0, 0.18)
        applyStoneRoom(out, mix = 0.26)
        return out
    }

    private fun synthTorchCrackle(rng: Random): DoubleArray {
        // Warm oil/pitch-soaked medieval wall torch: fluttering flame draft, gentle resin sizzle,
        // and sparse ultra-short ember ticks with smooth cosine crossfade edges.
        val durSec = 1.08f
        val out = alloc(durSec)
        val fadeIn = 0.24
        val fadeOut = 0.30
        val dcHp = Biquad().setHP(sampleRate, 52.0, 0.707)
        val draftLp = Biquad().setLP(sampleRate, 175.0, 0.75)
        val bodyBp = Biquad().setBP(sampleRate, 380.0, 0.68)
        val sizzleBp = Biquad().setBP(sampleRate, 3200.0 + rng.nextDouble() * 600.0, 0.85)
        val p0 = rng.nextDouble() * TWO_PI
        val p1 = rng.nextDouble() * TWO_PI
        val p2 = rng.nextDouble() * TWO_PI
        val p3 = rng.nextDouble() * TWO_PI
        var brown = 0.0
        var warm = 0.0
        var drift = 0.0
        for (i in out.indices) {
            val t = i * invSr
            val rem = durSec - t
            val inEnv = if (t < fadeIn) 0.5 - 0.5 * cos(PI * t / fadeIn) else 1.0
            val outEnv = if (rem < fadeOut) 0.5 - 0.5 * cos(PI * rem / fadeOut) else 1.0
            val env = inEnv * outEnv * (0.86 + 0.14 * sin(TWO_PI * 0.88 * t + p0))

            val n = rng.white()
            brown = brown * 0.935 + n * 0.065
            warm = warm * 0.78 + n * 0.22
            drift = drift * 0.9965 + rng.white() * 0.0035

            // Irregular flame convection flutter
            val lfo = 0.5 + 0.24 * sin(TWO_PI * 3.3 * t + p1) +
                0.16 * sin(TWO_PI * 6.8 * t + p2) +
                0.10 * sin(TWO_PI * 11.9 * t + p3) +
                drift * 4.5
            val flutter = lfo.coerceIn(0.18, 1.15)
            if (i and 15 == 0) {
                draftLp.setLP(sampleRate, 105.0 + 165.0 * flutter, 0.78)
                bodyBp.setBP(sampleRate, 310.0 + 210.0 * flutter, 0.70)
            }
            val draft = draftLp.process(dcHp.process(brown)) * (1.85 + 0.65 * flutter)
            val body = bodyBp.process(warm) * (0.56 + 0.34 * flutter)
            val sizzle = sizzleBp.process(n) * (0.068 + 0.046 * flutter)
            out[i] = (draft + body + sizzle) * env
        }
        // Sparse crisp micro-ember crackles (1.5-4.5 ms, balanced against the flame body)
        val ticks = 4 + rng.nextInt(4)
        repeat(ticks) {
            val at = 0.14f + rng.nextFloat() * 0.74f
            val dur = 0.0016f + rng.nextFloat() * 0.0028f
            val freq = 3400.0 + rng.nextDouble() * 3400.0
            val amp = 0.56 + rng.nextDouble() * 0.54
            addDampedContact(out, at, dur, freq, 1.9 + rng.nextDouble() * 1.1, amp, rng)
        }
        // 1-2 softer resin/tar bubble pops
        val pops = 1 + rng.nextInt(2)
        repeat(pops) {
            val at = 0.20f + rng.nextFloat() * 0.62f
            val dur = 0.0040f + rng.nextFloat() * 0.0032f
            val freq = 1250.0 + rng.nextDouble() * 750.0
            addDampedContact(out, at, dur, freq, 2.2, 0.42 + rng.nextDouble() * 0.30, rng)
        }
        // Gently glue crackle spikes so finalizePcm normalization never squashes the warm flame bed
        for (i in out.indices) {
            out[i] = tanh(out[i] * 1.25)
        }
        return out
    }

    // =========================================================================
    // Destructible Props
    // =========================================================================

    private fun synthCrateBreak(rng: Random): DoubleArray {
        val out = alloc(0.38f)
        val body = PhaseOsc()
        val debrisBp = Biquad().setBP(sampleRate, 1150.0, 1.1)
        for (i in out.indices) {
            val t = i * invSr
            val thump = body.sin(240.0 * exp(-t * 26.0) + 78.0) * exp(-t * 22.0) * 0.65
            val rush = debrisBp.process(rng.white()) * exp(-t * 14.0) * 0.42
            out[i] = thump + rush
        }
        // Staggered dry pine plank splinters & tumbling boards
        val snaps = arrayOf(
            floatArrayOf(0.000f, 0.042f, 1950f, 0.78f),
            floatArrayOf(0.016f, 0.038f, 2750f, 0.72f),
            floatArrayOf(0.034f, 0.050f, 1480f, 0.68f),
            floatArrayOf(0.058f, 0.036f, 3180f, 0.56f),
            floatArrayOf(0.089f, 0.048f, 1720f, 0.46f),
            floatArrayOf(0.132f, 0.044f, 2380f, 0.34f),
            floatArrayOf(0.188f, 0.052f, 1340f, 0.24f),
            floatArrayOf(0.245f, 0.040f, 2120f, 0.16f)
        )
        for (s in snaps) {
            addWoodSnap(out, s[0], s[1], s[2].toDouble(), s[3].toDouble(), rng)
        }
        // Hollow plank bounce
        addWoodKnock(out, 0.115f, 295.0, 0.26)
        addWoodKnock(out, 0.205f, 360.0, 0.18)
        return out
    }

    private fun synthBarrelBreak(rng: Random): DoubleArray {
        val out = alloc(0.46f)
        val cav1 = PhaseOsc()
        val cav2 = PhaseOsc()
        val burstBp = Biquad().setBP(sampleRate, 680.0, 1.0)
        for (i in out.indices) {
            val t = i * invSr
            val boom = cav1.sin(118.0 * exp(-t * 16.0) + 58.0) * exp(-t * 14.0) * 0.92
            val modal = cav2.sin(228.0 * exp(-t * 12.0) + 172.0) * exp(-t * 20.0) * 0.45
            val burst = burstBp.process(rng.white()) * exp(-t * 13.0) * 0.55
            out[i] = boom + modal + burst
        }
        // Heavy oak stave cracks
        addWoodSnap(out, 0.004f, 0.055f, 920.0, 0.72, rng)
        addWoodSnap(out, 0.028f, 0.050f, 1380.0, 0.62, rng)
        addWoodSnap(out, 0.064f, 0.058f, 780.0, 0.48, rng)
        addWoodSnap(out, 0.112f, 0.046f, 1520.0, 0.34, rng)
        addWoodKnock(out, 0.170f, 210.0, 0.30)
        addWoodKnock(out, 0.260f, 255.0, 0.18)
        // Iron barrel hoop clattering on flagstone
        addMetalClink(out, 0.018f, 0.16f, 860.0, 1340.0, 0.32, rng)
        addMetalClink(out, 0.145f, 0.15f, 1020.0, 1680.0, 0.22, rng)
        addMetalClink(out, 0.275f, 0.13f, 890.0, 2090.0, 0.14, rng)
        return out
    }

    // =========================================================================
    // Healing Flask & Exhaustion
    // =========================================================================

    private fun synthFlaskOpen(rng: Random): DoubleArray {
        val out = alloc(0.20f)
        val popOsc = PhaseOsc()
        val rubBp = Biquad()
        val leatherBp = Biquad().setBP(sampleRate, 620.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            var s = 0.0
            if (t < 0.075) {
                val u = t / 0.075
                if (i and 7 == 0) rubBp.setBP(sampleRate, 760.0 + 380.0 * u, 3.2)
                s += (rubBp.process(rng.white()) * 0.44 + leatherBp.process(rng.white()) * 0.24) * sin(PI * u)
            }
            if (t >= 0.062) {
                val pt = t - 0.062
                val freq = 195.0 + 180.0 * (1.0 - exp(-pt * 85.0))
                s += popOsc.sin(freq) * exp(-pt * 42.0) * 0.85
            }
            out[i] = s
        }
        return out
    }

    private fun synthFlaskGulp(rng: Random, pitch: Double): DoubleArray {
        val out = alloc(0.21f)
        val osc = PhaseOsc()
        val wetBp = Biquad().setBP(sampleRate, 780.0 * pitch, 2.2)
        val lowBp = Biquad().setLP(sampleRate, 420.0, 1.2)
        for (i in out.indices) {
            val t = i * invSr
            val u = t / 0.21
            val env = sin(PI * u.pow(0.72)).pow(1.4)
            // Grounded low throat swallow resonance (no cartoonish rising bubble)
            val f = (128.0 + 58.0 * sin(PI * u.pow(0.60))) * pitch
            val tone = osc.sin(f) * 0.72
            val n = rng.white()
            val wet = wetBp.process(n) * exp(-abs(u - 0.44) * 9.0) * 0.34 +
                lowBp.process(n) * 0.28
            out[i] = (tone + wet) * env
        }
        return out
    }

    private fun synthFlaskExhale(rng: Random): DoubleArray {
        val out = alloc(0.36f)
        val breathBp = Biquad()
        val throatBp = Biquad().setBP(sampleRate, 310.0, 2.2)
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.65)).pow(1.3) * (1.0 - 0.25 * u)
            if (i and 7 == 0) breathBp.setBP(sampleRate, 740.0 - 300.0 * u, 1.4)
            val n = rng.white()
            out[i] = (breathBp.process(n) * 0.85 + throatBp.process(n) * 0.40) * env
        }
        return out
    }

    private fun synthStaminaEmpty(rng: Random): DoubleArray {
        val out = alloc(0.20f)
        val huffBp = Biquad()
        val grunt = PhaseOsc()
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.6)).pow(1.5)
            if (i and 7 == 0) huffBp.setBP(sampleRate, 760.0 - 300.0 * u, 1.85)
            val n = rng.white()
            val huff = huffBp.process(n) * 0.90
            val chest = grunt.sin(128.0 - 44.0 * u) * exp(-u * 5.0) * 0.28
            out[i] = (huff + chest) * env
        }
        return out
    }

    // =========================================================================
    // Skills, Movement & Combat Events
    // =========================================================================

    private fun synthShieldBash(rng: Random): DoubleArray {
        val out = alloc(0.32f)
        val sub = PhaseOsc()
        val woodBp = Biquad().setBP(sampleRate, 460.0, 1.3)
        for (i in out.indices) {
            val t = i * invSr
            val boom = sub.sin(128.0 * exp(-t * 18.0) + 38.0) * exp(-t * 14.0) * 1.15
            val slam = woodBp.process(rng.white()) * exp(-t * 22.0) * 0.82
            out[i] = boom + slam
        }
        addMetalPartial(out, 0.0f, 440.0, 16.0, 0.42)
        addMetalPartial(out, 0.0f, 710.0, 19.0, 0.32)
        addMetalPartial(out, 0.0f, 1290.0, 24.0, 0.24)
        return out
    }

    private fun synthWhirlwind(rng: Random): DoubleArray {
        val out = alloc(0.38f)
        val bp = Biquad()
        val lowBp = Biquad()
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u).pow(1.2)
            val pulse = 0.5 + 0.5 * sin(2.0 * PI * u * 2.0 - PI * 0.5)
            if (i and 7 == 0) {
                bp.setBP(sampleRate, 460.0 + 1350.0 * pulse, 1.9)
                lowBp.setBP(sampleRate, 150.0 + 260.0 * pulse, 1.1)
            }
            val n = rng.white()
            out[i] = (bp.process(n) * 0.92 + lowBp.process(n) * 0.72) * env
        }
        return out
    }

    private fun synthCrossbow(rng: Random): DoubleArray {
        val out = alloc(0.18f)
        val twang = PhaseOsc()
        val snapBp = Biquad().setBP(sampleRate, 2600.0, 2.0)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val string = twang.sin(340.0 * exp(-t * 26.0) + 128.0) * exp(-t * 22.0) * 0.75
            val latch = snapBp.process(n) * exp(-t * 78.0) * 0.88
            out[i] = string + latch
        }
        addWoodKnock(out, 0.0f, 520.0, 0.36)
        return out
    }

    private fun synthWarCry(rng: Random): DoubleArray {
        val out = alloc(0.56f)
        val h1 = PhaseOsc()
        val h2 = PhaseOsc()
        val h3 = PhaseOsc()
        val gritBp = Biquad().setBP(sampleRate, 620.0, 1.6)
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.75)).pow(1.25)
            val pitch = 138.6 * (0.94 + 0.08 * sin(PI * u))
            val brass = tanh((h1.sin(pitch) + h2.sin(pitch * 1.5) * 0.62 + h3.sin(pitch * 2.0) * 0.35) * 1.4)
            val grit = gritBp.process(rng.white()) * 0.24
            out[i] = (brass * 0.78 + grit) * env
        }
        return out
    }

    private fun synthDash(rng: Random): DoubleArray {
        val out = alloc(0.19f)
        val bp = Biquad()
        val scuffBp = Biquad().setBP(sampleRate, 1450.0, 1.5)
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.72)).pow(1.3)
            if (i and 7 == 0) bp.setBP(sampleRate, 420.0 + 780.0 * sin(PI * u), 1.35)
            val n = rng.white()
            val cloth = bp.process(n) * 0.92
            val scuff = scuffBp.process(n) * exp(-u * 12.0) * 0.48
            out[i] = (cloth + scuff) * env
        }
        return out
    }

    private fun synthPlayerHurt(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val sub = PhaseOsc()
        val raspBp = Biquad().setBP(sampleRate, 640.0, 1.4)
        for (i in out.indices) {
            val t = i * invSr
            val low = sub.sin(116.0 * exp(-t * 22.0) + 38.0) * exp(-t * 18.0) * 1.08
            val rasp = raspBp.process(rng.white()) * exp(-t * 26.0) * 0.68
            out[i] = low + rasp
        }
        addMetalClink(out, 0.004f, 0.08f, 1280.0, 2140.0, 0.20, rng)
        return out
    }

    private fun synthEnemyDie(rng: Random): DoubleArray {
        val out = alloc(0.30f)
        val osc = PhaseOsc()
        val thudBp = Biquad().setBP(sampleRate, 320.0, 1.2)
        for (i in out.indices) {
            val t = i * invSr
            val slump = osc.sin(162.0 * exp(-t * 12.0) + 46.0) * exp(-t * 14.0) * 0.85
            val fall = thudBp.process(rng.white()) * exp(-abs(t - 0.14) * 32.0) * 0.56
            out[i] = slump + fall
        }
        return out
    }

    private fun synthBossSlam(rng: Random): DoubleArray {
        val out = alloc(0.54f)
        val sub = PhaseOsc()
        val rumbleLp = Biquad().setLP(sampleRate, 420.0, 0.9)
        val crackBp = Biquad().setBP(sampleRate, 1450.0, 1.5)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val boom = sub.sin(92.0 * exp(-t * 14.0) + 28.0) * exp(-t * 8.5) * 1.32
            val rumble = rumbleLp.process(n) * exp(-t * 7.5) * 1.05
            val crack = crackBp.process(n) * exp(-t * 36.0) * 0.62
            out[i] = boom + rumble + crack
        }
        addWoodSnap(out, 0.015f, 0.055f, 1820.0, 0.35, rng)
        return out
    }

    // =========================================================================
    // Grim, Mature Pickups & World Interactions
    // =========================================================================

    private fun synthCoin(rng: Random): DoubleArray {
        // Heavy hammered silver/copper coins dropping into a worn leather pouch (NO bright arcade chime!)
        val out = alloc(0.24f)
        val pouchLp = Biquad().setLP(sampleRate, 460.0, 1.1)
        val osc = PhaseOsc()
        for (i in out.indices) {
            val t = i * invSr
            val thud = osc.sin(98.0 * exp(-t * 28.0) + 52.0) * exp(-t * 32.0) * 0.45
            val rub = pouchLp.process(rng.white()) * exp(-t * 20.0) * 0.48
            out[i] = thud + rub
        }
        addMetalClink(out, 0.008f, 0.068f, 1180.0, 1690.0, 0.42, rng)
        addMetalClink(out, 0.048f, 0.058f, 1420.0, 2040.0, 0.34, rng)
        addMetalClink(out, 0.095f, 0.052f, 1080.0, 1540.0, 0.22, rng)
        return out
    }

    private fun synthPickupIron(rng: Random): DoubleArray {
        // Heavy crude ore lump clacking against iron satchel buckle
        val out = alloc(0.26f)
        val sub = PhaseOsc()
        val gritBp = Biquad().setBP(sampleRate, 920.0, 1.6)
        for (i in out.indices) {
            val t = i * invSr
            val thud = sub.sin(106.0 * exp(-t * 24.0) + 42.0) * exp(-t * 24.0) * 0.72
            val grit = gritBp.process(rng.white()) * exp(-t * 34.0) * 0.46
            out[i] = thud + grit
        }
        addMetalClink(out, 0.006f, 0.095f, 680.0, 1140.0, 0.40, rng)
        addMetalClink(out, 0.058f, 0.080f, 840.0, 1420.0, 0.26, rng)
        return out
    }

    private fun synthPickupSupply(rng: Random): DoubleArray {
        // Quiet linen bandage wrap + damped stoneware flask clink (no cartoon gulp!)
        val out = alloc(0.24f)
        val clothBp = Biquad().setBP(sampleRate, 780.0, 1.2)
        val glass = PhaseOsc()
        for (i in out.indices) {
            val t = i * invSr
            val rustle = clothBp.process(rng.white()) * sin((t / 0.24).coerceIn(0.0, 1.0) * PI).pow(1.4) * 0.56
            val cork = if (t >= 0.05) glass.sin(420.0) * exp(-(t - 0.05) * 42.0) * 0.28 else 0.0
            out[i] = rustle + cork
        }
        return out
    }

    private fun synthLootGear(rng: Random): DoubleArray {
        val out = alloc(0.32f)
        val sub = PhaseOsc()
        val clothBp = Biquad().setBP(sampleRate, 620.0, 1.3)
        for (i in out.indices) {
            val t = i * invSr
            val thud = sub.sin(94.0 * exp(-t * 20.0) + 38.0) * exp(-t * 20.0) * 0.62
            val leather = clothBp.process(rng.white()) * exp(-t * 16.0) * 0.56
            out[i] = thud + leather
        }
        addMetalClink(out, 0.014f, 0.12f, 880.0, 1420.0, 0.40, rng)
        addMetalClink(out, 0.072f, 0.11f, 1180.0, 1890.0, 0.30, rng)
        applyStoneRoom(out, mix = 0.16)
        return out
    }

    private fun synthLevelUp(rng: Random): DoubleArray {
        // Solemn deep forged iron cathedral/war-bell toll — grim & weighty, zero magic.
        val out = alloc(1.05f)
        val strikeBp = Biquad().setBP(sampleRate, 760.0, 1.5)
        for (i in out.indices) {
            val t = i * invSr
            out[i] = strikeBp.process(rng.white()) * exp(-t * 36.0) * 0.42
        }
        addMetalPartial(out, 0.0f, 110.0, 2.4, 0.72)
        addMetalPartial(out, 0.0f, 165.0, 3.0, 0.42)
        addMetalPartial(out, 0.0f, 220.4, 3.6, 0.36)
        addMetalPartial(out, 0.0f, 330.8, 5.2, 0.22)
        addMetalPartial(out, 0.0f, 446.0, 7.5, 0.14)
        addMetalPartial(out, 0.32f, 146.8, 2.8, 0.36)
        addMetalPartial(out, 0.32f, 220.0, 3.6, 0.24)
        applyStoneRoom(out, mix = 0.34)
        return out
    }

    private fun synthAnvil(rng: Random): DoubleArray {
        val out = alloc(0.46f)
        val hitBp = Biquad().setBP(sampleRate, 3200.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            out[i] = hitBp.process(rng.white()) * exp(-t * 68.0) * 0.72
        }
        addMetalPartial(out, 0.0f, 1046.0, 9.5, 0.58)
        addMetalPartial(out, 0.0f, 1618.0, 11.5, 0.42)
        addMetalPartial(out, 0.0f, 2480.0, 14.0, 0.28)
        addMetalPartial(out, 0.0f, 3620.0, 18.0, 0.16)
        return out
    }

    private fun synthStairs(rng: Random): DoubleArray {
        val out = alloc(0.46f)
        val grindBp = Biquad()
        val osc = PhaseOsc()
        for (i in out.indices) {
            val t = i * invSr
            val u = i.toDouble() / out.size
            if (i and 7 == 0) grindBp.setBP(sampleRate, 340.0 - 110.0 * u, 1.2)
            val env = sin(PI * u.pow(0.8)).pow(1.2)
            val stone = grindBp.process(rng.white()) * 0.78
            val low = osc.sin(98.0 - 34.0 * u) * 0.48
            out[i] = (stone + low) * env
        }
        return out
    }

    // =========================================================================
    // Level 1 Cemetery Audio Events (v1.2.0)
    // =========================================================================

    private fun synthWindAmbient(rng: Random): DoubleArray {
        val out = alloc(1.60f)
        val bp = Biquad()
        val lp = Biquad().setLP(sampleRate, 260.0, 0.8)
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u).pow(1.4)
            if (i and 15 == 0) bp.setBP(sampleRate, 240.0 + 180.0 * sin(PI * u * 1.4), 2.1)
            val n = rng.white()
            out[i] = (bp.process(n) * 0.65 + lp.process(n) * 0.45) * env
        }
        return out
    }

    private fun synthStepMudLeaves(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val osc = PhaseOsc()
        val squelchLp = Biquad().setLP(sampleRate, 320.0, 1.0)
        val leafBp = Biquad().setBP(sampleRate, 2400.0, 1.3)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = osc.sin(78.0 * exp(-t * 20.0) + 34.0) * exp(-t * 24.0) * 0.88
            val mud = squelchLp.process(n) * exp(-t * 22.0) * 0.70
            val crunch = leafBp.process(n) * exp(-abs(t - 0.032) * 58.0) * 0.44
            out[i] = thud + mud + crunch
        }
        return out
    }

    private fun synthHoundBark(rng: Random): DoubleArray {
        val out = alloc(0.32f)
        val osc = PhaseOsc()
        val osc2 = PhaseOsc()
        val throatBp = Biquad().setBP(sampleRate, 680.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            val env = if (t < 0.13) sin((t / 0.13) * PI).pow(0.8) else if (t in 0.16..0.29) sin(((t - 0.16) / 0.13) * PI).pow(0.8) * 0.78 else 0.0
            val f = 220.0 + 190.0 * sin(PI * ((t * 7.5) % 1.0))
            val growl = tanh((osc.sin(f) + osc2.sin(f * 1.48) * 0.55) * 1.6)
            val rasp = throatBp.process(rng.white()) * 0.45
            out[i] = (growl * 0.75 + rasp) * env
        }
        return out
    }

    private fun synthHoundLeap(rng: Random): DoubleArray {
        val out = alloc(0.22f)
        val bp = Biquad().setBP(sampleRate, 980.0, 1.5)
        val sub = PhaseOsc()
        for (i in out.indices) {
            val t = i * invSr
            val u = t / 0.22
            val env = sin(PI * u).pow(1.2)
            val rush = bp.process(rng.white()) * 0.85
            val snarl = sub.sin(165.0 - 55.0 * u) * 0.52
            out[i] = (rush + snarl) * env
        }
        return out
    }

    private fun synthShovelHit(rng: Random): DoubleArray {
        val out = alloc(0.26f)
        val osc = PhaseOsc()
        val gritBp = Biquad().setBP(sampleRate, 1320.0, 1.5)
        for (i in out.indices) {
            val t = i * invSr
            val thump = osc.sin(140.0 * exp(-t * 22.0) + 54.0) * exp(-t * 20.0) * 0.90
            val grit = gritBp.process(rng.white()) * exp(-t * 32.0) * 0.65
            out[i] = thump + grit
        }
        addMetalClink(out, 0.004f, 0.14f, 760.0, 1380.0, 0.42, rng)
        addWoodKnock(out, 0.008f, 340.0, 0.34)
        return out
    }

    private fun synthGateBreak(rng: Random): DoubleArray {
        val out = alloc(0.56f)
        val body = PhaseOsc()
        val blastBp = Biquad().setBP(sampleRate, 720.0, 0.95)
        for (i in out.indices) {
            val t = i * invSr
            val boom = body.sin(130.0 * exp(-t * 16.0) + 46.0) * exp(-t * 12.0) * 1.10
            val smash = blastBp.process(rng.white()) * exp(-t * 10.0) * 0.72
            out[i] = boom + smash
        }
        addWoodSnap(out, 0.002f, 0.07f, 1180.0, 0.90, rng)
        addWoodSnap(out, 0.032f, 0.06f, 1820.0, 0.76, rng)
        addWoodSnap(out, 0.078f, 0.07f, 940.0, 0.64, rng)
        addWoodSnap(out, 0.145f, 0.06f, 1520.0, 0.44, rng)
        addMetalClink(out, 0.015f, 0.16f, 520.0, 960.0, 0.38, rng)
        addMetalClink(out, 0.110f, 0.14f, 640.0, 1240.0, 0.24, rng)
        return out
    }

    private fun synthChestOpen(rng: Random): DoubleArray {
        val out = alloc(0.42f)
        val creak = PhaseOsc()
        val latchBp = Biquad().setBP(sampleRate, 1850.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            var s = latchBp.process(rng.white()) * exp(-t * 54.0) * 0.65
            if (t >= 0.05) {
                val u = ((t - 0.05) / 0.34).coerceIn(0.0, 1.0)
                val f = 140.0 + 75.0 * sin(u * PI * 3.0)
                s += creak.sin(f) * sin(u * PI) * 0.42
            }
            out[i] = s
        }
        addMetalClink(out, 0.004f, 0.11f, 980.0, 1520.0, 0.36, rng)
        addWoodKnock(out, 0.33f, 260.0, 0.28)
        return out
    }

    private fun synthTorchEquip(rng: Random): DoubleArray {
        val out = alloc(0.28f)
        val whooshBp = Biquad()
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u).pow(1.1)
            if (i and 7 == 0) whooshBp.setBP(sampleRate, 520.0 + 640.0 * sin(PI * u), 1.4)
            out[i] = whooshBp.process(rng.white()) * env * 0.85
        }
        addWoodKnock(out, 0.012f, 410.0, 0.24)
        addDampedContact(out, 0.08f, 0.028f, 2200.0, 2.0, 0.35, rng)
        return out
    }

    // =========================================================================
    // Layering & DSP Helpers
    // =========================================================================

    private fun addWoodSnap(
        buf: DoubleArray,
        startSec: Float,
        durSec: Float,
        centerHz: Double,
        amp: Double,
        rng: Random
    ) {
        val start = (startSec * sampleRate).toInt().coerceIn(0, buf.lastIndex)
        val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
        val end = (start + len).coerceAtMost(buf.size)
        val bp = Biquad().setBP(sampleRate, centerHz, 2.7)
        val decay = 5.5 / durSec.toDouble().coerceAtLeast(0.01)
        for (i in start until end) {
            val t = (i - start) * invSr
            val env = (t / 0.0018).coerceAtMost(1.0) * exp(-t * decay)
            buf[i] += bp.process(rng.white()) * env * amp
        }
    }

    private fun addWoodKnock(buf: DoubleArray, startSec: Float, freqHz: Double, amp: Double) {
        val start = (startSec * sampleRate).toInt().coerceIn(0, buf.lastIndex)
        val end = (start + (0.09f * sampleRate).toInt()).coerceAtMost(buf.size)
        val osc = PhaseOsc()
        for (i in start until end) {
            val t = (i - start) * invSr
            val f = freqHz * (1.0 + 0.35 * exp(-t * 80.0))
            buf[i] += osc.sin(f) * exp(-t * 48.0) * amp
        }
    }

    private fun addMetalClink(
        buf: DoubleArray,
        startSec: Float,
        durSec: Float,
        f1: Double,
        f2: Double,
        amp: Double,
        rng: Random
    ) {
        val start = (startSec * sampleRate).toInt().coerceIn(0, buf.lastIndex)
        val end = (start + (durSec * sampleRate).toInt()).coerceAtMost(buf.size)
        val o1 = PhaseOsc()
        val o2 = PhaseOsc()
        val decay = 4.6 / durSec.toDouble().coerceAtLeast(0.01)
        val bp = Biquad().setBP(sampleRate, (f1 + f2) * 0.5, 2.6)
        for (i in start until end) {
            val t = (i - start) * invSr
            val env = exp(-t * decay)
            val ring = o1.sin(f1) * 0.62 + o2.sin(f2) * 0.44
            val tick = bp.process(rng.white()) * exp(-t * 140.0) * 0.42
            buf[i] += (ring + tick) * env * amp
        }
    }

    /** Short heavily damped filtered-noise contact (mail ring rub, buckle tick, ember pop — no sine ring). */
    private fun addDampedContact(
        buf: DoubleArray,
        startSec: Float,
        durSec: Float,
        freqHz: Double,
        q: Double,
        amp: Double,
        rng: Random
    ) {
        val start = (startSec * sampleRate).toInt().coerceIn(0, buf.lastIndex)
        val end = (start + (durSec * sampleRate).toInt().coerceAtLeast(8)).coerceAtMost(buf.size)
        val bp = Biquad().setBP(sampleRate, freqHz, q)
        val decay = 5.8 / durSec.toDouble().coerceAtLeast(0.0012)
        val attackSec = (durSec * 0.12).coerceIn(0.00025, 0.0012)
        for (i in start until end) {
            val t = (i - start) * invSr
            val att = (t / attackSec).coerceAtMost(1.0)
            val env = att * exp(-t * decay)
            buf[i] += bp.process(rng.white()) * env * amp
        }
    }

    /** Heavy dull strapped-steel knock: damped low-mid noise + fast-dying inharmonic modes (zero bell tail). */
    private fun addDampedPlateKnock(
        buf: DoubleArray,
        startSec: Float,
        durSec: Float,
        baseFreq: Double,
        amp: Double,
        rng: Random
    ) {
        val start = (startSec * sampleRate).toInt().coerceIn(0, buf.lastIndex)
        val end = (start + (durSec * sampleRate).toInt().coerceAtLeast(16)).coerceAtMost(buf.size)
        val bodyBp = Biquad().setBP(sampleRate, baseFreq * 1.35, 1.8)
        val clickBp = Biquad().setBP(sampleRate, 2350.0, 2.2)
        val o1 = PhaseOsc()
        val o2 = PhaseOsc()
        val o3 = PhaseOsc()
        val noiseDecay = 5.4 / durSec.toDouble().coerceAtLeast(0.008)
        val modeDecay = 7.4 / durSec.toDouble().coerceAtLeast(0.008)
        for (i in start until end) {
            val t = (i - start) * invSr
            val att = (t / 0.0008).coerceAtMost(1.0)
            val n = rng.white()
            val body = bodyBp.process(n) * exp(-t * noiseDecay) * 0.95
            val click = clickBp.process(n) * exp(-t * 260.0) * 0.45
            val modes = (o1.sin(baseFreq) * 0.48 + o2.sin(baseFreq * 1.57) * 0.30 + o3.sin(baseFreq * 2.23) * 0.16) *
                exp(-t * modeDecay) * 0.52
            buf[i] += (body + click + modes) * att * amp
        }
    }

    private fun addMetalPartial(
        buf: DoubleArray,
        startSec: Float,
        freqHz: Double,
        decayRate: Double,
        amp: Double
    ) {
        val start = (startSec * sampleRate).toInt().coerceIn(0, buf.lastIndex)
        val osc = PhaseOsc()
        for (i in start until buf.size) {
            val t = (i - start) * invSr
            val env = exp(-t * decayRate)
            if (env < 0.0015) break
            buf[i] += osc.sin(freqHz) * env * amp
        }
    }

    private fun applyStoneRoom(buf: DoubleArray, mix: Double) {
        // Short damped multi-tap early reflections mimicking a cold stone corridor
        val d1 = (sampleRate * 0.017).toInt()
        val d2 = (sampleRate * 0.031).toInt()
        val d3 = (sampleRate * 0.049).toInt()
        val lp = Biquad().setLP(sampleRate, 1650.0, 0.7)
        val wet = DoubleArray(buf.size)
        for (i in buf.indices) {
            var s = 0.0
            if (i >= d1) s += buf[i - d1] * 0.52
            if (i >= d2) s += buf[i - d2] * 0.34
            if (i >= d3) s += buf[i - d3] * 0.20
            wet[i] = lp.process(s)
        }
        for (i in buf.indices) {
            buf[i] += wet[i] * mix
        }
    }

    private fun alloc(durationSec: Float): DoubleArray =
        DoubleArray((sampleRate * durationSec).toInt().coerceAtLeast(16))

    private fun finalizePcm(buf: DoubleArray): ShortArray {
        val fadeIn = (sampleRate * 0.0015).toInt().coerceIn(1, buf.size / 4)
        val fadeOut = (sampleRate * 0.0045).toInt().coerceIn(1, buf.size / 2)
        var peak = 0.0
        for (i in buf.indices) {
            val a = abs(buf[i])
            if (a > peak) peak = a
        }
        val norm = if (peak > 1e-6) (1.15 / peak).coerceAtMost(2.5) else 1.0
        val out = ShortArray(buf.size)
        for (i in buf.indices) {
            var s = tanh(buf[i] * norm)
            if (i < fadeIn) s *= i.toDouble() / fadeIn
            val rem = buf.size - 1 - i
            if (rem < fadeOut) s *= rem.toDouble() / fadeOut
            out[i] = (s.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun Random.white(): Double = nextDouble() * 2.0 - 1.0

    private inner class PhaseOsc {
        private var phase = 0.0
        fun sin(freqHz: Double): Double {
            phase += TWO_PI * freqHz * invSr
            if (phase >= TWO_PI) phase -= TWO_PI
            return kotlin.math.sin(phase)
        }
    }

    private class Biquad {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var z1 = 0.0
        private var z2 = 0.0

        fun setLP(sr: Int, freq: Double, q: Double): Biquad {
            val f = freq.coerceIn(30.0, sr * 0.45)
            val w0 = TWO_PI * f / sr
            val cw = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))
            val a0Inv = 1.0 / (1.0 + alpha)
            b0 = (1.0 - cw) * 0.5 * a0Inv
            b1 = (1.0 - cw) * a0Inv
            b2 = b0
            a1 = -2.0 * cw * a0Inv
            a2 = (1.0 - alpha) * a0Inv
            return this
        }

        fun setHP(sr: Int, freq: Double, q: Double): Biquad {
            val f = freq.coerceIn(30.0, sr * 0.45)
            val w0 = TWO_PI * f / sr
            val cw = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))
            val a0Inv = 1.0 / (1.0 + alpha)
            b0 = (1.0 + cw) * 0.5 * a0Inv
            b1 = -(1.0 + cw) * a0Inv
            b2 = b0
            a1 = -2.0 * cw * a0Inv
            a2 = (1.0 - alpha) * a0Inv
            return this
        }

        fun setBP(sr: Int, freq: Double, q: Double): Biquad {
            val f = freq.coerceIn(30.0, sr * 0.45)
            val w0 = TWO_PI * f / sr
            val cw = cos(w0)
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.2))
            val a0Inv = 1.0 / (1.0 + alpha)
            b0 = alpha * a0Inv
            b1 = 0.0
            b2 = -alpha * a0Inv
            a1 = -2.0 * cw * a0Inv
            a2 = (1.0 - alpha) * a0Inv
            return this
        }

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) body.putShort(s)
        FileOutputStream(file).use {
            it.write(header.array())
            it.write(body.array())
        }
    }

    private companion object {
        const val CACHE_DIR_NAME = "iron_vow_sfx_v6"
        const val TWO_PI = 2.0 * PI
    }
}
