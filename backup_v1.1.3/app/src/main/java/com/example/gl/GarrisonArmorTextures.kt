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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural 1024x1024 bitmap generators for the starting medium armor ([ArmorSetId.GARRISON_MAIL]):
 * - [createBrigandine]: distressed dark brown-charcoal leather studded with dense brass rivets,
 *   vertical/horizontal internal plate seams, scuffs, and the signature lower-front tear showing
 *   dirty oatmeal quilted gambeson beneath.
 * - [createRustedSteel]: heavily weathered pitted dark gunmetal steel with warm ochre-brown rust
 *   blotches, dried mud wash, hammer dimples, and bright scratched wear edges.
 * - [createSalletSteel]: UV-mapped gothic sallet finish extending [createRustedSteel] with the
 *   crisp split horizontal ocular eye-slit, lower-visor breath holes, hinge seam, and worn crest.
 * - [createRustedChainmail]: dense tarnished dark iron-brown 4-in-1 riveted mail rings with grime.
 */
internal object GarrisonArmorTextures {

    private fun drawMottling(
        c: Canvas,
        size: Int,
        count: Int,
        minR: Float,
        maxR: Float,
        colors: IntArray,
        rng: Random
    ) {
        val p = Paint()
        repeat(count) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            val rad = minR + rng.nextFloat() * (maxR - minR)
            val col = colors[rng.nextInt(colors.size)]
            val clear = Color.argb(0, Color.red(col), Color.green(col), Color.blue(col))
            p.shader = RadialGradient(x, y, rad, intArrayOf(col, clear), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad, p)
        }
    }

    private fun batchLines(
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
        var i = 0
        repeat(count) {
            val x = rng.nextFloat() * size
            val y = rng.nextFloat() * size
            pts[i++] = x
            pts[i++] = y
            pts[i++] = x + dxMin + rng.nextFloat() * (dxMax - dxMin)
            pts[i++] = y + dyMin + rng.nextFloat() * (dyMax - dyMin)
        }
        val p = Paint().apply {
            this.color = color
            this.strokeWidth = strokeWidth
        }
        c.drawLines(pts, p)
    }

    private fun batchPoints(
        c: Canvas,
        size: Int,
        count: Int,
        color: Int,
        strokeWidth: Float,
        rng: Random
    ) {
        val pts = FloatArray(count * 2)
        var i = 0
        repeat(count) {
            pts[i++] = rng.nextFloat() * size
            pts[i++] = rng.nextFloat() * size
        }
        val p = Paint().apply {
            this.color = color
            this.strokeWidth = strokeWidth
        }
        c.drawPoints(pts, p)
    }

    private fun drawBrassRivet(c: Canvas, p: Paint, x: Float, y: Float, r: Float, worn: Boolean) {
        p.style = Paint.Style.FILL
        p.shader = null
        // Dark depressed leather dimple + drop shadow around rivet head
        p.color = Color.argb(185, 22, 16, 12)
        c.drawCircle(x + r * 0.18f, y + r * 0.24f, r * 1.42f, p)
        if (worn) {
            // Tarnished bronze-brown rivet head
            p.shader = RadialGradient(
                x - r * 0.28f, y - r * 0.28f, r * 1.05f,
                intArrayOf(Color.rgb(174, 140, 86), Color.rgb(92, 68, 40)),
                null, Shader.TileMode.CLAMP
            )
        } else {
            // Warm aged brass rivet head catching torchlight
            p.shader = RadialGradient(
                x - r * 0.30f, y - r * 0.30f, r * 1.05f,
                intArrayOf(Color.rgb(242, 206, 128), Color.rgb(168, 128, 66), Color.rgb(78, 56, 30)),
                floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(x, y, r, p)
        p.shader = null
    }

    fun createBrigandine(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(4101)
        val s = size.toFloat()

        // Distressed dark espresso-umber leather base (kept calibrated for moody dungeon lighting)
        c.drawColor(Color.rgb(88, 70, 58))

        // Organic worn leather mottling, sweat/oil darkening, and warm ochre scuff patches
        drawMottling(
            c, size, 160, s * 0.025f, s * 0.11f,
            intArrayOf(
                Color.argb(46, 134, 108, 86),
                Color.argb(52, 46, 36, 29),
                Color.argb(38, 118, 84, 58),
                Color.argb(42, 62, 52, 44)
            ),
            rng
        )

        // Subtle dark rust-dust & grime variation
        drawMottling(
            c, size, 60, s * 0.04f, s * 0.14f,
            intArrayOf(
                Color.argb(28, 148, 114, 82),
                Color.argb(34, 34, 26, 22)
            ),
            rng
        )

        // Fine leather pore grain
        batchPoints(c, size, 10000, Color.argb(28, 152, 128, 104), 2.0f, rng)
        batchPoints(c, size, 10000, Color.argb(34, 32, 24, 18), 2.2f, rng)

        // Internal overlapping steel lames embossed subtly beneath the leather cover
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val vCols = 16
        val colW = s / vCols
        for (col in 0 until vCols) {
            val x0 = col * colW
            // Slight tonal variance per vertical plate panel
            val tone = rng.nextInt(-10, 12)
            p.color = if (tone >= 0) Color.argb(tone * 2, 168, 142, 116) else Color.argb(-tone * 2, 28, 20, 16)
            c.drawRect(x0, 0f, x0 + colW, s, p)
        }

        // Horizontal plate overlap tiers
        val tierFracs = floatArrayOf(0.14f, 0.29f, 0.44f, 0.59f, 0.74f, 0.88f)
        for (tf in tierFracs) {
            val sy = s * tf
            // Soft downward overlap shadow
            p.shader = LinearGradient(
                0f, sy, 0f, sy + s * 0.028f,
                Color.argb(96, 20, 14, 10), Color.argb(0, 20, 14, 10),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, sy, s, sy + s * 0.028f, p)
            p.shader = null
            // Scuffed worn ridge just above the seam
            p.color = Color.argb(66, 158, 128, 98)
            p.strokeWidth = s * 0.0042f
            c.drawLine(0f, sy - s * 0.004f, s, sy - s * 0.004f, p)
            // Deep embossed crease groove
            p.color = Color.argb(155, 24, 18, 14)
            p.strokeWidth = s * 0.0038f
            c.drawLine(0f, sy, s, sy, p)
        }

        // Vertical plate column grooves
        for (col in 0..vCols) {
            val sx = col * colW
            val isCenterFront = col == 4 // u = 0.25 (+Z dead front)
            val isCenterBack = col == 12 // u = 0.75 (-Z dead back)
            p.color = Color.argb(if (isCenterFront || isCenterBack) 175 else 118, 22, 16, 12)
            p.strokeWidth = s * (if (isCenterFront || isCenterBack) 0.0052f else 0.0030f)
            c.drawLine(sx, 0f, sx, s, p)
            // Subtle worn scuff rim beside seam
            p.color = Color.argb(48, 154, 124, 94)
            p.strokeWidth = s * 0.0024f
            c.drawLine(sx + s * 0.004f, 0f, sx + s * 0.004f, s, p)
        }

        // Vertical leather wear creases & battle scratches
        batchLines(c, size, 260, Color.argb(64, 24, 18, 14), 2.2f, -s * 0.04f, s * 0.04f, -s * 0.09f, s * 0.09f, rng)
        batchLines(c, size, 180, Color.argb(56, 166, 134, 102), 1.6f, -s * 0.07f, s * 0.07f, -s * 0.05f, s * 0.05f, rng)

        // Vertical & horizontal rows of closely spaced brass brigandine rivets (exact reference rhythm)
        val rivetR = s * 0.0048f
        for (col in 0 until vCols) {
            val cx = (col + 0.5f) * colW
            val lx = col * colW + colW * 0.22f
            val rx = col * colW + colW * 0.78f
            // Horizontal rows along each plate tier (3 rivets per column)
            for (tf in tierFracs) {
                val ry = s * tf - s * 0.015f
                if (rng.nextFloat() > 0.04f) drawBrassRivet(c, p, lx, ry, rivetR, rng.nextFloat() < 0.35f)
                if (rng.nextFloat() > 0.06f) drawBrassRivet(c, p, cx, ry, rivetR * 0.92f, rng.nextFloat() < 0.40f)
                if (rng.nextFloat() > 0.04f) drawBrassRivet(c, p, rx, ry, rivetR, rng.nextFloat() < 0.35f)
            }
            // Extra vertical column rivets on the upper chest & waist (u = 0.08..0.42 front, 0.58..0.92 back)
            val u = (col + 0.5f) / vCols
            val isFrontOrBack = (u in 0.06f..0.44f) || (u in 0.56f..0.94f)
            if (isFrontOrBack) {
                var vf = 0.055f
                while (vf < 0.96f) {
                    val ry = s * vf
                    if (rng.nextFloat() > 0.08f) drawBrassRivet(c, p, lx, ry, rivetR * 0.86f, rng.nextFloat() < 0.45f)
                    if (rng.nextFloat() > 0.12f) drawBrassRivet(c, p, rx, ry, rivetR * 0.86f, rng.nextFloat() < 0.45f)
                    vf += 0.052f
                }
            }
        }

        // Signature battle-damage tear in lower front abdomen (u ≈ 0.228, v ≈ 0.78 -> viewer's right of center)
        val tearX = s * 0.228f
        val tearY = s * 0.775f
        val tearPath = Path().apply {
            moveTo(tearX - s * 0.016f, tearY + s * 0.014f)
            lineTo(tearX - s * 0.013f, tearY - s * 0.018f)
            lineTo(tearX - s * 0.002f, tearY - s * 0.032f)
            lineTo(tearX + s * 0.010f, tearY - s * 0.016f)
            lineTo(tearX + s * 0.017f, tearY + s * 0.006f)
            lineTo(tearX + s * 0.009f, tearY + s * 0.022f)
            lineTo(tearX - s * 0.006f, tearY + s * 0.024f)
            close()
        }
        // Dark curled torn leather shadow rim
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.010f
        p.color = Color.argb(220, 22, 16, 12)
        c.drawPath(tearPath, p)
        // Exposed pale dirty oatmeal linen gambeson padding inside the tear
        p.style = Paint.Style.FILL
        p.color = Color.rgb(176, 160, 134)
        c.drawPath(tearPath, p)
        // Inner vertical quilting crease & dark edge depth inside the tear
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.0025f
        p.color = Color.argb(120, 96, 84, 68)
        c.drawLine(tearX, tearY - s * 0.024f, tearX, tearY + s * 0.020f, p)
        p.strokeWidth = s * 0.0045f
        p.color = Color.argb(195, 138, 108, 78) // pale frayed rawhide edge lip
        c.drawPath(tearPath, p)

        // Subtle darkening near neckline & bottom waist hem for natural AO
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, s * 0.14f, Color.argb(95, 22, 16, 12), Color.argb(0, 22, 16, 12), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, s, s * 0.14f, p)
        p.shader = LinearGradient(0f, s * 0.86f, 0f, s, Color.argb(0, 22, 16, 12), Color.argb(115, 20, 14, 10), Shader.TileMode.CLAMP)
        c.drawRect(0f, s * 0.86f, s, s, p)
        p.shader = null
        return bmp
    }

    fun createRustedSteel(size: Int, seed: Int = 4202): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rng = Random(seed)
        val s = size.toFloat()

        // Pitted dark gunmetal-iron base (higher contrast than clean silver plateSteel)
        c.drawColor(Color.rgb(154, 154, 152))

        // Broad forged hammer mottling (bright worn patches & soot-darkened hollows)
        drawMottling(
            c, size, 150, s * 0.02f, s * 0.085f,
            intArrayOf(
                Color.argb(56, 224, 228, 232),
                Color.argb(64, 72, 70, 68),
                Color.argb(38, 198, 200, 202),
                Color.argb(52, 54, 52, 50)
            ),
            rng
        )

        // Warm ochre-brown oxidation & rust blotches (signature worn medieval steel patina)
        drawMottling(
            c, size, 115, s * 0.016f, s * 0.075f,
            intArrayOf(
                Color.argb(68, 136, 82, 42),
                Color.argb(56, 104, 62, 34),
                Color.argb(44, 158, 106, 58),
                Color.argb(50, 86, 58, 38)
            ),
            rng
        )

        // Dried mud / dusty ash wash speckles
        drawMottling(
            c, size, 55, s * 0.025f, s * 0.095f,
            intArrayOf(
                Color.argb(34, 128, 112, 88),
                Color.argb(36, 68, 60, 50)
            ),
            rng
        )

        // Fine brushed iron grain
        batchLines(c, size, 2600, Color.argb(24, 240, 244, 248), 1.2f, s * 0.03f, s * 0.14f, -1f, 1f, rng)
        batchLines(c, size, 2400, Color.argb(26, 74, 72, 70), 1.3f, s * 0.03f, s * 0.14f, -1f, 1f, rng)

        // Dense forged corrosion pitting & rust flecks
        batchPoints(c, size, 7500, Color.argb(52, 42, 36, 32), 2.1f, rng)
        batchPoints(c, size, 4500, Color.argb(56, 124, 72, 36), 2.4f, rng)

        // Crisp battle scratches (dark gouge + bright fresh-steel edge highlight)
        val scratchDark = FloatArray(190 * 4)
        val scratchLight = FloatArray(190 * 4)
        for (i in 0 until 190) {
            val x0 = rng.nextFloat() * s
            val y0 = rng.nextFloat() * s
            val ang = rng.nextFloat() * PI.toFloat()
            val len = s * (0.018f + rng.nextFloat() * 0.095f)
            val x1 = x0 + cos(ang) * len
            val y1 = y0 + sin(ang) * len
            val k = i * 4
            scratchDark[k] = x0; scratchDark[k + 1] = y0; scratchDark[k + 2] = x1; scratchDark[k + 3] = y1
            scratchLight[k] = x0 + 1.5f; scratchLight[k + 1] = y0 + 1.5f; scratchLight[k + 2] = x1 + 1.5f; scratchLight[k + 3] = y1 + 1.5f
        }
        val sp = Paint(Paint.ANTI_ALIAS_FLAG)
        sp.strokeWidth = 2.4f; sp.color = Color.argb(72, 42, 38, 34); c.drawLines(scratchDark, sp)
        sp.strokeWidth = 1.4f; sp.color = Color.argb(66, 238, 242, 246); c.drawLines(scratchLight, sp)
        return bmp
    }

    fun createSalletSteel(size: Int): Bitmap {
        val bmp = createRustedSteel(size, seed = 4303)
        val c = Canvas(bmp)
        val s = size.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Slight crown wear highlight (top) & warm rusty rim darkening (bottom)
        p.shader = LinearGradient(0f, 0f, 0f, s * 0.28f, Color.argb(62, 236, 238, 240), Color.argb(0, 236, 238, 240), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, s, s * 0.28f, p)
        p.shader = LinearGradient(0f, s * 0.88f, 0f, s, Color.argb(0, 52, 36, 24), Color.argb(128, 42, 28, 18), Shader.TileMode.CLAMP)
        c.drawRect(0f, s * 0.88f, s, s, p)
        p.shader = null

        // Subtle bright-worn medial skull comb highlight along front (u = 0.25) and rear (u = 0.75)
        for (uCenter in floatArrayOf(0.25f, 0.75f)) {
            val cx = s * uCenter
            p.shader = LinearGradient(
                cx - s * 0.022f, 0f, cx + s * 0.022f, 0f,
                intArrayOf(Color.argb(0, 240, 242, 244), Color.argb(58, 240, 242, 244), Color.argb(0, 240, 242, 244)),
                null, Shader.TileMode.CLAMP
            )
            c.drawRect(cx - s * 0.022f, 0f, cx + s * 0.022f, s * 0.90f, p)
        }
        p.shader = null

        // Visor pivot seam curving horizontally across temples (u = 0.00..0.50)
        val slitTopY = s * GarrisonArmorMeshSet.SALLET_SLIT_V_TOP
        val slitBotY = s * GarrisonArmorMeshSet.SALLET_SLIT_V_BOT
        val slitMidY = (slitTopY + slitBotY) * 0.5f
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.0045f
        p.color = Color.argb(165, 28, 24, 20)
        c.drawLine(0f, slitMidY - s * 0.01f, s * 0.50f, slitMidY - s * 0.01f, p)

        // Bright worn steel brow lip right above the ocular slit (row 7 overhang at v ≈ 0.50)
        p.strokeWidth = s * 0.0065f
        p.color = Color.argb(110, 242, 244, 248)
        c.drawLine(s * 0.10f, s * 0.505f, s * 0.40f, s * 0.505f, p)

        // Crisp recessed pitch-black horizontal ocular eye-slit split by a narrow steel bridge at u = 0.25
        p.style = Paint.Style.FILL
        p.color = Color.rgb(12, 10, 10)
        c.drawRoundRect(s * 0.115f, slitTopY, s * 0.240f, slitBotY, s * 0.008f, s * 0.008f, p)
        c.drawRoundRect(s * 0.260f, slitTopY, s * 0.385f, slitBotY, s * 0.008f, s * 0.008f, p)

        // Thin bright scratched rim lip just beneath the eye-slit (catches light)
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.004f
        p.color = Color.argb(118, 234, 236, 240)
        c.drawLine(s * 0.125f, slitBotY + s * 0.008f, s * 0.375f, slitBotY + s * 0.008f, p)

        // Scattered diagonal breathing holes (breaths) punched on both lower-visor cheeks
        val holeCoords = arrayOf(
            floatArrayOf(0.165f, 0.74f), floatArrayOf(0.190f, 0.73f), floatArrayOf(0.214f, 0.74f),
            floatArrayOf(0.156f, 0.79f), floatArrayOf(0.180f, 0.78f), floatArrayOf(0.204f, 0.79f), floatArrayOf(0.224f, 0.80f),
            floatArrayOf(0.172f, 0.84f), floatArrayOf(0.196f, 0.84f), floatArrayOf(0.218f, 0.85f),
            floatArrayOf(0.186f, 0.89f), floatArrayOf(0.210f, 0.89f)
        )
        p.style = Paint.Style.FILL
        val hr = s * 0.0062f
        for (hc in holeCoords) {
            val uOff = 0.25f - hc[0]
            val hy = s * hc[1]
            for (sign in floatArrayOf(-1f, 1f)) {
                val hx = s * (0.25f + sign * uOff)
                p.color = Color.argb(95, 224, 226, 230)
                c.drawCircle(hx, hy + hr * 0.42f, hr * 1.15f, p)
                p.color = Color.rgb(16, 14, 12)
                c.drawCircle(hx, hy, hr, p)
            }
        }

        // Temple visor pivot rivets & faint lining rivets around lower skull
        val rivetU = floatArrayOf(0.03f, 0.47f, 0.62f, 0.75f, 0.88f)
        for (ru in rivetU) {
            val rx = s * ru
            val ry = if (ru < 0.50f) slitMidY else s * 0.56f
            p.color = Color.argb(180, 26, 20, 16)
            c.drawCircle(rx + 2f, ry + 2.5f, s * 0.011f, p)
            p.color = Color.rgb(198, 194, 188)
            c.drawCircle(rx, ry, s * 0.0085f, p)
        }
        return bmp
    }

    fun createRustedChainmail(size: Int): Bitmap {
        // Dense dark tarnished iron-brown 4-in-1 riveted ring tile (finer & grittier than silver chainmail)
        val tileSz = 64
        val tile = Bitmap.createBitmap(tileSz, tileSz, Bitmap.Config.ARGB_8888)
        val tc = Canvas(tile)
        tc.drawColor(Color.rgb(24, 21, 18))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val cols = 4
        val rows = 8
        val dx = tileSz.toFloat() / cols
        val dy = tileSz.toFloat() / rows
        val r = dx * 0.56f
        val rng = Random(4404)
        for (row in -1..rows) {
            val ox = if (row and 1 == 0) 0f else dx * 0.5f
            val cy = row * dy
            for (col in -1..cols) {
                val cx = col * dx + ox
                val rustShift = rng.nextInt(-10, 18)
                tp.strokeWidth = 4.2f
                tp.color = Color.argb(220, 12, 10, 8)
                tc.drawCircle(cx, cy + 1.5f, r, tp)
                tp.strokeWidth = 3.0f
                tp.color = Color.rgb(
                    (138 + rustShift).coerceIn(96, 178),
                    (128 + rustShift / 2).coerceIn(88, 164),
                    (116 - rustShift / 2).coerceIn(76, 148)
                )
                tc.drawCircle(cx, cy, r, tp)
                tp.strokeWidth = 1.2f
                tp.color = Color.rgb(198, 190, 178)
                tc.drawArc(cx - r, cy - r, cx + r, cy + r, -150f, 110f, false, tp)
            }
        }

        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), Paint().apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        })
        tile.recycle()

        // Macro grime, oil, and rust variation across the skirt & sleeves
        drawMottling(
            c, size, 95, size * 0.035f, size * 0.13f,
            intArrayOf(
                Color.argb(28, 210, 202, 190),
                Color.argb(46, 22, 18, 14),
                Color.argb(42, 112, 68, 36)
            ),
            Random(4405)
        )
        return bmp
    }
}
