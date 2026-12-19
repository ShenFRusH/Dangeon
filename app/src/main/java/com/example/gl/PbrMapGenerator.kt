package com.example.gl

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Material response profile controlling how tangent-space normal maps and packed
 * ORM (R = Ambient Occlusion, G = Roughness, B = Metallic) maps are derived from albedo.
 */
enum class PbrSurfaceProfile(
    val normalScale: Float,
    val coarseWeight: Float,
    val aoStrength: Float,
    val minRoughness: Float,
    val maxRoughness: Float,
    val baseMetallic: Float,
    val rustAware: Boolean = false,
    val brassAware: Boolean = false,
    val gapCutoff: Float = 0.0f
) {
    STONE_FLOOR(
        normalScale = 2.8f, coarseWeight = 0.56f, aoStrength = 0.72f,
        minRoughness = 0.44f, maxRoughness = 0.88f, baseMetallic = 0.0f
    ),
    STONE_WALL(
        normalScale = 3.2f, coarseWeight = 0.60f, aoStrength = 0.78f,
        minRoughness = 0.62f, maxRoughness = 0.94f, baseMetallic = 0.0f
    ),
    STONE_STAIRS(
        normalScale = 2.5f, coarseWeight = 0.54f, aoStrength = 0.70f,
        minRoughness = 0.52f, maxRoughness = 0.88f, baseMetallic = 0.0f
    ),
    DARK_WOOD(
        normalScale = 2.4f, coarseWeight = 0.48f, aoStrength = 0.68f,
        minRoughness = 0.56f, maxRoughness = 0.90f, baseMetallic = 0.0f
    ),
    FORGED_IRON(
        normalScale = 2.3f, coarseWeight = 0.44f, aoStrength = 0.58f,
        minRoughness = 0.28f, maxRoughness = 0.60f, baseMetallic = 0.86f,
        rustAware = true
    ),
    WOVEN_CARPET(
        normalScale = 1.8f, coarseWeight = 0.34f, aoStrength = 0.54f,
        minRoughness = 0.80f, maxRoughness = 0.96f, baseMetallic = 0.0f,
        brassAware = true
    ),
    PLATE_STEEL(
        normalScale = 1.45f, coarseWeight = 0.35f, aoStrength = 0.42f,
        minRoughness = 0.22f, maxRoughness = 0.48f, baseMetallic = 0.90f
    ),
    BLADE_STEEL(
        normalScale = 1.15f, coarseWeight = 0.25f, aoStrength = 0.30f,
        minRoughness = 0.14f, maxRoughness = 0.34f, baseMetallic = 0.95f
    ),
    RUSTED_STEEL(
        normalScale = 2.25f, coarseWeight = 0.45f, aoStrength = 0.60f,
        minRoughness = 0.24f, maxRoughness = 0.48f, baseMetallic = 0.90f,
        rustAware = true
    ),
    CHAINMAIL(
        normalScale = 2.9f, coarseWeight = 0.28f, aoStrength = 0.82f,
        minRoughness = 0.32f, maxRoughness = 0.54f, baseMetallic = 0.86f,
        gapCutoff = 0.20f
    ),
    RUSTED_CHAINMAIL(
        normalScale = 3.0f, coarseWeight = 0.28f, aoStrength = 0.84f,
        minRoughness = 0.38f, maxRoughness = 0.62f, baseMetallic = 0.78f,
        rustAware = true, gapCutoff = 0.22f
    ),
    SCALE_MAIL(
        normalScale = 2.65f, coarseWeight = 0.38f, aoStrength = 0.66f,
        minRoughness = 0.26f, maxRoughness = 0.52f, baseMetallic = 0.84f
    ),
    BRIGANDINE(
        normalScale = 2.45f, coarseWeight = 0.45f, aoStrength = 0.68f,
        minRoughness = 0.64f, maxRoughness = 0.90f, baseMetallic = 0.02f,
        brassAware = true
    ),
    LEATHER(
        normalScale = 1.65f, coarseWeight = 0.42f, aoStrength = 0.48f,
        minRoughness = 0.54f, maxRoughness = 0.82f, baseMetallic = 0.02f
    ),
    GAMBESON(
        normalScale = 2.15f, coarseWeight = 0.52f, aoStrength = 0.60f,
        minRoughness = 0.80f, maxRoughness = 0.96f, baseMetallic = 0.0f
    ),
    FABRIC(
        normalScale = 1.55f, coarseWeight = 0.36f, aoStrength = 0.46f,
        minRoughness = 0.84f, maxRoughness = 0.98f, baseMetallic = 0.0f
    ),
    SKIN(
        normalScale = 0.75f, coarseWeight = 0.50f, aoStrength = 0.24f,
        minRoughness = 0.58f, maxRoughness = 0.76f, baseMetallic = 0.0f
    ),
    HAIR(
        normalScale = 1.85f, coarseWeight = 0.32f, aoStrength = 0.46f,
        minRoughness = 0.52f, maxRoughness = 0.78f, baseMetallic = 0.0f
    )
}

internal data class RawPbrMaps(
    val size: Int,
    val normalArgb: IntArray,
    val ormArgb: IntArray
)

/**
 * Fast, allocation-light generator producing multi-scale tangent-space normal maps
 * and packed ORM (R = AO, G = Roughness, B = Metallic) textures from sRGB ARGB pixel buffers.
 *
 * Pure-Kotlin core (`generateFromArgb`) is directly testable on the JVM without Android/GL.
 */
internal object PbrMapGenerator {

    fun generateBitmaps(
        src: Bitmap,
        mapSize: Int,
        profile: PbrSurfaceProfile,
        wrap: Boolean = true
    ): Pair<Bitmap, Bitmap> {
        val working = if (src.width != mapSize || src.height != mapSize) {
            Bitmap.createScaledBitmap(src, mapSize, mapSize, true)
        } else {
            src
        }
        val pixels = IntArray(mapSize * mapSize)
        working.getPixels(pixels, 0, mapSize, 0, 0, mapSize, mapSize)
        if (working !== src) working.recycle()

        val raw = generateFromArgb(pixels, mapSize, profile, wrap)
        val normalBmp = Bitmap.createBitmap(raw.normalArgb, mapSize, mapSize, Bitmap.Config.ARGB_8888)
        val ormBmp = Bitmap.createBitmap(raw.ormArgb, mapSize, mapSize, Bitmap.Config.ARGB_8888)
        return normalBmp to ormBmp
    }

    /**
     * Brightens or gently balances an sRGB bitmap in-place before GL upload when world
     * materials are multiplied by darker legacy tints in the renderers.
     */
    fun liftAlbedo(src: Bitmap, gain: Float): Bitmap {
        if (abs(gain - 1f) < 0.01f) return src
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val a = c and 0xFF000000.toInt()
            val r = (((c ushr 16) and 0xFF) * gain).toInt().coerceIn(0, 255)
            val g = (((c ushr 8) and 0xFF) * gain).toInt().coerceIn(0, 255)
            val b = ((c and 0xFF) * gain).toInt().coerceIn(0, 255)
            px[i] = a or (r shl 16) or (g shl 8) or b
        }
        val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        return out
    }

    fun generateFromArgb(
        srcArgb: IntArray,
        size: Int,
        profile: PbrSurfaceProfile,
        wrap: Boolean = true
    ): RawPbrMaps {
        val count = size * size
        val fine = FloatArray(count)
        val mask = size - 1
        val isPot = (size and mask) == 0

        // 1. Extract normalized luminance height and track robust dynamic range (histogram)
        val hist = IntArray(256)
        val inv255 = 1f / 255f
        for (i in 0 until count) {
            val c = srcArgb[i]
            val r = ((c ushr 16) and 0xFF) * inv255
            val g = ((c ushr 8) and 0xFF) * inv255
            val b = (c and 0xFF) * inv255
            val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
            fine[i] = lum
            hist[(lum * 255f).toInt()]++
        }

        // 2nd..98th percentile contrast stretch so dark materials still get crisp normal relief
        val lowTarget = (count * 0.02f).toInt()
        val highTarget = (count * 0.98f).toInt()
        var acc = 0
        var pLow = 0
        var pHigh = 255
        for (b in 0..255) {
            acc += hist[b]
            if (acc <= lowTarget) pLow = b
            if (acc <= highTarget) pHigh = b
        }
        val span = (pHigh - pLow) * inv255
        val normFine = FloatArray(count)
        if (span > 0.03f) {
            val lowF = pLow * inv255
            val invSpan = 1f / span
            for (i in 0 until count) {
                normFine[i] = ((fine[i] - lowF) * invSpan).coerceIn(0f, 1f)
            }
        } else {
            // Nearly flat albedo (e.g. uniform solid color) -> keep flat height
            fine.copyInto(normFine)
        }

        // 2. Two-pass separable box blur for coarse bevel relief & cavity ambient occlusion
        val tmp = FloatArray(count)
        val coarse = FloatArray(count)
        boxBlur(normFine, tmp, coarse, size, radius = 2, wrap = wrap)
        val aoBlur = FloatArray(count)
        boxBlur(coarse, tmp, aoBlur, size, radius = 4, wrap = wrap)

        val normalArgb = IntArray(count)
        val ormArgb = IntArray(count)
        val wCoarse = profile.coarseWeight
        val wFine = 1f - wCoarse
        val fineStrength = profile.normalScale * 0.55f
        val coarseStrength = profile.normalScale * 1.15f
        val roughRange = profile.maxRoughness - profile.minRoughness
        val gapCut = profile.gapCutoff

        for (y in 0 until size) {
            val ym = if (wrap) (if (isPot) (y - 1) and mask else (y - 1 + size) % size) else max(0, y - 1)
            val yp = if (wrap) (if (isPot) (y + 1) and mask else (y + 1) % size) else min(size - 1, y + 1)
            val rowM = ym * size
            val row = y * size
            val rowP = yp * size

            for (x in 0 until size) {
                val xm = if (wrap) (if (isPot) (x - 1) and mask else (x - 1 + size) % size) else max(0, x - 1)
                val xp = if (wrap) (if (isPot) (x + 1) and mask else (x + 1) % size) else min(size - 1, x + 1)
                val idx = row + x

                // Multi-scale Sobel gradient on normalized height (fine micro-grain + coarse bevels)
                val fgx = (normFine[rowM + xp] + 2f * normFine[row + xp] + normFine[rowP + xp]) -
                    (normFine[rowM + xm] + 2f * normFine[row + xm] + normFine[rowP + xm])
                val fgy = (normFine[rowP + xm] + 2f * normFine[rowP + x] + normFine[rowP + xp]) -
                    (normFine[rowM + xm] + 2f * normFine[rowM + x] + normFine[rowM + xp])

                val cgx = (coarse[rowM + xp] + 2f * coarse[row + xp] + coarse[rowP + xp]) -
                    (coarse[rowM + xm] + 2f * coarse[row + xm] + coarse[rowP + xm])
                val cgy = (coarse[rowP + xm] + 2f * coarse[rowP + x] + coarse[rowP + xp]) -
                    (coarse[rowM + xm] + 2f * coarse[rowM + x] + coarse[rowM + xp])

                val gx = (fgx * wFine * fineStrength + cgx * wCoarse * coarseStrength) * 0.25f
                val gy = (fgy * wFine * fineStrength + cgy * wCoarse * coarseStrength) * 0.25f

                // Android Bitmap row 0 maps to v = 0, so rising height toward +x tilts normal to -x,
                // and rising height toward +y (+v) tilts normal to -y (-v).
                var nx = -gx
                var ny = -gy
                var nz = 1f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz)
                nx *= invLen; ny *= invLen; nz *= invLen

                val nr = (nx * 127.5f + 128f).toInt().coerceIn(0, 255)
                val ng = (ny * 127.5f + 128f).toInt().coerceIn(0, 255)
                val nb = (nz * 127.5f + 128f).toInt().coerceIn(128, 255)
                normalArgb[idx] = 0xFF000000.toInt() or (nr shl 16) or (ng shl 8) or nb

                // Cavity & mortar ambient occlusion
                val h = normFine[idx]
                val cavity = (h - aoBlur[idx] + 0.35f).coerceIn(0f, 1f)
                val depthAo = (0.35f + 0.65f * h).coerceIn(0f, 1f)
                val rawAo = (0.55f * cavity + 0.45f * depthAo).coerceIn(0f, 1f)
                var ao = 1f - profile.aoStrength * (1f - rawAo)

                // Worn raised surfaces are slightly smoother; recessed seams/pores are rougher
                var roughness = profile.maxRoughness - roughRange * (h * 0.72f + coarse[idx] * 0.28f)
                var metallic = profile.baseMetallic

                val c = srcArgb[idx]
                val r = ((c ushr 16) and 0xFF) * inv255
                val g = ((c ushr 8) and 0xFF) * inv255
                val b = (c and 0xFF) * inv255

                if (profile.rustAware) {
                    // Warm ochre-brown corrosion patches drop metallic sharply and turn matte
                    val warmth = (r - b).coerceAtLeast(0f)
                    val redBias = (r - g * 0.88f).coerceAtLeast(0f)
                    val rust = ((warmth * 3.8f + redBias * 2.4f) - 0.14f).coerceIn(0f, 1f)
                    metallic *= (1f - rust * 0.90f)
                    roughness = roughness + (0.90f - roughness) * rust * 0.85f
                }

                if (profile.brassAware) {
                    // Warm yellow-bronze rivets / embroidery pop as gleaming metallic accents
                    val yellow = min((r - b).coerceAtLeast(0f), (g - b * 0.85f).coerceAtLeast(0f))
                    val bright = fine[idx]
                    val brass = ((yellow * 4.6f - 0.18f) * ((bright - 0.18f) * 3.2f).coerceIn(0f, 1f))
                        .coerceIn(0f, 1f)
                    if (brass > 0.01f) {
                        metallic = metallic + (0.88f - metallic) * brass
                        roughness = roughness + (0.28f - roughness) * brass
                        ao = ao + (1f - ao) * brass * 0.6f
                    }
                }

                if (gapCut > 0f && fine[idx] < gapCut) {
                    // Dark open interstices between chainmail rings
                    val t = (fine[idx] / gapCut).coerceIn(0f, 1f)
                    val t2 = t * t
                    metallic *= t2
                    roughness = 0.96f - (0.96f - roughness) * t2
                    ao *= (0.18f + 0.82f * t)
                }

                val oR = (ao.coerceIn(0.08f, 1f) * 255f).toInt()
                val rG = (roughness.coerceIn(0.08f, 0.99f) * 255f).toInt()
                val mB = (metallic.coerceIn(0f, 1f) * 255f).toInt()
                ormArgb[idx] = 0xFF000000.toInt() or (oR shl 16) or (rG shl 8) or mB
            }
        }

        return RawPbrMaps(size, normalArgb, ormArgb)
    }

    private fun boxBlur(
        src: FloatArray,
        tmp: FloatArray,
        dst: FloatArray,
        size: Int,
        radius: Int,
        wrap: Boolean
    ) {
        val diam = radius * 2 + 1
        val inv = 1f / diam
        val mask = size - 1
        val isPot = (size and mask) == 0

        // Horizontal pass
        for (y in 0 until size) {
            val row = y * size
            var sum = 0f
            for (k in -radius..radius) {
                val x = if (wrap) (if (isPot) k and mask else (k % size + size) % size) else k.coerceIn(0, size - 1)
                sum += src[row + x]
            }
            tmp[row] = sum * inv
            for (x in 1 until size) {
                val xOld = x - radius - 1
                val xNew = x + radius
                val xo = if (wrap) (if (isPot) xOld and mask else (xOld % size + size) % size) else xOld.coerceIn(0, size - 1)
                val xn = if (wrap) (if (isPot) xNew and mask else (xNew % size + size) % size) else xNew.coerceIn(0, size - 1)
                sum += src[row + xn] - src[row + xo]
                tmp[row + x] = sum * inv
            }
        }

        // Vertical pass
        for (x in 0 until size) {
            var sum = 0f
            for (k in -radius..radius) {
                val y = if (wrap) (if (isPot) k and mask else (k % size + size) % size) else k.coerceIn(0, size - 1)
                sum += tmp[y * size + x]
            }
            dst[x] = sum * inv
            for (y in 1 until size) {
                val yOld = y - radius - 1
                val yNew = y + radius
                val yo = if (wrap) (if (isPot) yOld and mask else (yOld % size + size) % size) else yOld.coerceIn(0, size - 1)
                val yn = if (wrap) (if (isPot) yNew and mask else (yNew % size + size) % size) else yNew.coerceIn(0, size - 1)
                sum += tmp[yn * size + x] - tmp[yo * size + x]
                dst[y * size + x] = sum * inv
            }
        }
    }
}

/**
 * Shared GLES 2.0 texture upload utility with automatic anisotropic filtering (up to 8x)
 * when `GL_EXT_texture_filter_anisotropic` is supported by the device GPU.
 */
internal object GlTextureHelper {
    private const val GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE
    private const val GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF

    @Volatile
    var maxAnisotropy: Float = 1f
        private set

    fun refreshAnisotropy() {
        val exts = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
        if (exts.contains("GL_EXT_texture_filter_anisotropic")) {
            val out = FloatArray(1)
            GLES20.glGetFloatv(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, out, 0)
            maxAnisotropy = out[0].coerceIn(1f, 8f)
        } else {
            maxAnisotropy = 1f
        }
    }

    fun createSolidBitmap(size: Int, color: Int): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    fun upload2D(
        bmp: Bitmap,
        repeat: Boolean,
        mipmap: Boolean,
        recycle: Boolean = true
    ): Int {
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
        if (mipmap) {
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            val aniso = maxAnisotropy
            if (aniso > 1.01f) {
                GLES20.glTexParameterf(GLES20.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, aniso)
            }
        }
        if (recycle) bmp.recycle()
        return id
    }
}
