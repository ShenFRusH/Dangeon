package com.example.game

import kotlin.math.sqrt

/**
 * Allocation-free controller for the always-on line-of-sight shader cutaway
 * and smooth per-building roof hide on Location 1 («Кладбище»).
 *
 * Uses GL coordinate convention (`x`, `y` up, `z` south), converting
 * `Level1Data` ground-plane `(x, y)` and elevation `z` directly.
 */
class CutawayController {
    var targetX: Float = 0f
        private set
    var targetY: Float = 0f
        private set
    var targetZ: Float = 0f
        private set

    var dirX: Float = 0f
        private set
    var dirY: Float = -0.70710677f
        private set
    var dirZ: Float = -0.70710677f
        private set

    var heroFloorY: Float = 0f
        private set
    var activeRInner: Float = Level1Config.CUT_RADIUS_INNER_M
        private set
    var activeROuter: Float = Level1Config.CUT_RADIUS_OUTER_M
        private set

    var insideCrypt: Boolean = false
        private set
    var insideStorehouse: Boolean = false
        private set
    val insideBuilding: Boolean
        get() = insideCrypt || insideStorehouse

    var cryptRoofHide: Float = 0f
        private set
    var storeRoofHide: Float = 0f
        private set

    fun reset() {
        insideCrypt = false
        insideStorehouse = false
        cryptRoofHide = 0f
        storeRoofHide = 0f
        activeRInner = Level1Config.CUT_RADIUS_INNER_M
        activeROuter = Level1Config.CUT_RADIUS_OUTER_M
    }

    fun update(
        l1: Level1Data,
        camEyeX: Float,
        camEyeY: Float,
        camEyeZ: Float,
        heroX: Float,
        heroZ: Float,
        dt: Float,
        rInnerOutside: Float = Level1Config.CUT_RADIUS_INNER_M,
        rOuterOutside: Float = Level1Config.CUT_RADIUS_OUTER_M,
        rInnerInside: Float = Level1Config.CUT_RADIUS_INSIDE_INNER_M,
        rOuterInside: Float = Level1Config.CUT_RADIUS_INSIDE_OUTER_M,
        roofFadeSec: Float = Level1Config.ROOF_FADE_SEC
    ) {
        val floorY = computeHeroFloorY(l1, heroX, heroZ)
        heroFloorY = floorY

        targetX = heroX
        targetY = floorY + TARGET_HEIGHT_FRACTION * HERO_MODEL_HEIGHT
        targetZ = heroZ

        // Camera forward direction pointing from camera eye toward hero target
        val vx = targetX - camEyeX
        val vy = targetY - camEyeY
        val vz = targetZ - camEyeZ
        val len = sqrt(vx * vx + vy * vy + vz * vz)
        if (len > 1e-5f) {
            val inv = 1f / len
            dirX = vx * inv
            dirY = vy * inv
            dirZ = vz * inv
        }

        val c = l1.crypt
        val s = l1.storehouse
        insideCrypt = isInsideBuilding(heroX, heroZ, c.minX, c.minY, c.maxX, c.maxY, BUILDING_MARGIN_M)
        insideStorehouse = isInsideBuilding(heroX, heroZ, s.minX, s.minY, s.maxX, s.maxY, BUILDING_MARGIN_M)

        val stepDt = dt.coerceAtLeast(0f)
        cryptRoofHide = stepRoofHide(cryptRoofHide, insideCrypt, stepDt, roofFadeSec)
        storeRoofHide = stepRoofHide(storeRoofHide, insideStorehouse, stepDt, roofFadeSec)

        if (insideBuilding) {
            activeRInner = rInnerInside.coerceAtLeast(0f)
            activeROuter = rOuterInside.coerceAtLeast(activeRInner + MIN_RADIUS_SPAN_M)
        } else {
            activeRInner = rInnerOutside.coerceAtLeast(0f)
            activeROuter = rOuterOutside.coerceAtLeast(activeRInner + MIN_RADIUS_SPAN_M)
        }
    }

    companion object {
        const val HERO_MODEL_HEIGHT = 1.73f
        const val TARGET_HEIGHT_FRACTION = 0.9f
        const val BUILDING_MARGIN_M = 0.5f
        const val FRONT_FADE_M = 0.6f
        const val MIN_RADIUS_SPAN_M = 0.001f

        /** Classic 4×4 Bayer ordered-dithering indices (0..15). */
        val BAYER_4X4 = intArrayOf(
            0, 8, 2, 10,
            12, 4, 14, 6,
            3, 11, 1, 9,
            15, 7, 13, 5
        )

        /** Threshold in `[0.03125, 0.96875]` matching the `GL_LUMINANCE` 4×4 Bayer texture. */
        fun bayerThreshold4x4(fragX: Int, fragY: Int): Float {
            val x = fragX and 3
            val y = fragY and 3
            return (BAYER_4X4[y * 4 + x] + 0.5f) / 16f
        }

        fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val safeEdge1 = if (edge1 <= edge0) edge0 + MIN_RADIUS_SPAN_M else edge1
            val t = ((x - edge0) / (safeEdge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /** Pure-Kotlin mirror of the fragment shader LOS cylinder factor `k` in `[0, 1]`. */
        fun computeLosCutFactor(
            worldX: Float, worldY: Float, worldZ: Float,
            targetX: Float, targetY: Float, targetZ: Float,
            dirX: Float, dirY: Float, dirZ: Float,
            behindMarginM: Float,
            rInnerM: Float,
            rOuterM: Float
        ): Float {
            val relX = worldX - targetX
            val relY = worldY - targetY
            val relZ = worldZ - targetZ
            val along = relX * dirX + relY * dirY + relZ * dirZ
            val perpX = relX - dirX * along
            val perpY = relY - dirY * along
            val perpZ = relZ - dirZ * along
            val r = sqrt(perpX * perpX + perpY * perpY + perpZ * perpZ)
            val front = ((-along - behindMarginM) / FRONT_FADE_M).coerceIn(0f, 1f)
            val safeOuter = rOuterM.coerceAtLeast(rInnerM + MIN_RADIUS_SPAN_M)
            return (1f - smoothstep(rInnerM, safeOuter, r)) * front
        }

        fun isFragmentInLosZone(
            worldX: Float, worldY: Float, worldZ: Float,
            targetX: Float, targetY: Float, targetZ: Float,
            dirX: Float, dirY: Float, dirZ: Float,
            floorY: Float,
            floorBandM: Float,
            behindMarginM: Float,
            rInnerM: Float,
            rOuterM: Float,
            bayerThreshold: Float
        ): Boolean {
            if (worldY <= floorY + floorBandM) return false
            val k = computeLosCutFactor(
                worldX, worldY, worldZ,
                targetX, targetY, targetZ,
                dirX, dirY, dirZ,
                behindMarginM, rInnerM, rOuterM
            )
            return k > bayerThreshold
        }

        fun isInsideBuilding(
            heroX: Float,
            heroZ: Float,
            minX: Float,
            minY: Float,
            maxX: Float,
            maxY: Float,
            marginM: Float = BUILDING_MARGIN_M
        ): Boolean =
            heroX >= minX - marginM &&
                heroX <= maxX + marginM &&
                heroZ >= minY - marginM &&
                heroZ <= maxY + marginM

        fun stepRoofHide(current: Float, inside: Boolean, dt: Float, fadeSec: Float): Float {
            val target = if (inside) 1f else 0f
            if (fadeSec <= 0.001f) return target
            val delta = dt / fadeSec
            return if (inside) {
                (current + delta).coerceAtMost(1f)
            } else {
                (current - delta).coerceAtLeast(0f)
            }
        }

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

        /** Obstacles taller than the hero model that participate in the LOS cutaway. */
        fun isCuttableObstacle(o: ObstacleSim): Boolean = when (o.kind) {
            ObstacleKind.CRYPT_GATE,
            ObstacleKind.STOREHOUSE_DOOR -> o.alive
            ObstacleKind.BRICK_PILLAR,
            ObstacleKind.ENTRANCE_IRON_GATE -> true
            ObstacleKind.IRON_FENCE -> o.gridX < 0
            else -> false
        }
    }
}
