package com.example.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlin.math.sqrt

/**
 * Loads pre-generated disk PNG textures (albedo + tangent-space normal) and Wavefront `.obj`
 * meshes from `assets/`.
 *
 * `.obj` assets follow the project's game coordinate system (ground X/Y, vertical +Z up)
 * and are converted cleanly to OpenGL (+Y up) on upload by swapping `(x, y, z) -> (x, z, y)`
 * and reversing triangle winding to preserve outward CCW normals.
 */
object AssetLoader {

    fun loadBitmap(
        context: Context,
        assetPath: String,
        opaqueRgb565: Boolean
    ): Bitmap? = try {
        context.assets.open(assetPath).use { stream ->
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = if (opaqueRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeStream(stream, null, opts)
        }
    } catch (_: Throwable) {
        null
    }

    fun loadTexture(
        context: Context,
        track: (Int) -> Int,
        assetPath: String,
        repeat: Boolean = true,
        alpha: Boolean = false,
        mipmap: Boolean = true,
        fallbackColor: Int = Color.rgb(64, 64, 64)
    ): Int {
        val bmp = loadBitmap(context, assetPath, opaqueRgb565 = !alpha)
            ?: GlTextureHelper.createSolidBitmap(16, fallbackColor)
        return track(GlTextureHelper.upload2D(bmp, repeat = repeat, mipmap = mipmap))
    }

    fun loadPbrPair(
        context: Context,
        lit: LitProgram,
        track: (Int) -> Int,
        albedoAsset: String,
        normalAsset: String,
        repeat: Boolean = true,
        alphaAlbedo: Boolean = false,
        normalScale: Float = 1.0f,
        macroNoise: Boolean = false,
        fallbackColor: Int = Color.rgb(72, 70, 66)
    ): Pair<Int, Int> {
        val albedoId = loadTexture(
            context = context,
            track = track,
            assetPath = albedoAsset,
            repeat = repeat,
            alpha = alphaAlbedo,
            mipmap = true,
            fallbackColor = fallbackColor
        )
        val normalBmp = loadBitmap(context, normalAsset, opaqueRgb565 = false)
            ?: GlTextureHelper.createSolidBitmap(16, Color.rgb(128, 128, 255))
        val normalId = track(GlTextureHelper.upload2D(normalBmp, repeat = repeat, mipmap = true))
        lit.registerMaterial(
            albedoId = albedoId,
            normalId = normalId,
            ormId = 0,
            normalScale = normalScale,
            macroNoise = macroNoise
        )
        return albedoId to normalId
    }

    fun loadObjMesh(
        context: Context,
        assetPath: String,
        convertXyZupToGl: Boolean = true,
        scale: Float = 1f
    ): GlMesh {
        val text = context.assets.open(assetPath).bufferedReader().use { it.readText() }
        val data = parseObjText(text, convertXyZupToGl = convertXyZupToGl, scale = scale)
        return GlMesh(data)
    }

    /**
     * Pure-Kotlin OBJ parser producing interleaved `pos(3), normal(3), uv(2)` floats.
     * Supports triangles and convex polygons (fan-triangulated), negative indices, and
     * automatic flat face normal generation when `vn` entries are absent.
     */
    fun parseObjText(
        text: String,
        convertXyZupToGl: Boolean = true,
        scale: Float = 1f
    ): FloatArray {
        val positions = ArrayList<Float>(512)
        val uvs = ArrayList<Float>(256)
        val normals = ArrayList<Float>(256)
        val out = ArrayList<Float>(2048)

        fun addVert(
            px: Float, py: Float, pz: Float,
            nx: Float, ny: Float, nz: Float,
            u: Float, v: Float
        ) {
            out.add(px); out.add(py); out.add(pz)
            out.add(nx); out.add(ny); out.add(nz)
            out.add(u); out.add(v)
        }

        fun resolveIdx(raw: Int, count: Int): Int =
            if (raw > 0) raw - 1 else count + raw

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('#')) continue
            val parts = line.split(WHITESPACE_REGEX)
            if (parts.isEmpty()) continue
            when (parts[0]) {
                "v" -> if (parts.size >= 4) {
                    val x = parts[1].toFloat() * scale
                    val y = parts[2].toFloat() * scale
                    val z = parts[3].toFloat() * scale
                    if (convertXyZupToGl) {
                        positions.add(x); positions.add(z); positions.add(y)
                    } else {
                        positions.add(x); positions.add(y); positions.add(z)
                    }
                }
                "vt" -> if (parts.size >= 3) {
                    uvs.add(parts[1].toFloat())
                    uvs.add(1f - parts[2].toFloat())
                }
                "vn" -> if (parts.size >= 4) {
                    val x = parts[1].toFloat()
                    val y = parts[2].toFloat()
                    val z = parts[3].toFloat()
                    if (convertXyZupToGl) {
                        normals.add(x); normals.add(z); normals.add(y)
                    } else {
                        normals.add(x); normals.add(y); normals.add(z)
                    }
                }
                "f" -> if (parts.size >= 4) {
                    val polyCount = parts.size - 1
                    val vi = IntArray(polyCount)
                    val ti = IntArray(polyCount) { -1 }
                    val ni = IntArray(polyCount) { -1 }
                    val posCount = positions.size / 3
                    val uvCount = uvs.size / 2
                    val normCount = normals.size / 3

                    for (k in 0 until polyCount) {
                        val tok = parts[k + 1].split('/')
                        vi[k] = resolveIdx(tok[0].toInt(), posCount)
                        if (tok.size >= 2 && tok[1].isNotEmpty()) {
                            ti[k] = resolveIdx(tok[1].toInt(), uvCount)
                        }
                        if (tok.size >= 3 && tok[2].isNotEmpty()) {
                            ni[k] = resolveIdx(tok[2].toInt(), normCount)
                        }
                    }

                    for (tri in 1 until polyCount - 1) {
                        val i0 = 0
                        // Swapping X/Y/+Z -> X/Z/Y flips handedness, so reverse winding to preserve outward CCW normals
                        val i1 = if (convertXyZupToGl) tri + 1 else tri
                        val i2 = if (convertXyZupToGl) tri else tri + 1

                        val p0 = vi[i0] * 3
                        val p1 = vi[i1] * 3
                        val p2 = vi[i2] * 3

                        val ax = positions[p0]; val ay = positions[p0 + 1]; val az = positions[p0 + 2]
                        val bx = positions[p1]; val by = positions[p1 + 1]; val bz = positions[p1 + 2]
                        val cx = positions[p2]; val cy = positions[p2 + 1]; val cz = positions[p2 + 2]

                        val e1x = bx - ax; val e1y = by - ay; val e1z = bz - az
                        val e2x = cx - ax; val e2y = cy - ay; val e2z = cz - az
                        var fnx = e1y * e2z - e1z * e2y
                        var fny = e1z * e2x - e1x * e2z
                        var fnz = e1x * e2y - e1y * e2x
                        val len = sqrt(fnx * fnx + fny * fny + fnz * fnz)
                        if (len > 1e-6f) {
                            fnx /= len; fny /= len; fnz /= len
                        } else {
                            fnx = 0f; fny = 1f; fnz = 0f
                        }

                        val corners = intArrayOf(i0, i1, i2)
                        val pxArr = floatArrayOf(ax, bx, cx)
                        val pyArr = floatArrayOf(ay, by, cy)
                        val pzArr = floatArrayOf(az, bz, cz)
                        for (c in 0 until 3) {
                            val idxC = corners[c]
                            val nIdx = ni[idxC]
                            val nx: Float; val ny: Float; val nz: Float
                            if (nIdx >= 0 && nIdx * 3 + 2 < normals.size) {
                                nx = normals[nIdx * 3]
                                ny = normals[nIdx * 3 + 1]
                                nz = normals[nIdx * 3 + 2]
                            } else {
                                nx = fnx; ny = fny; nz = fnz
                            }
                            val tIdx = ti[idxC]
                            val u: Float; val v: Float
                            if (tIdx >= 0 && tIdx * 2 + 1 < uvs.size) {
                                u = uvs[tIdx * 2]
                                v = uvs[tIdx * 2 + 1]
                            } else {
                                u = 0f; v = 0f
                            }
                            addVert(pxArr[c], pyArr[c], pzArr[c], nx, ny, nz, u, v)
                        }
                    }
                }
            }
        }
        return out.toFloatArray()
    }

    /** Computes texture VRAM usage in bytes including full mipmap chain (+33.3%). */
    fun estimateTextureVramBytes(width: Int, height: Int, rgb565: Boolean, mipmaps: Boolean): Long {
        val bpp = if (rgb565) 2L else 4L
        val base = width.toLong() * height.toLong() * bpp
        return if (mipmaps) (base * 4L) / 3L else base
    }

    private val WHITESPACE_REGEX = Regex("\\s+")
}
