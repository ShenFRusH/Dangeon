package com.example.game

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Stateless collision, geometry, and kinematic math system extracted from [DungeonSimulation].
 *
 * Contract: Operates strictly on explicit parameters (`floor`, positions, radii, deltas).
 * Zero allocations and zero access to mutable simulation state.
 * Thread-safety: @ThreadSafe (stateless object).
 */
object PhysicsSystem {
    private const val DEG_TO_RAD = (PI / 180.0).toFloat()

    fun distSqToRotatedBox(
        px: Float, pz: Float,
        bx: Float, bz: Float, yawRad: Float,
        halfW: Float, halfD: Float
    ): Float {
        val dx = px - bx
        val dz = pz - bz
        val lx: Float
        val lz: Float
        if (yawRad != 0f) {
            val c = cos(-yawRad)
            val s = sin(-yawRad)
            lx = dx * c + dz * s
            lz = -dx * s + dz * c
        } else {
            lx = dx
            lz = dz
        }
        val ox = lx - lx.coerceIn(-halfW, halfW)
        val oz = lz - lz.coerceIn(-halfD, halfD)
        return ox * ox + oz * oz
    }

    fun overlapsRotatedBox(
        px: Float, pz: Float, r: Float,
        bx: Float, bz: Float, yawRad: Float,
        halfW: Float, halfD: Float
    ): Boolean = distSqToRotatedBox(px, pz, bx, bz, yawRad, halfW, halfD) < r * r

    fun canStandWithoutProps(floor: DungeonFloor, x: Float, z: Float, r: Float): Boolean {
        val cs = floor.cellSizeMeters
        if (floor.level1 != null) {
            val worldW = floor.width * cs
            val worldH = floor.height * cs
            if (x - r < 0f || x + r > worldW || z - r < 0f || z + r > worldH) return false
        } else {
            if (!floor.isWalkable(kotlin.math.floor((x - r) / cs).toInt(), kotlin.math.floor((z - r) / cs).toInt()) ||
                !floor.isWalkable(kotlin.math.floor((x + r) / cs).toInt(), kotlin.math.floor((z - r) / cs).toInt()) ||
                !floor.isWalkable(kotlin.math.floor((x - r) / cs).toInt(), kotlin.math.floor((z + r) / cs).toInt()) ||
                !floor.isWalkable(kotlin.math.floor((x + r) / cs).toInt(), kotlin.math.floor((z + r) / cs).toInt())
            ) return false
        }
        val obs = floor.obstacles
        for (i in obs.indices) {
            if (obs[i].overlapsCircle(x, z, r)) return false
        }
        if (floor.level1 != null) {
            val torchR = LEVEL1_CONFIG.standingTorchRadius
            val minTorchSq = (torchR + r) * (torchR + r)
            val braziers = floor.braziers
            for (i in braziers.indices) {
                val b = braziers[i]
                if (!b.isFreeStanding) continue
                val dx = x - b.x
                val dz = z - b.z
                if (dx * dx + dz * dz < minTorchSq) return false
            }
        }
        return true
    }

    fun canStepTo(
        floor: DungeonFloor,
        currX: Float, currZ: Float,
        nextX: Float, nextZ: Float,
        r: Float,
        propCollisionRadius: Float = DungeonSimulation.PROP_COLLISION_RADIUS
    ): Boolean {
        if (!canStandWithoutProps(floor, nextX, nextZ, r)) return false
        val isL1 = floor.level1 != null
        val crateHalf = LEVEL1_CONFIG.crateHalfSize
        val minDist = propCollisionRadius + r
        val minDistSq = minDist * minDist
        val rSq = r * r
        val props = floor.props
        for (i in props.indices) {
            val p = props[i]
            if (!p.alive) continue
            if (isL1 || p.kind == PropKind.CRATE) {
                val yaw = p.rotY * DEG_TO_RAD
                val nextSq = distSqToRotatedBox(nextX, nextZ, p.x, p.z, yaw, crateHalf, crateHalf)
                if (nextSq < rSq) {
                    val currSq = distSqToRotatedBox(currX, currZ, p.x, p.z, yaw, crateHalf, crateHalf)
                    if (nextSq <= currSq) return false
                }
            } else {
                val ndx = nextX - p.x
                val ndz = nextZ - p.z
                val nextSq = ndx * ndx + ndz * ndz
                if (nextSq < minDistSq) {
                    val cdx = currX - p.x
                    val cdz = currZ - p.z
                    val currSq = cdx * cdx + cdz * cdz
                    if (nextSq <= currSq) return false
                }
            }
        }
        val chests = floor.chests
        if (chests.isNotEmpty()) {
            val cw = LEVEL1_CONFIG.chestHalfWidth
            val cd = LEVEL1_CONFIG.chestHalfDepth
            for (i in chests.indices) {
                val c = chests[i]
                val nextSq = distSqToRotatedBox(nextX, nextZ, c.x, c.z, c.yaw, cw, cd)
                if (nextSq < rSq) {
                    val currSq = distSqToRotatedBox(currX, currZ, c.x, c.z, c.yaw, cw, cd)
                    if (nextSq <= currSq) return false
                }
            }
        }
        return true
    }

    fun canStand(
        floor: DungeonFloor,
        x: Float, z: Float, r: Float,
        propCollisionRadius: Float = DungeonSimulation.PROP_COLLISION_RADIUS
    ): Boolean {
        if (!canStandWithoutProps(floor, x, z, r)) return false
        val isL1 = floor.level1 != null
        val crateHalf = LEVEL1_CONFIG.crateHalfSize
        val minDist = propCollisionRadius + r
        val minDistSq = minDist * minDist
        val props = floor.props
        for (i in props.indices) {
            val p = props[i]
            if (!p.alive) continue
            if (isL1 || p.kind == PropKind.CRATE) {
                if (overlapsRotatedBox(x, z, r, p.x, p.z, p.rotY * DEG_TO_RAD, crateHalf, crateHalf)) return false
            } else {
                val dx = x - p.x
                val dz = z - p.z
                if (dx * dx + dz * dz < minDistSq) return false
            }
        }
        val chests = floor.chests
        if (chests.isNotEmpty()) {
            val cw = LEVEL1_CONFIG.chestHalfWidth
            val cd = LEVEL1_CONFIG.chestHalfDepth
            for (i in chests.indices) {
                val c = chests[i]
                if (overlapsRotatedBox(x, z, r, c.x, c.z, c.yaw, cw, cd)) return false
            }
        }
        return true
    }

    fun moveHeroWithCollision(floor: DungeonFloor, hero: HeroSim, dx: Float, dz: Float) {
        val r = hero.radius
        val dist = hypot(dx, dz)
        if (dist < 0.00001f) {
            hero.touchingWall = false
            return
        }
        val maxStep = r * 0.5f
        val steps = ceil((dist / maxStep).toDouble()).toInt().coerceIn(1, 16)
        val sx = dx / steps
        val sz = dz / steps
        var blocked = false
        for (i in 0 until steps) {
            val nx = hero.x + sx
            if (canStepTo(floor, hero.x, hero.z, nx, hero.z, r)) {
                hero.x = nx
            } else {
                blocked = true
            }
            val nz = hero.z + sz
            if (canStepTo(floor, hero.x, hero.z, hero.x, nz, r)) {
                hero.z = nz
            } else {
                blocked = true
            }
        }
        hero.touchingWall = blocked
    }

    fun moveEnemyWithCollision(floor: DungeonFloor, e: EnemySim, dx: Float, dz: Float) {
        val r = e.kind.radius
        val nx = e.x + dx
        if (canStepTo(floor, e.x, e.z, nx, e.z, r)) e.x = nx else e.vx *= -0.2f
        val nz = e.z + dz
        if (canStepTo(floor, e.x, e.z, e.x, nz, r)) e.z = nz else e.vz *= -0.2f
    }

    fun normalizeAngle(a: Float): Float {
        var x = a
        val twoPi = (PI * 2.0).toFloat()
        while (x > PI.toFloat()) x -= twoPi
        while (x < -PI.toFloat()) x += twoPi
        return x
    }

    fun stepAngleToward(cur: Float, target: Float, maxStep: Float): Float {
        val diff = normalizeAngle(target - cur)
        return if (kotlin.math.abs(diff) <= maxStep) target else cur + kotlin.math.sign(diff) * maxStep
    }

    fun lerpAngle(a: Float, b: Float, t: Float): Float = a + normalizeAngle(b - a) * t

    fun pointNearSegment(px: Float, pz: Float, ax: Float, az: Float, bx: Float, bz: Float): Float {
        val abx = bx - ax
        val abz = bz - az
        val lenSq = abx * abx + abz * abz
        if (lenSq < 0.0001f) return sqrt((px - ax) * (px - ax) + (pz - az) * (pz - az))
        val t = (((px - ax) * abx + (pz - az) * abz) / lenSq).coerceIn(0f, 1f)
        val cx = ax + abx * t
        val cz = az + abz * t
        return sqrt((px - cx) * (px - cx) + (pz - cz) * (pz - cz))
    }
}
