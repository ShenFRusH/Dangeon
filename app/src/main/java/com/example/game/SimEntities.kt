package com.example.game

import com.example.model.Biome
import com.example.model.EnemyKind
import com.example.model.FloatingTextKind
import com.example.model.GearItem

const val TILE_VOID: Byte = 0
const val TILE_FLOOR: Byte = 1
const val TILE_WALL: Byte = 2
const val TILE_PILLAR: Byte = 3
const val TILE_CARPET: Byte = 4
const val TILE_STAIRS: Byte = 5

enum class RoomRole {
    START,
    COMBAT,
    TREASURE,
    ANVIL,
    STAIRS,
    BOSS
}

data class DungeonRoom(
    val x: Int,
    val z: Int,
    val w: Int,
    val h: Int,
    var role: RoomRole = RoomRole.COMBAT
) {
    val cx: Float get() = x + w * 0.5f
    val cz: Float get() = z + h * 0.5f
    val centerTileX: Int get() = x + w / 2
    val centerTileZ: Int get() = z + h / 2

    fun intersects(other: DungeonRoom, pad: Int = 2): Boolean {
        return x - pad < other.x + other.w &&
            x + w + pad > other.x &&
            z - pad < other.z + other.h &&
            z + h + pad > other.z
    }
}

data class BrazierLight(
    val x: Float,
    val z: Float,
    val phase: Float,
    val wallNormalX: Float = 0f,
    val wallNormalZ: Float = 1f,
    val mountY: Float = 1.54f
)

data class MoonWindow(
    val x: Float,
    val z: Float,
    val normalX: Float,
    val normalZ: Float,
    val width: Float = 0.80f,
    val sillY: Float = 1.06f,
    val height: Float = 0.94f
)

data class AnvilProp(
    val x: Float,
    val z: Float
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
    var lootItem: GearItem? = null
)

enum class ObstacleMaterial {
    STONE,
    WOOD,
    METAL
}

enum class ObstacleKind(val material: ObstacleMaterial) {
    RUBBLE(ObstacleMaterial.STONE),
    SHELF(ObstacleMaterial.WOOD),
    CABINET(ObstacleMaterial.WOOD),
    WEAPON_RACK(ObstacleMaterial.METAL),
    TABLE(ObstacleMaterial.WOOD),
    TOMB(ObstacleMaterial.STONE),
    DOOR_STOREHOUSE(ObstacleMaterial.WOOD),
    GATE_STAIRS(ObstacleMaterial.WOOD),
    CHEST(ObstacleMaterial.WOOD),
    TREE_DEAD(ObstacleMaterial.WOOD),
    FENCE_PILLAR(ObstacleMaterial.STONE),
    FENCE_IRON(ObstacleMaterial.METAL),
    GRAVE_CROSS(ObstacleMaterial.STONE),
    GRAVE_SLAB(ObstacleMaterial.STONE),
    GRAVE_OBELISK(ObstacleMaterial.STONE),
    GRAVE_MOUND(ObstacleMaterial.STONE),
    GRAVE_SARCOPHAGUS(ObstacleMaterial.STONE),
    GRAVE_HEADSTONE(ObstacleMaterial.STONE)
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
    var breakAnim: Float = 0f, // 0 = intact, counts 0 -> 1 while collapsing/shattering
    var hitShake: Float = 0f,
    var storedGear: GearItem? = null,
    var storedGold: Int = 0,
    var storedIron: Int = 0,
    var storedBandages: Int = 0
) {
    val hasDebris: Boolean get() = isDestructible && !alive

    val effectiveHeight: Float
        get() = when {
            alive -> height
            isDestructible -> 0.28f
            else -> 0f
        }

    fun overlapsCircle(cx: Float, cz: Float, r: Float): Boolean {
        // Broken doors, gates, and chests leave visual debris but have ZERO collision so the player cannot be blocked
        if (!alive && (kind == ObstacleKind.DOOR_STOREHOUSE || kind == ObstacleKind.GATE_STAIRS || kind == ObstacleKind.CHEST)) {
            return false
        }
        val scale = when {
            alive -> 1f
            isDestructible -> 0.72f
            else -> return false
        }
        val hw = halfW * scale
        val hd = halfD * scale
        val closestX = cx.coerceIn(x - hw, x + hw)
        val closestZ = cz.coerceIn(z - hd, z + hd)
        val dx = cx - closestX
        val dz = cz - closestZ
        return dx * dx + dz * dz < r * r
    }

    fun overlapsAabb(cx: Float, cz: Float, r: Float): Boolean {
        if (!alive && (kind == ObstacleKind.DOOR_STOREHOUSE || kind == ObstacleKind.GATE_STAIRS || kind == ObstacleKind.CHEST)) {
            return false
        }
        val scale = when {
            alive -> 1f
            isDestructible -> 0.72f
            else -> return false
        }
        return kotlin.math.abs(cx - x) < halfW * scale + r && kotlin.math.abs(cz - z) < halfD * scale + r
    }

    companion object {
        fun isDestructibleKind(kind: ObstacleKind): Boolean =
            kind == ObstacleKind.SHELF ||
                kind == ObstacleKind.CABINET ||
                kind == ObstacleKind.TABLE ||
                kind == ObstacleKind.WEAPON_RACK ||
                kind == ObstacleKind.DOOR_STOREHOUSE ||
                kind == ObstacleKind.GATE_STAIRS ||
                kind == ObstacleKind.CHEST

        fun defaultHpForKind(kind: ObstacleKind): Float = when (kind) {
            ObstacleKind.DOOR_STOREHOUSE -> 50f
            ObstacleKind.GATE_STAIRS -> 70f
            ObstacleKind.CHEST -> 15f
            ObstacleKind.SHELF, ObstacleKind.CABINET, ObstacleKind.TABLE, ObstacleKind.WEAPON_RACK -> 20f
            else -> 9999f
        }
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
    CIRCLE, // Unique heavy AoE (Executioner rare slam, Boss SLAM)
    CONE,   // Frontal sector sweep (basic slashing attacks, Boss SWEEP)
    LINE    // Narrow forward strip (overhead chop, spear thrust, hound lunge, crossbow bolt, Boss LUNGE)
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
    var pathIndex: Int = 0,
    var pathTimer: Float = 0f,
    var pathGoalTx: Int = -1,
    var pathGoalTz: Int = -1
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
    var parryFlashTimer: Float = 0f
) {
    var radius: Float = 0.25f
}

class DungeonFloor(
    val floorNumber: Int,
    val biome: Biome,
    val width: Int,
    val height: Int,
    val tiles: ByteArray,
    val explored: ByteArray, // 0=hidden, 1=floor, 2=wall
    val rooms: List<DungeonRoom>,
    val spawnX: Float,
    val spawnZ: Float,
    val stairsX: Float,
    val stairsZ: Float,
    val isBossFloor: Boolean,
    val braziers: List<BrazierLight>,
    val anvil: AnvilProp?,
    val props: MutableList<PropSim>,
    val enemies: MutableList<EnemySim>,
    val generationId: Long,
    val obstacles: List<ObstacleSim> = emptyList(),
    val windows: List<MoonWindow> = emptyList()
) {
    fun tileAt(tx: Int, tz: Int): Byte {
        if (tx < 0 || tz < 0 || tx >= width || tz >= height) return TILE_VOID
        return tiles[tz * width + tx]
    }

    fun isWalkable(tx: Int, tz: Int): Boolean {
        val t = tileAt(tx, tz)
        return t == TILE_FLOOR || t == TILE_CARPET || t == TILE_STAIRS
    }

    /**
     * Camera sits at (+X, +Y, +Z) looking toward (-X, 0, -Z).
     * Any wall tile immediately in front of a walkable tile (closer to +X or +Z)
     * is rendered as a low cutaway wall so it never occludes combat.
     */
    fun isCutawayWall(tx: Int, tz: Int): Boolean {
        return isWalkable(tx - 1, tz) ||
            isWalkable(tx, tz - 1) ||
            isWalkable(tx - 1, tz - 1)
    }
}
