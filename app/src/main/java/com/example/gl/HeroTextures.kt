package com.example.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Dedicated high-resolution (512x512, mipmapped) seamless material textures for the hero.
 * All textures stay high-value neutral/softly shaded so uTint in LitProgram accurately
 * drives origin palettes and item rarity without crushing detail into mud.
 */
class HeroTextures {
    val plateSteel: Int
    val chainmail: Int
    val gambeson: Int
    val leather: Int
    val woolCloak: Int
    val trousers: Int
    val skin: Int
    val hair: Int
    val bladeSteel: Int
    val shieldWood: Int

    init {
        plateSteel = upload(createPlateSteel(512), repeat = true)
        chainmail = upload(createChainmail(512), repeat = true)
        gambeson = upload(createGambeson(512), repeat = true)
        leather = upload(createLeather(512), repeat = true)
        woolCloak = upload(createWoolCloak(512), repeat = true)
        trousers = upload(createTrousers(512), repeat = true)
        skin = upload(createSkin(512), repeat = true)
        hair = upload(createHair(512), repeat = true)
        bladeSteel = upload(createBladeSteel(512), repeat = true)
        shieldWood = upload(createShieldWood(512), repeat = true)
    }

    fun dispose() {
        val ids = intArrayOf(
            plateSteel, chainmail, gambeson, leather, woolCloak,
            trousers, skin, hair, bladeSteel, shieldWood
        )
        GLES20.glDeleteTextures(ids.size, ids, 0)
    }

    private fun upload(bmp: Bitmap, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }

    /**
     * Forged medieval plate armor: brushed steel grain, subtle hammer dimples,
     * battle micro-scratches, oil-darkened articulation seams, and peened rivets.
     */
    private fun createPlateSteel(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(101)
        c.drawColor(Color.rgb(218, 220, 224))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Subtle forged hammer dimples
        repeat(420) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val rad = 10f + rng.nextFloat() * 24f
            val dark = rng.nextBoolean()
            val alpha = if (dark) rng.nextInt(10, 22) else rng.nextInt(8, 18)
            val shade = if (dark) 120 else 255
            p.shader = RadialGradient(
                x, y, rad,
                intArrayOf(Color.argb(alpha, shade, shade, shade), Color.argb(0, shade, shade, shade)),
                null, Shader.TileMode.CLAMP
            )
            c.drawCircle(x, y, rad, p)
        }
        p.shader = null

        // Horizontal brushed steel sheen lines
        repeat(1600) {
            val y = rng.nextFloat() * size
            val x0 = rng.nextFloat() * size
            val len = 24f + rng.nextFloat() * 90f
            val lum = if (rng.nextBoolean()) 245 else 165
            p.color = Color.argb(rng.nextInt(12, 30), lum, lum, lum + 2)
            p.strokeWidth = 0.8f + rng.nextFloat() * 1.1f
            c.drawLine(x0, y, x0 + len, y, p)
        }

        // Fine diagonal battle scratches
        repeat(85) {
            val x0 = rng.nextFloat() * size
            val y0 = rng.nextFloat() * size
            val ang = rng.nextFloat() * PI.toFloat()
            val len = 10f + rng.nextFloat() * 44f
            val x1 = x0 + cos(ang) * len
            val y1 = y0 + sin(ang) * len
            p.strokeWidth = 1.4f
            p.color = Color.argb(42, 70, 68, 66)
            c.drawLine(x0, y0, x1, y1, p)
            p.strokeWidth = 0.8f
            p.color = Color.argb(36, 250, 250, 255)
            c.drawLine(x0 + 1f, y0 + 1f, x1 + 1f, y1 + 1f, p)
        }

        // Articulated armor lames & rivets
        val seamYs = listOf(size * 0.25f, size * 0.52f, size * 0.78f)
        for (sy in seamYs) {
            // Subtle shadow gradient below lame overlap
            p.shader = LinearGradient(
                0f, sy, 0f, sy + 20f,
                Color.argb(72, 48, 46, 44), Color.argb(0, 48, 46, 44),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, sy, size.toFloat(), sy + 20f, p)
            p.shader = null

            // Highlight bevel above seam
            p.color = Color.argb(85, 250, 250, 255)
            p.strokeWidth = 2f
            c.drawLine(0f, sy - 2f, size.toFloat(), sy - 2f, p)
            p.color = Color.argb(130, 52, 48, 46)
            p.strokeWidth = 2.5f
            c.drawLine(0f, sy, size.toFloat(), sy, p)

            // Peened steel rivets along seam
            val rivetCount = 12
            val step = size.toFloat() / rivetCount
            for (i in 0 until rivetCount) {
                val rx = (i + 0.5f) * step
                val ry = sy - 11f
                p.color = Color.argb(135, 58, 54, 50)
                c.drawCircle(rx + 1f, ry + 1.5f, 4.2f, p)
                p.shader = RadialGradient(
                    rx - 1.2f, ry - 1.2f, 4.2f,
                    intArrayOf(Color.rgb(252, 250, 246), Color.rgb(156, 152, 148)),
                    null, Shader.TileMode.CLAMP
                )
                c.drawCircle(rx, ry, 4.0f, p)
                p.shader = null
            }
        }
        return bmp
    }

    /**
     * Interlocking riveted medieval chainmail rings for hauberk, voiders & under-armor.
     */
    private fun createChainmail(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(58, 58, 62))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        val cols = 24
        val rows = 32
        val dx = size.toFloat() / cols
        val dy = size.toFloat() / rows
        val r = dx * 0.54f

        for (row in -1..rows) {
            val offsetX = if (row and 1 == 0) 0f else dx * 0.5f
            val cy = row * dy
            for (col in -1..cols) {
                val cx = col * dx + offsetX
                // Dark drop shadow inside overlap
                p.strokeWidth = 4.6f
                p.color = Color.argb(180, 26, 26, 28)
                c.drawCircle(cx, cy + 1.6f, r, p)
                // Steel ring base
                p.strokeWidth = 3.6f
                p.color = Color.rgb(176, 178, 184)
                c.drawCircle(cx, cy, r, p)
                // Upper highlight glint
                p.strokeWidth = 1.6f
                p.color = Color.rgb(242, 244, 248)
                c.drawArc(cx - r, cy - r, cx + r, cy + r, -150f, 120f, false, p)
            }
        }
        return bmp
    }

    /**
     * Quilted padded medieval gambeson linen: vertical channels, woven threads, stitched seams.
     */
    private fun createGambeson(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(202)
        c.drawColor(Color.rgb(220, 214, 206))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        val channels = 8
        val cw = size.toFloat() / channels
        for (i in 0 until channels) {
            val x0 = i * cw
            // Soft pillowed vertical padding gradient
            p.shader = LinearGradient(
                x0, 0f, x0 + cw, 0f,
                intArrayOf(
                    Color.rgb(156, 148, 138),
                    Color.rgb(232, 226, 218),
                    Color.rgb(242, 236, 228),
                    Color.rgb(226, 220, 212),
                    Color.rgb(148, 140, 132)
                ),
                floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(x0, 0f, x0 + cw, size.toFloat(), p)
            p.shader = null

            // Heavy seam groove + dashes
            p.color = Color.argb(125, 86, 76, 68)
            p.strokeWidth = 2.6f
            c.drawLine(x0, 0f, x0, size.toFloat(), p)
            p.color = Color.argb(110, 238, 228, 208)
            p.strokeWidth = 1.4f
            var y = 4f
            while (y < size) {
                c.drawLine(x0 + 1.5f, y, x0 + 1.5f, y + 6f, p)
                y += 12f
            }
        }

        // Cross-stitch woven linen texture
        repeat(4200) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val lum = if (rng.nextBoolean()) 255 else 130
            p.color = Color.argb(18, lum, lum - 4, lum - 10)
            if (rng.nextBoolean()) {
                c.drawLine(x, y, x + 7f, y, p)
            } else {
                c.drawLine(x, y, x, y + 7f, p)
            }
        }

        // Subtle weathering near lower hem
        p.shader = LinearGradient(
            0f, size * 0.65f, 0f, size.toFloat(),
            Color.argb(0, 60, 48, 38), Color.argb(65, 52, 42, 34),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, size * 0.65f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    /**
     * Full-grain worn dark leather with pebble texture, creases, and saddle stitching.
     */
    private fun createLeather(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(303)
        c.drawColor(Color.rgb(206, 196, 186))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Organic leather mottling
        repeat(320) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val rad = 14f + rng.nextFloat() * 34f
            val lum = if (rng.nextBoolean()) 240 else 135
            p.shader = RadialGradient(
                x, y, rad,
                intArrayOf(Color.argb(26, lum, lum - 8, lum - 14), Color.argb(0, lum, lum - 8, lum - 14)),
                null, Shader.TileMode.CLAMP
            )
            c.drawCircle(x, y, rad, p)
        }
        p.shader = null

        // Fine leather grain pebbles
        repeat(5500) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val r = 1.1f + rng.nextFloat() * 1.8f
            val lum = if (rng.nextBoolean()) 238 else 120
            p.color = Color.argb(24, lum, lum - 6, lum - 10)
            c.drawCircle(x, y, r, p)
        }

        // Subtle wear creases
        repeat(60) {
            val x0 = rng.nextFloat() * size
            val y0 = rng.nextFloat() * size
            val dx = (rng.nextFloat() - 0.5f) * 80f
            val dy = (rng.nextFloat() - 0.5f) * 24f
            p.strokeWidth = 1.6f
            p.color = Color.argb(46, 78, 62, 50)
            c.drawLine(x0, y0, x0 + dx, y0 + dy, p)
        }

        // Saddle stitching border bands
        p.color = Color.argb(145, 232, 210, 174)
        p.strokeWidth = 2.2f
        val stitchYs = listOf(22f, size - 22f)
        for (sy in stitchYs) {
            var x = 6f
            while (x < size) {
                c.drawLine(x, sy, x + 9f, sy, p)
                x += 17f
            }
        }
        return bmp
    }

    /**
     * Heavy boiled wool cloak fabric: diagonal twill weave, draped vertical folds, woven hem trim.
     */
    private fun createWoolCloak(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(404)
        c.drawColor(Color.rgb(222, 218, 212))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Vertical soft drapery shadow folds (tileable across U)
        for (x in 0 until size step 2) {
            val u = x.toFloat() / size
            val fold = (sin(u * 2f * PI * 4.0) * 0.5 + 0.5).toFloat()
            val lum = (178 + fold * 68).toInt().coerceIn(0, 255)
            p.color = Color.argb(72, lum, lum - 2, lum - 4)
            c.drawRect(x.toFloat(), 0f, x + 2f, size.toFloat(), p)
        }

        // Diagonal twill wool weave
        repeat(4600) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val lum = if (rng.nextBoolean()) 255 else 135
            p.color = Color.argb(20, lum, lum - 2, lum - 5)
            p.strokeWidth = 1.2f
            c.drawLine(x, y, x + 8f, y + 6f, p)
        }

        // Subtle woven dark hem & trim border near bottom
        p.color = Color.argb(85, 82, 66, 52)
        c.drawRect(0f, size - 42f, size.toFloat(), size - 28f, p)
        p.color = Color.argb(90, 232, 206, 152)
        c.drawRect(0f, size - 26f, size.toFloat(), size - 21f, p)

        // Mud/travel grime gradient at very bottom hem
        p.shader = LinearGradient(
            0f, size * 0.72f, 0f, size.toFloat(),
            Color.argb(0, 50, 40, 32), Color.argb(95, 42, 34, 28),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, size * 0.72f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    /**
     * Heavy homespun medieval wool trousers / hose texture.
     */
    private fun createTrousers(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(505)
        c.drawColor(Color.rgb(208, 204, 198))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(5000) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val lum = if (rng.nextBoolean()) 245 else 135
            p.color = Color.argb(22, lum, lum - 3, lum - 6)
            c.drawLine(x, y, x + (if (rng.nextBoolean()) 9f else 0f), y + (if (rng.nextBoolean()) 0f else 9f), p)
        }
        // Subtle vertical stitched side seams
        p.color = Color.argb(72, 72, 64, 58)
        p.strokeWidth = 2.5f
        c.drawLine(size * 0.25f, 0f, size * 0.25f, size.toFloat(), p)
        c.drawLine(size * 0.75f, 0f, size * 0.75f, size.toFloat(), p)
        return bmp
    }

    /**
     * Realistic warm adult skin micro-texture: soft pores, subtle tonal variation, light stubble on lower jaw.
     */
    private fun createSkin(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(606)
        c.drawColor(Color.rgb(242, 234, 226))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Subtle warm/cool subsurface mottling
        repeat(180) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val rad = 18f + rng.nextFloat() * 44f
            val warm = rng.nextBoolean()
            val col = if (warm) Color.argb(14, 245, 198, 178) else Color.argb(12, 212, 188, 176)
            p.shader = RadialGradient(x, y, rad, intArrayOf(col, Color.argb(0, 230, 210, 198)), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad, p)
        }
        p.shader = null

        // Fine micro-grain pores
        repeat(3500) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            p.color = Color.argb(12, 165, 130, 114)
            c.drawCircle(x, y, 0.9f + rng.nextFloat() * 0.9f, p)
        }

        // Light beard stubble along lower jaw (v = 0.0..0.28 in loft UV where y=0 is bottom of bitmap -> wait: bottom of head is v=0 -> bitmap row size-1!)
        p.shader = LinearGradient(
            0f, size * 0.72f, 0f, size.toFloat(),
            Color.argb(0, 108, 86, 72), Color.argb(36, 98, 76, 62),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, size * 0.72f, size.toFloat(), size.toFloat(), p)
        p.shader = null
        repeat(1400) {
            val x = rng.nextFloat() * size
            val y = size * (0.72f + rng.nextFloat() * 0.28f)
            p.color = Color.argb(24, 92, 70, 56)
            c.drawPoint(x, y, p)
        }
        return bmp
    }

    /**
     * Close-cropped adult male hair strand texture.
     */
    private fun createHair(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(707)
        c.drawColor(Color.rgb(196, 188, 180))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(4200) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val len = 8f + rng.nextFloat() * 18f
            val lum = if (rng.nextBoolean()) 245 else 110
            p.strokeWidth = 1.2f + rng.nextFloat() * 1.1f
            p.color = Color.argb(rng.nextInt(32, 68), lum, lum - 8, lum - 16)
            c.drawLine(x, y, x + (rng.nextFloat() - 0.5f) * 3f, y + len, p)
        }
        return bmp
    }

    /**
     * Damascus / whetstone-ground weapon steel with subtle center fuller darkening.
     */
    private fun createBladeSteel(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(808)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Bright beveled cutting edges fading toward darker fuller center
        p.shader = LinearGradient(
            0f, 0f, size.toFloat(), 0f,
            intArrayOf(
                Color.rgb(248, 250, 255),
                Color.rgb(212, 216, 224),
                Color.rgb(172, 176, 184),
                Color.rgb(212, 216, 224),
                Color.rgb(248, 250, 255)
            ),
            floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        p.shader = null

        // Fine vertical whetstone grind streaks
        repeat(2200) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val len = 18f + rng.nextFloat() * 68f
            val lum = if (rng.nextBoolean()) 255 else 160
            p.strokeWidth = 0.8f
            p.color = Color.argb(24, lum, lum, lum + 3)
            c.drawLine(x, y, x, y + len, p)
        }

        // Subtle battle nicks near edges
        repeat(35) {
            val side = if (rng.nextBoolean()) 0f else size.toFloat() - 18f
            val y = rng.nextFloat() * size
            p.strokeWidth = 1.6f
            p.color = Color.argb(58, 76, 74, 72)
            c.drawLine(side, y, side + 18f, y + (rng.nextFloat() - 0.5f) * 6f, p)
        }
        return bmp
    }

    /**
     * Layered dark oak medieval shield planks with wood grain, battle gouges, and iron rim studs.
     */
    private fun createShieldWood(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(909)
        c.drawColor(Color.rgb(198, 186, 172))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val planks = 5
        val pw = size.toFloat() / planks
        for (i in 0 until planks) {
            val x0 = i * pw
            val tone = rng.nextInt(-18, 19)
            p.color = Color.rgb(
                (204 + tone).coerceIn(150, 235),
                (190 + tone).coerceIn(140, 222),
                (176 + tone).coerceIn(126, 208)
            )
            c.drawRect(x0, 0f, x0 + pw, size.toFloat(), p)

            // Longitudinal oak grain lines
            repeat(45) {
                val gx = x0 + rng.nextFloat() * pw
                p.strokeWidth = 1.0f + rng.nextFloat() * 1.4f
                p.color = Color.argb(rng.nextInt(18, 42), 92, 68, 48)
                c.drawLine(gx, 0f, gx + (rng.nextFloat() - 0.5f) * 8f, size.toFloat(), p)
            }
            // Plank bevel seam
            p.strokeWidth = 3f
            p.color = Color.argb(120, 56, 40, 28)
            c.drawLine(x0, 0f, x0, size.toFloat(), p)
        }
        // Subtle sword gouge scratches
        repeat(28) {
            val x0 = rng.nextFloat() * size
            val y0 = rng.nextFloat() * size
            val dx = (rng.nextFloat() - 0.5f) * 70f
            val dy = (rng.nextFloat() - 0.5f) * 70f
            p.strokeWidth = 2.0f
            p.color = Color.argb(65, 62, 46, 34)
            c.drawLine(x0, y0, x0 + dx, y0 + dy, p)
        }
        return bmp
    }
}
