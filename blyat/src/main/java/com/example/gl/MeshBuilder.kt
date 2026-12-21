package com.example.gl

import android.opengl.GLES20
import com.example.game.CryptData
import com.example.game.DungeonFloor
import com.example.game.LEVEL1_CONFIG
import com.example.game.Level1Data
import com.example.game.StorehouseData
import com.example.game.TILE_FLOOR
import com.example.game.TILE_WALL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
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
        if (prog.aColor >= 0) {
            GLES20.glDisableVertexAttribArray(prog.aColor)
            GLES20.glVertexAttrib3f(prog.aColor, 1f, 1f, 1f)
        }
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

class GreyboxMeshSet(
    val floorMesh: GlMesh,
    val wallMesh: GlMesh,
    val capMesh: GlMesh
) {
    fun dispose() {
        floorMesh.dispose()
        wallMesh.dispose()
        capMesh.dispose()
    }
}

/**
 * Interleaved terrain vertex buffer: pos(3), normal(3), uv(2), splatWeights(4) = 12 floats = 48 bytes.
 * Supports smooth 4-texture blending (mud_01, autumn_grass_01, fallen_leaves_01, wet mud_02).
 */
class TerrainGlMesh(data: FloatArray) {
    val vertexCount: Int = data.size / 12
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

    fun drawTerrain(prog: TerrainProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, 48, 0)
        GLES20.glEnableVertexAttribArray(prog.aNormal)
        GLES20.glVertexAttribPointer(prog.aNormal, 3, GLES20.GL_FLOAT, false, 48, 12)
        GLES20.glEnableVertexAttribArray(prog.aUv)
        GLES20.glVertexAttribPointer(prog.aUv, 2, GLES20.GL_FLOAT, false, 48, 24)
        GLES20.glEnableVertexAttribArray(prog.aWeights)
        GLES20.glVertexAttribPointer(prog.aWeights, 4, GLES20.GL_FLOAT, false, 48, 32)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun drawShadow(prog: ShadowProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, 48, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun drawPositionsOnly(aPos: Int) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 48, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun dispose() {
        if (vboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
        }
    }
}

class CemeteryMeshSet(
    val terrainMesh: TerrainGlMesh,
    val terrainChunks: List<TerrainChunk>,
    val spatialGrid: Level1SpatialGrid,
    val staticBatches: List<StaticBatchChunk>,
    val fenceCache: FenceMeshCache,
    val treeCache: TreeMeshCache,
    val cryptWallNorth: GlMesh,
    val cryptWallSouth: GlMesh,
    val cryptWallWest: GlMesh,
    val cryptWallEast: GlMesh,
    val cryptPitWalls: GlMesh,
    val cryptRoofMesh: GlMesh,
    val storeWallNorth: GlMesh,
    val storeWallSouth: GlMesh,
    val storeWallWest: GlMesh,
    val storeWallEast: GlMesh,
    val storeFloorMesh: GlMesh,
    val storeRoofMesh: GlMesh,
    val stepsMesh: GlMesh
) {
    fun dispose() {
        terrainMesh.dispose()
        for (ch in terrainChunks) ch.dispose()
        for (sb in staticBatches) sb.dispose()
        fenceCache.dispose()
        treeCache.dispose()
        cryptWallNorth.dispose()
        cryptWallSouth.dispose()
        cryptWallWest.dispose()
        cryptWallEast.dispose()
        cryptPitWalls.dispose()
        cryptRoofMesh.dispose()
        storeWallNorth.dispose()
        storeWallSouth.dispose()
        storeWallWest.dispose()
        storeWallEast.dispose()
        storeFloorMesh.dispose()
        storeRoofMesh.dispose()
        stepsMesh.dispose()
    }
}

private class TerrainVertexAcc(initialFloats: Int = 8192) {
    private var arr = FloatArray(initialFloats)
    private var size = 0

    private fun ensure(extra: Int) {
        if (size + extra > arr.size) {
            arr = arr.copyOf((arr.size * 2).coerceAtLeast(size + extra))
        }
    }

    fun vert(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        w0: Float, w1: Float, w2: Float, w3: Float
    ) {
        ensure(12)
        arr[size++] = x; arr[size++] = y; arr[size++] = z
        arr[size++] = nx; arr[size++] = ny; arr[size++] = nz
        arr[size++] = u; arr[size++] = v
        arr[size++] = w0; arr[size++] = w1; arr[size++] = w2; arr[size++] = w3
    }

    fun toArray(): FloatArray = arr.copyOf(size)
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
    fun buildGreyboxArena(floor: DungeonFloor): GreyboxMeshSet {
        val floors = VertexAcc(4096)
        val walls = VertexAcc(4096)
        val caps = VertexAcc(2048)

        val uvScale = 0.5f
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
                    TILE_WALL -> {
                        val cutaway = floor.isCutawayWall(tx, tz)
                        val h = if (cutaway) 0.52f else 2.25f
                        addBoxFaces(walls, caps, x0, 0f, z0, x1, h, z1, floor, tx, tz, cullHidden = true)
                    }
                }
            }
        }

        return GreyboxMeshSet(
            floorMesh = GlMesh(floors.toArray()),
            wallMesh = GlMesh(walls.toArray()),
            capMesh = GlMesh(caps.toArray())
        )
    }

    /**
     * Builds the Level 1 cemetery terrain heightmap mesh, 16x16 terrain chunks, 14x14 spatial grid,
     * static chunk batches, merged fence/tree caches, and continuous masonry building shells.
     * Converts pure logic/generator coordinates `(x, y, zUp)` -> OpenGL `(x, yUp=zUp, z=y)`.
     */
    fun buildCemeteryMeshes(
        level1: Level1Data,
        floor: DungeonFloor,
        textures: TextureAtlas
    ): CemeteryMeshSet {
        val wCount = level1.heightSamplesW
        val hCount = level1.heightSamplesH
        val step = level1.sampleStepMeters
        val skirt = level1.skirtMeters
        val uvScale = 0.25f

        val crypt = level1.crypt
        val stairMinY = min(crypt.stairTopY, crypt.stairBottomY) - 0.12f
        val stairMaxY = max(crypt.stairTopY, crypt.stairBottomY) + 0.15f
        val stairHalfW = crypt.stairWidth * 0.5f
        val holeMinX = crypt.doorX - stairHalfW
        val holeMaxX = crypt.doorX + stairHalfW

        fun emitTerrainVert(acc: TerrainVertexAcc, sx: Int, sy: Int) {
            val wx = sx * step - skirt
            val wy = sy * step - skirt
            val wz = level1.heightGrid[sy * wCount + sx]
            val (nx, ny, nz) = level1.terrainNormalXyz(wx, wy)
            val wi = (sy * wCount + sx) * 4
            // X/Y/+Z -> GL (x, zUp, y)
            acc.vert(
                wx, wz, wy,
                nx, nz, ny,
                wx * uvScale, wy * uvScale,
                level1.splatWeights[wi],
                level1.splatWeights[wi + 1],
                level1.splatWeights[wi + 2],
                level1.splatWeights[wi + 3]
            )
        }

        fun fillTerrainRange(acc: TerrainVertexAcc, sx0: Int, sx1: Int, sy0: Int, sy1: Int): Int {
            var tris = 0
            for (sy in sy0 until sy1) {
                val cy = (sy + 0.5f) * step - skirt
                for (sx in sx0 until sx1) {
                    val cx = (sx + 0.5f) * step - skirt
                    if (cx in holeMinX..holeMaxX && cy in stairMinY..stairMaxY) {
                        continue
                    }
                    emitTerrainVert(acc, sx, sy)
                    emitTerrainVert(acc, sx, sy + 1)
                    emitTerrainVert(acc, sx + 1, sy + 1)
                    emitTerrainVert(acc, sx, sy)
                    emitTerrainVert(acc, sx + 1, sy + 1)
                    emitTerrainVert(acc, sx + 1, sy)
                    tris += 2
                }
            }
            return tris
        }

        val terrain = TerrainVertexAcc(wCount * hCount * 72)
        fillTerrainRange(terrain, 0, wCount - 1, 0, hCount - 1)

        val chunkBounds = TerrainChunkUtils.computeTerrainChunkGrid(
            heightSamplesW = wCount,
            heightSamplesH = hCount,
            stepMeters = step,
            skirtMeters = skirt,
            chunkSizeCells = LEVEL1_CONFIG.terrainChunkSizeCells,
            samplesPerCell = level1.samplesPerCell
        )
        val terrainChunks = ArrayList<TerrainChunk>(chunkBounds.size)
        for (b in chunkBounds) {
            val quadCount = (b.maxSx - b.minSx) * (b.maxSy - b.minSy)
            val cAcc = TerrainVertexAcc((quadCount * 72).coerceAtLeast(128))
            val triCount = fillTerrainRange(cAcc, b.minSx, b.maxSx, b.minSy, b.maxSy)
            if (triCount > 0) {
                terrainChunks.add(
                    TerrainChunk(
                        mesh = TerrainGlMesh(cAcc.toArray()),
                        centerX = b.centerX,
                        centerZ = b.centerZ,
                        boundingRadius = b.boundingRadius,
                        triCount = triCount
                    )
                )
            }
        }

        val spatialGrid = Level1SpatialGrid(
            gridWidthCells = level1.gridWidth,
            gridHeightCells = level1.gridHeight,
            cellSizeMeters = level1.cellSize,
            chunkSizeCells = LEVEL1_CONFIG.spatialChunkSizeCells,
            braziers = floor.braziers,
            trees = level1.trees,
            obstacles = floor.obstacles,
            natureProps = level1.natureProps,
            props = floor.props,
            chests = floor.chests
        )
        val staticBatches = buildStaticBatchChunks(level1, floor, textures, spatialGrid)
        val fenceCache = FenceMeshCache()
        val treeCache = TreeMeshCache()

        val cN = VertexAcc(1024); val cS = VertexAcc(1024); val cW = VertexAcc(1024); val cE = VertexAcc(1024)
        val cPit = VertexAcc(1024)
        val cryptRoof = VertexAcc(1024)
        val steps = VertexAcc(2048)
        buildCryptGeometry(crypt, cN, cS, cW, cE, cPit, cryptRoof, steps)

        val sN = VertexAcc(1024); val sS = VertexAcc(1024); val sW = VertexAcc(1024); val sE = VertexAcc(1024)
        val sFloor = VertexAcc(256)
        val storeRoof = VertexAcc(1024)
        buildStorehouseGeometry(level1.storehouse, sN, sS, sW, sE, sFloor, storeRoof)

        return CemeteryMeshSet(
            terrainMesh = TerrainGlMesh(terrain.toArray()),
            terrainChunks = terrainChunks,
            spatialGrid = spatialGrid,
            staticBatches = staticBatches,
            fenceCache = fenceCache,
            treeCache = treeCache,
            cryptWallNorth = GlMesh(cN.toArray()),
            cryptWallSouth = GlMesh(cS.toArray()),
            cryptWallWest = GlMesh(cW.toArray()),
            cryptWallEast = GlMesh(cE.toArray()),
            cryptPitWalls = GlMesh(cPit.toArray()),
            cryptRoofMesh = GlMesh(cryptRoof.toArray()),
            storeWallNorth = GlMesh(sN.toArray()),
            storeWallSouth = GlMesh(sS.toArray()),
            storeWallWest = GlMesh(sW.toArray()),
            storeWallEast = GlMesh(sE.toArray()),
            storeFloorMesh = GlMesh(sFloor.toArray()),
            storeRoofMesh = GlMesh(storeRoof.toArray()),
            stepsMesh = GlMesh(steps.toArray())
        )
    }

    private fun addSolidBox(
        acc: VertexAcc,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        uvScale: Float = 0.38f
    ) {
        val uX0 = x0 * uvScale; val uX1 = x1 * uvScale
        val uZ0 = z0 * uvScale; val uZ1 = z1 * uvScale
        val vBot = (y1 - y0) * uvScale
        // Top (+Y)
        acc.quad(x0, y1, z0, uX0, uZ0, x0, y1, z1, uX0, uZ1, x1, y1, z1, uX1, uZ1, x1, y1, z0, uX1, uZ0, 0f, 1f, 0f)
        // Bottom (-Y)
        acc.quad(x0, y0, z1, uX0, uZ1, x0, y0, z0, uX0, uZ0, x1, y0, z0, uX1, uZ0, x1, y0, z1, uX1, uZ1, 0f, -1f, 0f)
        // +Z
        acc.quad(x0, y0, z1, uX0, vBot, x1, y0, z1, uX1, vBot, x1, y1, z1, uX1, 0f, x0, y1, z1, uX0, 0f, 0f, 0f, 1f)
        // -Z
        acc.quad(x1, y0, z0, uX1, vBot, x0, y0, z0, uX0, vBot, x0, y1, z0, uX0, 0f, x1, y1, z0, uX1, 0f, 0f, 0f, -1f)
        // +X
        acc.quad(x1, y0, z1, uZ1, vBot, x1, y0, z0, uZ0, vBot, x1, y1, z0, uZ0, 0f, x1, y1, z1, uZ1, 0f, 1f, 0f, 0f)
        // -X
        acc.quad(x0, y0, z0, uZ0, vBot, x0, y0, z1, uZ1, vBot, x0, y1, z1, uZ1, 0f, x0, y1, z0, uZ0, 0f, -1f, 0f, 0f)
    }

    private fun addPitchedRoof(
        acc: VertexAcc,
        minX: Float, maxX: Float,
        minZ: Float, maxZ: Float,
        eaveY: Float, ridgeY: Float,
        overhang: Float = 0.45f,
        uvScale: Float = 0.30f
    ) {
        val x0 = minX - overhang
        val x1 = maxX + overhang
        val z0 = minZ - overhang
        val z1 = maxZ + overhang
        val midX = (x0 + x1) * 0.5f
        val slopeDx = (x1 - x0) * 0.5f
        val slopeDy = ridgeY - eaveY
        val slopeLen = kotlin.math.sqrt(slopeDx * slopeDx + slopeDy * slopeDy)
        val nUp = slopeDx / slopeLen
        val nSide = slopeDy / slopeLen

        // West slope (-X facing)
        acc.quad(
            x0, eaveY, z0, z0 * uvScale, 0f,
            x0, eaveY, z1, z1 * uvScale, 0f,
            midX, ridgeY, z1, z1 * uvScale, slopeLen * uvScale,
            midX, ridgeY, z0, z0 * uvScale, slopeLen * uvScale,
            -nSide, nUp, 0f
        )
        // East slope (+X facing)
        acc.quad(
            midX, ridgeY, z0, z0 * uvScale, slopeLen * uvScale,
            midX, ridgeY, z1, z1 * uvScale, slopeLen * uvScale,
            x1, eaveY, z1, z1 * uvScale, 0f,
            x1, eaveY, z0, z0 * uvScale, 0f,
            nSide, nUp, 0f
        )
        // North gable (-Z)
        acc.vert(x0, eaveY, z0, 0f, 0f, -1f, 0f, 0f)
        acc.vert(midX, ridgeY, z0, 0f, 0f, -1f, 0.5f, 1f)
        acc.vert(x1, eaveY, z0, 0f, 0f, -1f, 1f, 0f)
        // South gable (+Z)
        acc.vert(x1, eaveY, z1, 0f, 0f, 1f, 0f, 0f)
        acc.vert(midX, ridgeY, z1, 0f, 0f, 1f, 0.5f, 1f)
        acc.vert(x0, eaveY, z1, 0f, 0f, 1f, 1f, 0f)
        // Eave fascia trim
        addSolidBox(acc, x0, eaveY - 0.14f, z0, x1, eaveY + 0.04f, z0 + 0.16f, 0.4f)
        addSolidBox(acc, x0, eaveY - 0.14f, z1 - 0.16f, x1, eaveY + 0.04f, z1, 0.4f)
    }

    private fun buildCryptGeometry(
        c: CryptData,
        wallN: VertexAcc, wallS: VertexAcc, wallW: VertexAcc, wallE: VertexAcc,
        pitWalls: VertexAcc, roof: VertexAcc, steps: VertexAcc
    ) {
        val minX = c.minX
        val maxX = c.maxX
        val minZ = c.minY
        val maxZ = c.maxY
        val fY = c.floorZ
        val topY = fY + c.wallHeight
        val baseY = fY - 0.85f
        val wt = 0.52f
        val cellSize = (maxX - minX) / c.widthCells
        val doorHalf = cellSize * 1.0f + 0.02f // 2 cells = 2m opening

        val stairMinZ = min(c.stairTopY, c.stairBottomY) - 0.10f
        val stairMaxZ = max(c.stairTopY, c.stairBottomY) + 0.16f
        val stairHalfW = c.stairWidth * 0.5f
        val holeMinX = c.doorX - stairHalfW
        val holeMaxX = c.doorX + stairHalfW
        val pitFloorY = fY - 1.75f

        // West & East continuous stone walls
        addSolidBox(wallW, minX - wt * 0.5f, baseY, minZ - wt * 0.5f, minX + wt * 0.5f, topY, maxZ + wt * 0.5f)
        addSolidBox(wallE, maxX - wt * 0.5f, baseY, minZ - wt * 0.5f, maxX + wt * 0.5f, topY, maxZ + wt * 0.5f)

        // North / South walls with 4m gate opening on doorway side
        val doorOnNorth = c.doorFacingDirY < 0
        if (doorOnNorth) {
            addSolidBox(wallS, minX - wt * 0.5f, baseY, maxZ - wt * 0.5f, maxX + wt * 0.5f, topY, maxZ + wt * 0.5f)
            addSolidBox(wallN, minX - wt * 0.5f, baseY, minZ - wt * 0.5f, c.doorX - doorHalf, topY, minZ + wt * 0.5f)
            addSolidBox(wallN, c.doorX + doorHalf, baseY, minZ - wt * 0.5f, maxX + wt * 0.5f, topY, minZ + wt * 0.5f)
            addSolidBox(wallN, c.doorX - doorHalf - 0.15f, fY + 2.55f, minZ - wt * 0.55f, c.doorX + doorHalf + 0.15f, topY, minZ + wt * 0.55f)
            addSolidBox(steps, minX, fY - 0.16f, minZ, maxX, fY + 0.02f, stairMinZ)
        } else {
            addSolidBox(wallN, minX - wt * 0.5f, baseY, minZ - wt * 0.5f, maxX + wt * 0.5f, topY, minZ + wt * 0.5f)
            addSolidBox(wallS, minX - wt * 0.5f, baseY, maxZ - wt * 0.5f, c.doorX - doorHalf, topY, maxZ + wt * 0.5f)
            addSolidBox(wallS, c.doorX + doorHalf, baseY, maxZ - wt * 0.5f, maxX + wt * 0.5f, topY, maxZ + wt * 0.5f)
            addSolidBox(wallS, c.doorX - doorHalf - 0.15f, fY + 2.55f, maxZ - wt * 0.55f, c.doorX + doorHalf + 0.15f, topY, maxZ + wt * 0.55f)
            addSolidBox(steps, minX, fY - 0.16f, stairMaxZ, maxX, fY + 0.02f, maxZ)
        }

        // Flanking raised walkways alongside the stairwell opening
        addSolidBox(steps, minX, fY - 0.16f, stairMinZ, holeMinX, fY + 0.02f, stairMaxZ)
        addSolidBox(steps, holeMaxX, fY - 0.16f, stairMinZ, maxX, fY + 0.02f, stairMaxZ)

        // Deep dark stairwell cheek walls + bottom landing cap
        addSolidBox(pitWalls, holeMinX - 0.18f, pitFloorY, stairMinZ, holeMinX + 0.02f, fY + 0.02f, stairMaxZ)
        addSolidBox(pitWalls, holeMaxX - 0.02f, pitFloorY, stairMinZ, holeMaxX + 0.18f, fY + 0.02f, stairMaxZ)
        addSolidBox(pitWalls, holeMinX - 0.18f, pitFloorY, stairMaxZ - 0.02f, holeMaxX + 0.18f, fY + 0.02f, stairMaxZ + 0.22f)
        addSolidBox(pitWalls, holeMinX - 0.18f, pitFloorY, stairMinZ - 0.22f, holeMaxX + 0.18f, fY + 0.02f, stairMinZ + 0.02f)
        addSolidBox(pitWalls, holeMinX - 0.1f, pitFloorY - 0.10f, stairMinZ - 0.1f, holeMaxX + 0.1f, pitFloorY + 0.02f, stairMaxZ + 0.1f)

        // 8 descending stone steps leading into the dark crypt pit
        val stepCount = 8
        val startZ = c.stairTopY
        val endZ = c.stairBottomY
        val dz = (endZ - startZ) / stepCount
        val totalDrop = 1.65f
        val dy = totalDrop / stepCount
        for (i in 0 until stepCount) {
            val sz0 = startZ + i * dz
            val sz1 = sz0 + dz
            val stepTopY = fY - i * dy
            addSolidBox(
                steps,
                holeMinX + 0.02f, pitFloorY, min(sz0, sz1),
                holeMaxX - 0.02f, stepTopY, max(sz0, sz1),
                uvScale = 0.50f
            )
        }

        addPitchedRoof(roof, minX, maxX, minZ, maxZ, topY, topY + 1.35f, overhang = 0.50f)
    }

    private fun buildStorehouseGeometry(
        s: StorehouseData,
        wallN: VertexAcc, wallS: VertexAcc, wallW: VertexAcc, wallE: VertexAcc,
        floor: VertexAcc, roof: VertexAcc
    ) {
        val minX = s.minX
        val maxX = s.maxX
        val minZ = s.minY
        val maxZ = s.maxY
        val fY = s.floorZ
        val topY = fY + s.wallHeight
        val baseY = fY - 0.80f
        val wt = 0.44f
        val cellSize = (maxX - minX) / s.widthCells
        val doorHalf = 0.5f * cellSize + 0.02f // 1m single door opening

        addSolidBox(floor, minX, fY - 0.18f, minZ, maxX, fY + 0.02f, maxZ, uvScale = 0.45f)

        addSolidBox(wallW, minX - wt * 0.5f, baseY, minZ - wt * 0.5f, minX + wt * 0.5f, topY, maxZ + wt * 0.5f)
        addSolidBox(wallE, maxX - wt * 0.5f, baseY, minZ - wt * 0.5f, maxX + wt * 0.5f, topY, maxZ + wt * 0.5f)

        val doorOnNorth = s.doorFacingDirY < 0
        if (doorOnNorth) {
            addSolidBox(wallS, minX - wt * 0.5f, baseY, maxZ - wt * 0.5f, maxX + wt * 0.5f, topY, maxZ + wt * 0.5f)
            if (s.doorX - doorHalf > minX - wt * 0.5f) {
                addSolidBox(wallN, minX - wt * 0.5f, baseY, minZ - wt * 0.5f, s.doorX - doorHalf, topY, minZ + wt * 0.5f)
            }
            if (maxX + wt * 0.5f > s.doorX + doorHalf) {
                addSolidBox(wallN, s.doorX + doorHalf, baseY, minZ - wt * 0.5f, maxX + wt * 0.5f, topY, minZ + wt * 0.5f)
            }
            addSolidBox(wallN, s.doorX - doorHalf - 0.12f, fY + 2.15f, minZ - wt * 0.55f, s.doorX + doorHalf + 0.12f, topY, minZ + wt * 0.55f)
        } else {
            addSolidBox(wallN, minX - wt * 0.5f, baseY, minZ - wt * 0.5f, maxX + wt * 0.5f, topY, minZ + wt * 0.5f)
            if (s.doorX - doorHalf > minX - wt * 0.5f) {
                addSolidBox(wallS, minX - wt * 0.5f, baseY, maxZ - wt * 0.5f, s.doorX - doorHalf, topY, maxZ + wt * 0.5f)
            }
            if (maxX + wt * 0.5f > s.doorX + doorHalf) {
                addSolidBox(wallS, s.doorX + doorHalf, baseY, maxZ - wt * 0.5f, maxX + wt * 0.5f, topY, maxZ + wt * 0.5f)
            }
            addSolidBox(wallS, s.doorX - doorHalf - 0.12f, fY + 2.15f, maxZ - wt * 0.55f, s.doorX + doorHalf + 0.12f, topY, maxZ + wt * 0.55f)
        }

        addPitchedRoof(roof, minX, maxX, minZ, maxZ, topY, topY + 1.05f, overhang = 0.42f)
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
