package com.example.gl

import android.opengl.GLES20
import com.example.model.WeaponKind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Allocation-free 3D world-space weapon motion-blur ribbon and piercing thrust wake.
 * Driven directly by the animated weapon's exact world-space (base, tip) blade anchors
 * sampled from [HeroRenderer], so slash arcs always match the rendered blade trajectory,
 * tilt, lunging motion, and combo variations without clipping below the floor.
 */
class WeaponTrailRenderer {

    private class TrailSlot {
        var count = 0
        var swingId = -1
        var weaponKind = WeaponKind.SWORD
        var isHeavy = false
        var isSpin = false
        var strength = 1f

        val bx = FloatArray(MAX_RAW)
        val by = FloatArray(MAX_RAW)
        val bz = FloatArray(MAX_RAW)
        val tx = FloatArray(MAX_RAW)
        val ty = FloatArray(MAX_RAW)
        val tz = FloatArray(MAX_RAW)
        val age = FloatArray(MAX_RAW)
        val maxAge = FloatArray(MAX_RAW)

        fun clear() {
            count = 0
            swingId = -1
        }

        fun advance(dt: Float) {
            if (count == 0) return
            var drop = 0
            for (i in 0 until count) {
                age[i] += dt
                if (i == drop && age[i] >= maxAge[i]) {
                    drop++
                }
            }
            if (drop > 0) {
                val rem = count - drop
                if (rem <= 0) {
                    count = 0
                } else {
                    System.arraycopy(bx, drop, bx, 0, rem)
                    System.arraycopy(by, drop, by, 0, rem)
                    System.arraycopy(bz, drop, bz, 0, rem)
                    System.arraycopy(tx, drop, tx, 0, rem)
                    System.arraycopy(ty, drop, ty, 0, rem)
                    System.arraycopy(tz, drop, tz, 0, rem)
                    System.arraycopy(age, drop, age, 0, rem)
                    System.arraycopy(maxAge, drop, maxAge, 0, rem)
                    count = rem
                }
            }
        }

        fun pushSample(
            nbx: Float, nby: Float, nbz: Float,
            ntx: Float, nty: Float, ntz: Float,
            life: Float
        ) {
            if (count > 0) {
                val last = count - 1
                val dx = ntx - tx[last]
                val dy = nty - ty[last]
                val dz = ntz - tz[last]
                if (dx * dx + dy * dy + dz * dz < 0.0004f) {
                    age[last] = 0f
                    maxAge[last] = life
                    return
                }
            }
            if (count >= MAX_RAW) {
                val rem = MAX_RAW - 1
                System.arraycopy(bx, 1, bx, 0, rem)
                System.arraycopy(by, 1, by, 0, rem)
                System.arraycopy(bz, 1, bz, 0, rem)
                System.arraycopy(tx, 1, tx, 0, rem)
                System.arraycopy(ty, 1, ty, 0, rem)
                System.arraycopy(tz, 1, tz, 0, rem)
                System.arraycopy(age, 1, age, 0, rem)
                System.arraycopy(maxAge, 1, maxAge, 0, rem)
                count = rem
            }
            val i = count++
            bx[i] = nbx; by[i] = nby; bz[i] = nbz
            tx[i] = ntx; ty[i] = nty; tz[i] = ntz
            age[i] = 0f
            maxAge[i] = life
        }
    }

    // Two slots allow rapid combo hits to fade the prior arc smoothly while starting a fresh one
    private val slots = arrayOf(TrailSlot(), TrailSlot())
    private var activeSlotIdx = 0

    // Piercing thrust streak (crossed horizontal + vertical tapered needle along the animated blade)
    private var thrustActive = false
    private var thrustAge = 0f
    private var thrustMaxAge = 0.11f
    private var thrustBx = 0f; private var thrustBy = 0f; private var thrustBz = 0f
    private var thrustTx = 0f; private var thrustTy = 0f; private var thrustTz = 0f
    private var thrustStrength = 1f

    private var lastGenId = -1L
    private var lastHeroX = 0f
    private var lastHeroZ = 0f
    private var heroPosValid = false

    private val scratch = FloatArray(MAX_VERTS * FLOATS_PER_VERT)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(MAX_VERTS * FLOATS_PER_VERT * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    private val vboId: Int

    init {
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        vboId = ids[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            MAX_VERTS * FLOATS_PER_VERT * 4,
            null,
            GLES20.GL_DYNAMIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    fun clear() {
        slots[0].clear()
        slots[1].clear()
        thrustActive = false
        heroPosValid = false
    }

    fun update(
        pose: HeroPose,
        heroRenderer: HeroRenderer,
        heroX: Float,
        heroZ: Float,
        dtRaw: Float,
        generationId: Long
    ) {
        val dt = dtRaw.coerceIn(0f, 0.05f)
        if (generationId != lastGenId) {
            clear()
            lastGenId = generationId
        }
        if (heroPosValid) {
            val hdx = heroX - lastHeroX
            val hdz = heroZ - lastHeroZ
            if (hdx * hdx + hdz * hdz > 2.25f) {
                clear()
            }
        }
        lastHeroX = heroX
        lastHeroZ = heroZ
        heroPosValid = true

        slots[0].advance(dt)
        slots[1].advance(dt)

        if (thrustActive) {
            thrustAge += dt
            if (thrustAge >= thrustMaxAge) {
                thrustActive = false
            }
        }

        if (!pose.swingActive || !heroRenderer.hasWeaponTrailSample) return

        val nbx = heroRenderer.trailBaseX
        val nby = heroRenderer.trailBaseY.coerceAtLeast(MIN_Y)
        val nbz = heroRenderer.trailBaseZ
        val ntx = heroRenderer.trailTipX
        val nty = heroRenderer.trailTipY.coerceAtLeast(MIN_Y)
        val ntz = heroRenderer.trailTipZ
        val kind = heroRenderer.trailWeaponKind

        if (pose.swingIsThrust) {
            thrustBx = nbx; thrustBy = nby; thrustBz = nbz
            thrustTx = ntx; thrustTy = nty; thrustTz = ntz
            thrustStrength = pose.swingStrength
            thrustAge = 0f
            thrustMaxAge = 0.095f
            thrustActive = true
            return
        }

        var slot = slots[activeSlotIdx]
        if (slot.count > 0 && (slot.swingId != pose.swingId || slot.weaponKind != kind)) {
            activeSlotIdx = 1 - activeSlotIdx
            slot = slots[activeSlotIdx]
            slot.clear()
        }
        slot.swingId = pose.swingId
        slot.weaponKind = kind
        slot.isHeavy = pose.swingIsHeavy
        slot.isSpin = pose.swingIsSpin
        slot.strength = pose.swingStrength
        slot.pushSample(nbx, nby, nbz, ntx, nty, ntz, trailLifetime(kind, pose.swingIsHeavy, pose.swingIsSpin))
    }

    var lastDrawCalls: Int = 0
        private set
    var lastTriangles: Int = 0
        private set

    /** Standard alpha-blended steel/air smear pass (and piercing thrust wake). */
    fun draw(unlit: UnlitProgram, vpMatrix: FloatArray, textures: TextureAtlas) {
        lastDrawCalls = 0
        lastTriangles = 0
        for (i in slots.indices) {
            val slot = slots[i]
            if (slot.count < 2) continue
            val style = baseStyle(slot.weaponKind, slot.isHeavy, slot.isSpin, slot.strength)
            emitRibbon(unlit, vpMatrix, textures.weaponTrail, slot, innerLerp = 0f, r = style[0], g = style[1], b = style[2], a = style[3])
        }
        if (thrustActive) {
            val frac = (1f - thrustAge / thrustMaxAge).coerceIn(0f, 1f)
            emitThrustWake(unlit, vpMatrix, textures.thrustStreak, frac * frac * 0.56f * thrustStrength)
        }
    }

    /** Subtle additive razor-edge glint pass for bladed weapons only (no glow on blunt mace). */
    fun drawGlint(unlit: UnlitProgram, vpMatrix: FloatArray, textures: TextureAtlas) {
        lastDrawCalls = 0
        lastTriangles = 0
        for (i in slots.indices) {
            val slot = slots[i]
            if (slot.count < 2 || slot.weaponKind == WeaponKind.MACE) continue
            val alpha = (if (slot.isHeavy) 0.22f else 0.16f) * slot.strength
            emitRibbon(
                unlit, vpMatrix, textures.weaponTrail, slot,
                innerLerp = 0.70f,
                r = 0.94f, g = 0.96f, b = 1.0f, a = alpha
            )
        }
    }

    private fun emitRibbon(
        unlit: UnlitProgram,
        vpMatrix: FloatArray,
        texId: Int,
        slot: TrailSlot,
        innerLerp: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        val n = slot.count
        var cursor = 0
        var vertCount = 0

        for (i in 0 until n - 1) {
            val i0 = (i - 1).coerceAtLeast(0)
            val i1 = i
            val i2 = i + 1
            val i3 = (i + 2).coerceAtMost(n - 1)
            val steps = if (i == n - 2) SUBDIV else SUBDIV - 1
            for (s in 0..steps) {
                if (vertCount + 2 > MAX_VERTS) break
                val t = s.toFloat() / SUBDIV
                val rbx = catmullRom(slot.bx[i0], slot.bx[i1], slot.bx[i2], slot.bx[i3], t)
                val rby = catmullRom(slot.by[i0], slot.by[i1], slot.by[i2], slot.by[i3], t).coerceAtLeast(MIN_Y)
                val rbz = catmullRom(slot.bz[i0], slot.bz[i1], slot.bz[i2], slot.bz[i3], t)
                val rtx = catmullRom(slot.tx[i0], slot.tx[i1], slot.tx[i2], slot.tx[i3], t)
                val rty = catmullRom(slot.ty[i0], slot.ty[i1], slot.ty[i2], slot.ty[i3], t).coerceAtLeast(MIN_Y)
                val rtz = catmullRom(slot.tz[i0], slot.tz[i1], slot.tz[i2], slot.tz[i3], t)

                val ix = rbx + (rtx - rbx) * innerLerp
                val iy = rby + (rty - rby) * innerLerp
                val iz = rbz + (rtz - rbz) * innerLerp

                val life1 = (1f - slot.age[i1] / slot.maxAge[i1]).coerceIn(0f, 1f)
                val life2 = (1f - slot.age[i2] / slot.maxAge[i2]).coerceIn(0f, 1f)
                val u = (life1 + (life2 - life1) * t).coerceIn(0f, 1f)

                scratch[cursor++] = ix
                scratch[cursor++] = iy
                scratch[cursor++] = iz
                scratch[cursor++] = u
                scratch[cursor++] = 0f

                scratch[cursor++] = rtx
                scratch[cursor++] = rty
                scratch[cursor++] = rtz
                scratch[cursor++] = u
                scratch[cursor++] = 1f
                vertCount += 2
            }
        }
        if (vertCount < 4) return

        uploadAndDraw(unlit, vpMatrix, texId, GLES20.GL_TRIANGLE_STRIP, cursor, vertCount, r, g, b, a)
    }

    private fun emitThrustWake(
        unlit: UnlitProgram,
        vpMatrix: FloatArray,
        texId: Int,
        alpha: Float
    ) {
        if (alpha <= 0.01f) return
        val dx = thrustTx - thrustBx
        val dy = thrustTy - thrustBy
        val dz = thrustTz - thrustBz
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 0.05f) return
        val inv = 1f / len
        val fx = dx * inv; val fy = dy * inv; val fz = dz * inv

        // Build orthonormal cross basis around the exact 3D thrust axis
        val upX = if (abs(fy) > 0.9f) 1f else 0f
        val upY = if (abs(fy) > 0.9f) 0f else 1f
        val upZ = 0f
        var rx = fy * upZ - fz * upY
        var ry = fz * upX - fx * upZ
        var rz = fx * upY - fy * upX
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.0001f)
        rx /= rLen; ry /= rLen; rz /= rLen
        val ux = ry * fz - rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy - ry * fx

        val tailX = thrustBx - fx * 0.52f
        val tailY = (thrustBy - fy * 0.52f).coerceAtLeast(MIN_Y)
        val tailZ = thrustBz - fz * 0.52f
        val headX = thrustTx + fx * 0.14f
        val headY = (thrustTy + fy * 0.14f).coerceAtLeast(MIN_Y)
        val headZ = thrustTz + fz * 0.14f
        val hw = 0.14f

        var c = 0
        fun putV(x: Float, y: Float, z: Float, u: Float, v: Float) {
            scratch[c++] = x; scratch[c++] = y; scratch[c++] = z
            scratch[c++] = u; scratch[c++] = v
        }
        fun putQuad(ax: Float, ay: Float, az: Float) {
            val ox = ax * hw; val oy = ay * hw; val oz = az * hw
            putV(tailX - ox, (tailY - oy).coerceAtLeast(MIN_Y), tailZ - oz, 0f, 0f)
            putV(tailX + ox, (tailY + oy).coerceAtLeast(MIN_Y), tailZ + oz, 1f, 0f)
            putV(headX + ox, (headY + oy).coerceAtLeast(MIN_Y), headZ + oz, 1f, 1f)
            putV(tailX - ox, (tailY - oy).coerceAtLeast(MIN_Y), tailZ - oz, 0f, 0f)
            putV(headX + ox, (headY + oy).coerceAtLeast(MIN_Y), headZ + oz, 1f, 1f)
            putV(headX - ox, (headY - oy).coerceAtLeast(MIN_Y), headZ - oz, 0f, 1f)
        }
        putQuad(rx, ry, rz)
        putQuad(ux, uy, uz)

        uploadAndDraw(unlit, vpMatrix, texId, GLES20.GL_TRIANGLES, c, 12, 0.88f, 0.90f, 0.94f, alpha)
    }

    private fun uploadAndDraw(
        unlit: UnlitProgram,
        vpMatrix: FloatArray,
        texId: Int,
        mode: Int,
        floatCount: Int,
        vertexCount: Int,
        r: Float, g: Float, b: Float, a: Float
    ) {
        vertexBuffer.position(0)
        vertexBuffer.put(scratch, 0, floatCount)
        vertexBuffer.position(0)

        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, vpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, r, g, b, a.coerceIn(0f, 0.85f))
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferSubData(GLES20.GL_ARRAY_BUFFER, 0, floatCount * 4, vertexBuffer)
        GLES20.glEnableVertexAttribArray(unlit.aPos)
        GLES20.glVertexAttribPointer(unlit.aPos, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glEnableVertexAttribArray(unlit.aUv)
        GLES20.glVertexAttribPointer(unlit.aUv, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, 12)
        GLES20.glDrawArrays(mode, 0, vertexCount)
        lastDrawCalls++
        lastTriangles += if (mode == GLES20.GL_TRIANGLE_STRIP) (vertexCount - 2).coerceAtLeast(0) else vertexCount / 3
    }

    private fun trailLifetime(kind: WeaponKind, isHeavy: Boolean, isSpin: Boolean): Float = when (kind) {
        WeaponKind.SWORD -> if (isSpin) 0.19f else if (isHeavy) 0.155f else 0.135f
        WeaponKind.SABER -> if (isSpin) 0.185f else 0.125f
        WeaponKind.AXE -> if (isSpin) 0.21f else if (isHeavy) 0.185f else 0.165f
        WeaponKind.MACE -> if (isSpin) 0.17f else if (isHeavy) 0.14f else 0.125f
        WeaponKind.HALBERD -> if (isSpin) 0.21f else if (isHeavy) 0.185f else 0.165f
    }

    private fun baseStyle(kind: WeaponKind, isHeavy: Boolean, isSpin: Boolean, strength: Float): FloatArray {
        val out = styleScratch
        val boost = if (isHeavy || isSpin) 1.14f else 1.0f
        when (kind) {
            WeaponKind.SWORD -> { out[0] = 0.86f; out[1] = 0.89f; out[2] = 0.94f; out[3] = 0.54f }
            WeaponKind.SABER -> { out[0] = 0.90f; out[1] = 0.92f; out[2] = 0.96f; out[3] = 0.56f }
            WeaponKind.AXE -> { out[0] = 0.76f; out[1] = 0.79f; out[2] = 0.84f; out[3] = 0.50f }
            // Blunt smoky ash-grey displaced-air wake (never a sharp glowing blade slice)
            WeaponKind.MACE -> { out[0] = 0.66f; out[1] = 0.64f; out[2] = 0.62f; out[3] = 0.34f }
            WeaponKind.HALBERD -> { out[0] = 0.82f; out[1] = 0.85f; out[2] = 0.90f; out[3] = 0.48f }
        }
        out[3] = (out[3] * boost * strength).coerceIn(0.18f, 0.70f)
        return out
    }

    private val styleScratch = FloatArray(4)

    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
    }

    private companion object {
        const val MAX_RAW = 24
        const val SUBDIV = 5
        const val MAX_VERTS = ((MAX_RAW - 1) * SUBDIV + 1) * 2
        const val FLOATS_PER_VERT = 5
        const val STRIDE_BYTES = FLOATS_PER_VERT * 4
        const val MIN_Y = 0.04f
    }
}
