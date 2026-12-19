package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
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

    private val soundIds = ConcurrentHashMap<AudioEvent, Int>()
    private val loadedIds = ConcurrentHashMap<Int, Boolean>()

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
                for (oldName in listOf("iron_vow_sfx", "iron_vow_sfx_v2")) {
                    val legacyDir = File(appCacheDir, oldName)
                    if (legacyDir.exists()) legacyDir.deleteRecursively()
                }
                val dir = File(appCacheDir, CACHE_DIR_NAME).apply { mkdirs() }
                for (event in AudioEvent.entries) {
                    if (released) break
                    val file = File(dir, "${event.name.lowercase()}.wav")
                    if (!file.exists() || file.length() <= 44L) {
                        val pcm = synthesize(event)
                        if (released) break
                        writeWav(file, pcm)
                    }
                    if (released) break
                    val id = soundPool.load(file.absolutePath, 1)
                    if (id != 0) {
                        soundIds[event] = id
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

    fun play(event: AudioEvent, pitchJitter: Float = 0.06f) {
        if (released || !enabled || volume <= 0.01f) return
        val id = soundIds[event] ?: return
        if (id == 0 || loadedIds[id] != true) return
        val jitter = if (pitchJitter > 0f) (Random.nextFloat() * 2f - 1f) * pitchJitter else 0f
        val rate = (1f + jitter).coerceIn(0.65f, 1.45f)
        val gain = (volume * eventGain(event)).coerceIn(0f, 1f)
        if (gain <= 0.005f) return
        try {
            soundPool.play(id, gain, gain, eventPriority(event), 0, rate)
        } catch (_: Exception) {
            // Ignore races against release().
        }
    }

    fun release() {
        released = true
        soundIds.clear()
        loadedIds.clear()
        try {
            soundPool.release()
        } catch (_: Exception) {
            // Ignore already-released pool.
        }
    }

    private fun eventGain(event: AudioEvent): Float = when (event) {
        AudioEvent.STEP_BARE -> 0.40f
        AudioEvent.STEP_LIGHT -> 0.45f
        AudioEvent.STEP_MEDIUM -> 0.50f
        AudioEvent.STEP_HEAVY -> 0.56f
        AudioEvent.STAMINA_EMPTY -> 0.42f
        AudioEvent.DASH -> 0.52f
        AudioEvent.SWING_SWORD, AudioEvent.SWING_THRUST, AudioEvent.SWING_SABER -> 0.60f
        AudioEvent.SLASH -> 0.60f
        AudioEvent.SWING_AXE, AudioEvent.SWING_MACE, AudioEvent.SWING_HALBERD -> 0.72f
        AudioEvent.FLASK, AudioEvent.FLASK_OPEN, AudioEvent.FLASK_GULP -> 0.72f
        AudioEvent.FLASK_EXHALE -> 0.58f
        AudioEvent.COIN -> 0.62f
        AudioEvent.LOOT_GEAR -> 0.68f
        AudioEvent.HIT_ARMOR -> 0.78f
        AudioEvent.HIT_FLESH, AudioEvent.HIT_SWORD, AudioEvent.HIT_SABER -> 0.86f
        AudioEvent.HIT_AXE, AudioEvent.HIT_MACE, AudioEvent.HIT_HALBERD -> 0.94f
        AudioEvent.CRATE_BREAK, AudioEvent.BARREL_BREAK -> 0.90f
        AudioEvent.HIT_CRIT, AudioEvent.SHIELD_BASH, AudioEvent.BOSS_SLAM -> 1.0f
        AudioEvent.PLAYER_HURT, AudioEvent.ENEMY_DIE -> 0.88f
        AudioEvent.WHIRLWIND, AudioEvent.CROSSBOW, AudioEvent.WAR_CRY -> 0.84f
        AudioEvent.ANVIL -> 0.80f
        AudioEvent.HIT_METAL_ENV -> 0.78f
        AudioEvent.HIT_STONE -> 0.76f
        AudioEvent.STAIRS -> 0.76f
        AudioEvent.LEVEL_UP -> 0.78f
    }

    private fun eventPriority(event: AudioEvent): Int = when (event) {
        AudioEvent.STEP_BARE, AudioEvent.STEP_LIGHT, AudioEvent.STEP_MEDIUM, AudioEvent.STEP_HEAVY -> 0
        AudioEvent.HIT_CRIT, AudioEvent.PLAYER_HURT, AudioEvent.BOSS_SLAM, AudioEvent.SHIELD_BASH -> 2
        else -> 1
    }

    private fun synthesize(event: AudioEvent): ShortArray {
        val rng = Random(event.ordinal * 7919 + 421)
        val buf = when (event) {
            // --- Footsteps on stone ---
            AudioEvent.STEP_BARE -> synthStepBare(rng)
            AudioEvent.STEP_LIGHT -> synthStepLight(rng)
            AudioEvent.STEP_MEDIUM -> synthStepMedium(rng)
            AudioEvent.STEP_HEAVY -> synthStepHeavy(rng)

            // --- Weapon swings ---
            AudioEvent.SLASH -> synthSwingSword(rng, 0.19f, 1.0)
            AudioEvent.SWING_SWORD -> synthSwingSword(rng, 0.18f, 1.08)
            AudioEvent.SWING_THRUST -> synthSwingThrust(rng)
            AudioEvent.SWING_SABER -> synthSwingSaber(rng)
            AudioEvent.SWING_AXE -> synthSwingHeavy(rng, 0.28f, lowPeak = 490.0, grit = 0.32, subFreq = 105.0)
            AudioEvent.SWING_MACE -> synthSwingHeavy(rng, 0.27f, lowPeak = 350.0, grit = 0.14, subFreq = 86.0)
            AudioEvent.SWING_HALBERD -> synthSwingHalberd(rng)

            // --- Weapon hits & armor ---
            AudioEvent.HIT_FLESH -> synthHitFlesh(rng)
            AudioEvent.HIT_SWORD -> synthHitBlade(rng, sliceFreq = 2450.0, ringFreq = 1860.0, dur = 0.19f, weight = 0.78)
            AudioEvent.HIT_SABER -> synthHitBlade(rng, sliceFreq = 3250.0, ringFreq = 2380.0, dur = 0.16f, weight = 0.65)
            AudioEvent.HIT_AXE -> synthHitAxe(rng)
            AudioEvent.HIT_MACE -> synthHitMace(rng)
            AudioEvent.HIT_HALBERD -> synthHitHalberd(rng)
            AudioEvent.HIT_ARMOR -> synthHitArmor(rng)
            AudioEvent.HIT_CRIT -> synthHitCrit(rng)

            // --- Destructible props ---
            AudioEvent.CRATE_BREAK -> synthCrateBreak(rng)
            AudioEvent.BARREL_BREAK -> synthBarrelBreak(rng)

            // --- Healing flask & exhaustion ---
            AudioEvent.FLASK -> synthFlaskGulp(rng, 1.0)
            AudioEvent.FLASK_OPEN -> synthFlaskOpen(rng)
            AudioEvent.FLASK_GULP -> synthFlaskGulp(rng, 1.04)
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

            // --- Pickups & world interactions ---
            AudioEvent.COIN -> synthCoin(rng)
            AudioEvent.LOOT_GEAR -> synthLootGear(rng)
            AudioEvent.LEVEL_UP -> synthLevelUp(rng)
            AudioEvent.ANVIL -> synthAnvil(rng)
            AudioEvent.HIT_STONE -> synthHitStone(rng)
            AudioEvent.HIT_METAL_ENV -> synthHitMetalEnv(rng)
            AudioEvent.STAIRS -> synthStairs(rng)
        }
        return finalizePcm(buf)
    }

    // =========================================================================
    // Footsteps
    // =========================================================================

    private fun synthStepBare(rng: Random): DoubleArray {
        val out = alloc(0.11f)
        val osc = PhaseOsc()
        val slapBp = Biquad().setBP(sampleRate, 1050.0, 1.4)
        val gritHp = Biquad().setHP(sampleRate, 2600.0, 0.8)
        for (i in out.indices) {
            val t = i * invSr
            val thump = osc.sin(92.0 * exp(-t * 18.0) + 46.0) * exp(-t * 36.0) * 0.72
            val n = rng.white()
            val slap = slapBp.process(n) * exp(-abs(t - 0.012) * 140.0) * 0.52
            val grit = gritHp.process(n) * exp(-t * 65.0) * 0.14
            out[i] = thump + slap + grit
        }
        return out
    }

    private fun synthStepLight(rng: Random): DoubleArray {
        val out = alloc(0.13f)
        val osc = PhaseOsc()
        val soleBp = Biquad().setBP(sampleRate, 680.0, 1.6)
        val tapBp = Biquad().setBP(sampleRate, 1620.0, 2.1)
        val leatherBp = Biquad().setBP(sampleRate, 3100.0, 1.2)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val heel = osc.sin(118.0 * exp(-t * 22.0) + 60.0) * exp(-t * 42.0) * 0.65
            val sole = soleBp.process(n) * exp(-t * 62.0) * 0.82
            val toeTap = tapBp.process(n) * exp(-abs(t - 0.028) * 125.0) * 0.44
            val creak = leatherBp.process(n) * exp(-t * 48.0) * 0.18
            out[i] = heel + sole + toeTap + creak
        }
        return out
    }

    private fun synthStepMedium(rng: Random): DoubleArray {
        val out = alloc(0.17f)
        val osc = PhaseOsc()
        val soleBp = Biquad().setBP(sampleRate, 560.0, 1.5)
        val scrapeBp = Biquad().setBP(sampleRate, 1850.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val heel = osc.sin(112.0 * exp(-t * 20.0) + 52.0) * exp(-t * 36.0) * 0.78
            val sole = soleBp.process(n) * exp(-t * 50.0) * 0.78
            val scrape = scrapeBp.process(n) * exp(-abs(t - 0.022) * 85.0) * 0.30
            out[i] = heel + sole + scrape
        }
        // Subtle damped chainmail ring rattle
        addMetalClink(out, 0.014f, 0.055f, 2750.0, 4120.0, 0.11, rng)
        addMetalClink(out, 0.036f, 0.060f, 3380.0, 5180.0, 0.09, rng)
        addMetalClink(out, 0.058f, 0.050f, 2420.0, 3860.0, 0.06, rng)
        return out
    }

    private fun synthStepHeavy(rng: Random): DoubleArray {
        val out = alloc(0.22f)
        val osc = PhaseOsc()
        val stoneBp = Biquad().setBP(sampleRate, 780.0, 1.4)
        val gritBp = Biquad().setBP(sampleRate, 2400.0, 1.6)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val sub = osc.sin(106.0 * exp(-t * 19.0) + 42.0) * exp(-t * 28.0) * 0.92
            val clack = stoneBp.process(n) * exp(-t * 56.0) * 0.76
            val grit = gritBp.process(n) * exp(-abs(t - 0.030) * 65.0) * 0.32
            out[i] = sub + clack + grit
        }
        // Sabaton heel iron strike + cuirass/tasset settle
        addMetalClink(out, 0.002f, 0.085f, 1180.0, 1940.0, 0.28, rng)
        addMetalClink(out, 0.026f, 0.075f, 2120.0, 3490.0, 0.16, rng)
        addMetalClink(out, 0.064f, 0.070f, 1520.0, 2680.0, 0.11, rng)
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
        val out = alloc(0.16f)
        val osc = PhaseOsc()
        val midBp = Biquad().setBP(sampleRate, 520.0, 1.3)
        val tearBp = Biquad().setBP(sampleRate, 1900.0, 1.7)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = osc.sin(138.0 * exp(-t * 28.0) + 42.0) * exp(-t * 26.0) * 0.95
            val crunch = midBp.process(n) * exp(-t * 34.0) * 0.72
            val tear = tearBp.process(n) * exp(-t * 58.0) * 0.36
            out[i] = thud + crunch + tear
        }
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
        val meatBp = Biquad().setBP(sampleRate, 620.0, 1.2)
        for (i in out.indices) {
            val t = i * invSr
            val u = i.toDouble() / out.size
            if (i and 7 == 0) {
                sliceBp.setBP(sampleRate, sliceFreq * (1.0 - 0.38 * u), 2.0)
            }
            val n = rng.white()
            val thud = osc.sin(142.0 * exp(-t * 30.0) + 46.0) * exp(-t * 26.0) * weight
            val slice = sliceBp.process(n) * exp(-t * 42.0) * 0.92
            val meat = meatBp.process(n) * exp(-t * 32.0) * 0.56
            val glint = ring.sin(ringFreq) * exp(-t * 48.0) * 0.14
            out[i] = thud + slice + meat + glint
        }
        return out
    }

    private fun synthHitAxe(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val sub = PhaseOsc()
        val crunchBp = Biquad().setBP(sampleRate, 720.0, 1.25)
        val biteBp = Biquad().setBP(sampleRate, 1780.0, 1.9)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = sub.sin(126.0 * exp(-t * 24.0) + 36.0) * exp(-t * 19.0) * 1.15
            val crunch = crunchBp.process(n) * exp(-t * 26.0) * 0.95
            val bite = biteBp.process(n) * exp(-t * 44.0) * 0.62
            out[i] = thud + crunch + bite
        }
        addWoodSnap(out, 0.011f, 0.045f, 1280.0, 0.34, rng)
        addMetalClink(out, 0.002f, 0.09f, 940.0, 1490.0, 0.16, rng)
        return out
    }

    private fun synthHitMace(rng: Random): DoubleArray {
        val out = alloc(0.25f)
        val sub = PhaseOsc()
        val iron = PhaseOsc()
        val boneBp = Biquad().setBP(sampleRate, 540.0, 1.35)
        val crackBp = Biquad().setBP(sampleRate, 1180.0, 2.2)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val boom = sub.sin(108.0 * exp(-t * 21.0) + 30.0) * exp(-t * 16.5) * 1.28
            val knock = iron.sin(370.0 * exp(-t * 30.0) + 210.0) * exp(-t * 38.0) * 0.34
            val bone = boneBp.process(n) * exp(-t * 24.0) * 0.92
            val crack = crackBp.process(n) * exp(-t * 48.0) * 0.50
            out[i] = boom + knock + bone + crack
        }
        addWoodSnap(out, 0.016f, 0.040f, 980.0, 0.30, rng)
        return out
    }

    private fun synthHitHalberd(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val sub = PhaseOsc()
        val tearBp = Biquad().setBP(sampleRate, 1450.0, 1.7)
        val midBp = Biquad().setBP(sampleRate, 620.0, 1.2)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = sub.sin(118.0 * exp(-t * 24.0) + 38.0) * exp(-t * 20.0) * 1.05
            val mid = midBp.process(n) * exp(-t * 25.0) * 0.78
            val tear = tearBp.process(n) * exp(-t * 36.0) * 0.78
            out[i] = thud + mid + tear
        }
        addMetalClink(out, 0.001f, 0.14f, 1380.0, 2140.0, 0.24, rng)
        return out
    }

    private fun synthHitArmor(rng: Random): DoubleArray {
        val out = alloc(0.26f)
        val scrapeBp = Biquad().setBP(sampleRate, 3850.0, 2.0)
        val bodyBp = Biquad().setBP(sampleRate, 1150.0, 1.5)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            out[i] = scrapeBp.process(n) * exp(-t * 62.0) * 0.65 +
                bodyBp.process(n) * exp(-t * 42.0) * 0.45
        }
        addMetalPartial(out, 0.0f, 1080.0, 24.0, 0.42)
        addMetalPartial(out, 0.0f, 1690.0, 19.0, 0.36)
        addMetalPartial(out, 0.0f, 2410.0, 22.0, 0.28)
        addMetalPartial(out, 0.0f, 3340.0, 28.0, 0.20)
        addMetalPartial(out, 0.0f, 4280.0, 34.0, 0.14)
        return out
    }

    private fun synthHitStone(rng: Random): DoubleArray {
        val out = alloc(0.24f)
        val flintBp = Biquad().setBP(sampleRate, 3600.0, 2.4)
        val gritBp = Biquad().setBP(sampleRate, 1750.0, 1.5)
        val thudOsc = PhaseOsc()
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val thud = thudOsc.sin(155.0 * exp(-t * 28.0) + 64.0) * exp(-t * 36.0) * 0.56
            val flint = flintBp.process(n) * exp(-t * 72.0) * 0.92
            val grit = gritBp.process(n) * exp(-t * 28.0) * 0.48
            out[i] = thud + flint + grit
        }
        // High steel-on-stone spark ring + cascading pebble ticks
        addMetalPartial(out, 0.0f, 2840.0, 34.0, 0.30)
        addMetalPartial(out, 0.0f, 4120.0, 40.0, 0.22)
        addWoodSnap(out, 0.018f, 0.025f, 3100.0, 0.30, rng)
        addWoodSnap(out, 0.068f, 0.022f, 2680.0, 0.20, rng)
        addWoodSnap(out, 0.125f, 0.020f, 3450.0, 0.12, rng)
        return out
    }

    private fun synthHitMetalEnv(rng: Random): DoubleArray {
        val out = alloc(0.36f)
        val strikeBp = Biquad().setBP(sampleRate, 3100.0, 2.1)
        val bodyBp = Biquad().setBP(sampleRate, 920.0, 1.6)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            out[i] = strikeBp.process(n) * exp(-t * 58.0) * 0.72 +
                bodyBp.process(n) * exp(-t * 32.0) * 0.48
        }
        // Hollow wrought-iron brazier bowl ring
        addMetalPartial(out, 0.0f, 640.0, 10.5, 0.48)
        addMetalPartial(out, 0.0f, 1185.0, 12.0, 0.38)
        addMetalPartial(out, 0.0f, 1920.0, 16.0, 0.28)
        addMetalPartial(out, 0.0f, 2890.0, 22.0, 0.18)
        addMetalPartial(out, 0.0f, 3960.0, 28.0, 0.12)
        return out
    }

    private fun synthHitCrit(rng: Random): DoubleArray {
        val out = alloc(0.30f)
        val sub = PhaseOsc()
        val crunchBp = Biquad().setBP(sampleRate, 880.0, 1.2)
        val ripBp = Biquad().setBP(sampleRate, 2750.0, 1.8)
        for (i in out.indices) {
            val t = i * invSr
            val n = rng.white()
            val punch = sub.sin(134.0 * exp(-t * 24.0) + 32.0) * exp(-t * 14.5) * 1.25
            val crunch = crunchBp.process(n) * exp(-t * 22.0) * 0.96
            val rip = ripBp.process(n) * exp(-t * 36.0) * 0.72
            out[i] = punch + crunch + rip
        }
        addWoodSnap(out, 0.008f, 0.05f, 1620.0, 0.38, rng)
        addMetalPartial(out, 0.0f, 1320.0, 18.0, 0.26)
        addMetalPartial(out, 0.0f, 2080.0, 21.0, 0.22)
        addMetalPartial(out, 0.0f, 3190.0, 26.0, 0.15)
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
        val out = alloc(0.17f)
        val popOsc = PhaseOsc()
        val rubBp = Biquad()
        val sloshBp = Biquad().setBP(sampleRate, 1150.0, 2.2)
        for (i in out.indices) {
            val t = i * invSr
            var s = 0.0
            // 0..0.055s: dry cork friction pull
            if (t < 0.060) {
                val u = t / 0.060
                if (i and 7 == 0) rubBp.setBP(sampleRate, 1150.0 + 620.0 * u, 3.8)
                s += rubBp.process(rng.white()) * sin(PI * u) * 0.42
            }
            // 0.052s: crisp hollow bottle pop
            if (t >= 0.048) {
                val pt = t - 0.048
                val freq = 295.0 + 320.0 * (1.0 - exp(-pt * 95.0))
                s += popOsc.sin(freq) * exp(-pt * 46.0) * 0.96
                s += sloshBp.process(rng.white()) * exp(-pt * 52.0) * 0.36
            }
            out[i] = s
        }
        return out
    }

    private fun synthFlaskGulp(rng: Random, pitch: Double): DoubleArray {
        val out = alloc(0.18f)
        val osc = PhaseOsc()
        val osc2 = PhaseOsc()
        val wetBp = Biquad().setBP(sampleRate, 1650.0 * pitch, 2.4)
        for (i in out.indices) {
            val t = i * invSr
            val u = t / 0.18
            val env = sin(PI * u.pow(0.75)).pow(1.6)
            // Rising-then-settling throat bubble resonance
            val f = (175.0 + 280.0 * sin(PI * u.pow(0.68))) * pitch
            val tone = osc.sin(f) * 0.85 + osc2.sin(f * 1.92) * 0.22
            val wet = wetBp.process(rng.white()) * exp(-abs(u - 0.48) * 10.0) * 0.26
            out[i] = (tone + wet) * env
        }
        return out
    }

    private fun synthFlaskExhale(rng: Random): DoubleArray {
        val out = alloc(0.32f)
        val breathBp = Biquad()
        val throatBp = Biquad().setBP(sampleRate, 390.0, 2.5)
        for (i in out.indices) {
            val u = i.toDouble() / out.size
            val env = sin(PI * u.pow(0.65)).pow(1.35) * (1.0 - 0.25 * u)
            if (i and 7 == 0) breathBp.setBP(sampleRate, 960.0 - 380.0 * u, 1.45)
            val n = rng.white()
            out[i] = (breathBp.process(n) * 0.88 + throatBp.process(n) * 0.34) * env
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
    // Pickups & World
    // =========================================================================

    private fun synthCoin(rng: Random): DoubleArray {
        val out = alloc(0.22f)
        addMetalClink(out, 0.000f, 0.11f, 2480.0, 3920.0, 0.58, rng)
        addMetalClink(out, 0.052f, 0.14f, 2960.0, 4680.0, 0.52, rng)
        return out
    }

    private fun synthLootGear(rng: Random): DoubleArray {
        val out = alloc(0.28f)
        val clothBp = Biquad().setBP(sampleRate, 820.0, 1.3)
        for (i in out.indices) {
            val t = i * invSr
            out[i] = clothBp.process(rng.white()) * exp(-t * 22.0) * 0.42
        }
        addMetalClink(out, 0.015f, 0.14f, 1320.0, 2140.0, 0.44, rng)
        addMetalClink(out, 0.072f, 0.16f, 1760.0, 2860.0, 0.38, rng)
        return out
    }

    private fun synthLevelUp(rng: Random): DoubleArray {
        // Low forged war-bell / iron horn triad — solemn, zero-magic.
        val out = alloc(0.66f)
        val h1 = PhaseOsc()
        val h2 = PhaseOsc()
        val gritBp = Biquad().setBP(sampleRate, 540.0, 1.4)
        for (i in out.indices) {
            val t = i * invSr
            val u = i.toDouble() / out.size
            val env = (u / 0.06).coerceAtMost(1.0) * exp(-u * 2.4)
            val f = when {
                u < 0.28 -> 196.0
                u < 0.56 -> 246.9
                else -> 293.7
            }
            val tone = h1.sin(f) * 0.65 + h2.sin(f * 1.5) * 0.28
            val grit = gritBp.process(rng.white()) * exp(-t * 14.0) * 0.14
            out[i] = (tone + grit) * env
        }
        addMetalPartial(out, 0.0f, 784.0, 10.0, 0.22)
        addMetalPartial(out, 0.18f, 1175.0, 9.0, 0.22)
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
        const val CACHE_DIR_NAME = "iron_vow_sfx_v3"
        const val TWO_PI = 2.0 * PI
    }
}
