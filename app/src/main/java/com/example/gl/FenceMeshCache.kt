package com.example.gl

import com.example.game.ObstacleKind
import com.example.game.ObstacleSim
import kotlin.math.roundToInt

/**
 * Step B1: Caches 1-draw-call merged GL meshes for resting fence sections (intact wood palisades
 * & iron grid fences), eliminating 9-45 CPU matrix uploads & draw calls per fence cell.
 */
class FenceMeshCache {
    private val cache = HashMap<Int, BatchedGlMesh>(64)

    fun getOrBuild(o: ObstacleSim, textures: TextureAtlas): BatchedGlMesh {
        val isWood = o.kind == ObstacleKind.WOOD_FENCE
        val key = if (o.gridX >= 0) {
            val seedBucket = if (isWood) {
                val h = ((o.id * 73856093) xor (o.gridX * 19349663) xor (o.gridY * 83492791)) and 0x7fffffff
                h % 6
            } else 0
            val armBucket = ((o.cellHalfLen * 100f).roundToInt()).coerceIn(10, 500)
            (if (isWood) 1 else 0) or
                ((o.fenceMask and 0xF) shl 1) or
                ((if (o.hasCornerTorch) 1 else 0) shl 5) or
                (seedBucket shl 6) or
                (armBucket shl 9)
        } else {
            val w = o.halfW * 2f
            val d = o.halfD * 2f
            val horiz = w >= d
            val lenCm = ((if (horiz) w else d) * 100f).roundToInt()
            val hCm = (o.height * 100f).roundToInt()
            (1 shl 30) or ((if (horiz) 1 else 0) shl 29) or ((lenCm and 0x3FFF) shl 15) or (hCm and 0x7FFF)
        }

        cache[key]?.let { return it }

        val acc = ColorVertexAcc(2048)
        val t = BatchTransform()
        t.identity()
        if (isWood && o.gridX >= 0) {
            appendWoodFenceGeometry(
                acc = acc,
                t = t,
                fenceMask = o.fenceMask,
                cellHalfLen = o.cellHalfLen,
                hasCornerTorch = o.hasCornerTorch,
                seedHash = ((o.id * 73856093) xor (o.gridX * 19349663) xor (o.gridY * 83492791)) and 0x7fffffff,
                uBark0 = TextureAtlas.atlasU0(0, 4), uBark1 = TextureAtlas.atlasU1(0, 4),
                uWood0 = TextureAtlas.atlasU0(1, 4), uWood1 = TextureAtlas.atlasU1(1, 4),
                uIron0 = TextureAtlas.atlasU0(2, 4), uIron1 = TextureAtlas.atlasU1(2, 4),
                cylSegments = 10
            )
        } else {
            appendIronFenceGeometry(
                acc = acc,
                t = t,
                o = o,
                uRust0 = TextureAtlas.atlasU0(0, 2), uRust1 = TextureAtlas.atlasU1(0, 2),
                uFence0 = TextureAtlas.atlasU0(1, 2), uFence1 = TextureAtlas.atlasU1(1, 2),
                cylSegments = 12
            )
        }
        val built = BatchedGlMesh(acc.toArray())
        cache[key] = built
        return built
    }

    fun dispose() {
        for (m in cache.values) m.dispose()
        cache.clear()
    }
}
