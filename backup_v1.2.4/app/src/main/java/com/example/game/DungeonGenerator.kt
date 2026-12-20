package com.example.game

import com.example.model.Biome
import com.example.model.DevTuningConfig
import com.example.model.EnemyKind
import kotlin.math.roundToInt
import kotlin.random.Random

object DungeonGenerator {
    /**
     * Fixed greybox test polygon: 16x16 walkable interior inside an 18x18 walled grid.
     * Uses TILE_WALL for interior obstacles so 3D geometry matches the exact 1.0x1.0 collision box.
     */
    fun generateSandbox(seed: Long = 1L): DungeonFloor {
        val w = 18
        val h = 18
        val tiles = ByteArray(w * h)
        fun set(tx: Int, tz: Int, value: Byte) {
            if (tx in 0 until w && tz in 0 until h) tiles[tz * w + tx] = value
        }

        for (z in 0 until h) {
            for (x in 0 until w) {
                val border = x == 0 || z == 0 || x == w - 1 || z == h - 1
                set(x, z, if (border) TILE_WALL else TILE_FLOOR)
            }
        }

        // 1. Single central pillar (1x1) for rounding corners
        set(8, 8, TILE_WALL)

        // 2. Long divider wall (4x1) for diagonal wall-sliding
        for (x in 3..6) set(x, 5, TILE_WALL)

        // 3. Narrow 2-tile passage (x = 13..14 open) + offset ledge (12, 9..10)
        set(11, 7, TILE_WALL); set(12, 7, TILE_WALL)
        set(15, 7, TILE_WALL); set(16, 7, TILE_WALL)
        set(12, 9, TILE_WALL); set(12, 10, TILE_WALL)

        // 4. Corner alcove pocket (testing corner dashes without tunneling)
        set(2, 13, TILE_WALL); set(2, 14, TILE_WALL); set(3, 14, TILE_WALL)

        return DungeonFloor(
            floorNumber = 0,
            biome = Biome.CASEMATE,
            width = w,
            height = h,
            tiles = tiles,
            spawnX = 8.5f,
            spawnZ = 11.5f,
            stairsX = -10f,
            stairsZ = -10f,
            isBossFloor = false,
            braziers = emptyList(),
            props = mutableListOf(),
            enemies = mutableListOf(),
            generationId = -1000L - seed
        )
    }

    /**
     * Stage 1 clean minimal placeholder floor until Stage 3 implements Level 1 «Кладбище».
     */
    fun generate(
        floorNumber: Int,
        seed: Long,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT
    ): DungeonFloor {
        if (floorNumber == 1) {
            return Level1CemeteryGenerator.generate(seed, tuning, LEVEL1_CONFIG)
        }
        val w = 24
        val h = 24
        val tiles = ByteArray(w * h)
        for (z in 0 until h) {
            for (x in 0 until w) {
                val border = x == 0 || z == 0 || x == w - 1 || z == h - 1
                tiles[z * w + x] = if (border) TILE_WALL else TILE_FLOOR
            }
        }
        return DungeonFloor(
            floorNumber = floorNumber,
            biome = Biome.forFloor(floorNumber),
            width = w,
            height = h,
            tiles = tiles,
            spawnX = 12f,
            spawnZ = 12f,
            stairsX = 20f,
            stairsZ = 20f,
            isBossFloor = floorNumber % 3 == 0,
            braziers = emptyList(),
            props = mutableListOf(),
            enemies = mutableListOf(),
            generationId = seed xor (floorNumber.toLong() shl 32)
        )
    }

    fun spawnEnemy(
        id: Int,
        kind: EnemyKind,
        x: Float,
        z: Float,
        floor: Int,
        rng: Random,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT,
        aggroRadius: Float = 22f,
        packId: Int = -1
    ): EnemySim {
        val floorDelta = (floor - 1).coerceAtLeast(0)
        val hpScale = if (kind.isBoss) 1f + floorDelta * 0.18f else 1f + floorDelta * 0.24f
        val dmgScale = if (kind.isBoss) 1f + floorDelta * 0.14f else 1f + floorDelta * 0.26f
        val hp = (kind.baseHp * hpScale * tuning.enemyHpFactor).roundToInt().coerceAtLeast(1).toFloat()
        val dmg = (kind.baseDamage * dmgScale).roundToInt()
        val armor = kind.armor + (floorDelta * 1.5f).roundToInt()
        val name = if (kind.isBoss && floor >= 9) "${kind.title} (Тиран)" else kind.title
        return EnemySim(
            id = id,
            kind = kind,
            displayName = name,
            x = x,
            z = z,
            yaw = rng.nextFloat() * 6.283f,
            hp = hp,
            maxHp = hp,
            damage = dmg,
            armor = armor,
            attackCooldown = 0.4f + rng.nextFloat() * 0.5f,
            aggroRadius = aggroRadius,
            packId = packId
        )
    }
}
