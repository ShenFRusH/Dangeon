package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.model.AudioEvent
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class SoundSynth(context: Context) {
    private val sampleRate = 22050
    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(10)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundIds = mutableMapOf<AudioEvent, Int>()

    @Volatile
    var enabled: Boolean = true

    @Volatile
    var volume: Float = 0.8f

    init {
        val dir = File(context.cacheDir, "iron_vow_sfx").apply { mkdirs() }
        try {
            AudioEvent.entries.forEach { event ->
                val file = File(dir, "${event.name.lowercase()}.wav")
                val samples = synthesize(event)
                writeWav(file, samples)
                soundIds[event] = soundPool.load(file.absolutePath, 1)
            }
        } catch (_: Exception) {
            // Gracefully stay silent if cache or audio decoder is unavailable.
        }
    }

    fun play(event: AudioEvent, pitchJitter: Float = 0.06f) {
        if (!enabled || volume <= 0.01f) return
        val id = soundIds[event] ?: return
        if (id == 0) return
        val rate = (1f + (Random.nextFloat() * 2f - 1f) * pitchJitter).coerceIn(0.6f, 1.5f)
        val v = volume.coerceIn(0f, 1f)
        soundPool.play(id, v, v, 1, 0, rate)
    }

    fun release() {
        soundPool.release()
    }

    private fun synthesize(event: AudioEvent): ShortArray {
        val rng = Random(event.ordinal * 7919 + 13)
        return when (event) {
            AudioEvent.SLASH -> gen(0.14f) { t, n ->
                val env = (1f - n) * (1f - n)
                val noise = rng.nextFloat() * 2f - 1f
                val whoosh = sin(2.0 * PI * (520.0 - 340.0 * n) * t).toFloat()
                (noise * 0.55f + whoosh * 0.3f) * env * 0.7f
            }
            AudioEvent.HIT_FLESH -> gen(0.12f) { t, n ->
                val env = exp(-n * 7.0).toFloat()
                val thud = sin(2.0 * PI * (150.0 - 90.0 * n) * t).toFloat()
                val crunch = (rng.nextFloat() * 2f - 1f) * 0.45f
                (thud * 0.75f + crunch) * env * 0.85f
            }
            AudioEvent.HIT_CRIT -> gen(0.22f) { t, n ->
                val env = exp(-n * 5.0).toFloat()
                val thud = sin(2.0 * PI * (170.0 - 110.0 * n) * t).toFloat()
                val clang = sin(2.0 * PI * 1120.0 * t).toFloat() * 0.45f +
                    sin(2.0 * PI * 1680.0 * t).toFloat() * 0.3f
                val noise = (rng.nextFloat() * 2f - 1f) * 0.35f
                (thud * 0.65f + clang + noise) * env * 0.9f
            }
            AudioEvent.SHIELD_BASH -> gen(0.26f) { t, n ->
                val env = exp(-n * 4.8).toFloat()
                val boom = sin(2.0 * PI * (130.0 - 80.0 * n) * t).toFloat()
                val metal = sin(2.0 * PI * 410.0 * t).toFloat() * 0.4f +
                    sin(2.0 * PI * 675.0 * t).toFloat() * 0.25f
                (boom * 0.85f + metal) * env * 0.95f
            }
            AudioEvent.WHIRLWIND -> gen(0.32f) { t, n ->
                val env = sin(PI * n).toFloat()
                val noise = (rng.nextFloat() * 2f - 1f) * 0.65f
                val sweep = sin(2.0 * PI * (240.0 + 380.0 * sin(PI * n)) * t).toFloat() * 0.45f
                (noise + sweep) * env * 0.85f
            }
            AudioEvent.CROSSBOW -> gen(0.16f) { t, n ->
                val env = exp(-n * 8.0).toFloat()
                val twang = sin(2.0 * PI * (360.0 - 210.0 * n) * t).toFloat()
                val snap = (rng.nextFloat() * 2f - 1f) * exp(-n * 18.0).toFloat()
                (twang * 0.65f + snap * 0.7f) * env * 0.85f
            }
            AudioEvent.WAR_CRY -> gen(0.45f) { t, n ->
                val env = sin(PI * n).toFloat() * exp(-n * 1.4).toFloat()
                val horn1 = sin(2.0 * PI * 146.8 * t).toFloat()
                val horn2 = sin(2.0 * PI * 220.0 * t).toFloat() * 0.6f
                val grit = (rng.nextFloat() * 2f - 1f) * 0.15f
                (horn1 + horn2 + grit) * env * 0.65f
            }
            AudioEvent.DASH -> gen(0.16f) { _, n ->
                val env = sin(PI * n).toFloat() * (1f - n * 0.5f)
                (rng.nextFloat() * 2f - 1f) * env * 0.55f
            }
            AudioEvent.FLASK -> gen(0.28f) { t, n ->
                val env = sin(PI * n).toFloat()
                val freq = 320.0 + 260.0 * sin(2.0 * PI * 9.0 * t)
                sin(2.0 * PI * freq * t).toFloat() * env * 0.45f
            }
            AudioEvent.PLAYER_HURT -> gen(0.20f) { t, n ->
                val env = exp(-n * 5.5).toFloat()
                val low = sin(2.0 * PI * (120.0 - 70.0 * n) * t).toFloat()
                val rasp = (rng.nextFloat() * 2f - 1f) * 0.5f
                (low * 0.8f + rasp) * env * 0.9f
            }
            AudioEvent.CRATE_BREAK -> gen(0.22f) { t, n ->
                val env = exp(-n * 6.5).toFloat()
                val crack = (rng.nextFloat() * 2f - 1f) * 0.85f
                val wood = sin(2.0 * PI * (260.0 - 160.0 * n) * t).toFloat() * 0.45f
                (crack + wood) * env * 0.8f
            }
            AudioEvent.COIN -> gen(0.18f) { t, n ->
                val env = exp(-n * 8.0).toFloat()
                val f = if (n < 0.35f) 1480.0 else 1975.0
                (sin(2.0 * PI * f * t).toFloat() + sin(2.0 * PI * f * 1.5 * t).toFloat() * 0.35f) * env * 0.55f
            }
            AudioEvent.LOOT_GEAR -> gen(0.24f) { t, n ->
                val env = exp(-n * 5.0).toFloat()
                val a = sin(2.0 * PI * 820.0 * t).toFloat()
                val b = sin(2.0 * PI * 1240.0 * t).toFloat() * 0.6f
                (a + b) * env * 0.55f
            }
            AudioEvent.LEVEL_UP -> gen(0.55f) { t, n ->
                val env = exp(-n * 2.2).toFloat() * (if (n < 0.05f) n / 0.05f else 1f)
                val f = when {
                    n < 0.30f -> 220.0
                    n < 0.58f -> 277.2
                    else -> 329.6
                }
                val tone = sin(2.0 * PI * f * t).toFloat() + sin(2.0 * PI * f * 2.0 * t).toFloat() * 0.35f
                tone * env * 0.55f
            }
            AudioEvent.ANVIL -> gen(0.38f) { t, n ->
                val env = exp(-n * 4.5).toFloat()
                val ring = sin(2.0 * PI * 1040.0 * t).toFloat() * 0.65f +
                    sin(2.0 * PI * 1590.0 * t).toFloat() * 0.45f +
                    sin(2.0 * PI * 2420.0 * t).toFloat() * 0.25f
                val hit = (rng.nextFloat() * 2f - 1f) * exp(-n * 24.0).toFloat() * 0.6f
                (ring + hit) * env * 0.7f
            }
            AudioEvent.STAIRS -> gen(0.42f) { t, n ->
                val env = exp(-n * 3.0).toFloat()
                val step = sin(2.0 * PI * (110.0 - 45.0 * n) * t).toFloat()
                val grind = (rng.nextFloat() * 2f - 1f) * 0.4f
                (step * 0.7f + grind) * env * 0.75f
            }
            AudioEvent.ENEMY_DIE -> gen(0.24f) { t, n ->
                val env = exp(-n * 4.8).toFloat()
                val drop = sin(2.0 * PI * (190.0 - 135.0 * n) * t).toFloat()
                val noise = (rng.nextFloat() * 2f - 1f) * 0.3f
                (drop * 0.75f + noise) * env * 0.75f
            }
            AudioEvent.BOSS_SLAM -> gen(0.45f) { t, n ->
                val env = exp(-n * 3.4).toFloat()
                val sub = sin(2.0 * PI * (95.0 - 60.0 * n) * t).toFloat()
                val rumble = (rng.nextFloat() * 2f - 1f) * 0.7f
                (sub * 0.95f + rumble) * env * 0.95f
            }
        }
    }

    private inline fun gen(durationSec: Float, sample: (t: Double, norm: Float) -> Float): ShortArray {
        val count = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val n = i.toFloat() / count.toFloat()
            val t = i.toDouble() / sampleRate.toDouble()
            val v = sample(t, n).coerceIn(-1f, 1f)
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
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
}
