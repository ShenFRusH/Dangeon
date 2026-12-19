package com.example.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES20
import android.opengl.GLUtils
import com.example.R
import kotlin.random.Random

class TextureAtlas(context: Context) {
    val stoneFloor: Int
    val stoneWall: Int
    val wood: Int
    val carpet: Int
    val iron: Int
    val stairs: Int
    val white: Int
    val radialGlow: Int
    val slashStreak: Int
    val weaponTrail: Int
    val thrustStreak: Int
    val smokePuff: Int
    val checkerGrid: Int

    init {
        stoneFloor = loadDrawableTexture(context, R.drawable.img_stone_floor_1797592980410, 512)
        stoneWall = loadDrawableTexture(context, R.drawable.img_stone_wall_1797592980104, 512)
        wood = uploadBitmap(createWoodBitmap(128), repeat = true, mipmap = true)
        carpet = uploadBitmap(createCarpetBitmap(128), repeat = true, mipmap = true)
        iron = uploadBitmap(createIronBitmap(128), repeat = true, mipmap = true)
        stairs = uploadBitmap(createStairsBitmap(128), repeat = false, mipmap = true)
        white = uploadBitmap(createSolidBitmap(16, Color.WHITE), repeat = true, mipmap = false)
        radialGlow = uploadBitmap(createRadialGlowBitmap(128), repeat = false, mipmap = false)
        slashStreak = uploadBitmap(createSlashStreakBitmap(128), repeat = false, mipmap = false)
        weaponTrail = uploadBitmap(createWeaponTrailBitmap(128), repeat = false, mipmap = false)
        thrustStreak = uploadBitmap(createThrustStreakBitmap(128), repeat = false, mipmap = false)
        smokePuff = uploadBitmap(createSmokePuffBitmap(96), repeat = false, mipmap = false)
        checkerGrid = uploadBitmap(createCheckerGridBitmap(128), repeat = true, mipmap = true)
    }

    private fun loadDrawableTexture(context: Context, resId: Int, potSize: Int): Int {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val raw = BitmapFactory.decodeResource(context.resources, resId, opts)
            ?: return uploadBitmap(createSolidBitmap(64, Color.DKGRAY), true, true)
        val scaled = if (raw.width != potSize || raw.height != potSize) {
            Bitmap.createScaledBitmap(raw, potSize, potSize, true).also { raw.recycle() }
        } else {
            raw
        }
        return uploadBitmap(scaled, repeat = true, mipmap = true)
    }

    private fun uploadBitmap(bmp: Bitmap, repeat: Boolean, mipmap: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(
            GLES20.GL_TEXTURE_2D,
            GLES20.GL_TEXTURE_MIN_FILTER,
            if (mipmap) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR
        )
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        if (mipmap) GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }

    private fun createSolidBitmap(size: Int, color: Int): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun createWoodBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(42)
        c.drawColor(Color.rgb(92, 60, 34))
        val p = Paint()
        val planks = 4
        val pw = size / planks
        for (i in 0 until planks) {
            val tone = rng.nextInt(-14, 15)
            p.color = Color.rgb((92 + tone).coerceIn(40, 140), (60 + tone).coerceIn(25, 95), (34 + tone).coerceIn(15, 65))
            c.drawRect((i * pw).toFloat(), 0f, ((i + 1) * pw).toFloat(), size.toFloat(), p)
            p.color = Color.argb(40, 30, 16, 8)
            repeat(10) {
                val x = i * pw + rng.nextFloat() * pw
                c.drawLine(x, 0f, x, size.toFloat(), p)
            }
            p.color = Color.rgb(32, 20, 12)
            p.strokeWidth = 2f
            c.drawLine((i * pw).toFloat(), 0f, (i * pw).toFloat(), size.toFloat(), p)
        }
        // Iron bands
        p.color = Color.rgb(46, 44, 42)
        c.drawRect(0f, size * 0.16f, size.toFloat(), size * 0.25f, p)
        c.drawRect(0f, size * 0.75f, size.toFloat(), size * 0.84f, p)
        return bmp
    }

    private fun createCarpetBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(99)
        c.drawColor(Color.rgb(108, 28, 24))
        val p = Paint()
        repeat(450) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            p.color = if (rng.nextBoolean()) Color.argb(28, 40, 8, 8) else Color.argb(24, 150, 56, 38)
            c.drawRect(x, y, x + 4f, y + 4f, p)
        }
        // Worn brass woven border motifs
        p.style = Paint.Style.STROKE
        p.strokeWidth = 4f
        p.color = Color.rgb(148, 108, 48)
        c.drawRect(10f, 10f, size - 10f, size - 10f, p)
        p.strokeWidth = 2f
        p.color = Color.rgb(62, 16, 14)
        c.drawRect(22f, 22f, size - 22f, size - 22f, p)
        return bmp
    }

    private fun createIronBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(7)
        c.drawColor(Color.rgb(38, 34, 32))
        val p = Paint()
        repeat(600) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val v = rng.nextInt(24, 58)
            p.color = Color.rgb(v, v - 2, v - 3)
            c.drawCircle(x, y, rng.nextFloat() * 3f + 1f, p)
        }
        return bmp
    }

    private fun createStairsBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        // Outer stone rim
        c.drawColor(Color.rgb(68, 62, 56))
        val pad = 12f
        val inner = size - pad * 2
        val steps = 6
        val sh = inner / steps
        for (i in 0 until steps) {
            val shade = (92 - i * 14).coerceAtLeast(8)
            p.color = Color.rgb(shade, shade - 4, shade - 6)
            c.drawRect(pad, pad + i * sh, size - pad, pad + (i + 1) * sh, p)
            p.color = Color.rgb((shade + 22).coerceAtMost(130), (shade + 16).coerceAtMost(120), (shade + 10).coerceAtMost(110))
            c.drawRect(pad, pad + i * sh, size - pad, pad + i * sh + 3f, p)
        }
        // Dark border frame
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = Color.rgb(168, 126, 56)
        c.drawRect(pad, pad, size - pad, size - pad, p)
        return bmp
    }

    private fun createRadialGlowBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val half = size * 0.5f
        val p = Paint().apply {
            shader = RadialGradient(
                half, half, half,
                intArrayOf(
                    Color.argb(255, 255, 255, 255),
                    Color.argb(180, 255, 255, 255),
                    Color.argb(55, 255, 255, 255),
                    Color.argb(0, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    /**
     * Feathered steel/air crescent smear: crisp outer leading edge (v=1), soft trailing fade (v=0),
     * tapered smoothly at both arc ends (u=0..1).
     */
    private fun createSlashStreakBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            // y=0 is top (v=0 -> inner), y=size-1 is bottom (v=1 -> outer edge)
            val v = y.toFloat() / (size - 1)
            val edgeAlpha = when {
                v > 0.88f -> (1f - v) / 0.12f
                v > 0.72f -> 1f
                else -> (v / 0.72f) * (v / 0.72f)
            }
            for (x in 0 until size) {
                val u = x.toFloat() / (size - 1)
                // Slight directional taper favoring the leading half of the arc
                val tipFade = kotlin.math.sin(u * Math.PI).toFloat().coerceIn(0f, 1f)
                val leadBias = (0.35f + 0.65f * u)
                val a = (edgeAlpha * tipFade * leadBias * 255f).toInt().coerceIn(0, 255)
                val lum = (205 + (v * 50f).toInt()).coerceIn(0, 255)
                bmp.setPixel(x, y, Color.argb(a, lum, lum, lum))
            }
        }
        return bmp
    }

    /**
     * Striated steel/air motion-blur ribbon for the 3D weapon trail:
     * u=0 is oldest tail (transparent), u=1 is leading blade edge (crisp with soft AA tip);
     * v=0 is inner/base edge (soft), v=1 is outer cutting edge (sharp bright ridge).
     */
    private fun createWeaponTrailBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            val v = y.toFloat() / (size - 1)
            val edge = when {
                v > 0.92f -> (1f - v) / 0.08f
                v > 0.80f -> 0.82f + 0.18f * ((v - 0.80f) / 0.12f)
                else -> (v / 0.80f) * (v / 0.80f) * 0.82f
            }
            // Subtle longitudinal steel-air speed striations (strictly non-magical)
            val streak = 0.84f + 0.10f * kotlin.math.sin(v * 29.0).toFloat() +
                0.06f * kotlin.math.sin(v * 61.0 + 1.3).toFloat()
            val ridge = if (v in 0.82f..0.95f) 1f else 0f
            for (x in 0 until size) {
                val u = x.toFloat() / (size - 1)
                val headSoft = if (u > 0.95f) (1f - u) / 0.05f else 1f
                val tailFade = (u * u * (0.35f + 0.65f * u)).coerceIn(0f, 1f)
                val a = (edge * streak * headSoft * tailFade * 255f).toInt().coerceIn(0, 255)
                val lum = (196 + (v * 38f).toInt() + (ridge * 21f).toInt()).coerceIn(0, 255)
                bmp.setPixel(x, y, Color.argb(a, lum, lum, lum))
            }
        }
        return bmp
    }

    /**
     * Sharp tapered piercing-air needle pointing toward v=1 (+Z), centered at u=0.5,
     * fading cleanly to transparent at v=0 (rear tail) and side edges.
     */
    private fun createThrustStreakBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            val v = y.toFloat() / (size - 1)
            val halfWidth = when {
                v > 0.78f -> ((1f - v) / 0.22f) * 0.42f + 0.03f
                else -> 0.14f + (v / 0.78f) * 0.31f
            }
            val alongFade = when {
                v > 0.92f -> (1f - v) / 0.08f
                else -> (v / 0.92f) * (0.28f + 0.72f * v)
            }
            for (x in 0 until size) {
                val u = x.toFloat() / (size - 1)
                val dist = kotlin.math.abs(u - 0.5f)
                val across = (1f - dist / halfWidth).coerceIn(0f, 1f)
                val core = across * across
                val a = (core * alongFade * 255f).toInt().coerceIn(0, 255)
                val lum = (210 + (across * 45f).toInt()).coerceIn(0, 255)
                bmp.setPixel(x, y, Color.argb(a, lum, lum, lum))
            }
        }
        return bmp
    }

    /**
     * Irregular organic soft dust/smoke puff (never reads as a hard glowing sphere).
     */
    private fun createSmokePuffBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(1337)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(5) {
            val ox = size * (0.38f + rng.nextFloat() * 0.24f)
            val oy = size * (0.38f + rng.nextFloat() * 0.24f)
            val rad = size * (0.28f + rng.nextFloat() * 0.18f)
            p.shader = RadialGradient(
                ox, oy, rad,
                intArrayOf(
                    Color.argb(125, 255, 255, 255),
                    Color.argb(65, 240, 236, 230),
                    Color.argb(0, 230, 224, 218)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(ox, oy, rad, p)
        }
        return bmp
    }

    /**
     * 2x2 checkerboard matching MeshBuilder's uvScale = 0.5f so every square equals exactly 1.0x1.0 tile.
     */
    private fun createCheckerGridBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val half = size * 0.5f
        val p = Paint()
        val dark = Color.rgb(0x34, 0x38, 0x40)
        val light = Color.rgb(0x3E, 0x43, 0x4D)
        p.color = dark; c.drawRect(0f, 0f, half, half, p)
        p.color = light; c.drawRect(half, 0f, size.toFloat(), half, p)
        p.color = light; c.drawRect(0f, half, half, size.toFloat(), p)
        p.color = dark; c.drawRect(half, half, size.toFloat(), size.toFloat(), p)
        // Subtle 1-tile hairline border for measuring dash distance accurately
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = Color.rgb(0x28, 0x2C, 0x33)
        c.drawRect(1f, 1f, half - 1f, half - 1f, p)
        c.drawRect(half + 1f, 1f, size - 1f, half - 1f, p)
        c.drawRect(1f, half + 1f, half - 1f, size - 1f, p)
        c.drawRect(half + 1f, half + 1f, size - 1f, size - 1f, p)
        return bmp
    }
}
