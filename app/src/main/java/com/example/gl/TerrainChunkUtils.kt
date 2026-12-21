package com.example.gl

import kotlin.math.hypot

/** Pure-Kotlin terrain chunk metadata & bounds calculation (testable without GL). */
data class TerrainChunkBounds(
    val minSx: Int,
    val maxSx: Int,
    val minSy: Int,
    val maxSy: Int,
    val centerX: Float,
    val centerZ: Float,
    val boundingRadius: Float
)

object TerrainChunkUtils {
    fun computeTerrainChunkGrid(
        heightSamplesW: Int,
        heightSamplesH: Int,
        stepMeters: Float,
        skirtMeters: Float,
        chunkSizeCells: Int,
        samplesPerCell: Int
    ): List<TerrainChunkBounds> {
        val maxQuadX = (heightSamplesW - 1).coerceAtLeast(0)
        val maxQuadY = (heightSamplesH - 1).coerceAtLeast(0)
        if (maxQuadX == 0 || maxQuadY == 0) return emptyList()
        val chunkSamples = (chunkSizeCells * samplesPerCell).coerceAtLeast(2)
        val out = ArrayList<TerrainChunkBounds>()
        var sy0 = 0
        while (sy0 < maxQuadY) {
            val sy1 = minOf(sy0 + chunkSamples, maxQuadY)
            var sx0 = 0
            while (sx0 < maxQuadX) {
                val sx1 = minOf(sx0 + chunkSamples, maxQuadX)
                val minX = sx0 * stepMeters - skirtMeters
                val maxX = sx1 * stepMeters - skirtMeters
                val minZ = sy0 * stepMeters - skirtMeters
                val maxZ = sy1 * stepMeters - skirtMeters
                val cx = (minX + maxX) * 0.5f
                val cz = (minZ + maxZ) * 0.5f
                val rad = hypot((maxX - minX) * 0.5f, (maxZ - minZ) * 0.5f) + 1.0f
                out.add(TerrainChunkBounds(sx0, sx1, sy0, sy1, cx, cz, rad))
                sx0 = sx1
            }
            sy0 = sy1
        }
        return out
    }
}
