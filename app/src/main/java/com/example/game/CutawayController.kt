package com.example.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Allocation-free CPU occlusion tester and hysteresis controller for shader-based
 * cutaway slicing on Location 1 («Кладбище»).
 *
 * Uses GL coordinate convention on input/output positions (`x`, `y` up, `z` south),
 * while converting `Level1Data` ground-plane `(x, y)` and elevation `z` cleanly.
 */
class CutawayController {
    val pointX = FloatArray(POINT_COUNT)
    val pointY = FloatArray(POINT_COUNT)
    val pointZ = FloatArray(POINT_COUNT)
    val pointOccluded = BooleanArray(POINT_COUNT)

    var cutActive: Boolean = false
        private set
    var cutOnElapsedSec: Float = 0f
        private set
    var occludedCount: Int = 0
        private set
    var occlusionFraction: Float = 0f
        private set
    var cutY: Float = 0f
        private set
    var cutCenterX: Float = 0f
        private set
    var cutCenterZ: Float = 0f
        private set
    var cutHalfSizeMeters: Float = Level1Config.CUT_HALF_SIZE_CELLS * LEVEL1_CONFIG.cellSizeMeters
        private set
    var heroFloorY: Float = 0f
        private set

    fun reset() {
        cutActive = false
        cutOnElapsedSec = 0f
        occludedCount = 0
        occlusionFraction = 0f
        for (i in 0 until POINT_COUNT) {
            pointOccluded[i] = false
        }
    }

    fun update(
        l1: Level1Data,
        obstacles: List<ObstacleSim>,
        camEyeX: Float,
        camEyeY: Float,
        camEyeZ: Float,
        lookX: Float,
        lookZ: Float,
        heroX: Float,
        heroZ: Float,
        dt: Float
    ) {
        val cs = l1.cellSize
        val floorY = computeHeroFloorY(l1, heroX, heroZ)
        heroFloorY = floorY
        cutCenterX = heroX
        cutCenterZ = heroZ
        cutHalfSizeMeters = Level1Config.CUT_HALF_SIZE_CELLS * cs
        cutY = floorY + Level1Config.CUT_HEIGHT_CELLS * cs

        // Right vector perpendicular to camera forward vector on horizontal plane:
        // right = normalize(cross(camForward, up)) = normalize(-fwdZ, 0, fwdX)
        val fwdX = lookX - camEyeX
        val fwdZ = lookZ - camEyeZ
        val lenXZ = hypot(-fwdZ, fwdX)
        val rightX: Float
        val rightZ: Float
        if (lenXZ > 1e-5f) {
            rightX = -fwdZ / lenXZ
            rightZ = fwdX / lenXZ
        } else {
            rightX = 1f
            rightZ = 0f
        }

        // Populate 9 control points: 3 heights (0.15H, 0.50H, 0.90H) x 3 lateral offsets (-0.25, 0, +0.25)
        var idx = 0
        for (hi in 0 until 3) {
            val py = floorY + HERO_MODEL_HEIGHT * HEIGHT_FRACTIONS[hi]
            for (wi in 0 until 3) {
                val off = LATERAL_OFFSETS_METERS[wi]
                pointX[idx] = heroX + rightX * off
                pointY[idx] = py
                pointZ[idx] = heroZ + rightZ * off
                pointOccluded[idx] = false
                idx++
            }
        }

        val heroTopY = floorY + HERO_MODEL_HEIGHT
        val maxCheckDistSq = OCCLUDER_CHECK_RADIUS_METERS * OCCLUDER_CHECK_RADIUS_METERS

        // Pre-test building distance once per frame (exact AABB-to-hero XZ distance)
        val crypt = l1.crypt
        val cryptCheck = distSqToAabbXZ(heroX, heroZ, crypt.minX - 0.6f, crypt.minY - 0.6f, crypt.maxX + 0.6f, crypt.maxY + 0.6f) <= maxCheckDistSq &&
            (crypt.floorZ + crypt.wallHeight + 1.35f) > heroTopY
        val store = l1.storehouse
        val storeCheck = distSqToAabbXZ(heroX, heroZ, store.minX - 0.5f, store.minY - 0.5f, store.maxX + 0.5f, store.maxY + 0.5f) <= maxCheckDistSq &&
            (store.floorZ + store.wallHeight + 1.05f) > heroTopY

        var hits = 0
        for (pi in 0 until POINT_COUNT) {
            val px = pointX[pi]
            val py = pointY[pi]
            val pz = pointZ[pi]

            var occluded = false

            // 1. Trees within 12m radius of hero
            val trees = l1.trees
            for (ti in trees.indices) {
                val t = trees[ti]
                val dx = t.x - heroX
                val dz = t.y - heroZ
                if (dx * dx + dz * dz > maxCheckDistSq) continue
                if (segmentHitsTree(camEyeX, camEyeY, camEyeZ, px, py, pz, t, heroTopY)) {
                    occluded = true
                    break
                }
            }

            // 2. Crypt walls & pitched roof
            if (!occluded && cryptCheck) {
                if (segmentHitsCrypt(camEyeX, camEyeY, camEyeZ, px, py, pz, crypt, cs, heroTopY)) {
                    occluded = true
                }
            }

            // 3. Storehouse walls & pitched roof
            if (!occluded && storeCheck) {
                if (segmentHitsStorehouse(camEyeX, camEyeY, camEyeZ, px, py, pz, store, cs, heroTopY)) {
                    occluded = true
                }
            }

            // 4. Tall obstacles above hero height (gates, perimeter fence, brick pillars)
            if (!occluded) {
                for (oi in obstacles.indices) {
                    val o = obstacles[oi]
                    if (!isCuttableObstacle(o)) continue
                    val gy = l1.terrainZ(o.x, o.z)
                    val extraH = when (o.kind) {
                        ObstacleKind.ENTRANCE_IRON_GATE -> 0.65f
                        ObstacleKind.BRICK_PILLAR -> 0.14f
                        else -> 0f
                    }
                    val topY = gy + o.height + extraH
                    if (topY <= heroTopY) continue
                    val c = abs(cos(o.rotY))
                    val s = abs(sin(o.rotY))
                    val hx = o.halfW * c + o.halfD * s
                    val hz = o.halfW * s + o.halfD * c
                    if (distSqToAabbXZ(heroX, heroZ, o.x - hx, o.z - hz, o.x + hx, o.z + hz) > maxCheckDistSq) continue
                    if (segmentHitsAabb3D(camEyeX, camEyeY, camEyeZ, px, py, pz, o.x - hx, gy, o.z - hz, o.x + hx, topY, o.z + hz)) {
                        occluded = true
                        break
                    }
                }
            }

            pointOccluded[pi] = occluded
            if (occluded) hits++
        }

        occludedCount = hits
        val fraction = hits.toFloat() / POINT_COUNT.toFloat()
        occlusionFraction = fraction

        // Hysteresis with minimum active time
        val stepDt = dt.coerceAtLeast(0f)
        if (fraction >= Level1Config.CUT_TRIGGER_FRACTION) {
            if (!cutActive) {
                cutActive = true
                cutOnElapsedSec = 0f
            } else {
                cutOnElapsedSec += stepDt
            }
        } else if (cutActive) {
            cutOnElapsedSec += stepDt
            if (cutOnElapsedSec >= Level1Config.CUT_MIN_ON_TIME_SEC && fraction < Level1Config.CUT_RELEASE_FRACTION) {
                cutActive = false
                cutOnElapsedSec = 0f
            }
        }
    }

    private fun segmentHitsTree(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        t: TreeData,
        heroTopY: Float
    ): Boolean {
        val sc = t.scale
        val trunkH = (if (t.species == TreeSpecies.OAK) 3.55f else 4.55f) * sc
        val baseY = t.z
        val trunkTopY = baseY + trunkH
        val crownMaxY = if (t.species == TreeSpecies.OAK) {
            baseY + trunkH * 0.70f + 2.80f * sc
        } else {
            baseY + 5.80f * sc
        }
        if (crownMaxY <= heroTopY && trunkTopY <= heroTopY) return false

        // Trunk cylinder
        val trunkR = t.trunkRadius.coerceAtLeast(0.23f)
        if (trunkTopY > heroTopY && segmentHitsCylinderY(ax, ay, az, bx, by, bz, t.x, t.y, trunkR, baseY, trunkTopY)) {
            return true
        }

        // Crown cylinder(s)
        return if (t.species == TreeSpecies.OAK) {
            val crownMinY = baseY + trunkH * 0.65f
            crownMaxY > heroTopY &&
                segmentHitsCylinderY(ax, ay, az, bx, by, bz, t.x, t.y, 1.55f * sc, crownMinY, crownMaxY)
        } else {
            val lowTop = baseY + 3.50f * sc
            val hitLow = lowTop > heroTopY &&
                segmentHitsCylinderY(ax, ay, az, bx, by, bz, t.x, t.y, 1.45f * sc, baseY + 1.28f * sc, lowTop)
            if (hitLow) return true
            crownMaxY > heroTopY &&
                segmentHitsCylinderY(ax, ay, az, bx, by, bz, t.x, t.y, 0.95f * sc, baseY + 3.40f * sc, crownMaxY)
        }
    }

    private fun segmentHitsCrypt(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        c: CryptData,
        cellSize: Float,
        heroTopY: Float
    ): Boolean {
        val fY = c.floorZ
        val topY = fY + c.wallHeight
        val baseY = fY - 0.85f
        val wt = 0.52f
        val wtH = wt * 0.5f
        val doorHalf = cellSize * 1.0f + 0.02f

        if (topY > heroTopY) {
            // West & East walls
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, c.minX - wtH, baseY, c.minY - wtH, c.minX + wtH, topY, c.maxY + wtH)) return true
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, c.maxX - wtH, baseY, c.minY - wtH, c.maxX + wtH, topY, c.maxY + wtH)) return true

            val doorOnNorth = c.doorFacingDirY < 0
            val doorWallMinZ = (if (doorOnNorth) c.minY else c.maxY) - wtH
            val doorWallMaxZ = (if (doorOnNorth) c.minY else c.maxY) + wtH
            val solidWallMinZ = (if (doorOnNorth) c.maxY else c.minY) - wtH
            val solidWallMaxZ = (if (doorOnNorth) c.maxY else c.minY) + wtH

            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, c.minX - wtH, baseY, solidWallMinZ, c.maxX + wtH, topY, solidWallMaxZ)) return true
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, c.minX - wtH, baseY, doorWallMinZ, c.doorX - doorHalf, topY, doorWallMaxZ)) return true
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, c.doorX + doorHalf, baseY, doorWallMinZ, c.maxX + wtH, topY, doorWallMaxZ)) return true
            // Lintel above doorway
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, c.doorX - doorHalf - 0.15f, fY + 2.55f, doorWallMinZ - 0.03f, c.doorX + doorHalf + 0.15f, topY, doorWallMaxZ + 0.03f)) return true
        }

        // Pitched roof approximated with lower eave + upper ridge slabs
        val oh = 0.50f
        val rx0 = c.minX - oh
        val rx1 = c.maxX + oh
        val rz0 = c.minY - oh
        val rz1 = c.maxY + oh
        val midY = topY + 0.68f
        val ridgeY = topY + 1.35f
        if (midY > heroTopY && segmentHitsAabb3D(ax, ay, az, bx, by, bz, rx0, topY - 0.14f, rz0, rx1, midY, rz1)) return true
        val inset = (rx1 - rx0) * 0.24f
        if (ridgeY > heroTopY && segmentHitsAabb3D(ax, ay, az, bx, by, bz, rx0 + inset, midY, rz0, rx1 - inset, ridgeY, rz1)) return true
        return false
    }

    private fun segmentHitsStorehouse(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        s: StorehouseData,
        cellSize: Float,
        heroTopY: Float
    ): Boolean {
        val fY = s.floorZ
        val topY = fY + s.wallHeight
        val baseY = fY - 0.80f
        val wt = 0.44f
        val wtH = wt * 0.5f
        val doorHalf = 0.5f * cellSize + 0.02f

        if (topY > heroTopY) {
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, s.minX - wtH, baseY, s.minY - wtH, s.minX + wtH, topY, s.maxY + wtH)) return true
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, s.maxX - wtH, baseY, s.minY - wtH, s.maxX + wtH, topY, s.maxY + wtH)) return true

            val doorOnNorth = s.doorFacingDirY < 0
            val doorWallMinZ = (if (doorOnNorth) s.minY else s.maxY) - wtH
            val doorWallMaxZ = (if (doorOnNorth) s.minY else s.maxY) + wtH
            val solidWallMinZ = (if (doorOnNorth) s.maxY else s.minY) - wtH
            val solidWallMaxZ = (if (doorOnNorth) s.maxY else s.minY) + wtH

            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, s.minX - wtH, baseY, solidWallMinZ, s.maxX + wtH, topY, solidWallMaxZ)) return true
            if (s.doorX - doorHalf > s.minX - wtH &&
                segmentHitsAabb3D(ax, ay, az, bx, by, bz, s.minX - wtH, baseY, doorWallMinZ, s.doorX - doorHalf, topY, doorWallMaxZ)
            ) return true
            if (s.maxX + wtH > s.doorX + doorHalf &&
                segmentHitsAabb3D(ax, ay, az, bx, by, bz, s.doorX + doorHalf, baseY, doorWallMinZ, s.maxX + wtH, topY, doorWallMaxZ)
            ) return true
            if (segmentHitsAabb3D(ax, ay, az, bx, by, bz, s.doorX - doorHalf - 0.12f, fY + 2.15f, doorWallMinZ - 0.03f, s.doorX + doorHalf + 0.12f, topY, doorWallMaxZ + 0.03f)) return true
        }

        val oh = 0.42f
        val rx0 = s.minX - oh
        val rx1 = s.maxX + oh
        val rz0 = s.minY - oh
        val rz1 = s.maxY + oh
        val midY = topY + 0.52f
        val ridgeY = topY + 1.05f
        if (midY > heroTopY && segmentHitsAabb3D(ax, ay, az, bx, by, bz, rx0, topY - 0.14f, rz0, rx1, midY, rz1)) return true
        val inset = (rx1 - rx0) * 0.24f
        if (ridgeY > heroTopY && segmentHitsAabb3D(ax, ay, az, bx, by, bz, rx0 + inset, midY, rz0, rx1 - inset, ridgeY, rz1)) return true
        return false
    }

    companion object {
        const val POINT_COUNT = 9
        const val HERO_MODEL_HEIGHT = 1.73f
        const val OCCLUDER_CHECK_RADIUS_METERS = 12.0f

        private val HEIGHT_FRACTIONS = floatArrayOf(0.15f, 0.50f, 0.90f)
        private val LATERAL_OFFSETS_METERS = floatArrayOf(-0.25f, 0f, 0.25f)

        fun computeHeroFloorY(l1: Level1Data, heroX: Float, heroZ: Float): Float {
            val c = l1.crypt
            if (heroX in c.minX..c.maxX && heroZ in c.minY..c.maxY) {
                return c.floorZ
            }
            val s = l1.storehouse
            if (heroX in s.minX..s.maxX && heroZ in s.minY..s.maxY) {
                return s.floorZ
            }
            return l1.terrainZ(heroX, heroZ)
        }

        /** Obstacles taller than the hero model that participate in cutaway & occlusion checks. */
        fun isCuttableObstacle(o: ObstacleSim): Boolean = when (o.kind) {
            ObstacleKind.CRYPT_GATE,
            ObstacleKind.STOREHOUSE_DOOR -> o.alive
            ObstacleKind.BRICK_PILLAR,
            ObstacleKind.ENTRANCE_IRON_GATE -> true
            ObstacleKind.IRON_FENCE -> o.gridX < 0
            else -> false
        }

        fun distSqToAabbXZ(px: Float, pz: Float, minX: Float, minZ: Float, maxX: Float, maxZ: Float): Float {
            val cx = px.coerceIn(minX, maxX)
            val cz = pz.coerceIn(minZ, maxZ)
            val dx = px - cx
            val dz = pz - cz
            return dx * dx + dz * dz
        }

        fun segmentHitsAabb3D(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            minX: Float, minY: Float, minZ: Float,
            maxX: Float, maxY: Float, maxZ: Float
        ): Boolean {
            var tMin = 0f
            var tMax = 1f

            val dx = bx - ax
            if (abs(dx) < 1e-6f) {
                if (ax < minX || ax > maxX) return false
            } else {
                val inv = 1f / dx
                var t1 = (minX - ax) * inv
                var t2 = (maxX - ax) * inv
                if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
                tMin = max(tMin, t1)
                tMax = min(tMax, t2)
                if (tMin > tMax) return false
            }

            val dy = by - ay
            if (abs(dy) < 1e-6f) {
                if (ay < minY || ay > maxY) return false
            } else {
                val inv = 1f / dy
                var t1 = (minY - ay) * inv
                var t2 = (maxY - ay) * inv
                if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
                tMin = max(tMin, t1)
                tMax = min(tMax, t2)
                if (tMin > tMax) return false
            }

            val dz = bz - az
            if (abs(dz) < 1e-6f) {
                if (az < minZ || az > maxZ) return false
            } else {
                val inv = 1f / dz
                var t1 = (minZ - az) * inv
                var t2 = (maxZ - az) * inv
                if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
                tMin = max(tMin, t1)
                tMax = min(tMax, t2)
                if (tMin > tMax) return false
            }

            return tMax >= 0f && tMin <= 1f && tMin <= tMax
        }

        fun segmentHitsCylinderY(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cz: Float, radius: Float,
            yMin: Float, yMax: Float
        ): Boolean {
            var tMin = 0f
            var tMax = 1f
            val dy = by - ay
            if (abs(dy) < 1e-6f) {
                if (ay < yMin || ay > yMax) return false
            } else {
                val inv = 1f / dy
                var ty0 = (yMin - ay) * inv
                var ty1 = (yMax - ay) * inv
                if (ty0 > ty1) { val tmp = ty0; ty0 = ty1; ty1 = tmp }
                tMin = max(tMin, ty0)
                tMax = min(tMax, ty1)
                if (tMin > tMax) return false
            }

            val dx = bx - ax
            val dz = bz - az
            val ox = ax - cx
            val oz = az - cz
            val a = dx * dx + dz * dz
            if (a < 1e-8f) {
                return ox * ox + oz * oz <= radius * radius
            }
            val b = ox * dx + oz * dz
            val c = ox * ox + oz * oz - radius * radius
            val disc = b * b - a * c
            if (disc < 0f) return false
            val sqrtD = sqrt(disc)
            val invA = 1f / a
            val tc0 = (-b - sqrtD) * invA
            val tc1 = (-b + sqrtD) * invA
            val lo = max(tMin, tc0)
            val hi = min(tMax, tc1)
            return lo <= hi && hi >= 0f && lo <= 1f
        }
    }
}
