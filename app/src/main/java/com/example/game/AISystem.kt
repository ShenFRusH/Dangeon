package com.example.game

import kotlin.math.abs
import kotlin.math.floor

/**
 * Allocation-free A* pathfinding buffer owner extracted from [DungeonSimulation].
 *
 * Contract:
 * - Owns reusable primitive arrays (`gScore`, `gStamp`, `parent`, `closedStamp`, binary heap,
 *   and reversed path buffer) so enemy pathfinding allocates zero heap objects per frame.
 * - Thread-safety: NOT thread-safe on its own; must be invoked under the simulation lock/owner.
 */
class AISystem {
    private var astarGScore: IntArray = IntArray(0)
    private var astarGStamp: IntArray = IntArray(0)
    private var astarParent: IntArray = IntArray(0)
    private var astarClosedStamp: IntArray = IntArray(0)
    private var astarHeapNodes: IntArray = IntArray(0)
    private var astarHeapF: IntArray = IntArray(0)
    internal var astarRevPath: IntArray = IntArray(4096)
    private var astarStamp: Int = 1

    internal var pathReqEnemyIdx: IntArray = IntArray(64)
    internal var pathReqDistSq: FloatArray = FloatArray(64)

    internal val astarDxDirs = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
    internal val astarDzDirs = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)
    internal val astarStepCosts = intArrayOf(10, 10, 10, 10, 14, 14, 14, 14)

    fun ensurePathRequestCapacity(enemyCount: Int) {
        if (pathReqEnemyIdx.size < enemyCount) {
            pathReqEnemyIdx = IntArray(enemyCount + 16)
            pathReqDistSq = FloatArray(enemyCount + 16)
        }
    }

    fun ensureAstarBuffers(total: Int, useFine: Boolean) {
        if (astarGScore.size < total) {
            astarGScore = IntArray(total)
            astarGStamp = IntArray(total)
            astarParent = IntArray(total)
            astarClosedStamp = IntArray(total)
            astarStamp = 1
        }
        val heapNeed = if (useFine) maxOf(4096, minOf(total, 16384)) else maxOf(4096, total)
        if (astarHeapNodes.size < heapNeed) {
            astarHeapNodes = IntArray(heapNeed)
            astarHeapF = IntArray(heapNeed)
        }
    }

    /**
     * Runs allocation-free A* search over [passable] storing reversed node indices in [astarRevPath].
     * Preserves exact octile/manhattan heuristics, diagonal corner checks, and expansion caps.
     */
    fun runAstarIntoRevBuffer(
        passable: BooleanArray,
        sx: Int, sz: Int,
        gx: Int, gz: Int,
        w: Int, h: Int,
        useFine: Boolean
    ): Int {
        val total = w * h
        ensureAstarBuffers(total, useFine)

        astarStamp++
        if (astarStamp == Int.MAX_VALUE) {
            astarGStamp.fill(0)
            astarClosedStamp.fill(0)
            astarStamp = 1
        }
        val stamp = astarStamp

        val gScore = astarGScore
        val gStamp = astarGStamp
        val parent = astarParent
        val closedStamp = astarClosedStamp
        val heapNodes = astarHeapNodes
        val heapF = astarHeapF
        val heapCap = heapNodes.size
        var heapSize = 0

        fun heapPush(node: Int, f: Int) {
            if (heapSize >= heapCap) return
            var pos = heapSize++
            heapNodes[pos] = node
            heapF[pos] = f
            while (pos > 0) {
                val p = (pos - 1) ushr 1
                if (heapF[pos] < heapF[p]) {
                    val tn = heapNodes[pos]; heapNodes[pos] = heapNodes[p]; heapNodes[p] = tn
                    val tf = heapF[pos]; heapF[pos] = heapF[p]; heapF[p] = tf
                    pos = p
                } else break
            }
        }

        fun heapPop(): Int {
            val top = heapNodes[0]
            heapSize--
            if (heapSize > 0) {
                heapNodes[0] = heapNodes[heapSize]
                heapF[0] = heapF[heapSize]
                var pos = 0
                while (true) {
                    val l = (pos shl 1) + 1
                    if (l >= heapSize) break
                    val r = l + 1
                    val best = if (r < heapSize && heapF[r] < heapF[l]) r else l
                    if (heapF[best] < heapF[pos]) {
                        val tn = heapNodes[pos]; heapNodes[pos] = heapNodes[best]; heapNodes[best] = tn
                        val tf = heapF[pos]; heapF[pos] = heapF[best]; heapF[best] = tf
                        pos = best
                    } else break
                }
            }
            return top
        }

        val startIdx = sz * w + sx
        val goalIdx = gz * w + gx
        gScore[startIdx] = 0
        gStamp[startIdx] = stamp

        val initDx = abs(gx - sx)
        val initDz = abs(gz - sz)
        val initH = if (useFine) {
            val mn = if (initDx < initDz) initDx else initDz
            val mx = if (initDx > initDz) initDx else initDz
            mn * 14 + (mx - mn) * 10
        } else {
            initDx + initDz
        }
        heapPush(startIdx, initH)

        val dirCount = if (useFine) 8 else 4
        val dxDirs = astarDxDirs
        val dzDirs = astarDzDirs
        val stepCosts = astarStepCosts
        val maxExpand = if (useFine) 2400 else 900

        var found = false
        var bestIdx = startIdx
        var bestH = initH
        var expanded = 0

        while (heapSize > 0 && expanded < maxExpand) {
            val cur = heapPop()
            if (closedStamp[cur] == stamp) continue
            closedStamp[cur] = stamp
            expanded++
            if (cur == goalIdx) {
                found = true
                bestIdx = cur
                break
            }
            val cx = cur % w
            val cz = cur / w
            if (gStamp[cur] != stamp) continue
            val curG = gScore[cur]
            for (d in 0 until dirCount) {
                val nx = cx + dxDirs[d]
                val nz = cz + dzDirs[d]
                if (nx < 0 || nx >= w || nz < 0 || nz >= h) continue
                val nIdx = nz * w + nx
                if (closedStamp[nIdx] == stamp) continue
                if (!passable[nIdx] && nIdx != goalIdx && nIdx != startIdx) continue
                if (d >= 4) {
                    val adj1 = cz * w + nx
                    val adj2 = nz * w + cx
                    if (!passable[adj1] || !passable[adj2]) continue
                }
                val tentG = curG + if (useFine) stepCosts[d] else 1
                val prevG = if (gStamp[nIdx] == stamp) gScore[nIdx] else Int.MAX_VALUE
                if (tentG < prevG) {
                    gScore[nIdx] = tentG
                    gStamp[nIdx] = stamp
                    val hDx = abs(gx - nx)
                    val hDz = abs(gz - nz)
                    val hDist = if (useFine) {
                        val mn = if (hDx < hDz) hDx else hDz
                        val mx = if (hDx > hDz) hDx else hDz
                        mn * 14 + (mx - mn) * 10
                    } else {
                        hDx + hDz
                    }
                    parent[nIdx] = cur
                    heapPush(nIdx, tentG + hDist)
                    if (hDist < bestH) {
                        bestH = hDist
                        bestIdx = nIdx
                    }
                }
            }
        }

        val endIdx = if (found) goalIdx else bestIdx
        if (endIdx == startIdx) return 0

        var len = 0
        var node = endIdx
        while (node != startIdx && len < maxExpand + 4) {
            if (len >= astarRevPath.size) {
                astarRevPath = astarRevPath.copyOf(astarRevPath.size * 2)
            }
            astarRevPath[len++] = node
            if (gStamp[node] != stamp) break
            node = parent[node]
        }
        return len
    }

    /**
     * Writes an allocation-free path into [enemy.pathNodes], reusing cached nodes when unchanged.
     */
    fun computeEnemyPathInto(
        floor: DungeonFloor,
        passable: BooleanArray,
        enemy: EnemySim,
        startX: Float, startZ: Float,
        goalX: Float, goalZ: Float,
        stepMeters: Float
    ): Int {
        val useFine = floor.level1 != null
        val subs = if (useFine) LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else 1
        val w = floor.width * subs
        val h = floor.height * subs
        val step = floor.cellSizeMeters / subs
        val sx = kotlin.math.floor(startX / step).toInt().coerceIn(0, w - 1)
        val sz = kotlin.math.floor(startZ / step).toInt().coerceIn(0, h - 1)
        val gx = kotlin.math.floor(goalX / step).toInt().coerceIn(0, w - 1)
        val gz = kotlin.math.floor(goalZ / step).toInt().coerceIn(0, h - 1)

        if (sx == gx && sz == gz) {
            enemy.pathLength = 0
            enemy.pathIndex = 0
            enemy.pathStartTx = sx
            enemy.pathStartTz = sz
            enemy.pathGoalTx = gx
            enemy.pathGoalTz = gz
            enemy.pathStepMeters = stepMeters
            enemy.pathGridW = w
            return 0
        }

        if (enemy.pathLength > 0 &&
            enemy.pathGridW == w &&
            enemy.pathStartTx == sx &&
            enemy.pathStartTz == sz &&
            enemy.pathGoalTx == gx &&
            enemy.pathGoalTz == gz &&
            enemy.pathIndex < enemy.pathLength
        ) {
            return enemy.pathLength
        }

        val len = runAstarIntoRevBuffer(passable, sx, sz, gx, gz, w, h, useFine)
        if (enemy.pathNodes.size < len) {
            enemy.pathNodes = IntArray(maxOf(64, len))
        }
        val dst = enemy.pathNodes
        val rev = astarRevPath
        for (i in 0 until len) {
            dst[i] = rev[len - 1 - i]
        }
        enemy.pathLength = len
        enemy.pathIndex = 0
        enemy.pathGridW = w
        enemy.pathStepMeters = stepMeters
        enemy.pathStartTx = sx
        enemy.pathStartTz = sz
        enemy.pathGoalTx = gx
        enemy.pathGoalTz = gz
        return len
    }
}
