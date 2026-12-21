package com.example.game

import com.example.model.Biome
import com.example.model.EnemyKind
import com.example.model.FloatingTextKind
import com.example.model.GearItem
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

const val TILE_VOID: Byte = 0
const val TILE_FLOOR: Byte = 1
const val TILE_WALL: Byte = 2

/**
 * Local oriented rectangle on the ground plane (X/Y in meters, relative to model origin, unrotated).
 * Used for exact multi-box colliders (e.g. grave base + curb/stele, entrance gate pillars + rail).
 */
data class LocalObb(
    val offsetX: Float,
    val offsetY: Float,
    val halfW: Float,
    val halfL: Float
)

/**
 * Real XY footprint of a grave model clipped to height Z in [0.0, 1.0] m (parts above 1m do not block).
 * Derived directly from assets/objects/graves/grave_01..06.obj.
 */
data class GraveColliderSpec(
    val width: Float,
    val length: Float,
    val centerOffsetX: Float,
    val centerOffsetY: Float,
    val boxes: List<LocalObb>
)

/** Exact Z in [0.0, 1.0] m XY collider projections for grave_01.obj .. grave_06.obj (no cell/sector padding). */
val GRAVE_COLLIDER_SPECS: List<GraveColliderSpec> = listOf(
    // grave_01: cross on plinth (Z clipped at 1.0m from 1.08m) + 3-sided curb surround
    GraveColliderSpec(
        width = 0.78f,
        length = 1.64f,
        centerOffsetX = 0.0f,
        centerOffsetY = 0.03f,
        boxes = listOf(
            LocalObb(offsetX = 0.0f, offsetY = -0.58f, halfW = 0.34f, halfL = 0.21f),
            LocalObb(offsetX = 0.0f, offsetY = 0.185f, halfW = 0.39f, halfL = 0.665f)
        )
    ),
    // grave_02: full flat sarcophagus slab (max Z = 0.69m)
    GraveColliderSpec(
        width = 0.96f,
        length = 1.82f,
        centerOffsetX = 0.0f,
        centerOffsetY = 0.0f,
        boxes = listOf(
            LocalObb(offsetX = 0.0f, offsetY = 0.0f, halfW = 0.48f, halfL = 0.91f)
        )
    ),
    // grave_03: obelisk pedestal (Z clipped at 1.0m from 1.16m) + lower ledger slab
    GraveColliderSpec(
        width = 0.68f,
        length = 1.695f,
        centerOffsetX = 0.0f,
        centerOffsetY = 0.0075f,
        boxes = listOf(
            LocalObb(offsetX = 0.0f, offsetY = -0.52f, halfW = 0.32f, halfL = 0.32f),
            LocalObb(offsetX = 0.0f, offsetY = 0.28f, halfW = 0.34f, halfL = 0.575f)
        )
    ),
    // grave_04: tilted slab (clipped to Z >= 0.0m, max Z = 0.587m) + stele inside slab footprint
    GraveColliderSpec(
        width = 0.86f,
        length = 1.7143f,
        centerOffsetX = 0.0f,
        centerOffsetY = 0.0867f,
        boxes = listOf(
            LocalObb(offsetX = 0.0f, offsetY = 0.0867f, halfW = 0.43f, halfL = 0.8572f)
        )
    ),
    // grave_05: narrow headstone plinth (stele clipped at 1.0m from 1.03m) + wider tomb block
    GraveColliderSpec(
        width = 0.82f,
        length = 1.59f,
        centerOffsetX = 0.0f,
        centerOffsetY = 0.075f,
        boxes = listOf(
            LocalObb(offsetX = 0.0f, offsetY = -0.58f, halfW = 0.33f, halfL = 0.14f),
            LocalObb(offsetX = 0.0f, offsetY = 0.18f, halfW = 0.41f, halfL = 0.69f)
        )
    ),
    // grave_06: headstone plinth (stele clipped at 1.0m from 1.02m) + side curbs + narrow footstone
    GraveColliderSpec(
        width = 0.74f,
        length = 1.56f,
        centerOffsetX = 0.0f,
        centerOffsetY = 0.03f,
        boxes = listOf(
            LocalObb(offsetX = 0.0f, offsetY = -0.58f, halfW = 0.37f, halfL = 0.17f),
            LocalObb(offsetX = 0.0f, offsetY = 0.08f, halfW = 0.365f, halfL = 0.62f),
            LocalObb(offsetX = 0.0f, offsetY = 0.74f, halfW = 0.22f, halfL = 0.07f)
        )
    )
)

/** Circle-vs-oriented-box test matching OpenGL Y-rotation (`Matrix.rotateM(..., yawDeg, 0, 1, 0)`). */
fun overlapsRotatedBox(
    px: Float, pz: Float, r: Float,
    bx: Float, bz: Float, yawRad: Float,
    halfW: Float, halfD: Float
): Boolean {
    val dx = px - bx
    val dz = pz - bz
    val lx: Float
    val lz: Float
    if (yawRad != 0f) {
        val c = kotlin.math.cos(-yawRad)
        val s = kotlin.math.sin(-yawRad)
        lx = dx * c + dz * s
        lz = -dx * s + dz * c
    } else {
        lx = dx
        lz = dz
    }
    val cx = lx.coerceIn(-halfW, halfW)
    val cz = lz.coerceIn(-halfD, halfD)
    val ox = lx - cx
    val oz = lz - cz
    return ox * ox + oz * oz < r * r
}

data class BrazierLight(
    val x: Float,
    val z: Float,
    val phase: Float,
    val wallNormalX: Float = 0f,
    val wallNormalZ: Float = 1f,
    val mountY: Float = 1.54f,
    val lit: Boolean = true,
    val isFreeStanding: Boolean = false
)

enum class PropKind {
    BARREL,
    CRATE
}

class PropSim(
    val id: Int,
    val kind: PropKind,
    val x: Float,
    val z: Float,
    var alive: Boolean = true,
    val rotY: Float = 0f,
    var lootKind: LootKind? = null,
    var lootAmount: Int = 0,
    var lootItem: GearItem? = null,
    var hp: Float = LEVEL1_CONFIG.crateHp
)

enum class ObstacleMaterial {
    STONE,
    WOOD,
    METAL
}

enum class ObstacleKind(val material: ObstacleMaterial) {
    RUBBLE(ObstacleMaterial.STONE),
    WOOD_FENCE(ObstacleMaterial.WOOD),
    IRON_FENCE(ObstacleMaterial.METAL),
    BRICK_PILLAR(ObstacleMaterial.STONE),
    WALL_SEGMENT(ObstacleMaterial.STONE),
    STOREHOUSE_DOOR(ObstacleMaterial.WOOD),
    CRYPT_GATE(ObstacleMaterial.WOOD),
    ENTRANCE_IRON_GATE(ObstacleMaterial.METAL),
    TREE_TRUNK(ObstacleMaterial.WOOD),
    GRAVE_STONE(ObstacleMaterial.STONE),
    BOULDER(ObstacleMaterial.STONE),
    STUMP(ObstacleMaterial.WOOD),
    FALLEN_LOG(ObstacleMaterial.WOOD)
}

class ObstacleSim(
    val id: Int,
    val kind: ObstacleKind,
    val x: Float,
    val z: Float,
    val halfW: Float,
    val halfD: Float,
    val height: Float,
    val rotY: Float = 0f,
    var storedWeapon: GearItem? = null,
    val isDestructible: Boolean = isDestructibleKind(kind),
    var hp: Float = defaultHpForKind(kind),
    var alive: Boolean = true,
    var breakAnim: Float = 0f,
    var hitShake: Float = 0f,
    var storedGear: GearItem? = null,
    var storedGold: Int = 0,
    var storedIron: Int = 0,
    var storedBandages: Int = 0,
    val playerOnlyDamage: Boolean = isPlayerOnlyDamageKind(kind),
    val variant: Int = 0,
    // Auto-tiled block fence metadata (v1.2.1): N=1 (-Y), E=2 (+X), S=4 (+Y), W=8 (-X)
    var fenceMask: Int = 0,
    val gridX: Int = -1,
    val gridY: Int = -1,
    val cellHalfLen: Float = 1.0f,
    val hasCornerTorch: Boolean = false,
    // Exact multi-box colliders relative to (x, z), rotated by rotY (v1.2.2)
    val subBoxes: List<LocalObb> = emptyList()
) {
    val hasDebris: Boolean get() = isDestructible && !alive

    val effectiveHeight: Float
        get() = when {
            alive -> height
            else -> 0f
        }

    fun fencePostHalf(): Float = when {
        hasCornerTorch -> LEVEL1_CONFIG.cornerTorchPostHalf
        kind == ObstacleKind.WOOD_FENCE -> LEVEL1_CONFIG.woodFencePostHalf
        else -> LEVEL1_CONFIG.ironFencePostHalf
    }

    fun fenceRailHalf(): Float =
        if (kind == ObstacleKind.WOOD_FENCE) LEVEL1_CONFIG.woodFenceRailHalfThickness
        else LEVEL1_CONFIG.ironFenceRailHalfThickness

    fun fenceCollisionHalfThickness(): Float =
        max(
            LEVEL1_CONFIG.cornerTorchPostHalf,
            max(LEVEL1_CONFIG.woodFencePostHalf, max(LEVEL1_CONFIG.ironFencePostHalf, fenceRailHalf()))
        )

    /** Conservative world-space AABB half-extents for spatial rasterization into the fine nav grid. */
    fun boundingHalfExtents(): Pair<Float, Float> {
        if ((kind == ObstacleKind.WOOD_FENCE || kind == ObstacleKind.IRON_FENCE) && gridX >= 0) {
            val pr = fencePostHalf()
            val rt = fenceCollisionHalfThickness()
            val hx = if ((fenceMask and (FENCE_W or FENCE_E)) != 0) cellHalfLen else max(pr, rt)
            val hz = if ((fenceMask and (FENCE_N or FENCE_S)) != 0) cellHalfLen else max(pr, rt)
            return hx to hz
        }
        if (subBoxes.isNotEmpty()) {
            var maxLocalX = 0f
            var maxLocalZ = 0f
            for (i in subBoxes.indices) {
                val b = subBoxes[i]
                val ax = kotlin.math.abs(b.offsetX) + b.halfW
                val az = kotlin.math.abs(b.offsetY) + b.halfL
                if (ax > maxLocalX) maxLocalX = ax
                if (az > maxLocalZ) maxLocalZ = az
            }
            if (rotY == 0f) return maxLocalX to maxLocalZ
            val c = kotlin.math.abs(kotlin.math.cos(rotY))
            val s = kotlin.math.abs(kotlin.math.sin(rotY))
            return (maxLocalX * c + maxLocalZ * s) to (maxLocalX * s + maxLocalZ * c)
        }
        if (rotY == 0f || kind == ObstacleKind.TREE_TRUNK) return halfW to halfD
        val c = kotlin.math.abs(kotlin.math.cos(rotY))
        val s = kotlin.math.abs(kotlin.math.sin(rotY))
        return (halfW * c + halfD * s) to (halfW * s + halfD * c)
    }

    private fun overlapsAabbLocal(lx: Float, lz: Float, x0: Float, x1: Float, z0: Float, z1: Float, r: Float): Boolean {
        val cx = lx.coerceIn(x0, x1)
        val cz = lz.coerceIn(z0, z1)
        val dx = lx - cx
        val dz = lz - cz
        return dx * dx + dz * dz < r * r
    }

    fun overlapsCircle(cx: Float, cz: Float, r: Float): Boolean {
        if (!alive) return false // Broken doors, fences, and crates leave zero collision
        if (kind == ObstacleKind.TREE_TRUNK) {
            val dx = cx - x
            val dz = cz - z
            val rr = halfW + r
            return dx * dx + dz * dz < rr * rr
        }
        if ((kind == ObstacleKind.WOOD_FENCE || kind == ObstacleKind.IRON_FENCE) && gridX >= 0) {
            // Use one rail thickness across all fence segments to avoid collision steps.
            val lx = cx - x
            val lz = cz - z
            val postR = fencePostHalf()
            if (overlapsAabbLocal(lx, lz, -postR, postR, -postR, postR, r)) return true
            val stripT = fenceCollisionHalfThickness()
            val arm = cellHalfLen
            val m = fenceMask
            if ((m and FENCE_N) != 0 && overlapsAabbLocal(lx, lz, -stripT, stripT, -arm, 0f, r)) return true
            if ((m and FENCE_S) != 0 && overlapsAabbLocal(lx, lz, -stripT, stripT, 0f, arm, r)) return true
            if ((m and FENCE_W) != 0 && overlapsAabbLocal(lx, lz, -arm, 0f, -stripT, stripT, r)) return true
            if ((m and FENCE_E) != 0 && overlapsAabbLocal(lx, lz, 0f, arm, -stripT, stripT, r)) return true
            return false
        }
        if (subBoxes.isNotEmpty()) {
            val dx = cx - x
            val dz = cz - z
            val lx: Float
            val lz: Float
            if (rotY != 0f) {
                val c = kotlin.math.cos(-rotY)
                val s = kotlin.math.sin(-rotY)
                lx = dx * c + dz * s
                lz = -dx * s + dz * c
            } else {
                lx = dx
                lz = dz
            }
            for (i in subBoxes.indices) {
                val b = subBoxes[i]
                if (overlapsAabbLocal(lx, lz, b.offsetX - b.halfW, b.offsetX + b.halfW, b.offsetY - b.halfL, b.offsetY + b.halfL, r)) {
                    return true
                }
            }
            return false
        }
        if (rotY != 0f) {
            return overlapsRotatedBox(cx, cz, r, x, z, rotY, halfW, halfD)
        }
        val closestX = cx.coerceIn(x - halfW, x + halfW)
        val closestZ = cz.coerceIn(z - halfD, z + halfD)
        val dx = cx - closestX
        val dz = cz - closestZ
        return dx * dx + dz * dz < r * r
    }

    fun overlapsAabb(cx: Float, cz: Float, r: Float): Boolean {
        if (!alive) return false
        return overlapsCircle(cx, cz, r)
    }

    companion object {
        const val FENCE_N = 1 // -Y / -Z_gl
        const val FENCE_E = 2 // +X
        const val FENCE_S = 4 // +Y / +Z_gl
        const val FENCE_W = 8 // -X

        fun isDestructibleKind(kind: ObstacleKind): Boolean = when (kind) {
            ObstacleKind.WOOD_FENCE,
            ObstacleKind.STOREHOUSE_DOOR,
            ObstacleKind.CRYPT_GATE -> true
            else -> false
        }

        fun isPlayerOnlyDamageKind(kind: ObstacleKind): Boolean = when (kind) {
            ObstacleKind.STOREHOUSE_DOOR,
            ObstacleKind.CRYPT_GATE -> true
            else -> false
        }

        fun defaultHpForKind(kind: ObstacleKind): Float = when (kind) {
            ObstacleKind.WOOD_FENCE -> LEVEL1_CONFIG.woodFenceHp
            ObstacleKind.STOREHOUSE_DOOR -> LEVEL1_CONFIG.storehouseDoorHp
            ObstacleKind.CRYPT_GATE -> LEVEL1_CONFIG.cryptGateHp
            else -> 20f
        }
    }
}

class ChestSim(
    val id: Int,
    val x: Float,
    val z: Float,
    val yaw: Float = 0f,
    val guaranteedNextLevel: Boolean = false,
    var opened: Boolean = false,
    var openAnim: Float = 0f
)

class TorchPickupSim(
    val x: Float,
    val z: Float,
    var picked: Boolean = false
)

// =========================================================================
// Pure-data Level 1 structures (Ground plane X/Y, vertical +Z up)
// =========================================================================

enum class GraveOrientation { HORIZONTAL, VERTICAL }
enum class FenceMode { WOOD, IRON, NONE }
enum class TreeSpecies { OAK, SPRUCE }
enum class NaturePropKind { BOULDER, STUMP, FALLEN_LOG, DRY_BUSH }
enum class SectorKind { SPAWN, CRYPT, STOREHOUSE, GRAVES, TREES, EMPTY }

data class GraveBlockData(
    val id: Int,
    val cellX: Int,
    val cellY: Int,
    val widthCells: Int,
    val heightCells: Int,
    val orientation: GraveOrientation,
    val fenceMode: FenceMode,
    val litCornerIndex: Int
)

data class GraveData(
    val x: Float,
    val y: Float,
    val z: Float,
    val variant: Int,
    val yawDeg: Float,
    val halfWidth: Float,
    val halfDepth: Float,
    val centerOffsetX: Float = 0f,
    val centerOffsetY: Float = 0f,
    val subBoxes: List<LocalObb> = emptyList()
)

data class TreeBlockData(
    val id: Int,
    val cellX: Int,
    val cellY: Int,
    val widthCells: Int,
    val heightCells: Int,
    val species: TreeSpecies
)

data class TreeData(
    val x: Float,
    val y: Float,
    val z: Float,
    val species: TreeSpecies,
    val scale: Float,
    val yawDeg: Float,
    val trunkRadius: Float,
    val isOuterForest: Boolean = false
)

data class NaturePropData(
    val x: Float,
    val y: Float,
    val z: Float,
    val kind: NaturePropKind,
    val scale: Float,
    val yawDeg: Float,
    val halfW: Float,
    val halfD: Float,
    val variant: Int = 0
)

data class CryptData(
    val cellX: Int,
    val cellY: Int,
    val widthCells: Int,
    val depthCells: Int,
    val floorZ: Float,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val doorX: Float,
    val doorY: Float,
    val doorFacingDirY: Int, // -1 (north/up) or +1 (south/down)
    val stairTopX: Float,
    val stairTopY: Float,
    val stairBottomX: Float,
    val stairBottomY: Float,
    val stairWidth: Float,
    val wallHeight: Float = 3.5f
)

data class StorehouseData(
    val cellX: Int,
    val cellY: Int,
    val widthCells: Int,
    val depthCells: Int,
    val floorZ: Float,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val doorX: Float,
    val doorY: Float,
    val doorFacingDirY: Int,
    val wallHeight: Float = 2.8f
)

data class EntranceGateData(
    val x: Float,
    val y: Float,
    val z: Float,
    val horizontal: Boolean,
    val widthMeters: Float
)

data class Level1Data(
    val seed: Long,
    val gridWidth: Int,
    val gridHeight: Int,
    val cellSize: Float,
    val samplesPerCell: Int,
    val heightSamplesW: Int,
    val heightSamplesH: Int,
    val sampleStepMeters: Float,
    val skirtMeters: Float,
    val heightGrid: FloatArray,   // +Z up in meters
    val splatWeights: FloatArray, // 4 floats/sample: mud01, autumnGrass01, fallenLeaves01, wetMud02
    val walkableMask: BooleanArray,
    val spawnX: Float,
    val spawnY: Float,
    val spawnZ: Float,
    val entranceGate: EntranceGateData,
    val crypt: CryptData,
    val storehouse: StorehouseData,
    val graveBlocks: List<GraveBlockData>,
    val graves: List<GraveData>,
    val treeBlocks: List<TreeBlockData>,
    val trees: List<TreeData>,
    val paths: List<List<Pair<Float, Float>>>,
    val sectorSize: Int = 14,
    val sectorCols: Int = 6,
    val sectorRows: Int = 6,
    val sectorOriginXCells: Int = 2,
    val sectorOriginYCells: Int = 2,
    val sectorGapCells: Int = 2,
    val sectorKinds: List<SectorKind> = emptyList(),
    val mergedGraveSectorIndices: Set<Int> = emptySet(),
    val roadMask: BooleanArray = BooleanArray(gridWidth * gridHeight),
    val natureProps: List<NaturePropData> = emptyList()
) {
    val mapMetersW: Float get() = gridWidth * cellSize
    val mapMetersH: Float get() = gridHeight * cellSize

    /** Bilinear ground elevation +Z(x, y) in meters. */
    fun terrainZ(wx: Float, wy: Float): Float {
        val fx = ((wx + skirtMeters) / sampleStepMeters).coerceIn(0f, (heightSamplesW - 1.001f))
        val fy = ((wy + skirtMeters) / sampleStepMeters).coerceIn(0f, (heightSamplesH - 1.001f))
        val ix = fx.toInt()
        val iy = fy.toInt()
        val tx = fx - ix
        val ty = fy - iy
        val i00 = iy * heightSamplesW + ix
        val i10 = i00 + 1
        val i01 = i00 + heightSamplesW
        val i11 = i01 + 1
        val h0 = heightGrid[i00] * (1f - tx) + heightGrid[i10] * tx
        val h1 = heightGrid[i01] * (1f - tx) + heightGrid[i11] * tx
        return h0 * (1f - ty) + h1 * ty
    }

    /** Surface normal in X/Y/+Z coordinates from finite differences on the heightmap. */
    fun terrainNormalXyz(wx: Float, wy: Float): Triple<Float, Float, Float> {
        val eps = sampleStepMeters * 0.5f
        val dhdx = (terrainZ(wx + eps, wy) - terrainZ(wx - eps, wy)) / (2f * eps)
        val dhdy = (terrainZ(wx, wy + eps) - terrainZ(wx, wy - eps)) / (2f * eps)
        val nx = -dhdx
        val ny = -dhdy
        val nz = 1f
        val inv = 1f / sqrt(nx * nx + ny * ny + nz * nz)
        return Triple(nx * inv, ny * inv, nz * inv)
    }

    /** Maximum slope angle in degrees across the playable grid area. */
    fun maxPlayableSlopeDegrees(): Float {
        var maxGrad = 0f
        val minIdx = (skirtMeters / sampleStepMeters).toInt().coerceAtLeast(1)
        val maxIdxX = (heightSamplesW - 1 - minIdx).coerceAtLeast(minIdx)
        val maxIdxY = (heightSamplesH - 1 - minIdx).coerceAtLeast(minIdx)
        for (sy in minIdx until maxIdxY) {
            for (sx in minIdx until maxIdxX) {
                val idx = sy * heightSamplesW + sx
                val gx = (heightGrid[idx + 1] - heightGrid[idx]) / sampleStepMeters
                val gy = (heightGrid[idx + heightSamplesW] - heightGrid[idx]) / sampleStepMeters
                maxGrad = max(maxGrad, hypot(gx, gy))
            }
        }
        return Math.toDegrees(atan(maxGrad.toDouble())).toFloat()
    }
}

enum class EnemyAiState {
    IDLE,
    CHASE,
    WINDUP,
    RECOVER,
    STUNNED
}

enum class BossAttackPattern {
    SWEEP,
    SLAM,
    LUNGE
}

enum class EnemyAttackShape {
    CIRCLE,
    CONE,
    LINE
}

class EnemySim(
    val id: Int,
    val kind: EnemyKind,
    val displayName: String,
    var x: Float,
    var z: Float,
    var yaw: Float,
    var hp: Float,
    var maxHp: Float,
    val damage: Int,
    val armor: Int,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var state: EnemyAiState = EnemyAiState.IDLE,
    var stateTimer: Float = 0f,
    var attackCooldown: Float = 0.5f,
    var hitFlash: Float = 0f,
    var walkCycle: Float = 0f,
    var swingAnim: Float = 0f,
    var bleedTimer: Float = 0f,
    var bleedTickTimer: Float = 0f,
    var bleedDps: Float = 0f,
    var aggroed: Boolean = false,
    var bossPattern: BossAttackPattern = BossAttackPattern.SWEEP,
    var bossSummoned: Boolean = false,
    var aimDirX: Float = 0f,
    var aimDirZ: Float = 1f,
    var telegraphActive: Boolean = false,
    var telegraphProgress: Float = 0f,
    var telegraphRadius: Float = 1.6f,
    var telegraphLength: Float = 2.0f,
    var telegraphArcDeg: Float = 110f,
    var telegraphIsLine: Boolean = false,
    var telegraphIsCircle: Boolean = false,
    var telegraphIsCone: Boolean = false,
    var telegraphIsOverhead: Boolean = false,
    var attackShape: EnemyAttackShape = EnemyAttackShape.CONE,
    var pathTiles: List<Pair<Int, Int>> = emptyList(),
    var pathStepMeters: Float = 0f,
    var pathIndex: Int = 0,
    var pathTimer: Float = 0f,
    var pathGoalTx: Int = -1,
    var pathGoalTz: Int = -1,
    var pathStartTx: Int = -1,
    var pathStartTz: Int = -1,
    var pathNodes: IntArray = IntArray(0),
    var pathLength: Int = 0,
    var pathGridW: Int = 0,
    var pathNeedsRecompute: Boolean = false,
    var aiSteerX: Float = 0f,
    var aiSteerZ: Float = 1f,
    var aiHasClearLine: Boolean = false,
    var aiHasDecision: Boolean = false,
    val aggroRadius: Float = 22f,
    val packId: Int = -1
)

enum class LootKind {
    GOLD,
    IRON,
    BANDAGE,
    GEAR
}

class LootDropSim(
    val id: Int,
    val kind: LootKind,
    var x: Float,
    var z: Float,
    var y: Float = 0.3f,
    var vy: Float = 2.6f,
    val amount: Int = 0,
    val item: GearItem? = null,
    var age: Float = 0f
)

class ProjectileSim(
    val id: Int,
    val fromHero: Boolean,
    var x: Float,
    var z: Float,
    val vx: Float,
    val vz: Float,
    val damage: Int,
    val armorPierce: Float = 0f,
    var pierceLeft: Int = 1,
    val hitIds: MutableSet<Int> = mutableSetOf(),
    var life: Float = 2.0f,
    val bonusCondPct: Float = 0f,
    val cryActive: Boolean = false,
    val isCrit: Boolean = false
)

enum class ParticleKind {
    DUST,
    BLOOD,
    SPARK,
    SPLINTER,
    STONE,
    SMOKE,
    MIST,
    EMBER
}

class ParticleSim(
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    var life: Float,
    val maxLife: Float,
    val size: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val gravity: Float = 7.5f,
    val kind: ParticleKind = ParticleKind.DUST,
    val alpha: Float = 0.45f,
    val drag: Float = 1.6f,
    val growRate: Float = 0.9f
)

class GroundDecalSim(
    val x: Float,
    val z: Float,
    val radius: Float,
    val yaw: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val maxAlpha: Float,
    var life: Float,
    val maxLife: Float
)

class SlashEffectSim(
    val x: Float,
    val z: Float,
    val yaw: Float,
    val radius: Float,
    val fullCircle: Boolean,
    val r: Float,
    val g: Float,
    val b: Float,
    var life: Float,
    val maxLife: Float,
    var delay: Float = 0f,
    val height: Float = 0.94f,
    val tiltDeg: Float = 0f,
    val reverse: Boolean = false,
    val alpha: Float = 0.50f,
    val additive: Boolean = false,
    val isThrust: Boolean = false
)

class DelayedVfx(
    var delay: Float,
    val action: () -> Unit
)

class FloatingWorldText(
    val id: Int,
    val text: String,
    val kind: FloatingTextKind,
    var x: Float,
    var y: Float,
    var z: Float,
    var life: Float,
    val maxLife: Float,
    val scale: Float = 1f
)

class HeroSim(
    var x: Float = 0f,
    var z: Float = 0f,
    var yaw: Float = 0f,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var hp: Float = 100f,
    var stamina: Float = 100f,
    var flaskCharges: Int = 3,
    var walkCycle: Float = 0f,
    var attackTimer: Float = 0f,
    var attackDuration: Float = 0.28f,
    var comboStep: Int = 0,
    var comboResetTimer: Float = 0f,
    var dashTimer: Float = 0f,
    var dashCooldown: Float = 0f,
    var dashDirX: Float = 0f,
    var dashDirZ: Float = 1f,
    var invulnTimer: Float = 0f,
    var secondWindTimer: Float = 0f,
    var skillCooldown: Float = 0f,
    var skillAnimTimer: Float = 0f,
    var cryCooldown: Float = 0f,
    var cryActiveTimer: Float = 0f,
    var hitFlash: Float = 0f,
    var currentSpeed: Float = 0f,
    var touchingWall: Boolean = false,
    var lungeTimer: Float = 0f,
    var lungeDirX: Float = 0f,
    var lungeDirZ: Float = 1f,
    var lungeSpeed: Float = 0f,
    var lastStepSin: Float = 0f,
    var lastStepCos: Float = 1f,
    var wasDashing: Boolean = false,
    var dashDustTimer: Float = 0f,
    var flaskAnimTimer: Float = 0f,
    var flaskAnimDuration: Float = 0.75f,
    var flaskHealPending: Boolean = false,
    var flaskGulpStage: Int = 0,
    var staminaEmptySfxCooldown: Float = 0f,
    var dashInvulnTimer: Float = 0f,
    var postDashTimer: Float = 0f,
    var evasiveBuffTimer: Float = 0f,
    var evasiveCooldown: Float = 0f,
    var swordComboVariant: Int = 0,
    var isBlocking: Boolean = false,
    var parryWindowTimer: Float = 0f,
    var parryRefundReady: Boolean = false,
    var parryFlashTimer: Float = 0f,
    // Level 1 offhand Torch & Exit transition state
    var hasTorch: Boolean = false,
    var torchActive: Boolean = false,
    var torchSwapTimer: Float = 0f,
    var level1StairsTriggered: Boolean = false,
    var level1FadeAlpha: Float = 0f,
    var level1PrototypeEnded: Boolean = false,
    var level1ElapsedSec: Float = 0f,
    // Melee auto-aim rapid turn state (v1.2.1)
    var autoAimTargetYaw: Float? = null,
    var autoAimTurnTimer: Float = 0f,
    var autoAimTurnSpeed: Float = 0f
) {
    var radius: Float = 0.25f
}

class DungeonFloor(
    val floorNumber: Int,
    val biome: Biome,
    val width: Int,
    val height: Int,
    val tiles: ByteArray,
    val spawnX: Float,
    val spawnZ: Float,
    val stairsX: Float,
    val stairsZ: Float,
    val isBossFloor: Boolean,
    val braziers: List<BrazierLight>,
    val props: MutableList<PropSim>,
    val enemies: MutableList<EnemySim>,
    val generationId: Long,
    val obstacles: List<ObstacleSim> = emptyList(),
    val level1: Level1Data? = null,
    val chests: MutableList<ChestSim> = mutableListOf(),
    val torchPickup: TorchPickupSim? = null
) {
    val cellSizeMeters: Float get() = level1?.cellSize ?: 1.0f

    fun terrainHeightAtSim(simX: Float, simZ: Float): Float = level1?.terrainZ(simX, simZ) ?: 0f

    fun tileAt(tx: Int, tz: Int): Byte {
        if (tx < 0 || tz < 0 || tx >= width || tz >= height) return TILE_VOID
        return tiles[tz * width + tx]
    }

    fun isWalkable(tx: Int, tz: Int): Boolean {
        return tileAt(tx, tz) == TILE_FLOOR
    }

    fun isCutawayWall(tx: Int, tz: Int): Boolean {
        return isWalkable(tx - 1, tz) ||
            isWalkable(tx, tz - 1) ||
            isWalkable(tx - 1, tz - 1)
    }
}
