package com.example.gl

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES20
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Crisp 1024x1024 mipmapped procedural textures for the hero warrior, each paired with
 * a 512x512 tangent-space normal map and packed ORM (AO/Roughness/Metallic) map.
 */
class HeroTextures(private val lit: LitProgram) {
    private val allTextureIds = ArrayList<Int>(48)

    val plateSteel: Int
    val chainmail: Int
    val scaleMail: Int
    val gambeson: Int
    val leather: Int
    val linen: Int
    val woolCloak: Int
    val trousers: Int
    val skin: Int
    val hair: Int
    val bladeSteel: Int
    val shieldWood: Int
    val brigandine: Int
    val rustedSteel: Int
    val salletSteel: Int
    val rustedChainmail: Int

    init {
        val sz = 1024
        plateSteel = uploadPbr(createPlateSteel(sz), PbrSurfaceProfile.PLATE_STEEL)
        chainmail = uploadPbr(createChainmail(sz), PbrSurfaceProfile.CHAINMAIL)
        scaleMail = uploadPbr(createScaleMail(sz), PbrSurfaceProfile.SCALE_MAIL)
        gambeson = uploadPbr(createGambeson(sz), PbrSurfaceProfile.GAMBESON)
        leather = uploadPbr(createLeather(sz), PbrSurfaceProfile.LEATHER)
        linen = uploadPbr(createLinen(sz), PbrSurfaceProfile.FABRIC)
        woolCloak = uploadPbr(createWoolCloak(sz), PbrSurfaceProfile.FABRIC)
        trousers = uploadPbr(createTrousers(sz), PbrSurfaceProfile.FABRIC)
        skin = uploadPbr(createSkin(sz), PbrSurfaceProfile.SKIN)
        hair = uploadPbr(createHair(sz), PbrSurfaceProfile.HAIR)
        bladeSteel = uploadPbr(createBladeSteel(sz), PbrSurfaceProfile.BLADE_STEEL)
        shieldWood = uploadPbr(createShieldWood(sz), PbrSurfaceProfile.DARK_WOOD)
        brigandine = uploadPbr(GarrisonArmorTextures.createBrigandine(sz), PbrSurfaceProfile.BRIGANDINE)
        rustedSteel = uploadPbr(GarrisonArmorTextures.createRustedSteel(sz), PbrSurfaceProfile.RUSTED_STEEL)
        salletSteel = uploadPbr(GarrisonArmorTextures.createSalletSteel(sz), PbrSurfaceProfile.RUSTED_STEEL)
        rustedChainmail = uploadPbr(GarrisonArmorTextures.createRustedChainmail(sz), PbrSurfaceProfile.RUSTED_CHAINMAIL)
    }

    fun dispose() {
        if (allTextureIds.isEmpty()) return
        val ids = IntArray(allTextureIds.size) { allTextureIds[it] }
        GLES20.glDeleteTextures(ids.size, ids, 0)
        allTextureIds.clear()
    }

    private fun uploadPbr(
        bmp: Bitmap,
        profile: PbrSurfaceProfile,
        repeat: Boolean = true,
        mapSize: Int = 512
    ): Int {
        val (normalBmp, ormBmp) = PbrMapGenerator.generateBitmaps(bmp, mapSize, profile, wrap = repeat)
        val albedoId = GlTextureHelper.upload2D(bmp, repeat = repeat, mipmap = true)
        val normalId = GlTextureHelper.upload2D(normalBmp, repeat = repeat, mipmap = true)
        val ormId = GlTextureHelper.upload2D(ormBmp, repeat = repeat, mipmap = true)
        allTextureIds.add(albedoId)
        allTextureIds.add(normalId)
        allTextureIds.add(ormId)
        lit.registerMaterial(albedoId, normalId, ormId, normalScale = 1.0f)
        return albedoId
    }

    private fun drawMottling(
        c: Canvas,
        size: Int,
        count: Int,
        minR: Float,
        maxR: Float,
        lightColor: Int,
        darkColor: Int,
        rng: Random
    ) {
        val p = Paint()
        repeat(count) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val rad = minR + rng.nextFloat() * (maxR - minR)
            val col = if (rng.nextBoolean()) lightColor else darkColor
            val clear = Color.argb(0, Color.red(col), Color.green(col), Color.blue(col))
            p.shader = RadialGradient(x, y, rad, intArrayOf(col, clear), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad, p)
        }
    }

    private fun batchRandomLines(
        c: Canvas,
        size: Int,
        count: Int,
        color: Int,
        strokeWidth: Float,
        dxMin: Float,
        dxMax: Float,
        dyMin: Float,
        dyMax: Float,
        rng: Random
    ) {
        val pts = FloatArray(count * 4)
        var idx = 0
        for (i in 0 until count) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            pts[idx++] = x
            pts[idx++] = y
            pts[idx++] = x + dxMin + rng.nextFloat() * (dxMax - dxMin)
            pts[idx++] = y + dyMin + rng.nextFloat() * (dyMax - dyMin)
        }
        val p = Paint().apply {
            this.color = color
            this.strokeWidth = strokeWidth
        }
        c.drawLines(pts, p)
    }

    private fun batchRandomPoints(
        c: Canvas,
        size: Int,
        count: Int,
        color: Int,
        strokeWidth: Float,
        yMinFrac: Float = 0f,
        yMaxFrac: Float = 1f,
        rng: Random
    ) {
        val pts = FloatArray(count * 2)
        val y0 = size * yMinFrac
        val ySpan = size * (yMaxFrac - yMinFrac)
        var idx = 0
        for (i in 0 until count) {
            pts[idx++] = rng.nextFloat() * size
            pts[idx++] = y0 + rng.nextFloat() * ySpan
        }
        val p = Paint().apply {
            this.color = color
            this.strokeWidth = strokeWidth
        }
        c.drawPoints(pts, p)
    }

    private fun createPlateSteel(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(101)
        c.drawColor(Color.rgb(218, 221, 226))

        // Hammer dimples, oil darkening & forged tonal mottling
        drawMottling(
            c, size, 125, 18f, 64f,
            Color.argb(24, 255, 255, 255),
            Color.argb(34, 88, 92, 100),
            rng
        )
        // Subtle warm oxidation / forge soot mottling
        drawMottling(
            c, size, 42, 34f, 110f,
            Color.argb(12, 146, 128, 108),
            Color.argb(22, 54, 48, 44),
            rng
        )

        // Batched horizontal brushed steel grain
        batchRandomLines(c, size, 3000, Color.argb(26, 250, 252, 255), 1.3f, 36f, 190f, -1f, 1f, rng)
        batchRandomLines(c, size, 2800, Color.argb(28, 130, 136, 144), 1.5f, 36f, 180f, -1f, 1f, rng)

        // Battle scratches (dark groove + paired crisp glint)
        val scratchDark = FloatArray(140 * 4)
        val scratchLight = FloatArray(140 * 4)
        for (i in 0 until 140) {
            val x0 = rng.nextFloat() * size
            val y0 = rng.nextFloat() * size
            val ang = rng.nextFloat() * PI.toFloat()
            val len = 18f + rng.nextFloat() * 96f
            val x1 = x0 + cos(ang) * len
            val y1 = y0 + sin(ang) * len
            val k = i * 4
            scratchDark[k] = x0; scratchDark[k + 1] = y0; scratchDark[k + 2] = x1; scratchDark[k + 3] = y1
            scratchLight[k] = x0 + 1.6f; scratchLight[k + 1] = y0 + 1.6f; scratchLight[k + 2] = x1 + 1.6f; scratchLight[k + 3] = y1 + 1.6f
        }
        val sp = Paint(Paint.ANTI_ALIAS_FLAG)
        sp.strokeWidth = 2.4f; sp.color = Color.argb(46, 62, 60, 58); c.drawLines(scratchDark, sp)
        sp.strokeWidth = 1.3f; sp.color = Color.argb(42, 252, 252, 255); c.drawLines(scratchLight, sp)

        // Articulated armor lames & peened steel rivets
        val seamYs = floatArrayOf(size * 0.25f, size * 0.52f, size * 0.78f)
        for (sy in seamYs) {
            sp.shader = LinearGradient(
                0f, sy, 0f, sy + 38f,
                Color.argb(78, 42, 40, 38), Color.argb(0, 42, 40, 38),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, sy, size.toFloat(), sy + 38f, sp)
            sp.shader = null

            sp.color = Color.argb(95, 252, 252, 255); sp.strokeWidth = 3.2f
            c.drawLine(0f, sy - 3.5f, size.toFloat(), sy - 3.5f, sp)
            sp.color = Color.argb(145, 44, 42, 40); sp.strokeWidth = 4.2f
            c.drawLine(0f, sy, size.toFloat(), sy, sp)

            val rivetCount = 14
            val step = size.toFloat() / rivetCount
            for (i in 0 until rivetCount) {
                val rx = (i + 0.5f) * step
                val ry = sy - 20f
                sp.color = Color.argb(145, 48, 46, 42)
                c.drawCircle(rx + 2f, ry + 2.6f, 7.6f, sp)
                sp.shader = RadialGradient(
                    rx - 2.2f, ry - 2.2f, 7.6f,
                    intArrayOf(Color.rgb(254, 252, 248), Color.rgb(142, 140, 138)),
                    null, Shader.TileMode.CLAMP
                )
                c.drawCircle(rx, ry, 7.2f, sp)
                sp.shader = null
            }
        }
        return bmp
    }

    private fun createChainmail(size: Int): Bitmap {
        // Build seamless 64x64 interlocking 4-in-1 ring tile and stamp via BitmapShader
        val tileW = 64
        val tileH = 64
        val tile = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
        val tc = Canvas(tile)
        tc.drawColor(Color.rgb(46, 46, 52))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val cols = 2
        val rows = 4
        val dx = tileW.toFloat() / cols
        val dy = tileH.toFloat() / rows
        val r = dx * 0.54f
        for (row in -1..rows) {
            val ox = if (row and 1 == 0) 0f else dx * 0.5f
            val cy = row * dy
            for (col in -1..cols) {
                val cx = col * dx + ox
                tp.strokeWidth = 6.8f; tp.color = Color.argb(200, 18, 18, 22)
                tc.drawCircle(cx, cy + 2.4f, r, tp)
                tp.strokeWidth = 5.2f; tp.color = Color.rgb(174, 178, 186)
                tc.drawCircle(cx, cy, r, tp)
                tp.strokeWidth = 2.2f; tp.color = Color.rgb(244, 246, 252)
                tc.drawArc(cx - r, cy - r, cx + r, cy + r, -152f, 118f, false, tp)
            }
        }

        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        tile.recycle()

        // Macro grime & oil variation so tile repeat is invisible
        drawMottling(c, size, 65, 45f, 130f, Color.argb(18, 245, 248, 255), Color.argb(34, 24, 22, 20), Random(155))
        return bmp
    }

    private fun createScaleMail(size: Int): Bitmap {
        // Overlapping riveted teardrop armor scales for MERCENARY_SCALE
        val tileW = 64
        val tileH = 80
        val tile = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
        val tc = Canvas(tile)
        tc.drawColor(Color.rgb(52, 46, 38))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        val cols = 2
        val rows = 4
        val dx = tileW.toFloat() / cols
        val dy = tileH.toFloat() / rows
        for (row in -1..rows) {
            val ox = if (row and 1 == 0) 0f else dx * 0.5f
            val ty = row * dy
            for (col in -1..cols) {
                val cx = col * dx + ox
                val hw = dx * 0.52f
                val h = dy * 1.48f
                path.reset()
                path.moveTo(cx - hw, ty)
                path.lineTo(cx + hw, ty)
                path.lineTo(cx + hw, ty + h * 0.45f)
                path.quadTo(cx + hw * 0.65f, ty + h * 0.88f, cx, ty + h)
                path.quadTo(cx - hw * 0.65f, ty + h * 0.88f, cx - hw, ty + h * 0.45f)
                path.close()

                // Shadow under scale tip
                tp.style = Paint.Style.FILL
                tp.shader = null
                tp.color = Color.argb(150, 22, 18, 14)
                tc.save()
                tc.translate(0f, 3.2f)
                tc.drawPath(path, tp)
                tc.restore()

                // Metallic vertical bevel on scale
                tp.shader = LinearGradient(
                    cx, ty, cx, ty + h,
                    intArrayOf(Color.rgb(240, 232, 214), Color.rgb(198, 186, 162), Color.rgb(138, 128, 110)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                tc.drawPath(path, tp)
                tp.shader = null

                // Rim highlight & dark outline
                tp.style = Paint.Style.STROKE
                tp.strokeWidth = 2.0f
                tp.color = Color.argb(165, 58, 50, 42)
                tc.drawPath(path, tp)

                // Center spine ridge & twin top rivets
                tp.strokeWidth = 1.4f
                tp.color = Color.argb(115, 255, 248, 232)
                tc.drawLine(cx, ty + 4f, cx, ty + h - 4f, tp)
                tp.style = Paint.Style.FILL
                tp.color = Color.rgb(248, 240, 220)
                tc.drawCircle(cx - 5f, ty + 7f, 2.0f, tp)
                tc.drawCircle(cx + 5f, ty + 7f, 2.0f, tp)
            }
        }

        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        tile.recycle()

        drawMottling(c, size, 70, 40f, 120f, Color.argb(20, 255, 244, 218), Color.argb(32, 34, 26, 18), Random(188))
        return bmp
    }

    private fun createGambeson(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(202)
        c.drawColor(Color.rgb(220, 214, 206))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        val channels = 10
        val cw = size.toFloat() / channels
        val stitches = ArrayList<Float>()
        for (i in 0 until channels) {
            val x0 = i * cw
            p.shader = LinearGradient(
                x0, 0f, x0 + cw, 0f,
                intArrayOf(
                    Color.rgb(148, 140, 130),
                    Color.rgb(232, 226, 218),
                    Color.rgb(244, 238, 230),
                    Color.rgb(226, 220, 212),
                    Color.rgb(142, 134, 124)
                ),
                floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(x0, 0f, x0 + cw, size.toFloat(), p)
            p.shader = null
            p.color = Color.argb(135, 78, 68, 60); p.strokeWidth = 3.8f
            c.drawLine(x0, 0f, x0, size.toFloat(), p)
            var y = 6f
            while (y < size) {
                stitches.add(x0 + 2.8f); stitches.add(y); stitches.add(x0 + 2.8f); stitches.add(y + 10f)
                y += 20f
            }
        }
        p.color = Color.argb(120, 240, 230, 210); p.strokeWidth = 2.0f
        c.drawLines(stitches.toFloatArray(), p)

        batchRandomLines(c, size, 3200, Color.argb(20, 255, 250, 242), 1.4f, 8f, 16f, 0f, 0f, rng)
        batchRandomLines(c, size, 3200, Color.argb(22, 122, 114, 106), 1.4f, 0f, 0f, 8f, 16f, rng)
        drawMottling(c, size, 60, 40f, 120f, Color.argb(14, 250, 244, 234), Color.argb(26, 70, 56, 44), rng)

        p.shader = LinearGradient(
            0f, size * 0.68f, 0f, size.toFloat(),
            Color.argb(0, 54, 42, 32), Color.argb(72, 48, 38, 30),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, size * 0.68f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    private fun createLeather(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(303)
        c.drawColor(Color.rgb(206, 196, 186))

        drawMottling(
            c, size, 110, 26f, 94f,
            Color.argb(34, 240, 228, 214),
            Color.argb(40, 96, 82, 70),
            rng
        )
        // Richer oiled leather grain & micro cracks
        batchRandomPoints(c, size, 8000, Color.argb(30, 244, 232, 218), 2.6f, rng = rng)
        batchRandomPoints(c, size, 8000, Color.argb(36, 88, 76, 66), 2.8f, rng = rng)

        // Wear creases & oiled edge darkening
        batchRandomLines(c, size, 165, Color.argb(58, 56, 44, 34), 2.6f, -140f, 140f, -38f, 38f, rng)
        batchRandomLines(c, size, 90, Color.argb(30, 246, 230, 210), 1.6f, -100f, 100f, -24f, 24f, rng)

        // Saddle stitching border bands
        val stitchPts = ArrayList<Float>()
        val stitchYs = floatArrayOf(38f, size - 38f)
        for (sy in stitchYs) {
            var x = 10f
            while (x < size) {
                stitchPts.add(x); stitchPts.add(sy); stitchPts.add(x + 16f); stitchPts.add(sy)
                x += 30f
            }
        }
        val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(155, 234, 212, 176)
            strokeWidth = 3.4f
        }
        c.drawLines(stitchPts.toFloatArray(), sp)
        return bmp
    }

    private fun createLinen(size: Int): Bitmap {
        // Unbleached homespun plain-weave medieval linen for underwear/wraps
        val tileSz = 64
        val tile = Bitmap.createBitmap(tileSz, tileSz, Bitmap.Config.ARGB_8888)
        val tc = Canvas(tile)
        tc.drawColor(Color.rgb(228, 221, 206))
        val tp = Paint()
        for (i in 0 until tileSz step 8) {
            tp.color = if ((i / 8) and 1 == 0) Color.argb(26, 170, 158, 138) else Color.argb(22, 248, 244, 234)
            tc.drawRect(i.toFloat(), 0f, i + 4f, tileSz.toFloat(), tp)
            tc.drawRect(0f, i.toFloat(), tileSz.toFloat(), i + 4f, tp)
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        })
        tile.recycle()
        val rng = Random(355)
        batchRandomLines(c, size, 2400, Color.argb(18, 148, 136, 118), 1.4f, 10f, 28f, -0.5f, 0.5f, rng)
        batchRandomLines(c, size, 2400, Color.argb(18, 148, 136, 118), 1.4f, -0.5f, 0.5f, 10f, 28f, rng)
        drawMottling(c, size, 55, 45f, 120f, Color.argb(16, 250, 246, 238), Color.argb(24, 158, 144, 124), rng)
        return bmp
    }

    private fun createWoolCloak(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(404)
        c.drawColor(Color.rgb(222, 218, 212))
        val p = Paint()
        for (x in 0 until size step 4) {
            val u = x.toFloat() / size
            val fold = (sin(u * 2.0 * PI * 4.0) * 0.5 + 0.5).toFloat()
            val lum = (176 + fold * 70).toInt().coerceIn(0, 255)
            p.color = Color.argb(76, lum, lum - 2, lum - 4)
            c.drawRect(x.toFloat(), 0f, x + 4f, size.toFloat(), p)
        }
        batchRandomLines(c, size, 3800, Color.argb(22, 255, 252, 248), 1.8f, 10f, 18f, 8f, 14f, rng)
        batchRandomLines(c, size, 3800, Color.argb(24, 126, 122, 118), 1.8f, 10f, 18f, 8f, 14f, rng)

        p.color = Color.argb(92, 78, 62, 48)
        c.drawRect(0f, size - 78f, size.toFloat(), size - 52f, p)
        p.color = Color.argb(98, 234, 208, 154)
        c.drawRect(0f, size - 48f, size.toFloat(), size - 38f, p)
        p.shader = LinearGradient(
            0f, size * 0.72f, 0f, size.toFloat(),
            Color.argb(0, 48, 38, 30), Color.argb(102, 40, 32, 26),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, size * 0.72f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    private fun createTrousers(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(505)
        c.drawColor(Color.rgb(208, 204, 198))
        batchRandomLines(c, size, 3600, Color.argb(24, 246, 242, 238), 1.6f, 12f, 20f, 0f, 0f, rng)
        batchRandomLines(c, size, 3600, Color.argb(26, 124, 120, 116), 1.6f, 0f, 0f, 12f, 20f, rng)
        val p = Paint().apply { color = Color.argb(80, 68, 60, 54); strokeWidth = 4.0f }
        c.drawLine(size * 0.25f, 0f, size * 0.25f, size.toFloat(), p)
        c.drawLine(size * 0.75f, 0f, size * 0.75f, size.toFloat(), p)
        return bmp
    }

    private fun createSkin(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(606)
        c.drawColor(Color.rgb(242, 232, 224))

        drawMottling(
            c, size, 75, 36f, 108f,
            Color.argb(15, 248, 202, 180),
            Color.argb(14, 206, 180, 168),
            rng
        )
        batchRandomPoints(c, size, 5200, Color.argb(14, 162, 124, 108), 1.8f, rng = rng)

        // Subtle warm shading toward lower edge (natural stubble on jaw, mild shading on limbs)
        val p = Paint()
        p.shader = LinearGradient(
            0f, size * 0.74f, 0f, size.toFloat(),
            Color.argb(0, 112, 86, 70), Color.argb(30, 102, 78, 62),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, size * 0.74f, size.toFloat(), size.toFloat(), p)
        batchRandomPoints(c, size, 1600, Color.argb(20, 96, 72, 58), 1.6f, 0.74f, 1f, rng)
        return bmp
    }

    private fun createHair(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(707)
        c.drawColor(Color.rgb(194, 186, 178))
        batchRandomLines(c, size, 4200, Color.argb(52, 246, 238, 228), 2.2f, -6f, 6f, 16f, 38f, rng)
        batchRandomLines(c, size, 4200, Color.argb(56, 102, 94, 86), 2.4f, -6f, 6f, 16f, 38f, rng)
        return bmp
    }

    private fun createBladeSteel(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(808)
        val p = Paint()
        // Forged blade bevels with deep central fuller (blood groove) & razor-honed outer edge contrast
        p.shader = LinearGradient(
            0f, 0f, size.toFloat(), 0f,
            intArrayOf(
                Color.rgb(252, 254, 255),
                Color.rgb(226, 230, 238),
                Color.rgb(176, 180, 190),
                Color.rgb(122, 126, 136),
                Color.rgb(176, 180, 190),
                Color.rgb(226, 230, 238),
                Color.rgb(252, 254, 255)
            ),
            floatArrayOf(0f, 0.14f, 0.36f, 0.50f, 0.64f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        // Subtle darker forged ricasso near base of blade (low V)
        p.shader = LinearGradient(
            0f, 0f, 0f, size * 0.24f,
            Color.argb(85, 58, 56, 54), Color.argb(0, 58, 56, 54),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, size.toFloat(), size * 0.24f, p)
        p.shader = null
        // Fine folded-steel / whetstone polishing striations
        batchRandomLines(c, size, 3200, Color.argb(28, 255, 255, 255), 1.3f, 0f, 0f, 28f, 150f, rng)
        batchRandomLines(c, size, 2600, Color.argb(30, 132, 138, 148), 1.4f, 0f, 0f, 28f, 150f, rng)
        // Diagonal whetstone hone marks near the cutting edges
        batchRandomLines(c, size, 450, Color.argb(32, 255, 255, 255), 1.1f, -24f, 24f, 12f, 26f, rng)

        // Subtle battle nicks along the honed edges
        val nicks = FloatArray(64 * 4)
        for (i in 0 until 64) {
            val side = if (rng.nextBoolean()) 0f else size.toFloat() - 34f
            val y = rng.nextFloat() * size
            val k = i * 4
            nicks[k] = side; nicks[k + 1] = y; nicks[k + 2] = side + 34f; nicks[k + 3] = y + (rng.nextFloat() - 0.5f) * 14f
        }
        p.shader = null; p.strokeWidth = 2.6f; p.color = Color.argb(72, 56, 54, 52)
        c.drawLines(nicks, p)
        return bmp
    }

    private fun createShieldWood(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(909)
        c.drawColor(Color.rgb(198, 186, 172))
        val p = Paint()
        val planks = 6
        val pw = size.toFloat() / planks
        for (i in 0 until planks) {
            val x0 = i * pw
            val tone = rng.nextInt(-22, 23)
            p.color = Color.rgb(
                (198 + tone).coerceIn(136, 236),
                (182 + tone).coerceIn(124, 222),
                (164 + tone).coerceIn(108, 206)
            )
            c.drawRect(x0, 0f, x0 + pw, size.toFloat(), p)
            // Soft bevel highlight on plank left edge
            p.color = Color.argb(42, 248, 236, 214)
            c.drawRect(x0 + 4f, 0f, x0 + 10f, size.toFloat(), p)
        }
        batchRandomLines(c, size, 1500, Color.argb(40, 74, 52, 34), 2.2f, -10f, 10f, 180f, 620f, rng)
        batchRandomLines(c, size, 1000, Color.argb(24, 236, 218, 194), 1.8f, -8f, 8f, 160f, 520f, rng)
        p.color = Color.argb(165, 42, 28, 18); p.strokeWidth = 5.4f
        for (i in 0..planks) {
            val x = i * pw
            c.drawLine(x, 0f, x, size.toFloat(), p)
        }
        // Subtle sword gouges & darkened weathered bottom edge
        batchRandomLines(c, size, 72, Color.argb(80, 48, 34, 22), 3.0f, -120f, 120f, -120f, 120f, rng)
        p.shader = LinearGradient(0f, size * 0.72f, 0f, size.toFloat(), Color.argb(0, 32, 24, 18), Color.argb(72, 32, 24, 18), Shader.TileMode.CLAMP)
        c.drawRect(0f, size * 0.72f, size.toFloat(), size.toFloat(), p)
        return bmp
    }
}
