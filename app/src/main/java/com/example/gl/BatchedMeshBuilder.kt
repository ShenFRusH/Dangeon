package com.example.gl

import com.example.game.LEVEL1_CONFIG
import com.example.game.ObstacleSim
import com.example.game.TreeSpecies
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared pure-Kotlin geometry-baking helpers used by `FenceMeshCache`, `TreeMeshCache`,
 * and `StaticBatchChunk` (`buildStaticBatchChunks`).
 */
internal class BatchTransform {
    private val stack = Array(8) { FloatArray(16) }
    private var depth = 0
    val m: FloatArray get() = stack[depth]

    init {
        identity()
    }

    fun identity() {
        val dst = stack[depth]
        for (i in 0 until 16) dst[i] = 0f
        dst[0] = 1f; dst[5] = 1f; dst[10] = 1f; dst[15] = 1f
    }

    fun push() {
        if (depth + 1 < stack.size) {
            stack[depth].copyInto(stack[depth + 1])
            depth++
        }
    }

    fun pop() {
        if (depth > 0) depth--
    }

    fun translate(x: Float, y: Float, z: Float) {
        val a = stack[depth]
        for (i in 0..3) {
            a[12 + i] += a[i] * x + a[4 + i] * y + a[8 + i] * z
        }
    }

    fun scale(sx: Float, sy: Float, sz: Float) {
        val a = stack[depth]
        for (i in 0..3) {
            a[i] *= sx
            a[4 + i] *= sy
            a[8 + i] *= sz
        }
    }

    fun rotateY(deg: Float) {
        if (deg == 0f) return
        val rad = deg * (PI.toFloat() / 180f)
        val c = cos(rad)
        val s = sin(rad)
        val a = stack[depth]
        for (i in 0..3) {
            val a0 = a[i]
            val a2 = a[8 + i]
            a[i] = a0 * c - a2 * s
            a[8 + i] = a0 * s + a2 * c
        }
    }

    fun rotateX(deg: Float) {
        if (deg == 0f) return
        val rad = deg * (PI.toFloat() / 180f)
        val c = cos(rad)
        val s = sin(rad)
        val a = stack[depth]
        for (i in 0..3) {
            val a1 = a[4 + i]
            val a2 = a[8 + i]
            a[4 + i] = a1 * c + a2 * s
            a[8 + i] = -a1 * s + a2 * c
        }
    }

    fun rotateZ(deg: Float) {
        if (deg == 0f) return
        val rad = deg * (PI.toFloat() / 180f)
        val c = cos(rad)
        val s = sin(rad)
        val a = stack[depth]
        for (i in 0..3) {
            val a0 = a[i]
            val a1 = a[4 + i]
            a[i] = a0 * c + a1 * s
            a[4 + i] = -a0 * s + a1 * c
        }
    }

    /** Computes inverse-transpose of upper 3x3 for world-space normal transformation. */
    fun computeNormalMatrix3x3(out9: FloatArray) {
        val a = stack[depth]
        val m00 = a[0]; val m01 = a[4]; val m02 = a[8]
        val m10 = a[1]; val m11 = a[5]; val m12 = a[9]
        val m20 = a[2]; val m21 = a[6]; val m22 = a[10]
        // Cofactor matrix of M is adj(M)^T, which is proportional to (M^-1)^T with determinant sign
        out9[0] = m11 * m22 - m12 * m21
        out9[1] = m12 * m20 - m10 * m22
        out9[2] = m10 * m21 - m11 * m20
        out9[3] = m02 * m21 - m01 * m22
        out9[4] = m00 * m22 - m02 * m20
        out9[5] = m01 * m20 - m00 * m21
        out9[6] = m01 * m12 - m02 * m11
        out9[7] = m02 * m10 - m00 * m12
        out9[8] = m00 * m11 - m01 * m10
        val det = m00 * out9[0] + m01 * out9[1] + m02 * out9[2]
        if (det < 0f) {
            for (k in 0..8) out9[k] = -out9[k]
        }
    }
}

internal class ColorVertexAcc(initialFloats: Int = 2048) {
    private var arr = FloatArray(initialFloats)
    private var size = 0
    private val normMat = FloatArray(9)

    val floatCount: Int get() = size

    private fun ensure(extra: Int) {
        if (size + extra > arr.size) {
            arr = arr.copyOf((arr.size * 2).coerceAtLeast(size + extra))
        }
    }

    fun vert(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float
    ) {
        ensure(11)
        arr[size++] = x; arr[size++] = y; arr[size++] = z
        arr[size++] = nx; arr[size++] = ny; arr[size++] = nz
        arr[size++] = u; arr[size++] = v
        arr[size++] = r; arr[size++] = g; arr[size++] = b
    }

    private fun emitTransformedVert(
        m: FloatArray,
        lx: Float, ly: Float, lz: Float,
        lnx: Float, lny: Float, lnz: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float
    ) {
        val wx = m[0] * lx + m[4] * ly + m[8] * lz + m[12]
        val wy = m[1] * lx + m[5] * ly + m[9] * lz + m[13]
        val wz = m[2] * lx + m[6] * ly + m[10] * lz + m[14]
        var wnx = normMat[0] * lnx + normMat[3] * lny + normMat[6] * lnz
        var wny = normMat[1] * lnx + normMat[4] * lny + normMat[7] * lnz
        var wnz = normMat[2] * lnx + normMat[5] * lny + normMat[8] * lnz
        val nLen = sqrt(wnx * wnx + wny * wny + wnz * wnz)
        if (nLen > 1e-6f) {
            val inv = 1f / nLen
            wnx *= inv; wny *= inv; wnz *= inv
        } else {
            wnx = 0f; wny = 1f; wnz = 0f
        }
        vert(wx, wy, wz, wnx, wny, wnz, u, v, r, g, b)
    }

    private fun emitTransformedQuad(
        m: FloatArray,
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float
    ) {
        emitTransformedVert(m, x0, y0, z0, nx, ny, nz, u0, v0, r, g, b)
        emitTransformedVert(m, x1, y1, z1, nx, ny, nz, u1, v1, r, g, b)
        emitTransformedVert(m, x2, y2, z2, nx, ny, nz, u2, v2, r, g, b)
        emitTransformedVert(m, x0, y0, z0, nx, ny, nz, u0, v0, r, g, b)
        emitTransformedVert(m, x2, y2, z2, nx, ny, nz, u2, v2, r, g, b)
        emitTransformedVert(m, x3, y3, z3, nx, ny, nz, u3, v3, r, g, b)
    }

    fun addBox(t: BatchTransform, r: Float, g: Float, b: Float, uStart: Float = 0f, uEnd: Float = 1f) {
        val m = t.m
        t.computeNormalMatrix3x3(normMat)
        val h = 0.5f
        // +Z
        emitTransformedQuad(m, -h, -h, h, uStart, 1f, h, -h, h, uEnd, 1f, h, h, h, uEnd, 0f, -h, h, h, uStart, 0f, 0f, 0f, 1f, r, g, b)
        // -Z
        emitTransformedQuad(m, h, -h, -h, uStart, 1f, -h, -h, -h, uEnd, 1f, -h, h, -h, uEnd, 0f, h, h, -h, uStart, 0f, 0f, 0f, -1f, r, g, b)
        // +X
        emitTransformedQuad(m, h, -h, h, uStart, 1f, h, -h, -h, uEnd, 1f, h, h, -h, uEnd, 0f, h, h, h, uStart, 0f, 1f, 0f, 0f, r, g, b)
        // -X
        emitTransformedQuad(m, -h, -h, -h, uStart, 1f, -h, -h, h, uEnd, 1f, -h, h, h, uEnd, 0f, -h, h, -h, uStart, 0f, -1f, 0f, 0f, r, g, b)
        // +Y
        emitTransformedQuad(m, -h, h, -h, uStart, 0f, -h, h, h, uStart, 1f, h, h, h, uEnd, 1f, h, h, -h, uEnd, 0f, 0f, 1f, 0f, r, g, b)
        // -Y
        emitTransformedQuad(m, -h, -h, h, uStart, 0f, -h, -h, -h, uStart, 1f, h, -h, -h, uEnd, 1f, h, -h, h, uEnd, 0f, 0f, -1f, 0f, r, g, b)
    }

    fun addCylinder(t: BatchTransform, segments: Int, r: Float, g: Float, b: Float, uStart: Float = 0f, uEnd: Float = 1f) {
        val m = t.m
        t.computeNormalMatrix3x3(normMat)
        val rad = 0.5f
        val hy = 0.5f
        val uSpan = uEnd - uStart
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / segments) * (2f * PI.toFloat())
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val u0 = uStart + (i.toFloat() / segments) * uSpan
            val u1 = uStart + ((i + 1).toFloat() / segments) * uSpan
            // Side
            emitTransformedVert(m, c0 * rad, -hy, s0 * rad, c0, 0f, s0, u0, 1f, r, g, b)
            emitTransformedVert(m, c1 * rad, -hy, s1 * rad, c1, 0f, s1, u1, 1f, r, g, b)
            emitTransformedVert(m, c1 * rad, hy, s1 * rad, c1, 0f, s1, u1, 0f, r, g, b)
            emitTransformedVert(m, c0 * rad, -hy, s0 * rad, c0, 0f, s0, u0, 1f, r, g, b)
            emitTransformedVert(m, c1 * rad, hy, s1 * rad, c1, 0f, s1, u1, 0f, r, g, b)
            emitTransformedVert(m, c0 * rad, hy, s0 * rad, c0, 0f, s0, u0, 0f, r, g, b)
            // Top
            emitTransformedVert(m, 0f, hy, 0f, 0f, 1f, 0f, uStart + 0.5f * uSpan, 0.5f, r, g, b)
            emitTransformedVert(m, c1 * rad, hy, s1 * rad, 0f, 1f, 0f, uStart + (0.5f + c1 * 0.5f) * uSpan, 0.5f + s1 * 0.5f, r, g, b)
            emitTransformedVert(m, c0 * rad, hy, s0 * rad, 0f, 1f, 0f, uStart + (0.5f + c0 * 0.5f) * uSpan, 0.5f + s0 * 0.5f, r, g, b)
        }
    }

    fun addVerticalQuad(t: BatchTransform, r: Float, g: Float, b: Float, uStart: Float = 0f, uEnd: Float = 1f) {
        val m = t.m
        t.computeNormalMatrix3x3(normMat)
        emitTransformedQuad(m, -0.5f, 0f, 0f, uStart, 1f, 0.5f, 0f, 0f, uEnd, 1f, 0.5f, 1f, 0f, uEnd, 0f, -0.5f, 1f, 0f, uStart, 0f, 0f, 0f, 1f, r, g, b)
    }

    /**
     * Emits an opaque tapered prism spanning local Y = [0..height].
     * When [rTop] <= 0.0001f the prism converges to a sharp pointed tip (1 triangle per segment
     * instead of 2), keeping bare autumn branches and twigs lightweight with zero alpha discard.
     */
    fun addTaperedPrism(
        t: BatchTransform,
        segments: Int,
        rBottom: Float,
        rTop: Float,
        height: Float,
        r0: Float, g0: Float, b0: Float,
        r1: Float, g1: Float, b1: Float,
        uStart: Float = 0f,
        uEnd: Float = 1f
    ) {
        val m = t.m
        t.computeNormalMatrix3x3(normMat)
        val uSpan = uEnd - uStart
        val safeH = if (height > 0.001f) height else 0.001f
        val slope = (rBottom - rTop) / safeH
        val pointed = rTop <= 0.0001f
        val invSegs = 1f / segments
        val twoPi = 2f * PI.toFloat()
        for (i in 0 until segments) {
            val a0 = i * invSegs * twoPi
            val a1 = (i + 1) * invSegs * twoPi
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val u0 = uStart + i * invSegs * uSpan
            val u1 = uStart + (i + 1) * invSegs * uSpan
            val um = (u0 + u1) * 0.5f
            if (pointed) {
                emitTransformedVert(m, c0 * rBottom, 0f, s0 * rBottom, c0, slope, s0, u0, 1f, r0, g0, b0)
                emitTransformedVert(m, c1 * rBottom, 0f, s1 * rBottom, c1, slope, s1, u1, 1f, r0, g0, b0)
                emitTransformedVert(m, 0f, height, 0f, (c0 + c1) * 0.5f, 0.85f, (s0 + s1) * 0.5f, um, 0f, r1, g1, b1)
            } else {
                emitTransformedVert(m, c0 * rBottom, 0f, s0 * rBottom, c0, slope, s0, u0, 1f, r0, g0, b0)
                emitTransformedVert(m, c1 * rBottom, 0f, s1 * rBottom, c1, slope, s1, u1, 1f, r0, g0, b0)
                emitTransformedVert(m, c1 * rTop, height, s1 * rTop, c1, slope, s1, u1, 0f, r1, g1, b1)
                emitTransformedVert(m, c0 * rBottom, 0f, s0 * rBottom, c0, slope, s0, u0, 1f, r0, g0, b0)
                emitTransformedVert(m, c1 * rTop, height, s1 * rTop, c1, slope, s1, u1, 0f, r1, g1, b1)
                emitTransformedVert(m, c0 * rTop, height, s0 * rTop, c0, slope, s0, u0, 0f, r1, g1, b1)
            }
        }
    }

    fun addRawObj(raw8: FloatArray, wx: Float, wy: Float, wz: Float, yawRad: Float, r: Float, g: Float, b: Float) {
        val cy = cos(yawRad)
        val sy = sin(yawRad)
        var i = 0
        while (i + 7 < raw8.size) {
            val lx = raw8[i]; val ly = raw8[i + 1]; val lz = raw8[i + 2]
            val lnx = raw8[i + 3]; val lny = raw8[i + 4]; val lnz = raw8[i + 5]
            val u = raw8[i + 6]; val v = raw8[i + 7]
            val px = wx + lx * cy + lz * sy
            val py = wy + ly
            val pz = wz - lx * sy + lz * cy
            val nx = lnx * cy + lnz * sy
            val ny = lny
            val nz = -lnx * sy + lnz * cy
            vert(px, py, pz, nx, ny, nz, u, v, r, g, b)
            i += 8
        }
    }

    fun toArray(): FloatArray = arr.copyOf(size)
}

internal fun appendIronFenceGeometry(
    acc: ColorVertexAcc,
    t: BatchTransform,
    o: ObstacleSim,
    uRust0: Float, uRust1: Float,
    uFence0: Float, uFence1: Float,
    cylSegments: Int
) {
    val w = o.halfW * 2f
    val d = o.halfD * 2f
    val h = o.height
    if (o.gridX >= 0) {
        val fh = LEVEL1_CONFIG.fenceHeight
        val m = o.fenceMask
        val arm = o.cellHalfLen
        val postSize = if (o.hasCornerTorch) 0.20f else 0.12f
        t.push(); t.translate(0f, fh * 0.5f, 0f); t.scale(postSize, fh, postSize)
        acc.addBox(t, 0.72f, 0.70f, 0.68f, uRust0, uRust1); t.pop()
        if (o.hasCornerTorch) {
            t.push(); t.translate(0f, fh + 0.04f, 0f); t.scale(0.24f, 0.08f, 0.24f)
            acc.addBox(t, 0.64f, 0.58f, 0.54f, uRust0, uRust1); t.pop()
            val standBottom = fh + 0.04f
            val standTop = LEVEL1_CONFIG.fenceTorchMountOffset
            val standH = (standTop - standBottom).coerceAtLeast(0.12f)
            val standW = LEVEL1_CONFIG.fenceTorchStandSize
            t.push(); t.translate(0f, standBottom + standH * 0.5f, 0f); t.scale(standW, standH, standW)
            acc.addCylinder(t, cylSegments, 0.60f, 0.56f, 0.54f, uRust0, uRust1); t.pop()
        }
        if ((m and ObstacleSim.FENCE_N) != 0) appendIronArm(acc, t, 0f, -1f, arm, fh, uRust0, uRust1, uFence0, uFence1)
        if ((m and ObstacleSim.FENCE_S) != 0) appendIronArm(acc, t, 0f, 1f, arm, fh, uRust0, uRust1, uFence0, uFence1)
        if ((m and ObstacleSim.FENCE_W) != 0) appendIronArm(acc, t, -1f, 0f, arm, fh, uRust0, uRust1, uFence0, uFence1)
        if ((m and ObstacleSim.FENCE_E) != 0) appendIronArm(acc, t, 1f, 0f, arm, fh, uRust0, uRust1, uFence0, uFence1)
    } else {
        val horiz = w >= d
        val len = if (horiz) w else d
        val railY1 = h * 0.24f
        val railY2 = h * 0.82f
        val bars = (len / 0.36f).toInt().coerceIn(3, 9)
        if (horiz) {
            t.push(); t.translate(0f, railY1, 0f); t.scale(len, 0.07f, 0.07f); acc.addBox(t, 0.74f, 0.72f, 0.70f, uFence0, uFence1); t.pop()
            t.push(); t.translate(0f, railY2, 0f); t.scale(len, 0.07f, 0.07f); acc.addBox(t, 0.74f, 0.72f, 0.70f, uFence0, uFence1); t.pop()
            for (i in 0 until bars) {
                val tx = if (bars == 1) 0f else -len * 0.45f + (len * 0.90f) * i / (bars - 1)
                t.push(); t.translate(tx, h * 0.5f, 0f); t.scale(0.045f, h, 0.045f); acc.addBox(t, 0.68f, 0.66f, 0.64f, uRust0, uRust1); t.pop()
            }
        } else {
            t.push(); t.translate(0f, railY1, 0f); t.scale(0.07f, 0.07f, len); acc.addBox(t, 0.74f, 0.72f, 0.70f, uFence0, uFence1); t.pop()
            t.push(); t.translate(0f, railY2, 0f); t.scale(0.07f, 0.07f, len); acc.addBox(t, 0.74f, 0.72f, 0.70f, uFence0, uFence1); t.pop()
            for (i in 0 until bars) {
                val tz = if (bars == 1) 0f else -len * 0.45f + (len * 0.90f) * i / (bars - 1)
                t.push(); t.translate(0f, h * 0.5f, tz); t.scale(0.045f, h, 0.045f); acc.addBox(t, 0.68f, 0.66f, 0.64f, uRust0, uRust1); t.pop()
            }
        }
    }
}

private fun appendIronArm(
    acc: ColorVertexAcc,
    t: BatchTransform,
    dx: Float, dz: Float,
    arm: Float, fh: Float,
    uRust0: Float, uRust1: Float,
    uFence0: Float, uFence1: Float
) {
    val cx = dx * arm * 0.5f
    val cz = dz * arm * 0.5f
    val sx = if (dx != 0f) arm else 0.07f
    val sz = if (dz != 0f) arm else 0.07f
    t.push(); t.translate(cx, fh * 0.24f, cz); t.scale(sx, 0.07f, sz); acc.addBox(t, 0.74f, 0.72f, 0.70f, uFence0, uFence1); t.pop()
    t.push(); t.translate(cx, fh * 0.82f, cz); t.scale(sx, 0.07f, sz); acc.addBox(t, 0.74f, 0.72f, 0.70f, uFence0, uFence1); t.pop()
    for (bi in 1..2) {
        val frac = bi.toFloat() / 3f
        t.push(); t.translate(dx * arm * frac, fh * 0.5f, dz * arm * frac); t.scale(0.045f, fh, 0.045f)
        acc.addBox(t, 0.68f, 0.66f, 0.64f, uRust0, uRust1); t.pop()
    }
}

internal fun appendWoodFenceGeometry(
    acc: ColorVertexAcc,
    t: BatchTransform,
    fenceMask: Int,
    cellHalfLen: Float,
    hasCornerTorch: Boolean,
    seedHash: Int,
    uBark0: Float, uBark1: Float,
    uWood0: Float, uWood1: Float,
    uIron0: Float, uIron1: Float,
    cylSegments: Int
) {
    val fh = LEVEL1_CONFIG.fenceHeight
    val postSize = if (hasCornerTorch) 0.20f else 0.15f
    val postTilt = ((seedHash % 5) - 2) * 0.9f
    t.push(); t.translate(0f, fh * 0.5f, 0f); t.rotateZ(postTilt); t.scale(postSize, fh, postSize)
    acc.addCylinder(t, cylSegments, 0.78f, 0.69f, 0.58f, uBark0, uBark1); t.pop()
    if (!hasCornerTorch) {
        t.push(); t.translate(0f, fh + 0.05f, 0f); t.rotateZ(postTilt); t.scale(postSize * 0.66f, 0.11f, postSize * 0.66f)
        acc.addCylinder(t, cylSegments, 0.92f, 0.80f, 0.63f, uWood0, uWood1); t.pop()
        t.push(); t.translate(0f, fh + 0.12f, 0f); t.rotateZ(postTilt); t.scale(postSize * 0.30f, 0.09f, postSize * 0.30f)
        acc.addCylinder(t, cylSegments, 0.96f, 0.84f, 0.66f, uWood0, uWood1); t.pop()
    } else {
        t.push(); t.translate(0f, fh + 0.04f, 0f); t.scale(0.24f, 0.08f, 0.24f)
        acc.addBox(t, 0.58f, 0.54f, 0.50f, uIron0, uIron1); t.pop()
        val standBottom = fh + 0.04f
        val standTop = LEVEL1_CONFIG.fenceTorchMountOffset
        val standH = (standTop - standBottom).coerceAtLeast(0.12f)
        val standW = LEVEL1_CONFIG.fenceTorchStandSize
        t.push(); t.translate(0f, standBottom + standH * 0.5f, 0f); t.scale(standW, standH, standW)
        acc.addCylinder(t, cylSegments, 0.68f, 0.58f, 0.48f, uBark0, uBark1); t.pop()
    }
    if ((fenceMask and ObstacleSim.FENCE_N) != 0) appendWoodPalisadeArm(acc, t, 0f, -1f, cellHalfLen, fh, seedHash + 11, uBark0, uBark1, uWood0, uWood1, cylSegments)
    if ((fenceMask and ObstacleSim.FENCE_S) != 0) appendWoodPalisadeArm(acc, t, 0f, 1f, cellHalfLen, fh, seedHash + 23, uBark0, uBark1, uWood0, uWood1, cylSegments)
    if ((fenceMask and ObstacleSim.FENCE_W) != 0) appendWoodPalisadeArm(acc, t, -1f, 0f, cellHalfLen, fh, seedHash + 37, uBark0, uBark1, uWood0, uWood1, cylSegments)
    if ((fenceMask and ObstacleSim.FENCE_E) != 0) appendWoodPalisadeArm(acc, t, 1f, 0f, cellHalfLen, fh, seedHash + 53, uBark0, uBark1, uWood0, uWood1, cylSegments)
}

private fun appendWoodPalisadeArm(
    acc: ColorVertexAcc,
    t: BatchTransform,
    dx: Float, dz: Float,
    arm: Float, fh: Float,
    armSeed: Int,
    uBark0: Float, uBark1: Float,
    uWood0: Float, uWood1: Float,
    cylSegments: Int
) {
    val cx = dx * arm * 0.5f
    val cz = dz * arm * 0.5f
    val isX = dx != 0f
    val railTilt = (((armSeed * 31) % 7) - 3) * 0.7f
    val railSx = if (isX) arm * 1.04f else 0.072f
    val railSz = if (isX) 0.072f else arm * 1.04f
    t.push()
    t.translate(cx, fh * 0.58f, cz)
    if (isX) t.rotateZ(railTilt) else t.rotateX(railTilt)
    t.scale(railSx, 0.095f, railSz)
    acc.addBox(t, 0.72f, 0.62f, 0.50f, uBark0, uBark1)
    t.pop()

    t.push()
    t.translate(cx, fh * 0.14f, cz)
    t.scale(railSx * 0.98f, 0.068f, railSz * 0.98f)
    acc.addBox(t, 0.64f, 0.55f, 0.45f, uBark0, uBark1)
    t.pop()

    val stakeCount = 4
    for (si in 0 until stakeCount) {
        val sHash = ((armSeed * 131 + si * 977) xor (si * 4099)) and 0x7fffffff
        val tFrac = (si + 0.5f) / stakeCount
        val jitter = ((sHash % 11) - 5) * 0.014f
        val sx = dx * arm * tFrac + (if (isX) jitter else ((sHash % 5) - 2) * 0.008f)
        val sz = dz * arm * tFrac + (if (isX) ((sHash % 5) - 2) * 0.008f else jitter)
        val isBroken = (sHash % 17) == 3 || (sHash % 17) == 11
        val stakeH = if (isBroken) fh * (0.58f + ((sHash % 15) * 0.012f)) else fh * (0.88f + ((sHash % 19) * 0.009f))
        val diam = if (isBroken) 0.095f else (0.095f + ((sHash % 7) * 0.006f))
        val leanA = if (isBroken) (((sHash % 9) - 4) * 3.8f + 5.5f) else (((sHash % 9) - 4) * 1.15f)
        val leanB = (((sHash / 7) % 5) - 2) * 1.0f
        val shade = 0.72f + ((sHash % 13) * 0.018f)
        val pitchL = if (isX) leanB else leanA
        val rollL = if (isX) leanA else leanB

        t.push()
        t.translate(sx, stakeH * 0.5f - 0.03f, sz)
        t.rotateX(pitchL); t.rotateZ(rollL)
        t.scale(diam, stakeH + 0.06f, diam)
        acc.addCylinder(t, cylSegments, shade, shade * 0.89f, shade * 0.76f, uBark0, uBark1)
        t.pop()

        val sinL = sin(leanA * (PI.toFloat() / 180f))
        if (!isBroken) {
            val tipOffX = if (isX) -sinL * stakeH * 0.5f else 0f
            val tipOffZ = if (isX) 0f else sinL * stakeH * 0.5f
            t.push()
            t.translate(sx + tipOffX, stakeH + 0.035f, sz + tipOffZ)
            t.rotateX(pitchL); t.rotateZ(rollL)
            t.scale(diam * 0.72f, 0.095f, diam * 0.72f)
            acc.addCylinder(t, cylSegments, 0.90f, 0.78f, 0.60f, uWood0, uWood1)
            t.pop()

            t.push()
            t.translate(sx + tipOffX * 1.12f, stakeH + 0.105f, sz + tipOffZ * 1.12f)
            t.rotateX(pitchL); t.rotateZ(rollL)
            t.scale(diam * 0.34f, 0.085f, diam * 0.34f)
            acc.addCylinder(t, cylSegments, 0.95f, 0.83f, 0.64f, uWood0, uWood1)
            t.pop()
        } else {
            val tipOffX = if (isX) -sinL * stakeH * 0.48f else 0f
            val tipOffZ = if (isX) 0f else sinL * stakeH * 0.48f
            t.push()
            t.translate(sx + tipOffX, stakeH + 0.01f, sz + tipOffZ)
            t.rotateX(leanB + 12f); t.rotateZ(leanA)
            t.scale(diam * 0.85f, 0.035f, diam * 0.65f)
            acc.addCylinder(t, cylSegments, 0.88f, 0.74f, 0.54f, uWood0, uWood1)
            t.pop()
        }
    }
}

private val BARE_OAK_BOUGH_ANGLES = floatArrayOf(12f, 106f, 196f, 288f)
private val BARE_OAK_BOUGH_PITCH = floatArrayOf(38f, 48f, 42f, 52f)
private val BARE_OAK_BOUGH_LEN = floatArrayOf(1.90f, 1.72f, 2.02f, 1.65f)
private val BARE_OAK_BOUGH_Y = floatArrayOf(2.85f, 3.08f, 2.74f, 3.18f)
private val BARE_SPRUCE_TIER_Y = floatArrayOf(1.38f, 2.22f, 3.05f, 3.85f)
private val BARE_SPRUCE_TIER_LEN = floatArrayOf(1.48f, 1.22f, 0.96f, 0.68f)
private val BARE_SPRUCE_TIER_RAD = floatArrayOf(0.088f, 0.075f, 0.062f, 0.048f)
private val BARE_BUSH_ANGLES = floatArrayOf(0f, 70f, 146f, 218f, 290f)
private val BARE_BUSH_PITCH = floatArrayOf(34f, 44f, 30f, 48f, 38f)
private val BARE_BUSH_LEN = floatArrayOf(0.88f, 0.76f, 0.96f, 0.72f, 0.84f)

/**
 * Emits a low-poly opaque bare autumn tree (~88–92 triangles, zero foliage cards, zero discard)
 * into [acc] using the caller's current [t] transform as the tree base `(x, groundY, z)` with
 * local yaw and uniform scale already applied.
 */
internal fun appendBareTreeGeometry(
    acc: ColorVertexAcc,
    t: BatchTransform,
    species: TreeSpecies,
    baseDLocal: Float
) {
    val baseD = max(baseDLocal, 0.42f)
    // Bark vertical shade gradient: damp dark roots -> weathered mid-trunk -> pale moonlit twigs
    val rRoot = 0.42f; val gRoot = 0.36f; val bRoot = 0.31f
    val rMid = 0.60f; val gMid = 0.52f; val bMid = 0.44f
    val rTop = 0.73f; val gTop = 0.66f; val bTop = 0.58f

    if (species == TreeSpecies.OAK) {
        // 3 short flared root buttresses (3 * 4 = 12 tris)
        for (ri in 0..2) {
            t.push()
            t.rotateY(ri * 120f + 16f)
            t.translate(baseD * 0.24f, -0.06f, 0f)
            t.rotateZ(-46f)
            acc.addTaperedPrism(t, 4, baseD * 0.22f, 0f, 0.76f, rRoot, gRoot, bRoot, rMid * 0.90f, gMid * 0.90f, bMid * 0.90f)
            t.pop()
        }

        // Gnarled lower trunk (5 segs = 10 tris)
        t.push()
        t.translate(0f, -0.10f, 0f)
        t.rotateZ(4f)
        acc.addTaperedPrism(t, 5, baseD * 0.62f, baseD * 0.40f, 2.15f, rRoot, gRoot, bRoot, rMid, gMid, bMid)
        t.pop()

        // Slight bend upper trunk (5 segs = 10 tris)
        t.push()
        t.translate(-0.12f, 1.92f, 0.03f)
        t.rotateZ(-7f)
        t.rotateX(3f)
        acc.addTaperedPrism(t, 5, baseD * 0.41f, baseD * 0.22f, 1.65f, rMid * 0.98f, gMid * 0.98f, bMid * 0.98f, rTop * 0.95f, gTop * 0.95f, bTop * 0.95f)
        t.pop()

        // Central crown spire fork (4 segs pointed = 4 tris)
        t.push()
        t.translate(0.06f, 3.40f, -0.04f)
        t.rotateZ(9f)
        t.rotateX(-6f)
        acc.addTaperedPrism(t, 4, baseD * 0.19f, 0f, 1.40f, rMid, gMid, bMid, rTop, gTop, bTop)
        t.pop()

        // 4 spreading primary boughs (4 * 8 = 32 tris) + 6 pointed secondary forks (6 * 4 = 24 tris)
        for (bi in BARE_OAK_BOUGH_ANGLES.indices) {
            val ang = BARE_OAK_BOUGH_ANGLES[bi]
            val pitch = BARE_OAK_BOUGH_PITCH[bi]
            val len = BARE_OAK_BOUGH_LEN[bi]
            val startY = BARE_OAK_BOUGH_Y[bi]
            t.push()
            t.rotateY(ang)
            t.translate(0.02f, startY, 0f)
            t.rotateZ(-pitch)
            acc.addTaperedPrism(t, 4, baseD * 0.17f, 0.042f, len, rMid * 0.95f, gMid * 0.95f, bMid * 0.95f, rTop, gTop, bTop)

            // Main upward tip fork on every bough
            t.push()
            t.translate(0f, len * 0.68f, 0f)
            t.rotateZ(24f)
            t.rotateX(if (bi % 2 == 0) 18f else -18f)
            acc.addTaperedPrism(t, 4, 0.056f, 0f, 0.95f, rMid, gMid, bMid, rTop, gTop, bTop)
            t.pop()

            // Extra lateral fork on first 2 primary boughs for asymmetric gnarled silhouette
            if (bi < 2) {
                t.push()
                t.translate(0f, len * 0.45f, 0f)
                t.rotateZ(-18f)
                t.rotateX(if (bi == 0) -28f else 28f)
                acc.addTaperedPrism(t, 4, 0.052f, 0f, 0.85f, rMid * 0.96f, gMid * 0.96f, bMid * 0.96f, rTop, gTop, bTop)
                t.pop()
            }
            t.pop()
        }
    } else {
        // Dead / bare autumn spruce: 3 roots (12 tris) + lower trunk (10 tris) + upper spire (5 tris)
        for (ri in 0..2) {
            t.push()
            t.rotateY(ri * 120f + 24f)
            t.translate(baseD * 0.22f, -0.06f, 0f)
            t.rotateZ(-42f)
            acc.addTaperedPrism(t, 4, baseD * 0.19f, 0f, 0.68f, rRoot, gRoot, bRoot, rMid * 0.88f, gMid * 0.88f, bMid * 0.88f)
            t.pop()
        }

        t.push()
        t.translate(0f, -0.10f, 0f)
        acc.addTaperedPrism(t, 5, baseD * 0.56f, baseD * 0.30f, 2.70f, rRoot, gRoot, bRoot, rMid * 0.96f, gMid * 0.96f, bMid * 0.96f)
        t.pop()

        t.push()
        t.translate(0f, 2.50f, 0f)
        acc.addTaperedPrism(t, 5, baseD * 0.31f, 0f, 2.85f, rMid * 0.95f, gMid * 0.95f, bMid * 0.95f, rTop, gTop, bTop)
        t.pop()

        // 4 tiers * 4 bare angled branch stubs (16 * 4 = 64 tris)
        for (tier in BARE_SPRUCE_TIER_Y.indices) {
            val ty = BARE_SPRUCE_TIER_Y[tier]
            val bLenBase = BARE_SPRUCE_TIER_LEN[tier]
            val bRad = BARE_SPRUCE_TIER_RAD[tier]
            val droopPitch = 74f - tier * 5f
            val twist = tier * 42f
            for (bi in 0..3) {
                val len = bLenBase * (if (bi % 2 == 0) 1.04f else 0.86f)
                t.push()
                t.rotateY(twist + bi * 90f + (tier % 2) * 11f)
                t.translate(0f, ty + (bi % 2) * 0.08f, 0f)
                t.rotateZ(-(droopPitch + (bi % 2) * 5f))
                acc.addTaperedPrism(t, 4, bRad, 0f, len, rMid * 0.90f, gMid * 0.90f, bMid * 0.90f, rTop * 0.94f, gTop * 0.94f, bTop * 0.94f)
                t.pop()
            }
        }
    }
}

/**
 * Emits a low-poly opaque bare autumn twig shrub (~31 triangles, zero foliage cards, zero discard)
 * into [acc] using [t] positioned at the shrub ground center `(x, groundY, z)` with yaw applied.
 */
internal fun appendBareBushGeometry(
    acc: ColorVertexAcc,
    t: BatchTransform,
    scale: Float,
    variant: Int
) {
    val v = variant.mod(3)
    val rBase = 0.38f; val gBase = 0.31f; val bBase = 0.24f
    val rTip = 0.62f; val gTip = 0.51f; val bTip = 0.39f
    val heightBias = 0.92f + v * 0.08f

    t.push()
    t.scale(scale, scale, scale)

    // Small dark root mound (5 segs pointed = 5 tris)
    t.push()
    t.translate(0f, -0.02f, 0f)
    acc.addTaperedPrism(t, 5, 0.26f, 0f, 0.16f, rBase * 0.85f, gBase * 0.85f, bBase * 0.85f, rBase, gBase, bBase)
    t.pop()

    // 5 radiating dead twigs (5 * 4 = 20 tris)
    for (i in BARE_BUSH_ANGLES.indices) {
        val ang = BARE_BUSH_ANGLES[i] + v * 23f
        val pitch = BARE_BUSH_PITCH[(i + v) % BARE_BUSH_PITCH.size]
        val len = BARE_BUSH_LEN[(i + v) % BARE_BUSH_LEN.size] * heightBias
        t.push()
        t.rotateY(ang)
        t.translate(0.05f, 0.02f, 0f)
        t.rotateZ(-pitch)
        acc.addTaperedPrism(t, 4, 0.048f, 0f, len, rBase, gBase, bBase, rTip, gTip, bTip)
        t.pop()
    }

    // 2 inner upright crossed bramble twigs (2 * 3 = 6 tris)
    for (i in 0..1) {
        t.push()
        t.rotateY(35f + i * 165f + v * 41f)
        t.translate(0.02f, 0.03f, 0f)
        t.rotateZ(-(14f + i * 8f))
        acc.addTaperedPrism(t, 3, 0.040f, 0f, (0.76f + i * 0.14f) * heightBias, rBase * 0.94f, gBase * 0.94f, bBase * 0.94f, rTip * 1.04f, gTip * 1.04f, bTip * 1.04f)
        t.pop()
    }

    t.pop()
}
