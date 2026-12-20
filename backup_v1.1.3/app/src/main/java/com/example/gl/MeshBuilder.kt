package com.example.gl

import android.opengl.GLES20
import com.example.game.DungeonFloor
import com.example.game.TILE_CARPET
import com.example.game.TILE_FLOOR
import com.example.game.TILE_PILLAR
import com.example.game.TILE_STAIRS
import com.example.game.TILE_WALL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interleaved vertex buffer: pos(3), normal(3), uv(2) = 8 floats = 32 bytes.
 */
class GlMesh(data: FloatArray) {
    val vertexCount: Int = data.size / 8
    val vboId: Int

    init {
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        vboId = ids[0]
        if (vertexCount > 0) {
            val buf = ByteBuffer.allocateDirect(data.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(data)
            buf.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, buf, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }
    }

    fun drawLit(prog: LitProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glEnableVertexAttribArray(prog.aNormal)
        GLES20.glVertexAttribPointer(prog.aNormal, 3, GLES20.GL_FLOAT, false, 32, 12)
        GLES20.glEnableVertexAttribArray(prog.aUv)
        GLES20.glVertexAttribPointer(prog.aUv, 2, GLES20.GL_FLOAT, false, 32, 24)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun drawUnlit(prog: UnlitProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glEnableVertexAttribArray(prog.aUv)
        GLES20.glVertexAttribPointer(prog.aUv, 2, GLES20.GL_FLOAT, false, 32, 24)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun drawShadow(prog: ShadowProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun dispose() {
        if (vboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
        }
    }
}

class DungeonMeshSet(
    val floorMesh: GlMesh,
    val carpetMesh: GlMesh,
    val wallMesh: GlMesh,
    val capMesh: GlMesh,
    val stairsMesh: GlMesh
) {
    fun dispose() {
        floorMesh.dispose()
        carpetMesh.dispose()
        wallMesh.dispose()
        capMesh.dispose()
        stairsMesh.dispose()
    }
}

internal class VertexAcc(initialFloats: Int = 2048) {
    private var arr = FloatArray(initialFloats)
    private var size = 0

    private fun ensure(extra: Int) {
        if (size + extra > arr.size) {
            arr = arr.copyOf((arr.size * 2).coerceAtLeast(size + extra))
        }
    }

    fun vert(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float) {
        ensure(8)
        arr[size++] = x; arr[size++] = y; arr[size++] = z
        arr[size++] = nx; arr[size++] = ny; arr[size++] = nz
        arr[size++] = u; arr[size++] = v
    }

    fun quad(
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        nx: Float, ny: Float, nz: Float
    ) {
        vert(x0, y0, z0, nx, ny, nz, u0, v0)
        vert(x1, y1, z1, nx, ny, nz, u1, v1)
        vert(x2, y2, z2, nx, ny, nz, u2, v2)
        vert(x0, y0, z0, nx, ny, nz, u0, v0)
        vert(x2, y2, z2, nx, ny, nz, u2, v2)
        vert(x3, y3, z3, nx, ny, nz, u3, v3)
    }

    fun toArray(): FloatArray = arr.copyOf(size)
}

object MeshBuilder {
    fun buildDungeon(floor: DungeonFloor): DungeonMeshSet {
        val floors = VertexAcc(8192)
        val carpets = VertexAcc(2048)
        val walls = VertexAcc(16384)
        val caps = VertexAcc(4096)
        val stairs = VertexAcc(128)

        val uvScale = 0.5f // 2 tiles per texture repeat for crisp flagstone density
        for (tz in 0 until floor.height) {
            for (tx in 0 until floor.width) {
                val t = floor.tileAt(tx, tz)
                val x0 = tx.toFloat()
                val z0 = tz.toFloat()
                val x1 = x0 + 1f
                val z1 = z0 + 1f

                when (t) {
                    TILE_FLOOR -> {
                        floors.quad(
                            x0, 0f, z0, x0 * uvScale, z0 * uvScale,
                            x0, 0f, z1, x0 * uvScale, z1 * uvScale,
                            x1, 0f, z1, x1 * uvScale, z1 * uvScale,
                            x1, 0f, z0, x1 * uvScale, z0 * uvScale,
                            0f, 1f, 0f
                        )
                    }
                    TILE_CARPET -> {
                        carpets.quad(
                            x0, 0.008f, z0, x0 * 0.5f, z0 * 0.5f,
                            x0, 0.008f, z1, x0 * 0.5f, z1 * 0.5f,
                            x1, 0.008f, z1, x1 * 0.5f, z1 * 0.5f,
                            x1, 0.008f, z0, x1 * 0.5f, z0 * 0.5f,
                            0f, 1f, 0f
                        )
                    }
                    TILE_STAIRS -> {
                        stairs.quad(
                            x0, 0.012f, z0, 0f, 0f,
                            x0, 0.012f, z1, 0f, 1f,
                            x1, 0.012f, z1, 1f, 1f,
                            x1, 0.012f, z0, 1f, 0f,
                            0f, 1f, 0f
                        )
                    }
                    TILE_WALL -> {
                        val cutaway = floor.isCutawayWall(tx, tz)
                        val h = if (cutaway) 0.52f else 2.25f
                        addBoxFaces(walls, caps, x0, 0f, z0, x1, h, z1, floor, tx, tz, cullHidden = true)
                    }
                    TILE_PILLAR -> {
                        // Draw floor beneath pillar, then a sturdy inset stone column
                        floors.quad(
                            x0, 0f, z0, x0 * uvScale, z0 * uvScale,
                            x0, 0f, z1, x0 * uvScale, z1 * uvScale,
                            x1, 0f, z1, x1 * uvScale, z1 * uvScale,
                            x1, 0f, z0, x1 * uvScale, z0 * uvScale,
                            0f, 1f, 0f
                        )
                        val pad = 0.18f
                        addBoxFaces(walls, caps, x0 + pad, 0f, z0 + pad, x1 - pad, 1.55f, z1 - pad, floor, tx, tz, cullHidden = false)
                    }
                }
            }
        }

        return DungeonMeshSet(
            floorMesh = GlMesh(floors.toArray()),
            carpetMesh = GlMesh(carpets.toArray()),
            wallMesh = GlMesh(walls.toArray()),
            capMesh = GlMesh(caps.toArray()),
            stairsMesh = GlMesh(stairs.toArray())
        )
    }

    private fun addBoxFaces(
        sides: VertexAcc,
        caps: VertexAcc,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        floor: DungeonFloor,
        tx: Int, tz: Int,
        cullHidden: Boolean
    ) {
        val uvScale = 0.5f
        val vBot = (y1 - y0) * uvScale
        val uX0 = x0 * uvScale
        val uX1 = x1 * uvScale
        val uZ0 = z0 * uvScale
        val uZ1 = z1 * uvScale
        // Top cap (continuous world-space UVs so adjacent wall caps flow seamlessly)
        caps.quad(
            x0, y1, z0, uX0, uZ0,
            x0, y1, z1, uX0, uZ1,
            x1, y1, z1, uX1, uZ1,
            x1, y1, z0, uX1, uZ0,
            0f, 1f, 0f
        )
        // +Z face (facing toward camera)
        if (!cullHidden || floor.tileAt(tx, tz + 1) != TILE_WALL || floor.isCutawayWall(tx, tz + 1) != floor.isCutawayWall(tx, tz)) {
            sides.quad(
                x0, y0, z1, uX0, vBot,
                x1, y0, z1, uX1, vBot,
                x1, y1, z1, uX1, 0f,
                x0, y1, z1, uX0, 0f,
                0f, 0f, 1f
            )
        }
        // -Z face
        if (!cullHidden || floor.tileAt(tx, tz - 1) != TILE_WALL || floor.isCutawayWall(tx, tz - 1) != floor.isCutawayWall(tx, tz)) {
            sides.quad(
                x1, y0, z0, uX1, vBot,
                x0, y0, z0, uX0, vBot,
                x0, y1, z0, uX0, 0f,
                x1, y1, z0, uX1, 0f,
                0f, 0f, -1f
            )
        }
        // +X face (facing toward camera)
        if (!cullHidden || floor.tileAt(tx + 1, tz) != TILE_WALL || floor.isCutawayWall(tx + 1, tz) != floor.isCutawayWall(tx, tz)) {
            sides.quad(
                x1, y0, z1, uZ1, vBot,
                x1, y0, z0, uZ0, vBot,
                x1, y1, z0, uZ0, 0f,
                x1, y1, z1, uZ1, 0f,
                1f, 0f, 0f
            )
        }
        // -X face
        if (!cullHidden || floor.tileAt(tx - 1, tz) != TILE_WALL || floor.isCutawayWall(tx - 1, tz) != floor.isCutawayWall(tx, tz)) {
            sides.quad(
                x0, y0, z0, uZ0, vBot,
                x0, y0, z1, uZ1, vBot,
                x0, y1, z1, uZ1, 0f,
                x0, y1, z0, uZ0, 0f,
                -1f, 0f, 0f
            )
        }
    }

    fun buildUnitCube(): GlMesh {
        val acc = VertexAcc(36 * 8)
        val h = 0.5f
        // +Z
        acc.quad(-h, -h, h, 0f, 1f, h, -h, h, 1f, 1f, h, h, h, 1f, 0f, -h, h, h, 0f, 0f, 0f, 0f, 1f)
        // -Z
        acc.quad(h, -h, -h, 0f, 1f, -h, -h, -h, 1f, 1f, -h, h, -h, 1f, 0f, h, h, -h, 0f, 0f, 0f, 0f, -1f)
        // +X
        acc.quad(h, -h, h, 0f, 1f, h, -h, -h, 1f, 1f, h, h, -h, 1f, 0f, h, h, h, 0f, 0f, 1f, 0f, 0f)
        // -X
        acc.quad(-h, -h, -h, 0f, 1f, -h, -h, h, 1f, 1f, -h, h, h, 1f, 0f, -h, h, -h, 0f, 0f, -1f, 0f, 0f)
        // +Y
        acc.quad(-h, h, -h, 0f, 0f, -h, h, h, 0f, 1f, h, h, h, 1f, 1f, h, h, -h, 1f, 0f, 0f, 1f, 0f)
        // -Y
        acc.quad(-h, -h, h, 0f, 0f, -h, -h, -h, 0f, 1f, h, -h, -h, 1f, 1f, h, -h, h, 1f, 0f, 0f, -1f, 0f)
        return GlMesh(acc.toArray())
    }

    fun buildCylinder(segments: Int = 10): GlMesh {
        val acc = VertexAcc(segments * 12 * 8)
        val r = 0.5f
        val hy = 0.5f
        for (i in 0 until segments) {
            val a0 = (i.toFloat() / segments) * (2f * PI.toFloat())
            val a1 = ((i + 1).toFloat() / segments) * (2f * PI.toFloat())
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val u0 = i.toFloat() / segments
            val u1 = (i + 1).toFloat() / segments
            // Side
            acc.vert(c0 * r, -hy, s0 * r, c0, 0f, s0, u0, 1f)
            acc.vert(c1 * r, -hy, s1 * r, c1, 0f, s1, u1, 1f)
            acc.vert(c1 * r, hy, s1 * r, c1, 0f, s1, u1, 0f)
            acc.vert(c0 * r, -hy, s0 * r, c0, 0f, s0, u0, 1f)
            acc.vert(c1 * r, hy, s1 * r, c1, 0f, s1, u1, 0f)
            acc.vert(c0 * r, hy, s0 * r, c0, 0f, s0, u0, 0f)
            // Top
            acc.vert(0f, hy, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
            acc.vert(c1 * r, hy, s1 * r, 0f, 1f, 0f, 0.5f + c1 * 0.5f, 0.5f + s1 * 0.5f)
            acc.vert(c0 * r, hy, s0 * r, 0f, 1f, 0f, 0.5f + c0 * 0.5f, 0.5f + s0 * 0.5f)
        }
        return GlMesh(acc.toArray())
    }

    fun buildGroundQuad(): GlMesh {
        val acc = VertexAcc(6 * 8)
        acc.quad(
            -0.5f, 0f, -0.5f, 0f, 0f,
            -0.5f, 0f, 0.5f, 0f, 1f,
            0.5f, 0f, 0.5f, 1f, 1f,
            0.5f, 0f, -0.5f, 1f, 0f,
            0f, 1f, 0f
        )
        return GlMesh(acc.toArray())
    }

    fun buildVerticalQuad(): GlMesh {
        val acc = VertexAcc(6 * 8)
        acc.quad(
            -0.5f, 0f, 0f, 0f, 1f,
            0.5f, 0f, 0f, 1f, 1f,
            0.5f, 1f, 0f, 1f, 0f,
            -0.5f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f
        )
        return GlMesh(acc.toArray())
    }

    fun buildSlashArc(segments: Int = 18, innerR: Float = 0.45f, outerR: Float = 1.0f, spanDeg: Float = 135f): GlMesh {
        val acc = VertexAcc(segments * 6 * 8)
        val span = spanDeg * (PI.toFloat() / 180f)
        val start = -span * 0.5f
        for (i in 0 until segments) {
            val t0 = i.toFloat() / segments
            val t1 = (i + 1).toFloat() / segments
            val a0 = start + span * t0
            val a1 = start + span * t1
            // Facing +Z when angle = 0 (matches sin(yaw), cos(yaw))
            val sx0 = sin(a0); val cz0 = cos(a0)
            val sx1 = sin(a1); val cz1 = cos(a1)
            val taper0 = if (spanDeg >= 359f) 1f else sin(t0 * PI).toFloat().coerceAtLeast(0.15f)
            val taper1 = if (spanDeg >= 359f) 1f else sin(t1 * PI).toFloat().coerceAtLeast(0.15f)
            val in0 = outerR - (outerR - innerR) * taper0
            val in1 = outerR - (outerR - innerR) * taper1
            acc.vert(sx0 * in0, 0f, cz0 * in0, 0f, 1f, 0f, t0, 0f)
            acc.vert(sx0 * outerR, 0f, cz0 * outerR, 0f, 1f, 0f, t0, 1f)
            acc.vert(sx1 * outerR, 0f, cz1 * outerR, 0f, 1f, 0f, t1, 1f)
            acc.vert(sx0 * in0, 0f, cz0 * in0, 0f, 1f, 0f, t0, 0f)
            acc.vert(sx1 * outerR, 0f, cz1 * outerR, 0f, 1f, 0f, t1, 1f)
            acc.vert(sx1 * in1, 0f, cz1 * in1, 0f, 1f, 0f, t1, 0f)
        }
        return GlMesh(acc.toArray())
    }

    /** Filled horizontal ground fan facing +Z, radius 1.0, total angle spanDeg (centered on +Z). */
    fun buildSectorFan(segments: Int = 18, spanDeg: Float = 110f): GlMesh {
        val acc = VertexAcc(segments * 3 * 8)
        val span = spanDeg * (PI.toFloat() / 180f)
        val start = -span * 0.5f
        for (i in 0 until segments) {
            val t0 = i.toFloat() / segments
            val t1 = (i + 1).toFloat() / segments
            val a0 = start + span * t0
            val a1 = start + span * t1
            acc.vert(0f, 0f, 0f, 0f, 1f, 0f, 0.5f, 0f)
            acc.vert(sin(a0), 0f, cos(a0), 0f, 1f, 0f, t0, 1f)
            acc.vert(sin(a1), 0f, cos(a1), 0f, 1f, 0f, t1, 1f)
        }
        return GlMesh(acc.toArray())
    }

    /** Crisp outer arc + side edge outline for a ground attack cone facing +Z. */
    fun buildSectorOutline(segments: Int = 18, spanDeg: Float = 110f, rimWidth: Float = 0.06f): GlMesh {
        val acc = VertexAcc((segments + 2) * 6 * 8)
        val span = spanDeg * (PI.toFloat() / 180f)
        val start = -span * 0.5f
        val innerR = (1f - rimWidth).coerceAtLeast(0.75f)
        for (i in 0 until segments) {
            val a0 = start + span * (i.toFloat() / segments)
            val a1 = start + span * ((i + 1).toFloat() / segments)
            val x0 = sin(a0); val z0 = cos(a0)
            val x1 = sin(a1); val z1 = cos(a1)
            acc.vert(x0 * innerR, 0f, z0 * innerR, 0f, 1f, 0f, 0f, 0f)
            acc.vert(x0, 0f, z0, 0f, 1f, 0f, 0f, 1f)
            acc.vert(x1, 0f, z1, 0f, 1f, 0f, 1f, 1f)
            acc.vert(x0 * innerR, 0f, z0 * innerR, 0f, 1f, 0f, 0f, 0f)
            acc.vert(x1, 0f, z1, 0f, 1f, 0f, 1f, 1f)
            acc.vert(x1 * innerR, 0f, z1 * innerR, 0f, 1f, 0f, 1f, 0f)
        }
        // Left & right radial boundary ribs from origin to rim
        for (sign in listOf(-1f, 1f)) {
            val ang = sign * span * 0.5f
            val dx = sin(ang); val dz = cos(ang)
            val nx = -dz * (rimWidth * 0.45f)
            val nz = dx * (rimWidth * 0.45f)
            acc.vert(-nx, 0f, -nz, 0f, 1f, 0f, 0f, 0f)
            acc.vert(nx, 0f, nz, 0f, 1f, 0f, 1f, 0f)
            acc.vert(dx + nx, 0f, dz + nz, 0f, 1f, 0f, 1f, 1f)
            acc.vert(-nx, 0f, -nz, 0f, 1f, 0f, 0f, 0f)
            acc.vert(dx + nx, 0f, dz + nz, 0f, 1f, 0f, 1f, 1f)
            acc.vert(dx - nx, 0f, dz - nz, 0f, 1f, 0f, 0f, 1f)
        }
        return GlMesh(acc.toArray())
    }
}
