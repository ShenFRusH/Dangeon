package com.example.game

import com.example.model.Biome
import com.example.model.DevTuningConfig
import com.example.model.EnemyKind
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

object DungeonGenerator {
    private const val MAP_W = 42
    private const val MAP_H = 42

    /**
     * Stage 1 fixed greybox test polygon: 16x16 walkable interior inside an 18x18 walled grid.
     * Uses TILE_WALL for interior obstacles so 3D geometry matches the exact 1.0x1.0 collision box.
     */
    fun generateSandbox(seed: Long = 1L): DungeonFloor {
        val w = 18
        val h = 18
        val tiles = ByteArray(w * h)
        val explored = ByteArray(w * h) { 1 }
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
            explored = explored,
            rooms = listOf(DungeonRoom(1, 1, 16, 16, RoomRole.START)),
            spawnX = 8.5f,
            spawnZ = 11.5f,
            stairsX = -10f,
            stairsZ = -10f,
            isBossFloor = false,
            braziers = emptyList(),
            anvil = null,
            props = mutableListOf(),
            enemies = mutableListOf(),
            generationId = -1000L - seed
        )
    }

    fun generate(
        floorNumber: Int,
        seed: Long,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT
    ): DungeonFloor {
        val rng = Random(seed + floorNumber * 104729L)
        val biome = Biome.forFloor(floorNumber)
        val isBossFloor = floorNumber % 3 == 0
        val tiles = ByteArray(MAP_W * MAP_H)
        val explored = ByteArray(MAP_W * MAP_H)

        fun setTile(tx: Int, tz: Int, value: Byte) {
            if (tx in 1 until MAP_W - 1 && tz in 1 until MAP_H - 1) {
                tiles[tz * MAP_W + tx] = value
            }
        }

        val baseRooms = if (isBossFloor) 7 else (8 + (floorNumber / 2).coerceAtMost(3))
        val targetRooms = (baseRooms + tuning.roomCountDelta).coerceIn(3, 14)
        val rooms = mutableListOf<DungeonRoom>()

        // Always place a comfortable starting room first
        val startRoom = DungeonRoom(
            x = rng.nextInt(4, 12),
            z = rng.nextInt(4, 12),
            w = 7,
            h = 7,
            role = RoomRole.START
        )
        rooms.add(startRoom)

        // Attempt to place remaining rooms
        repeat(160) {
            if (rooms.size >= targetRooms) return@repeat
            val wantLarge = isBossFloor && rooms.size == 1
            val w = if (wantLarge) 11 else rng.nextInt(6, 11)
            val h = if (wantLarge) 11 else rng.nextInt(6, 11)
            val x = rng.nextInt(2, MAP_W - w - 2)
            val z = rng.nextInt(2, MAP_H - h - 2)
            val candidate = DungeonRoom(x, z, w, h)
            if (rooms.none { it.intersects(candidate, pad = 2) }) {
                rooms.add(candidate)
            }
        }

        // Guarantee at least 3 rooms even under unlucky RNG
        if (rooms.size < 3) {
            rooms.add(DungeonRoom(20, 6, 8, 8))
            rooms.add(DungeonRoom(24, 24, if (isBossFloor) 11 else 8, if (isBossFloor) 11 else 8))
        }

        // Assign special room roles
        val nonStart = rooms.drop(1)
        val exitRoom = if (isBossFloor) {
            nonStart.maxBy { r ->
                val dist = hypot((r.cx - startRoom.cx).toDouble(), (r.cz - startRoom.cz).toDouble())
                val areaBonus = if (r.w >= 10 && r.h >= 10) 14.0 else 0.0
                dist + areaBonus
            }.also { it.role = RoomRole.BOSS }
        } else {
            nonStart.maxBy { r ->
                hypot((r.cx - startRoom.cx).toDouble(), (r.cz - startRoom.cz).toDouble())
            }.also { it.role = RoomRole.STAIRS }
        }

        val middleRooms = nonStart.filter { it !== exitRoom }.shuffled(rng)
        val anvilRoom = middleRooms.firstOrNull()?.also { it.role = RoomRole.ANVIL }
        middleRooms.drop(1).firstOrNull()?.also { it.role = RoomRole.TREASURE }

        // Carve rooms
        for (r in rooms) {
            for (z in r.z until r.z + r.h) {
                for (x in r.x until r.x + r.w) {
                    setTile(x, z, TILE_FLOOR)
                }
            }
        }

        // Connect rooms via Prim's MST
        val connected = mutableSetOf(0)
        val remaining = (1 until rooms.size).toMutableSet()
        val edges = mutableListOf<Pair<Int, Int>>()

        while (remaining.isNotEmpty()) {
            var bestA = 0
            var bestB = remaining.first()
            var bestDist = Double.MAX_VALUE
            for (a in connected) {
                for (b in remaining) {
                    val d = hypot((rooms[a].cx - rooms[b].cx).toDouble(), (rooms[a].cz - rooms[b].cz).toDouble())
                    if (d < bestDist) {
                        bestDist = d
                        bestA = a
                        bestB = b
                    }
                }
            }
            connected.add(bestB)
            remaining.remove(bestB)
            edges.add(bestA to bestB)
        }

        // Add up to 2 extra loop corridors for flanking
        repeat(2) {
            val a = rng.nextInt(rooms.size)
            val b = rng.nextInt(rooms.size)
            if (a != b && edges.none { (it.first == a && it.second == b) || (it.first == b && it.second == a) }) {
                val d = hypot((rooms[a].cx - rooms[b].cx).toDouble(), (rooms[a].cz - rooms[b].cz).toDouble())
                if (d < 22.0) edges.add(a to b)
            }
        }

        fun carveCorridor(x0: Int, z0: Int, x1: Int, z1: Int) {
            var x = x0
            var z = z0
            val horizFirst = rng.nextBoolean()
            val half = tuning.corridorHalfWidth.coerceIn(1, 2)
            fun brush(cx: Int, cz: Int) {
                for (dz in -half..half) {
                    for (dx in -half..half) {
                        setTile(cx + dx, cz + dz, TILE_FLOOR)
                    }
                }
            }
            if (horizFirst) {
                while (x != x1) { brush(x, z); x += if (x1 > x) 1 else -1 }
                while (z != z1) { brush(x, z); z += if (z1 > z) 1 else -1 }
            } else {
                while (z != z1) { brush(x, z); z += if (z1 > z) 1 else -1 }
                while (x != x1) { brush(x, z); x += if (x1 > x) 1 else -1 }
            }
            brush(x1, z1)
        }

        for ((a, b) in edges) {
            carveCorridor(rooms[a].centerTileX, rooms[a].centerTileZ, rooms[b].centerTileX, rooms[b].centerTileZ)
        }

        // Add crimson/worn carpets in start, anvil, boss, stairs rooms
        fun paintCarpet(r: DungeonRoom, margin: Int = 2) {
            if (r.w <= margin * 2 || r.h <= margin * 2) return
            for (z in r.z + margin until r.z + r.h - margin) {
                for (x in r.x + margin until r.x + r.w - margin) {
                    setTile(x, z, TILE_CARPET)
                }
            }
        }
        paintCarpet(startRoom, 2)
        paintCarpet(exitRoom, 2)
        anvilRoom?.let { paintCarpet(it, 2) }

        // Place stone pillars inside larger rooms (never near edges/doorways)
        for (r in rooms) {
            if (r.role == RoomRole.COMBAT && r.w >= 9 && r.h >= 9) {
                setTile(r.x + 2, r.z + 2, TILE_PILLAR)
                setTile(r.x + r.w - 3, r.z + 2, TILE_PILLAR)
                setTile(r.x + 2, r.z + r.h - 3, TILE_PILLAR)
                setTile(r.x + r.w - 3, r.z + r.h - 3, TILE_PILLAR)
            } else if (r.role == RoomRole.BOSS && r.w >= 10 && r.h >= 10) {
                setTile(r.x + 2, r.z + 2, TILE_PILLAR)
                setTile(r.x + r.w - 3, r.z + 2, TILE_PILLAR)
                setTile(r.x + 2, r.z + r.h - 3, TILE_PILLAR)
                setTile(r.x + r.w - 3, r.z + r.h - 3, TILE_PILLAR)
            }
        }

        // Place stairs
        val stairsTx = exitRoom.centerTileX
        val stairsTz = exitRoom.centerTileZ
        setTile(stairsTx, stairsTz, TILE_STAIRS)

        // Wrap all floor tiles with solid walls
        for (z in 1 until MAP_H - 1) {
            for (x in 1 until MAP_W - 1) {
                if (tiles[z * MAP_W + x] == TILE_VOID) {
                    var nearFloor = false
                    for (dz in -1..1) {
                        for (dx in -1..1) {
                            val nt = tiles[(z + dz) * MAP_W + (x + dx)]
                            if (nt == TILE_FLOOR || nt == TILE_CARPET || nt == TILE_STAIRS) {
                                nearFloor = true
                            }
                        }
                    }
                    if (nearFloor) tiles[z * MAP_W + x] = TILE_WALL
                }
            }
        }

        // Populate braziers, anvil, breakable props, and enemies
        val braziers = mutableListOf<BrazierLight>()
        val props = mutableListOf<PropSim>()
        val enemies = mutableListOf<EnemySim>()
        var nextPropId = 1
        var nextEnemyId = 1

        var anvilProp: AnvilProp? = null

        for (r in rooms) {
            when (r.role) {
                RoomRole.START -> {
                    braziers.add(BrazierLight(r.x + 1.2f, r.z + 1.2f, rng.nextFloat() * 6.28f))
                    braziers.add(BrazierLight(r.x + r.w - 1.2f, r.z + 1.2f, rng.nextFloat() * 6.28f))
                    props.add(PropSim(nextPropId++, PropKind.BARREL, r.x + 1.2f, r.z + r.h - 1.3f, true, rng.nextFloat() * 360f))
                    props.add(PropSim(nextPropId++, PropKind.CRATE, r.x + r.w - 1.3f, r.z + r.h - 1.3f, true, rng.nextFloat() * 360f))
                }
                RoomRole.ANVIL -> {
                    anvilProp = AnvilProp(r.cx, r.cz)
                    braziers.add(BrazierLight(r.cx - 1.4f, r.cz - 0.8f, rng.nextFloat() * 6.28f))
                    braziers.add(BrazierLight(r.cx + 1.4f, r.cz - 0.8f, rng.nextFloat() * 6.28f))
                    props.add(PropSim(nextPropId++, PropKind.CRATE, r.x + 1.3f, r.z + 1.3f, true, rng.nextFloat() * 360f))
                }
                RoomRole.TREASURE -> {
                    braziers.add(BrazierLight(r.cx, r.z + 1.3f, rng.nextFloat() * 6.28f))
                    val treasureProps = (5f * tuning.propCountFactor).roundToInt().coerceIn(0, 14)
                    repeat(treasureProps) {
                        val px = r.x + 1.3f + rng.nextFloat() * (r.w - 2.6f)
                        val pz = r.z + 1.3f + rng.nextFloat() * (r.h - 2.6f)
                        if (tiles[pz.toInt() * MAP_W + px.toInt()] != TILE_PILLAR) {
                            props.add(
                                PropSim(
                                    nextPropId++,
                                    if (rng.nextBoolean()) PropKind.CRATE else PropKind.BARREL,
                                    px, pz, true, rng.nextFloat() * 360f
                                )
                            )
                        }
                    }
                    // Guard treasure room
                    if (tuning.enemySpawnFactor > 0f) {
                        val guardKind = if (floorNumber >= 2) EnemyKind.EXECUTIONER else EnemyKind.SPEARMAN
                        enemies.add(spawnEnemy(nextEnemyId++, guardKind, r.cx, r.cz, floorNumber, rng, tuning))
                        if (tuning.enemySpawnFactor >= 1.2f) {
                            enemies.add(spawnEnemy(nextEnemyId++, EnemyKind.LOOTER, r.cx + 1.4f, r.cz + 1.1f, floorNumber, rng, tuning))
                        }
                    }
                }
                RoomRole.BOSS -> {
                    braziers.add(BrazierLight(r.x + 1.4f, r.z + 1.4f, 0.2f))
                    braziers.add(BrazierLight(r.x + r.w - 1.4f, r.z + 1.4f, 1.9f))
                    braziers.add(BrazierLight(r.x + 1.4f, r.z + r.h - 1.4f, 3.7f))
                    braziers.add(BrazierLight(r.x + r.w - 1.4f, r.z + r.h - 1.4f, 5.1f))
                    val bossKind = if ((floorNumber / 3) % 2 == 1) EnemyKind.BOSS_WARDEN else EnemyKind.BOSS_INQUISITOR
                    enemies.add(spawnEnemy(nextEnemyId++, bossKind, r.cx, r.cz - 1.2f, floorNumber, rng, tuning))
                }
                RoomRole.STAIRS -> {
                    braziers.add(BrazierLight(r.cx - 1.5f, r.cz - 1.2f, 0.8f))
                    braziers.add(BrazierLight(r.cx + 1.5f, r.cz - 1.2f, 2.6f))
                    val baseCount = 1 + (floorNumber / 3).coerceAtMost(2)
                    val count = (baseCount * tuning.enemySpawnFactor).roundToInt().coerceIn(0, 10)
                    repeat(count) { i ->
                        val angle = i * (6.283f / count)
                        val ex = (r.cx + kotlin.math.cos(angle) * 2.0f).coerceIn(r.x + 1.2f, r.x + r.w - 1.2f)
                        val ez = (r.cz + kotlin.math.sin(angle) * 2.0f).coerceIn(r.z + 1.2f, r.z + r.h - 1.2f)
                        val kind = if (i == 0 && floorNumber >= 2) EnemyKind.EXECUTIONER else pickEnemyKind(floorNumber, rng)
                        enemies.add(spawnEnemy(nextEnemyId++, kind, ex, ez, floorNumber, rng, tuning))
                    }
                }
                RoomRole.COMBAT -> {
                    braziers.add(BrazierLight(r.x + 1.3f, r.z + 1.3f, rng.nextFloat() * 6.28f))
                    if (rng.nextFloat() < 0.65f) {
                        braziers.add(BrazierLight(r.x + r.w - 1.3f, r.z + 1.3f, rng.nextFloat() * 6.28f))
                    }
                    val combatProps = (rng.nextInt(1, 4) * tuning.propCountFactor).roundToInt().coerceIn(0, 10)
                    repeat(combatProps) {
                        val px = r.x + 1.2f + rng.nextFloat() * (r.w - 2.4f)
                        val pz = r.z + 1.2f + rng.nextFloat() * (r.h - 2.4f)
                        if (tiles[pz.toInt() * MAP_W + px.toInt()] != TILE_PILLAR) {
                            props.add(
                                PropSim(
                                    nextPropId++,
                                    if (rng.nextBoolean()) PropKind.BARREL else PropKind.CRATE,
                                    px, pz, true, rng.nextFloat() * 360f
                                )
                            )
                        }
                    }
                    val baseCount = rng.nextInt(1, 3 + (floorNumber / 4).coerceAtMost(2))
                    val count = (baseCount * tuning.enemySpawnFactor).roundToInt().coerceIn(0, 14)
                    repeat(count) {
                        val ex = r.x + 1.5f + rng.nextFloat() * (r.w - 3.0f)
                        val ez = r.z + 1.5f + rng.nextFloat() * (r.h - 3.0f)
                        if (tiles[ez.toInt() * MAP_W + ex.toInt()] != TILE_PILLAR &&
                            abs(ex - r.x) > 1.0f && abs(ez - r.z) > 1.0f
                        ) {
                            enemies.add(spawnEnemy(nextEnemyId++, pickEnemyKind(floorNumber, rng), ex, ez, floorNumber, rng, tuning))
                        }
                    }
                }
            }
        }

        return DungeonFloor(
            floorNumber = floorNumber,
            biome = biome,
            width = MAP_W,
            height = MAP_H,
            tiles = tiles,
            explored = explored,
            rooms = rooms,
            spawnX = startRoom.cx,
            spawnZ = startRoom.cz,
            stairsX = stairsTx + 0.5f,
            stairsZ = stairsTz + 0.5f,
            isBossFloor = isBossFloor,
            braziers = braziers,
            anvil = anvilProp,
            props = props,
            enemies = enemies,
            generationId = seed xor (floorNumber.toLong() shl 32)
        )
    }

    private fun pickEnemyKind(floor: Int, rng: Random): EnemyKind {
        val pool = mutableListOf(EnemyKind.LOOTER, EnemyKind.LOOTER, EnemyKind.HOUND)
        if (floor >= 1) pool.add(EnemyKind.CROSSBOWMAN)
        if (floor >= 1) pool.add(EnemyKind.ZEALOT)
        if (floor >= 2) {
            pool.add(EnemyKind.SPEARMAN)
            pool.add(EnemyKind.ZEALOT)
        }
        if (floor >= 3) {
            pool.add(EnemyKind.SPEARMAN)
            if (rng.nextFloat() < 0.16f) return EnemyKind.EXECUTIONER
        }
        if (floor >= 5 && rng.nextFloat() < 0.22f) return EnemyKind.EXECUTIONER
        return pool.random(rng)
    }

    fun spawnEnemy(
        id: Int,
        kind: EnemyKind,
        x: Float,
        z: Float,
        floor: Int,
        rng: Random,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT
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
            attackCooldown = 0.4f + rng.nextFloat() * 0.5f
        )
    }
}
