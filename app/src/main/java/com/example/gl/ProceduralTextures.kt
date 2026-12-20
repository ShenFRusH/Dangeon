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
    private val allTextureIds = ArrayList<Int>(72)
    private val ownedMeshes = ArrayList<GlMesh>(8)
    var estimatedVramBytes: Long = 0L
        private set

    // Stage 2 material textures (1024x1024 seamless albedo RGB_565 + normal ARGB_8888)
    val dirtMud01: Int
    val dirtMud02: Int
    val autumnGrass01: Int
    val autumnGrass02: Int
    val fallenLeaves01: Int
    val fallenLeaves02: Int
    val brickPillar: Int
    val rustedIron: Int
    val weatheredWood: Int
    val mossyStone: Int
    val cryptSteps: Int

    // Normal map texture IDs exposed for TerrainProgram multi-texture splatting
    val dirtMud01Normal: Int
    val autumnGrass01Normal: Int
    val fallenLeaves01Normal: Int

    // Stage 2 object textures (512x512)
    val oakBark: Int
    val oakFoliage: Int
    val spruceNeedles: Int
    val crate: Int
    val woodFence: Int
    val ironFence: Int
    val cryptGate: Int
    val storehouseDoor: Int
    val torchTex: Int
    val debris: Int

    // Grave variants 0..5 (256x256 + .obj models)
    val graveTextures: List<Int>
    val graveMeshes: List<GlMesh>

    // Enemy textures & gravedigger shovel .obj
    val houndTex: Int
    val gravediggerTex: Int
    val armoredGuardTex: Int
    val shovelTex: Int
    val shovelMesh: GlMesh

    // Legacy aliases preserved for existing camp/sandbox/hero/prop calls
    val stoneFloor: Int
    val stoneWall: Int
    val wood: Int
    val iron: Int

    // VFX & UI utility textures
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
        fun loadMat(name: String, fallbackColor: Int, nScale: Float = 1.0f, macro: Boolean = true): Pair<Int, Int> {
            val pair = AssetLoader.loadPbrPair(
                context = context,
                lit = lit,
                track = ::track,
                albedoAsset = "textures/materials/${name}_albedo.png",
                normalAsset = "textures/materials/${name}_normal.png",
                repeat = true,
                alphaAlbedo = false,
                normalScale = nScale,
                macroNoise = macro,
                fallbackColor = fallbackColor
            )
            estimatedVramBytes += AssetLoader.estimateTextureVramBytes(1024, 1024, rgb565 = true, mipmaps = true)
            estimatedVramBytes += AssetLoader.estimateTextureVramBytes(1024, 1024, rgb565 = false, mipmaps = true)
            return pair
        }

        fun loadObjTex(name: String, fallbackColor: Int, alpha: Boolean = false, repeat: Boolean = true): Int {
            val (albedoId, _) = AssetLoader.loadPbrPair(
                context = context,
                lit = lit,
                track = ::track,
                albedoAsset = "textures/objects/${name}_albedo.png",
                normalAsset = "textures/objects/${name}_normal.png",
                repeat = repeat,
                alphaAlbedo = alpha,
                normalScale = 1.0f,
                macroNoise = false,
                fallbackColor = fallbackColor
            )
            estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = !alpha, mipmaps = true)
            estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true)
            return albedoId
        }

        val mDirt1 = loadMat("dirt_mud_01", Color.rgb(66, 52, 42))
        dirtMud01 = mDirt1.first
        dirtMud01Normal = mDirt1.second

        dirtMud02 = loadMat("dirt_mud_02", Color.rgb(54, 43, 35)).first

        val mGrass1 = loadMat("autumn_grass_01", Color.rgb(82, 72, 44))
        autumnGrass01 = mGrass1.first
        autumnGrass01Normal = mGrass1.second

        autumnGrass02 = loadMat("autumn_grass_02", Color.rgb(68, 60, 38)).first

        val mLeaves1 = loadMat("fallen_leaves_01", Color.rgb(104, 62, 34))
        fallenLeaves01 = mLeaves1.first
        fallenLeaves01Normal = mLeaves1.second

        fallenLeaves02 = loadMat("fallen_leaves_02", Color.rgb(92, 54, 30)).first
        brickPillar = loadMat("brick_pillar", Color.rgb(78, 70, 66)).first
        rustedIron = loadMat("rusted_iron", Color.rgb(86, 82, 80)).first
        weatheredWood = loadMat("weathered_wood", Color.rgb(88, 64, 44)).first
        mossyStone = loadMat("mossy_stone", Color.rgb(70, 74, 66)).first
        cryptSteps = loadMat("crypt_steps", Color.rgb(64, 66, 68)).first

        // Preserve aliases for existing renderers
        stoneFloor = mossyStone
        stoneWall = brickPillar
        wood = weatheredWood
        iron = rustedIron

        oakBark = loadObjTex("oak_bark", Color.rgb(72, 54, 40))
        oakFoliage = loadObjTex("oak_foliage", Color.rgb(112, 62, 28), alpha = true, repeat = false)
        spruceNeedles = loadObjTex("spruce_needles", Color.rgb(42, 58, 38), alpha = true, repeat = false)
        crate = loadObjTex("crate", Color.rgb(94, 68, 44))
        woodFence = loadObjTex("wood_fence", Color.rgb(84, 62, 42))
        ironFence = loadObjTex("iron_fence", Color.rgb(78, 74, 72))
        cryptGate = loadObjTex("crypt_gate", Color.rgb(76, 54, 38))
        storehouseDoor = loadObjTex("storehouse_door", Color.rgb(82, 58, 40))
        torchTex = loadObjTex("torch", Color.rgb(86, 58, 36))
        debris = loadObjTex("debris", Color.rgb(76, 60, 46))

        val gravesTexList = ArrayList<Int>(6)
        val gravesMeshList = ArrayList<GlMesh>(6)
        for (i in 1..6) {
            val dir = "objects/graves/grave_0$i"
            val (gTex, _) = AssetLoader.loadPbrPair(
                context = context,
                lit = lit,
                track = ::track,
                albedoAsset = "$dir/albedo.png",
                normalAsset = "$dir/normal.png",
                repeat = true,
                alphaAlbedo = false,
                normalScale = 1.0f,
                macroNoise = false,
                fallbackColor = Color.rgb(90, 88, 84)
            )
            estimatedVramBytes += AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = true, mipmaps = true)
            estimatedVramBytes += AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = false, mipmaps = true)
            gravesTexList.add(gTex)

            val mesh = AssetLoader.loadObjMesh(context, "$dir/grave_0$i.obj", convertXyZupToGl = true)
            ownedMeshes.add(mesh)
            gravesMeshList.add(mesh)
        }
        graveTextures = gravesTexList
        graveMeshes = gravesMeshList

        houndTex = AssetLoader.loadPbrPair(
            context, lit, ::track,
            "objects/enemies/hound_albedo.png",
            "objects/enemies/hound_normal.png",
            fallbackColor = Color.rgb(58, 44, 36)
        ).first
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = true, mipmaps = true)
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true)

        gravediggerTex = AssetLoader.loadPbrPair(
            context, lit, ::track,
            "objects/enemies/gravedigger_albedo.png",
            "objects/enemies/gravedigger_normal.png",
            fallbackColor = Color.rgb(74, 60, 48)
        ).first
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = true, mipmaps = true)
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true)

        armoredGuardTex = AssetLoader.loadPbrPair(
            context, lit, ::track,
            "objects/enemies/armored_guard_albedo.png",
            "objects/enemies/armored_guard_normal.png",
            fallbackColor = Color.rgb(94, 96, 102)
        ).first
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = true, mipmaps = true)
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true)

        shovelTex = AssetLoader.loadPbrPair(
            context, lit, ::track,
            "objects/enemies/shovel_albedo.png",
            "objects/enemies/shovel_normal.png",
            fallbackColor = Color.rgb(88, 72, 56)
        ).first
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = true, mipmaps = true)
        estimatedVramBytes += AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = false, mipmaps = true)

        shovelMesh = AssetLoader.loadObjMesh(context, "objects/enemies/gravedigger_shovel.obj", convertXyZupToGl = true)
        ownedMeshes.add(shovelMesh)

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
        for (m in ownedMeshes) {
            m.dispose()
        }
        ownedMeshes.clear()
        if (allTextureIds.isEmpty()) return
        val ids = IntArray(allTextureIds.size) { allTextureIds[it] }
        GLES20.glDeleteTextures(ids.size, ids, 0)
        allTextureIds.clear()
    }

    private fun track(id: Int): Int {
        allTextureIds.add(id)
        return id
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

    private fun createSlashStreakBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            val v = y.toFloat() / (size - 1)
            val edgeAlpha = when {
                v > 0.88f -> (1f - v) / 0.12f
                v > 0.72f -> 1f
                else -> (v / 0.72f) * (v / 0.72f)
            }
            for (x in 0 until size) {
                val u = x.toFloat() / (size - 1)
                val tipFade = kotlin.math.sin(u * Math.PI).toFloat().coerceIn(0f, 1f)
                val leadBias = (0.35f + 0.65f * u)
                val a = (edgeAlpha * tipFade * leadBias * 255f).toInt().coerceIn(0, 255)
                val lum = (205 + (v * 50f).toInt()).coerceIn(0, 255)
                bmp.setPixel(x, y, Color.argb(a, lum, lum, lum))
            }
        }
        return bmp
    }

    private fun createWeaponTrailBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            val v = y.toFloat() / (size - 1)
            val edge = when {
                v > 0.92f -> (1f - v) / 0.08f
                v > 0.80f -> 0.82f + 0.18f * ((v - 0.80f) / 0.12f)
                else -> (v / 0.80f) * (v / 0.80f) * 0.82f
            }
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
