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
import com.example.R
import kotlin.random.Random

class TextureAtlas(context: Context, private val lit: LitProgram) {
    private val allTextureIds = ArrayList<Int>(32)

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
    val campBackdrop: Int
    val campBackdropAspect: Float

    init {
        stoneFloor = loadPbrDrawable(
            context, R.drawable.img_stone_floor_1797592980410,
            albedoSize = 1024, mapSize = 512, profile = PbrSurfaceProfile.STONE_FLOOR,
            albedoGain = 1.12f, macroNoise = true
        )
        stoneWall = loadPbrDrawable(
            context, R.drawable.img_stone_wall_1797592980104,
            albedoSize = 1024, mapSize = 512, profile = PbrSurfaceProfile.STONE_WALL,
            albedoGain = 1.16f, macroNoise = true
        )
        wood = loadPbrDrawable(
            context, R.drawable.img_dark_wood_1797695021394,
            albedoSize = 512, mapSize = 512, profile = PbrSurfaceProfile.DARK_WOOD,
            albedoGain = 1.38f
        )
        carpet = loadPbrDrawable(
            context, R.drawable.img_crimson_carpet_1797695020455,
            albedoSize = 512, mapSize = 512, profile = PbrSurfaceProfile.WOVEN_CARPET,
            albedoGain = 1.18f
        )
        iron = loadPbrDrawable(
            context, R.drawable.img_forged_iron_1797695019886,
            albedoSize = 512, mapSize = 512, profile = PbrSurfaceProfile.FORGED_IRON,
            albedoGain = 1.30f
        )
        stairs = uploadPbr(createStairsBitmap(512), PbrSurfaceProfile.STONE_STAIRS, repeat = false, mapSize = 512)
        white = track(GlTextureHelper.upload2D(GlTextureHelper.createSolidBitmap(16, Color.WHITE), repeat = true, mipmap = false))
        radialGlow = track(GlTextureHelper.upload2D(createRadialGlowBitmap(128), repeat = false, mipmap = false))
        slashStreak = track(GlTextureHelper.upload2D(createSlashStreakBitmap(128), repeat = false, mipmap = false))
        weaponTrail = track(GlTextureHelper.upload2D(createWeaponTrailBitmap(128), repeat = false, mipmap = false))
        thrustStreak = track(GlTextureHelper.upload2D(createThrustStreakBitmap(128), repeat = false, mipmap = false))
        smokePuff = track(GlTextureHelper.upload2D(createSmokePuffBitmap(96), repeat = false, mipmap = false))
        checkerGrid = track(GlTextureHelper.upload2D(createCheckerGridBitmap(256), repeat = true, mipmap = true))
        val (bgId, bgAspect) = loadBackdropDrawable(context, R.drawable.img_camp_backdrop_1797592978711, maxDim = 512)
        campBackdrop = bgId
        campBackdropAspect = bgAspect
    }

    fun dispose() {
        if (allTextureIds.isEmpty()) return
        val ids = IntArray(allTextureIds.size) { allTextureIds[it] }
        GLES20.glDeleteTextures(ids.size, ids, 0)
        allTextureIds.clear()
    }

    private fun track(id: Int): Int {
        allTextureIds.add(id)
        return id
    }

    private fun loadPbrDrawable(
        context: Context,
        resId: Int,
        albedoSize: Int,
        mapSize: Int,
        profile: PbrSurfaceProfile,
        albedoGain: Float = 1.0f,
        macroNoise: Boolean = false
    ): Int {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val raw = BitmapFactory.decodeResource(context.resources, resId, opts)
            ?: return track(GlTextureHelper.upload2D(GlTextureHelper.createSolidBitmap(64, Color.DKGRAY), repeat = true, mipmap = true))
        val scaled = if (raw.width != albedoSize || raw.height != albedoSize) {
            Bitmap.createScaledBitmap(raw, albedoSize, albedoSize, true).also { raw.recycle() }
        } else {
            raw
        }
        return uploadPbr(scaled, profile, repeat = true, mapSize = mapSize, albedoGain = albedoGain, macroNoise = macroNoise)
    }

    private fun loadBackdropDrawable(context: Context, resId: Int, maxDim: Int): Pair<Int, Float> {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val raw = BitmapFactory.decodeResource(context.resources, resId, opts)
            ?: return track(GlTextureHelper.upload2D(GlTextureHelper.createSolidBitmap(16, Color.rgb(18, 16, 15)), repeat = false, mipmap = false)) to 1f
        val aspect = (raw.width.toFloat() / raw.height.coerceAtLeast(1).toFloat()).coerceIn(0.4f, 2.5f)
        val longSide = maxOf(raw.width, raw.height)
        val scaled = if (longSide > maxDim) {
            val scale = maxDim.toFloat() / longSide.toFloat()
            val tw = (raw.width * scale).toInt().coerceAtLeast(16)
            val th = (raw.height * scale).toInt().coerceAtLeast(16)
            Bitmap.createScaledBitmap(raw, tw, th, true).also { raw.recycle() }
        } else {
            raw
        }
        val id = track(GlTextureHelper.upload2D(scaled, repeat = false, mipmap = false))
        return id to aspect
    }

    private fun uploadPbr(
        src: Bitmap,
        profile: PbrSurfaceProfile,
        repeat: Boolean,
        mapSize: Int,
        albedoGain: Float = 1.0f,
        macroNoise: Boolean = false
    ): Int {
        // Derive normal/ORM maps before albedo gain so bright highlights never clip relief
        val (normalBmp, ormBmp) = PbrMapGenerator.generateBitmaps(src, mapSize, profile, wrap = repeat)
        val albedoBmp = PbrMapGenerator.liftAlbedo(src, albedoGain)
        if (albedoBmp !== src) src.recycle()

        val albedoId = track(GlTextureHelper.upload2D(albedoBmp, repeat = repeat, mipmap = true))
        val normalId = track(GlTextureHelper.upload2D(normalBmp, repeat = repeat, mipmap = true))
        val ormId = track(GlTextureHelper.upload2D(ormBmp, repeat = repeat, mipmap = true))
        lit.registerMaterial(albedoId, normalId, ormId, normalScale = 1.0f, macroNoise = macroNoise)
        return albedoId
    }

    private fun createStairsBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(314)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val s = size / 128f
        // Outer dressed stone rim
        c.drawColor(Color.rgb(74, 68, 62))
        val pad = 12f * s
        val inner = size - pad * 2f
        val steps = 6
        val sh = inner / steps
        for (i in 0 until steps) {
            val top = pad + i * sh
            val bot = pad + (i + 1) * sh
            val shade = (98 - i * 14).coerceAtLeast(10)
            p.shader = android.graphics.LinearGradient(
                0f, top, 0f, bot,
                Color.rgb((shade + 10).coerceAtMost(135), (shade + 5).coerceAtMost(126), shade),
                Color.rgb((shade - 12).coerceAtLeast(4), (shade - 14).coerceAtLeast(4), (shade - 15).coerceAtLeast(4)),
                Shader.TileMode.CLAMP
            )
            c.drawRect(pad, top, size - pad, bot, p)
            p.shader = null
            // Worn stone tread lip highlight & riser groove
            p.color = Color.rgb((shade + 26).coerceAtMost(148), (shade + 20).coerceAtMost(138), (shade + 14).coerceAtMost(126))
            c.drawRect(pad, top, size - pad, top + 3.2f * s, p)
            p.color = Color.argb(145, 10, 9, 8)
            c.drawRect(pad, bot - 2.0f * s, size - pad, bot, p)
        }
        // Subtle chiseled stone grain & wear speckle for crisp normal-map detail
        val pts = FloatArray(1400 * 2)
        for (i in 0 until 1400) {
            pts[i * 2] = rng.nextFloat() * size
            pts[i * 2 + 1] = rng.nextFloat() * size
        }
        p.strokeWidth = 1.6f * s
        p.color = Color.argb(32, 18, 16, 14)
        c.drawPoints(pts, 0, 1400, p)
        p.color = Color.argb(26, 190, 182, 168)
        c.drawPoints(pts, 1400, 1400, p)
        // Weathered bronze stair border frame
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f * s
        p.color = Color.rgb(174, 132, 60)
        c.drawRect(pad, pad, size - pad, size - pad, p)
        p.strokeWidth = 2f * s
        p.color = Color.argb(130, 32, 24, 14)
        c.drawRect(pad + 3.5f * s, pad + 3.5f * s, size - pad - 3.5f * s, size - pad - 3.5f * s, p)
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
        val border = (size / 64f).coerceAtLeast(1f)
        val inset = border * 0.5f
        p.style = Paint.Style.STROKE
        p.strokeWidth = border
        p.color = Color.rgb(0x28, 0x2C, 0x33)
        c.drawRect(inset, inset, half - inset, half - inset, p)
        c.drawRect(half + inset, inset, size - inset, half - inset, p)
        c.drawRect(inset, half + inset, half - inset, size - inset, p)
        c.drawRect(half + inset, half + inset, size - inset, size - inset, p)
        return bmp
    }
}
