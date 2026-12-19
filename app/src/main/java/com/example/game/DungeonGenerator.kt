package com.example.game

import com.example.model.Biome
import com.example.model.DevTuningConfig
import com.example.model.EnemyKind
import com.example.model.EquipSlot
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

        // Populate braziers, anvil, breakable props, obstacles, and enemies
        val braziers = mutableListOf<BrazierLight>()
        val props = mutableListOf<PropSim>()
        val obstacles = mutableListOf<ObstacleSim>()
        val enemies = mutableListOf<EnemySim>()
        var nextPropId = 1
        var nextObstacleId = 1
        var nextEnemyId = 1

        val anvilProp: AnvilProp? = anvilRoom?.let { AnvilProp(it.cx, it.cz) }

        fun isTileWalkable(tx: Int, tz: Int): Boolean {
            if (tx !in 0 until MAP_W || tz !in 0 until MAP_H) return false
            val t = tiles[tz * MAP_W + tx]
            return t == TILE_FLOOR || t == TILE_CARPET || t == TILE_STAIRS
        }

        // Collect room doorway positions so furniture never obstructs passage into any room
        val doorCoords = mutableListOf<Pair<Float, Float>>()
        for (r in rooms) {
            for (x in r.x until r.x + r.w) {
                if (isTileWalkable(x, r.z - 1)) doorCoords.add((x + 0.5f) to (r.z + 0.5f))
                if (isTileWalkable(x, r.z + r.h)) doorCoords.add((x + 0.5f) to (r.z + r.h - 0.5f))
            }
            for (z in r.z until r.z + r.h) {
                if (isTileWalkable(r.x - 1, z)) doorCoords.add((r.x + 0.5f) to (z + 0.5f))
                if (isTileWalkable(r.x + r.w, z)) doorCoords.add((r.x + r.w - 0.5f) to (z + 0.5f))
            }
        }

        fun nearDoor(x: Float, z: Float, minDist: Float = 1.65f): Boolean {
            for ((dx, dz) in doorCoords) {
                if (abs(x - dx) < minDist && abs(z - dz) < minDist) return true
            }
            return false
        }

        fun overlapsObstacle(x: Float, z: Float, pad: Float): Boolean {
            for (o in obstacles) {
                if (o.overlapsAabb(x, z, pad)) return true
            }
            return false
        }

        fun insideRoom(tx: Int, tz: Int, pad: Int = 0): Boolean {
            for (r in rooms) {
                if (tx in (r.x - pad) until (r.x + r.w + pad) && tz in (r.z - pad) until (r.z + r.h + pad)) return true
            }
            return false
        }

        fun tryAddObstacle(
            kind: ObstacleKind,
            x: Float,
            z: Float,
            halfW: Float,
            halfD: Float,
            height: Float,
            rotY: Float = 0f,
            doorPad: Float = 1.65f
        ): Boolean {
            // Check corners & center are walkable and not pillars/stairs
            val minTx = (x - halfW).toInt()
            val maxTx = (x + halfW).toInt()
            val minTz = (z - halfD).toInt()
            val maxTz = (z + halfD).toInt()
            for (tz in minTz..maxTz) {
                for (tx in minTx..maxTx) {
                    if (tx !in 1 until MAP_W - 1 || tz !in 1 until MAP_H - 1) return false
                    val t = tiles[tz * MAP_W + tx]
                    if (t != TILE_FLOOR && t != TILE_CARPET) return false
                }
            }
            if (nearDoor(x, z, doorPad)) return false
            if (hypot(x - startRoom.cx, z - startRoom.cz) < 1.85f) return false
            if (hypot(x - (stairsTx + 0.5f), z - (stairsTz + 0.5f)) < 1.95f) return false
            val pad = maxOf(halfW, halfD) + 0.55f
            if (obstacles.any { o ->
                    abs(x - o.x) < (halfW + o.halfW + 0.35f) && abs(z - o.z) < (halfD + o.halfD + 0.35f)
                }
            ) return false
            if (pad > 0f && anvilProp != null && hypot(x - anvilProp.x, z - anvilProp.z) < 1.8f) return false
            val rackWeapon = if (kind == ObstacleKind.WEAPON_RACK && rng.nextFloat() < 0.45f) {
                LootAndPerks.generateLoot(
                    floor = floorNumber,
                    qualityBonus = 0f,
                    rng = rng,
                    forcedSlot = EquipSlot.WEAPON,
                    tuning = tuning
                )
            } else null
            obstacles.add(
                ObstacleSim(
                    id = nextObstacleId++,
                    kind = kind,
                    x = x,
                    z = z,
                    halfW = halfW,
                    halfD = halfD,
                    height = height,
                    rotY = rotY,
                    storedWeapon = rackWeapon
                )
            )
            return true
        }

        fun tryAddWallBackFurniture(r: DungeonRoom, kind: ObstacleKind, alongTop: Boolean, offsetRatio: Float, rotExtra: Float = 0f) {
            if (alongTop) {
                val fx = (r.x + 1.4f + offsetRatio * (r.w - 2.8f)).coerceIn(r.x + 1.15f, r.x + r.w - 1.15f)
                val fz = r.z + 0.42f
                val hw = when (kind) {
                    ObstacleKind.SHELF -> 0.72f
                    ObstacleKind.CABINET -> 0.62f
                    ObstacleKind.WEAPON_RACK -> 0.66f
                    else -> 0.65f
                }
                val hd = when (kind) {
                    ObstacleKind.SHELF -> 0.28f
                    ObstacleKind.CABINET -> 0.30f
                    ObstacleKind.WEAPON_RACK -> 0.26f
                    else -> 0.32f
                }
                val h = when (kind) {
                    ObstacleKind.SHELF -> 1.52f
                    ObstacleKind.CABINET -> 1.62f
                    ObstacleKind.WEAPON_RACK -> 1.32f
                    else -> 0.85f
                }
                tryAddObstacle(kind, fx, fz, hw, hd, h, rotExtra, doorPad = 1.45f)
            } else {
                val fx = r.x + 0.42f
                val fz = (r.z + 1.4f + offsetRatio * (r.h - 2.8f)).coerceIn(r.z + 1.15f, r.z + r.h - 1.15f)
                val hw = when (kind) {
                    ObstacleKind.SHELF -> 0.28f
                    ObstacleKind.CABINET -> 0.30f
                    ObstacleKind.WEAPON_RACK -> 0.26f
                    else -> 0.32f
                }
                val hd = when (kind) {
                    ObstacleKind.SHELF -> 0.72f
                    ObstacleKind.CABINET -> 0.62f
                    ObstacleKind.WEAPON_RACK -> 0.66f
                    else -> 0.65f
                }
                val h = when (kind) {
                    ObstacleKind.SHELF -> 1.52f
                    ObstacleKind.CABINET -> 1.62f
                    ObstacleKind.WEAPON_RACK -> 1.32f
                    else -> 0.85f
                }
                tryAddObstacle(kind, fx, fz, hw, hd, h, (Math.PI * 0.5).toFloat() + rotExtra, doorPad = 1.45f)
            }
        }

        // Place themed furniture / tombs in rooms (tall furniture ONLY along back -Z/-X walls so camera never clips hero)
        for ((idx, r) in rooms.withIndex()) {
            when (r.role) {
                RoomRole.START -> {
                    tryAddWallBackFurniture(r, ObstacleKind.WEAPON_RACK, true, 0.5f)
                }
                RoomRole.ANVIL -> {
                    tryAddWallBackFurniture(r, ObstacleKind.WEAPON_RACK, true, 0.25f)
                    tryAddWallBackFurniture(r, ObstacleKind.SHELF, true, 0.78f)
                    tryAddWallBackFurniture(r, ObstacleKind.CABINET, false, 0.55f)
                }
                RoomRole.TREASURE -> {
                    tryAddWallBackFurniture(r, ObstacleKind.CABINET, true, 0.28f)
                    tryAddWallBackFurniture(r, ObstacleKind.SHELF, true, 0.74f)
                    tryAddWallBackFurniture(r, ObstacleKind.CABINET, false, 0.5f)
                }
                RoomRole.BOSS -> {
                    tryAddWallBackFurniture(r, ObstacleKind.WEAPON_RACK, true, 0.22f)
                    tryAddWallBackFurniture(r, ObstacleKind.WEAPON_RACK, true, 0.78f)
                    tryAddObstacle(ObstacleKind.TOMB, r.x + 2.1f, r.z + 1.4f, 0.72f, 0.36f, 0.62f, 0f, doorPad = 1.8f)
                    tryAddObstacle(ObstacleKind.TOMB, r.x + r.w - 2.1f, r.z + 1.4f, 0.72f, 0.36f, 0.62f, 0f, doorPad = 1.8f)
                }
                RoomRole.STAIRS -> {
                    tryAddWallBackFurniture(r, ObstacleKind.SHELF, true, 0.24f)
                    tryAddWallBackFurniture(r, ObstacleKind.CABINET, false, 0.45f)
                    if (r.w >= 8 && r.h >= 7) {
                        tryAddObstacle(ObstacleKind.TOMB, r.x + 1.7f, r.cz + 1.5f, 0.38f, 0.74f, 0.62f, 0f, doorPad = 1.7f)
                    }
                }
                RoomRole.COMBAT -> {
                    val archetype = (idx + rng.nextInt(4)) % 4
                    when (archetype) {
                        0 -> { // Archive / Study
                            tryAddWallBackFurniture(r, ObstacleKind.SHELF, true, 0.25f)
                            tryAddWallBackFurniture(r, ObstacleKind.SHELF, true, 0.76f)
                            tryAddWallBackFurniture(r, ObstacleKind.SHELF, false, 0.45f)
                            if (r.w >= 7 && r.h >= 7) {
                                tryAddObstacle(ObstacleKind.TABLE, r.cx + (if (rng.nextBoolean()) 0.3f else -0.3f), r.cz + 0.2f, 0.78f, 0.42f, 0.66f, 0f, doorPad = 1.9f)
                            }
                        }
                        1 -> { // Armory
                            tryAddWallBackFurniture(r, ObstacleKind.WEAPON_RACK, true, 0.26f)
                            tryAddWallBackFurniture(r, ObstacleKind.CABINET, true, 0.74f)
                            tryAddWallBackFurniture(r, ObstacleKind.WEAPON_RACK, false, 0.52f)
                            if (r.w >= 8 && r.h >= 8) {
                                tryAddObstacle(ObstacleKind.TABLE, r.cx, r.cz + 0.4f, 0.72f, 0.38f, 0.66f, 0f, doorPad = 1.9f)
                            }
                        }
                        2 -> { // Crypt / Ossuary
                            tryAddWallBackFurniture(r, ObstacleKind.SHELF, true, 0.5f)
                            if (r.w >= 7 && r.h >= 7) {
                                tryAddObstacle(ObstacleKind.TOMB, r.cx - 1.55f, r.cz - 0.1f, 0.36f, 0.74f, 0.62f, 0f, doorPad = 1.75f)
                                tryAddObstacle(ObstacleKind.TOMB, r.cx + 1.55f, r.cz - 0.1f, 0.36f, 0.74f, 0.62f, 0f, doorPad = 1.75f)
                            } else {
                                tryAddObstacle(ObstacleKind.TOMB, r.cx, r.cz, 0.74f, 0.36f, 0.62f, 0f, doorPad = 1.75f)
                            }
                        }
                        else -> { // Barracks / Storeroom
                            tryAddWallBackFurniture(r, ObstacleKind.CABINET, true, 0.25f)
                            tryAddWallBackFurniture(r, ObstacleKind.SHELF, true, 0.78f)
                            tryAddWallBackFurniture(r, ObstacleKind.CABINET, false, 0.6f)
                            if (r.w >= 8 && r.h >= 7) {
                                tryAddObstacle(ObstacleKind.TABLE, r.cx - 0.4f, r.cz + 0.3f, 0.78f, 0.40f, 0.66f, 0f, doorPad = 1.9f)
                            }
                        }
                    }
                    // Add an occasional small fallen stone rubble pile tucked in a room corner
                    if (rng.nextFloat() < 0.55f) {
                        val rx = r.x + r.w - 0.68f
                        val rz = r.z + 0.68f
                        tryAddObstacle(ObstacleKind.RUBBLE, rx, rz, 0.46f, 0.42f, 0.52f, rng.nextFloat() * 6.28f, doorPad = 1.75f)
                    }
                }
            }
        }

        // Place partial rubble piles along corridor wall edges (never blocking through-passage)
        var lastRubbleX = -99
        var lastRubbleZ = -99
        for (z in 2 until MAP_H - 2) {
            for (x in 2 until MAP_W - 2) {
                if (!isTileWalkable(x, z)) continue
                if (insideRoom(x, z, pad = 1)) continue
                if (abs(x - lastRubbleX) + abs(z - lastRubbleZ) < 4) continue
                val nWall = tiles[(z - 1) * MAP_W + x] == TILE_WALL
                val sWall = tiles[(z + 1) * MAP_W + x] == TILE_WALL
                val wWall = tiles[z * MAP_W + (x - 1)] == TILE_WALL
                val eWall = tiles[z * MAP_W + (x + 1)] == TILE_WALL
                // Only in straight corridors with plenty of open space opposite the wall
                val horizCorridor = (nWall || sWall) && !wWall && !eWall && isTileWalkable(x - 1, z) && isTileWalkable(x + 1, z)
                val vertCorridor = (wWall || eWall) && !nWall && !sWall && isTileWalkable(x, z - 1) && isTileWalkable(x, z + 1)
                if (!horizCorridor && !vertCorridor) continue
                if (rng.nextFloat() > 0.24f) continue
                if (horizCorridor) {
                    val againstNorth = nWall && isTileWalkable(x, z + 1) && isTileWalkable(x, z + 2)
                    val againstSouth = sWall && isTileWalkable(x, z - 1) && isTileWalkable(x, z - 2)
                    if (!againstNorth && !againstSouth) continue
                    val rz = if (againstNorth) z + 0.34f else z + 0.66f
                    val rx = x + 0.5f
                    if (tryAddObstacle(ObstacleKind.RUBBLE, rx, rz, 0.44f, 0.30f, 0.48f, rng.nextFloat() * 6.28f, doorPad = 1.6f)) {
                        lastRubbleX = x; lastRubbleZ = z
                    }
                } else {
                    val againstWest = wWall && isTileWalkable(x + 1, z) && isTileWalkable(x + 2, z)
                    val againstEast = eWall && isTileWalkable(x - 1, z) && isTileWalkable(x - 2, z)
                    if (!againstWest && !againstEast) continue
                    val rx = if (againstWest) x + 0.34f else x + 0.66f
                    val rz = z + 0.5f
                    if (tryAddObstacle(ObstacleKind.RUBBLE, rx, rz, 0.30f, 0.44f, 0.48f, rng.nextFloat() * 6.28f, doorPad = 1.6f)) {
                        lastRubbleX = x; lastRubbleZ = z
                    }
                }
            }
        }

        fun tryAddProp(kind: PropKind, px: Float, pz: Float) {
            if (!isTileWalkable(px.toInt(), pz.toInt())) return
            if (tiles[pz.toInt() * MAP_W + px.toInt()] == TILE_PILLAR) return
            if (overlapsObstacle(px, pz, 0.45f)) return
            if (hypot(px - startRoom.cx, pz - startRoom.cz) < 1.65f) return
            if (anvilProp != null && hypot(px - anvilProp.x, pz - anvilProp.z) < 1.15f) return
            props.add(PropSim(nextPropId++, kind, px, pz, true, rng.nextFloat() * 360f))
        }

        fun isOutsideSafeSpawn(x: Float, z: Float, isBoss: Boolean = false): Boolean {
            if (x >= startRoom.x - 0.5f && x <= startRoom.x + startRoom.w + 0.5f &&
                z >= startRoom.z - 0.5f && z <= startRoom.z + startRoom.h + 0.5f
            ) return false
            val baseAggro = (if (isBoss) 11.5f else 8.6f) * tuning.enemyAggroFactor
            val safeRadius = maxOf(11.8f, baseAggro + 2.8f)
            return hypot(x - startRoom.cx, z - startRoom.cz) >= safeRadius
        }

        fun findClearEnemyPos(r: DungeonRoom, baseX: Float, baseZ: Float, isBoss: Boolean = false): Pair<Float, Float>? {
            if (isTileWalkable(baseX.toInt(), baseZ.toInt()) &&
                !overlapsObstacle(baseX, baseZ, 0.58f) &&
                isOutsideSafeSpawn(baseX, baseZ, isBoss)
            ) {
                return baseX to baseZ
            }
            for (attempt in 0 until 20) {
                val ex = r.x + 1.35f + rng.nextFloat() * (r.w - 2.7f)
                val ez = r.z + 1.35f + rng.nextFloat() * (r.h - 2.7f)
                if (isTileWalkable(ex.toInt(), ez.toInt()) &&
                    !overlapsObstacle(ex, ez, 0.58f) &&
                    isOutsideSafeSpawn(ex, ez, isBoss)
                ) {
                    return ex to ez
                }
            }
            return null
        }

        for (r in rooms) {
            when (r.role) {
                RoomRole.START -> {
                    braziers.add(BrazierLight(r.x + 1.2f, r.z + 1.2f, rng.nextFloat() * 6.28f))
                    braziers.add(BrazierLight(r.x + r.w - 1.2f, r.z + 1.2f, rng.nextFloat() * 6.28f))
                    tryAddProp(PropKind.BARREL, r.x + 1.2f, r.z + r.h - 1.3f)
                    tryAddProp(PropKind.CRATE, r.x + r.w - 1.3f, r.z + r.h - 1.3f)
                }
                RoomRole.ANVIL -> {
                    braziers.add(BrazierLight(r.cx - 1.4f, r.cz - 0.8f, rng.nextFloat() * 6.28f))
                    braziers.add(BrazierLight(r.cx + 1.4f, r.cz - 0.8f, rng.nextFloat() * 6.28f))
                    tryAddProp(PropKind.CRATE, r.x + 1.3f, r.z + r.h - 1.3f)
                }
                RoomRole.TREASURE -> {
                    braziers.add(BrazierLight(r.cx, r.z + 1.3f, rng.nextFloat() * 6.28f))
                    val treasureProps = (5f * tuning.propCountFactor).roundToInt().coerceIn(0, 14)
                    repeat(treasureProps) {
                        val px = r.x + 1.3f + rng.nextFloat() * (r.w - 2.6f)
                        val pz = r.z + 1.3f + rng.nextFloat() * (r.h - 2.6f)
                        tryAddProp(if (rng.nextBoolean()) PropKind.CRATE else PropKind.BARREL, px, pz)
                    }
                    // Guard treasure room
                    if (tuning.enemySpawnFactor > 0f) {
                        val guardKind = if (floorNumber >= 2) EnemyKind.EXECUTIONER else EnemyKind.SPEARMAN
                        findClearEnemyPos(r, r.cx, r.cz)?.let { (gx, gz) ->
                            enemies.add(spawnEnemy(nextEnemyId++, guardKind, gx, gz, floorNumber, rng, tuning))
                        }
                        if (tuning.enemySpawnFactor >= 1.2f) {
                            findClearEnemyPos(r, r.cx + 1.4f, r.cz + 1.1f)?.let { (lx, lz) ->
                                enemies.add(spawnEnemy(nextEnemyId++, EnemyKind.LOOTER, lx, lz, floorNumber, rng, tuning))
                            }
                        }
                    }
                }
                RoomRole.BOSS -> {
                    braziers.add(BrazierLight(r.x + 1.4f, r.z + 1.4f, 0.2f))
                    braziers.add(BrazierLight(r.x + r.w - 1.4f, r.z + 1.4f, 1.9f))
                    braziers.add(BrazierLight(r.x + 1.4f, r.z + r.h - 1.4f, 3.7f))
                    braziers.add(BrazierLight(r.x + r.w - 1.4f, r.z + r.h - 1.4f, 5.1f))
                    val bossKind = if ((floorNumber / 3) % 2 == 1) EnemyKind.BOSS_WARDEN else EnemyKind.BOSS_INQUISITOR
                    findClearEnemyPos(r, r.cx, r.cz - 1.2f, isBoss = true)?.let { (bx, bz) ->
                        enemies.add(spawnEnemy(nextEnemyId++, bossKind, bx, bz, floorNumber, rng, tuning))
                    } ?: enemies.add(spawnEnemy(nextEnemyId++, bossKind, r.cx, r.cz - 1.2f, floorNumber, rng, tuning))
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
                        findClearEnemyPos(r, ex, ez)?.let { (cx, cz) ->
                            enemies.add(spawnEnemy(nextEnemyId++, kind, cx, cz, floorNumber, rng, tuning))
                        }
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
                        tryAddProp(if (rng.nextBoolean()) PropKind.BARREL else PropKind.CRATE, px, pz)
                    }
                    val baseCount = rng.nextInt(1, 3 + (floorNumber / 4).coerceAtMost(2))
                    val count = (baseCount * tuning.enemySpawnFactor).roundToInt().coerceIn(0, 14)
                    repeat(count) {
                        val ex = r.x + 1.5f + rng.nextFloat() * (r.w - 3.0f)
                        val ez = r.z + 1.5f + rng.nextFloat() * (r.h - 3.0f)
                        if (abs(ex - r.x) > 1.0f && abs(ez - r.z) > 1.0f) {
                            findClearEnemyPos(r, ex, ez)?.let { (cx, cz) ->
                                enemies.add(spawnEnemy(nextEnemyId++, pickEnemyKind(floorNumber, rng), cx, cz, floorNumber, rng, tuning))
                            }
                        }
                    }
                }
            }
        }

        // Remove any brazier sitting directly inside an obstacle
        val cleanBraziers = braziers.filter { b -> !overlapsObstacle(b.x, b.z, 0.35f) }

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
            braziers = cleanBraziers,
            anvil = anvilProp,
            props = props,
            enemies = enemies,
            generationId = seed xor (floorNumber.toLong() shl 32),
            obstacles = obstacles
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
