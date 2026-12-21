package com.example.gl

import com.example.game.BrazierLight
import com.example.game.ChestSim
import com.example.game.NaturePropData
import com.example.game.ObstacleSim
import com.example.game.PropSim
import com.example.game.TreeData
import kotlin.math.floor

/**
 * Pure-Kotlin 14x14-cell spatial grid for fast O(nearby chunks) object culling.
 * Completely eliminates O(N) full-list `hypot(...)` loops in renderer & shadow passes.
 */
class Level1SpatialGrid(
    val gridWidthCells: Int,
    val gridHeightCells: Int,
    val cellSizeMeters: Float,
    val chunkSizeCells: Int,
    braziers: List<BrazierLight>,
    trees: List<TreeData>,
    obstacles: List<ObstacleSim>,
    natureProps: List<NaturePropData>,
    props: List<PropSim>,
    chests: List<ChestSim>
) {
    val chunkCols: Int = ((gridWidthCells + chunkSizeCells - 1) / chunkSizeCells).coerceAtLeast(1)
    val chunkRows: Int = ((gridHeightCells + chunkSizeCells - 1) / chunkSizeCells).coerceAtLeast(1)
    val chunkCount: Int = chunkCols * chunkRows
    val chunkSizeMeters: Float = chunkSizeCells * cellSizeMeters

    val brazierChunks: Array<IntArray>
    val treeChunks: Array<IntArray>
    val obstacleChunks: Array<IntArray>
    val naturePropChunks: Array<IntArray>
    val propChunks: Array<IntArray>
    val chestChunks: Array<IntArray>

    init {
        val bBuckets = Array(chunkCount) { ArrayList<Int>(4) }
        for (i in braziers.indices) {
            val b = braziers[i]
            bBuckets[chunkIndexForWorld(b.x, b.z)].add(i)
        }
        brazierChunks = Array(chunkCount) { bBuckets[it].toIntArray() }

        val tBuckets = Array(chunkCount) { ArrayList<Int>(8) }
        for (i in trees.indices) {
            val t = trees[i]
            tBuckets[chunkIndexForWorld(t.x, t.y)].add(i)
        }
        treeChunks = Array(chunkCount) { tBuckets[it].toIntArray() }

        val oBuckets = Array(chunkCount) { ArrayList<Int>(16) }
        for (i in obstacles.indices) {
            val o = obstacles[i]
            oBuckets[chunkIndexForWorld(o.x, o.z)].add(i)
        }
        obstacleChunks = Array(chunkCount) { oBuckets[it].toIntArray() }

        val npBuckets = Array(chunkCount) { ArrayList<Int>(8) }
        for (i in natureProps.indices) {
            val np = natureProps[i]
            npBuckets[chunkIndexForWorld(np.x, np.y)].add(i)
        }
        naturePropChunks = Array(chunkCount) { npBuckets[it].toIntArray() }

        val pBuckets = Array(chunkCount) { ArrayList<Int>(4) }
        for (i in props.indices) {
            val p = props[i]
            pBuckets[chunkIndexForWorld(p.x, p.z)].add(i)
        }
        propChunks = Array(chunkCount) { pBuckets[it].toIntArray() }

        val cBuckets = Array(chunkCount) { ArrayList<Int>(2) }
        for (i in chests.indices) {
            val c = chests[i]
            cBuckets[chunkIndexForWorld(c.x, c.z)].add(i)
        }
        chestChunks = Array(chunkCount) { cBuckets[it].toIntArray() }
    }

    fun chunkIndexForWorld(wx: Float, wz: Float): Int {
        val cx = floor(wx / chunkSizeMeters).toInt().coerceIn(0, chunkCols - 1)
        val cy = floor(wz / chunkSizeMeters).toInt().coerceIn(0, chunkRows - 1)
        return cy * chunkCols + cx
    }

    /** Zero-allocation chunk range query: writes `[minCx, maxCx, minCy, maxCy]` into `outBounds4`. */
    fun chunkRangeForRadius(wx: Float, wz: Float, radiusMeters: Float, outBounds4: IntArray) {
        outBounds4[0] = floor((wx - radiusMeters) / chunkSizeMeters).toInt().coerceIn(0, chunkCols - 1)
        outBounds4[1] = floor((wx + radiusMeters) / chunkSizeMeters).toInt().coerceIn(0, chunkCols - 1)
        outBounds4[2] = floor((wz - radiusMeters) / chunkSizeMeters).toInt().coerceIn(0, chunkRows - 1)
        outBounds4[3] = floor((wz + radiusMeters) / chunkSizeMeters).toInt().coerceIn(0, chunkRows - 1)
    }

    fun chunkCenterX(cx: Int): Float = (cx + 0.5f) * chunkSizeMeters
    fun chunkCenterZ(cy: Int): Float = (cy + 0.5f) * chunkSizeMeters
    val chunkBoundingRadius: Float get() = chunkSizeMeters * 0.75f + 2.0f
}
