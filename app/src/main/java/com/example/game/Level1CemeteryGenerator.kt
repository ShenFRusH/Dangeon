package com.example.game

import com.example.model.Biome
import com.example.model.DevTuningConfig
import com.example.model.EnemyKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Deterministic procedural generator for Location 1 «Кладбище» (Release 1.2.1).
 *
 * Implements the 16x16 sector grid layout:
 * - Map size is always a multiple of 16: width 64..128 (4..8 sectors), length 80..128 (5..8 sectors).
 * - Outer 1-cell ring of every sector is a wet-mud road (adjacent sectors form 2-cell roads). Zero objects placed on roads.
 * - Interior of each sector is 14x14 cells.
 * - Special sectors: Spawn (no blocks), Crypt (4x6 inside 14x14), Storehouse (4x4 inside 14x14).
 * - Regular sectors roll SECTOR_P_GRAVES=0.50, SECTOR_P_TREES=0.35, SECTOR_P_EMPTY=0.15.
 * - Grave blocks <= 8x14 (rotated with grave orientation), min 6x8, 70% fill on 1x2 plots, 4 lit corner torches.
 * - Tree blocks <= 14x14 (3..7 plots of 2x2 per side), single species, 60% fill, 1 non-edge empty corridor row/column.
 * - Auto-tiled block fences centered on cell centerlines with 4-direction bitmask N/E/S/W.
 * - Exact model-bound colliders for graves, fences, trees, crates, torches, and buildings.
 * - NO ground torch pickup and NO barrels.
 */
object Level1CemeteryGenerator {

    private const val CELL_EMPTY: Byte = 0
    private const val CELL_PATH: Byte = 1
    private const val CELL_CRYPT_WALL: Byte = 3
    private const val CELL_CRYPT_FLOOR: Byte = 4
    private const val CELL_CRYPT_GATE: Byte = 5
    private const val CELL_STOREHOUSE_WALL: Byte = 6
    private const val CELL_STOREHOUSE_FLOOR: Byte = 7
    private const val CELL_STOREHOUSE_DOOR: Byte = 8
    private const val CELL_GRAVE_PLOT: Byte = 9
    private const val CELL_TREE_TRUNK: Byte = 10
    private const val CELL_WOOD_FENCE: Byte = 11
    private const val CELL_IRON_FENCE: Byte = 12

    // Grave collider specs (exact Z in [0, 1.0] m OBJ projections) live in GRAVE_COLLIDER_SPECS (SimEntities.kt).

    private data class FlatPad(
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
        val collar: Float = 1.6f,
        var targetZ: Float = 0f
    )

    private data class FenceCellKey(val gx: Int, val gy: Int)

    fun generate(
        seed: Long,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT,
        cfg: Level1Config = LEVEL1_CONFIG
    ): DungeonFloor {
        val rng = Random(seed)
        val cellSize = cfg.cellSizeMeters
        val secSize = cfg.sectorSizeCells
        val roadRing = cfg.sectorRoadRingCells
        val interiorSize = secSize - roadRing * 2 // 14

        val sectorCols = rng.nextInt(cfg.sectorWidthMin, cfg.sectorWidthMax + 1)
        val sectorRows = rng.nextInt(cfg.sectorHeightMin, cfg.sectorHeightMax + 1)
        val gridW = sectorCols * secSize
        val gridH = sectorRows * secSize
        val mapW = gridW * cellSize
        val mapH = gridH * cellSize

        val cellKinds = ByteArray(gridW * gridH)
        val roadMask = BooleanArray(gridW * gridH)
        val sectorKinds = Array(sectorCols * sectorRows) { SectorKind.EMPTY }

        fun inBounds(gx: Int, gy: Int): Boolean = gx in 0 until gridW && gy in 0 until gridH
        fun cellAt(gx: Int, gy: Int): Byte = if (inBounds(gx, gy)) cellKinds[gy * gridW + gx] else CELL_CRYPT_WALL
        fun setCell(gx: Int, gy: Int, kind: Byte) {
            if (inBounds(gx, gy)) cellKinds[gy * gridW + gx] = kind
        }
        fun isRoad(gx: Int, gy: Int): Boolean = !inBounds(gx, gy) || roadMask[gy * gridW + gx]
        fun cellCenterX(gx: Int): Float = (gx + 0.5f) * cellSize
        fun cellCenterY(gy: Int): Float = (gy + 0.5f) * cellSize
        fun sectorIndex(sx: Int, sy: Int): Int = sy * sectorCols + sx
        fun interiorStartX(sx: Int): Int = sx * secSize + roadRing
        fun interiorStartY(sy: Int): Int = sy * secSize + roadRing

        // 1. Mark outer 1-cell ring of every 16x16 sector as wet-mud road (no objects allowed on roads)
        for (y in 0 until gridH) {
            val ly = y % secSize
            val isRowRoad = ly < roadRing || ly >= secSize - roadRing
            for (x in 0 until gridW) {
                val lx = x % secSize
                val isColRoad = lx < roadRing || lx >= secSize - roadRing
                if (isRowRoad || isColRoad) {
                    val idx = y * gridW + x
                    roadMask[idx] = true
                    cellKinds[idx] = CELL_PATH
                }
            }
        }

        // 2. Spawn sector (always (0,0) corner near entrance iron gate)
        val spawnSecX = 0
        val spawnSecY = 0
        sectorKinds[sectorIndex(spawnSecX, spawnSecY)] = SectorKind.SPAWN
        val spIntX = interiorStartX(spawnSecX)
        val spIntY = interiorStartY(spawnSecY)
        val spawnCellX = spIntX + rng.nextInt(3, interiorSize - 5)
        val spawnCellY = spIntY + rng.nextInt(2, 6)
        val spawnX = cellCenterX(spawnCellX)
        val spawnY = cellCenterY(spawnCellY)

        val entranceGate = EntranceGateData(
            x = spawnX,
            y = 0.25f,
            z = 0f,
            horizontal = true,
            widthMeters = cellSize * 2f
        )

        // 3. Choose Crypt sector from candidates guaranteeing actual distance >= 0.75 * mapDiagonal from spawn
        val cryptW = cfg.cryptWidthCells
        val cryptD = cfg.cryptDepthCells
        val mapDiagCells = hypot(gridW.toFloat(), gridH.toFloat())
        val minCryptDistCells = cfg.cryptMinDistDiagFraction * mapDiagCells

        data class SectorCandidate(val sx: Int, val sy: Int, val dist: Float)
        val cryptCandidates = mutableListOf<SectorCandidate>()
        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                if (sx == spawnSecX && sy == spawnSecY) continue
                val intX = interiorStartX(sx)
                val intY = interiorStartY(sy)
                // Farthest valid placement inside this sector's 14x14
                val maxPlaceX = intX + (interiorSize - cryptW) + cryptW * 0.5f
                val maxPlaceY = intY + (interiorSize - cryptD) + cryptD * 0.5f
                val maxDist = hypot(maxPlaceX - (spawnCellX + 0.5f), maxPlaceY - (spawnCellY + 0.5f))
                if (maxDist >= minCryptDistCells) {
                    cryptCandidates.add(SectorCandidate(sx, sy, maxDist))
                }
            }
        }
        val chosenCryptSec = if (cryptCandidates.isNotEmpty()) {
            cryptCandidates[rng.nextInt(cryptCandidates.size)]
        } else {
            SectorCandidate(sectorCols - 1, sectorRows - 1, mapDiagCells)
        }
        sectorKinds[sectorIndex(chosenCryptSec.sx, chosenCryptSec.sy)] = SectorKind.CRYPT

        // Place Crypt 4x6 randomly inside its 14x14 satisfying actual distance >= 0.75 * diag
        val crIntX = interiorStartX(chosenCryptSec.sx)
        val crIntY = interiorStartY(chosenCryptSec.sy)
        var cryptCellX = crIntX + (interiorSize - cryptW)
        var cryptCellY = crIntY + (interiorSize - cryptD)
        val validCryptSpots = mutableListOf<Pair<Int, Int>>()
        for (oy in 0..(interiorSize - cryptD)) {
            for (ox in 0..(interiorSize - cryptW)) {
                val cx = crIntX + ox
                val cy = crIntY + oy
                val dist = hypot(cx + cryptW * 0.5f - (spawnCellX + 0.5f), cy + cryptD * 0.5f - (spawnCellY + 0.5f))
                if (dist >= minCryptDistCells) {
                    validCryptSpots.add(cx to cy)
                }
            }
        }
        if (validCryptSpots.isNotEmpty()) {
            val pick = validCryptSpots[rng.nextInt(validCryptSpots.size)]
            cryptCellX = pick.first
            cryptCellY = pick.second
        }
        val cryptCenterCellsX = cryptCellX + cryptW * 0.5f
        val cryptCenterCellsY = cryptCellY + cryptD * 0.5f

        for (y in cryptCellY until cryptCellY + cryptD) {
            for (x in cryptCellX until cryptCellX + cryptW) {
                val isBorder = x == cryptCellX || x == cryptCellX + cryptW - 1 ||
                    y == cryptCellY || y == cryptCellY + cryptD - 1
                val isGateCell = y == cryptCellY && (x == cryptCellX + 1 || x == cryptCellX + 2)
                when {
                    isGateCell -> setCell(x, y, CELL_CRYPT_GATE)
                    isBorder -> setCell(x, y, CELL_CRYPT_WALL)
                    else -> setCell(x, y, CELL_CRYPT_FLOOR)
                }
            }
        }
        val cryptApproachX = cryptCellX + 1
        val cryptApproachY = cryptCellY - 1

        // 4. Choose Storehouse sector (4x4 inside 14x14, actual dist >= 15 cells from crypt, away from spawn)
        val storeW = cfg.storehouseWidthCells
        val storeD = cfg.storehouseDepthCells
        val storeCandidates = mutableListOf<Pair<Int, Int>>()
        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                if (sectorKinds[sectorIndex(sx, sy)] != SectorKind.EMPTY) continue
                val intX = interiorStartX(sx)
                val intY = interiorStartY(sy)
                val cx = intX + interiorSize * 0.5f
                val cy = intY + interiorSize * 0.5f
                val dCrypt = hypot(cx - cryptCenterCellsX, cy - cryptCenterCellsY)
                val dSpawn = hypot(cx - (spawnCellX + 0.5f), cy - (spawnCellY + 0.5f))
                if (dCrypt >= cfg.storehouseMinDistFromCryptCells && dSpawn >= 10f) {
                    storeCandidates.add(sx to sy)
                }
            }
        }
        val (storeSecX, storeSecY) = if (storeCandidates.isNotEmpty()) {
            storeCandidates[rng.nextInt(storeCandidates.size)]
        } else {
            // Fallback: pick farthest free sector from crypt
            var best = 1 to 0
            var bestD = -1f
            for (sy in 0 until sectorRows) {
                for (sx in 0 until sectorCols) {
                    if (sectorKinds[sectorIndex(sx, sy)] != SectorKind.EMPTY) continue
                    val d = hypot(interiorStartX(sx) + 7f - cryptCenterCellsX, interiorStartY(sy) + 7f - cryptCenterCellsY)
                    if (d > bestD) { bestD = d; best = sx to sy }
                }
            }
            best
        }
        sectorKinds[sectorIndex(storeSecX, storeSecY)] = SectorKind.STOREHOUSE
        val stIntX = interiorStartX(storeSecX)
        val stIntY = interiorStartY(storeSecY)
        var storeCellX = stIntX + rng.nextInt(0, interiorSize - storeW + 1)
        var storeCellY = stIntY + rng.nextInt(0, interiorSize - storeD + 1)
        val validStoreSpots = mutableListOf<Pair<Int, Int>>()
        for (oy in 0..(interiorSize - storeD)) {
            for (ox in 0..(interiorSize - storeW)) {
                val cx = stIntX + ox
                val cy = stIntY + oy
                val dCrypt = hypot(cx + storeW * 0.5f - cryptCenterCellsX, cy + storeD * 0.5f - cryptCenterCellsY)
                if (dCrypt >= cfg.storehouseMinDistFromCryptCells) {
                    validStoreSpots.add(cx to cy)
                }
            }
        }
        if (validStoreSpots.isNotEmpty()) {
            val pick = validStoreSpots[rng.nextInt(validStoreSpots.size)]
            storeCellX = pick.first
            storeCellY = pick.second
        }
        // Choose door side facing toward yard center (north or south)
        val storeDoorFacingY = if (storeCellY + storeD * 0.5f > gridH * 0.5f) -1 else 1
        val storeDoorCellX = storeCellX + 1 + rng.nextInt(0, 2)
        val storeDoorCellY = if (storeDoorFacingY < 0) storeCellY else storeCellY + storeD - 1
        for (y in storeCellY until storeCellY + storeD) {
            for (x in storeCellX until storeCellX + storeW) {
                val isBorder = x == storeCellX || x == storeCellX + storeW - 1 ||
                    y == storeCellY || y == storeCellY + storeD - 1
                val isDoorCell = x == storeDoorCellX && y == storeDoorCellY
                when {
                    isDoorCell -> setCell(x, y, CELL_STOREHOUSE_DOOR)
                    isBorder -> setCell(x, y, CELL_STOREHOUSE_WALL)
                    else -> setCell(x, y, CELL_STOREHOUSE_FLOOR)
                }
            }
        }
        val storeApproachX = storeDoorCellX
        val storeApproachY = storeDoorCellY + storeDoorFacingY

        // 5. Roll regular sectors: 50% GRAVES, 35% TREES, 15% EMPTY
        val pGraves = cfg.sectorPGraves
        val pTreesEnd = pGraves + cfg.sectorPTrees
        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                val sIdx = sectorIndex(sx, sy)
                if (sectorKinds[sIdx] != SectorKind.EMPTY) continue
                val roll = rng.nextFloat()
                sectorKinds[sIdx] = when {
                    roll < pGraves -> SectorKind.GRAVES
                    roll < pTreesEnd -> SectorKind.TREES
                    else -> SectorKind.EMPTY
                }
            }
        }

        // 6. Guarantee at least one GRAVES sector (with torches) within 25 cells of spawn
        fun sectorCenterDistToSpawn(sx: Int, sy: Int): Float {
            return hypot(
                interiorStartX(sx) + interiorSize * 0.5f - (spawnCellX + 0.5f),
                interiorStartY(sy) + interiorSize * 0.5f - (spawnCellY + 0.5f)
            )
        }
        val hasNearGraveSector = (0 until sectorRows).any { sy ->
            (0 until sectorCols).any { sx ->
                sectorKinds[sectorIndex(sx, sy)] == SectorKind.GRAVES &&
                    sectorCenterDistToSpawn(sx, sy) <= cfg.nearSpawnGraveDistCells
            }
        }
        if (!hasNearGraveSector) {
            var nearestSx = -1
            var nearestSy = -1
            var bestDist = Float.MAX_VALUE
            for (sy in 0 until sectorRows) {
                for (sx in 0 until sectorCols) {
                    val k = sectorKinds[sectorIndex(sx, sy)]
                    if (k == SectorKind.TREES || k == SectorKind.EMPTY) {
                        val d = sectorCenterDistToSpawn(sx, sy)
                        if (d < bestDist) {
                            bestDist = d
                            nearestSx = sx
                            nearestSy = sy
                        }
                    }
                }
            }
            if (nearestSx >= 0) {
                sectorKinds[sectorIndex(nearestSx, nearestSy)] = SectorKind.GRAVES
            }
        }

        // 7. Build heightmap (gentle hills <= 25 deg, flat pads under crypt & storehouse)
        val samplesPerCell = 2
        val sampleStep = cellSize / samplesPerCell // 1.0 m
        val skirt = cfg.outerSkirtCells * cellSize
        val samplesW = ((mapW + skirt * 2f) / sampleStep).toInt() + 1
        val samplesH = ((mapH + skirt * 2f) / sampleStep).toInt() + 1
        val heightGrid = FloatArray(samplesW * samplesH)
        val splatWeights = FloatArray(samplesW * samplesH * 4)

        val p1 = rng.nextFloat() * 100f
        val p2 = rng.nextFloat() * 100f
        val p3 = rng.nextFloat() * 100f

        fun rawNoiseZ(wx: Float, wy: Float): Float {
            val v = sin(wx * 0.085f + p1) * cos(wy * 0.075f + p2) * 0.55f +
                sin((wx + wy) * 0.14f + p3) * 0.30f +
                cos((wx - wy * 0.8f) * 0.21f + p1 * 0.7f) * 0.15f
            return v * cfg.heightAmplitudeMeters
        }

        val cryptPad = FlatPad(
            cryptCellX * cellSize, cryptCellY * cellSize,
            (cryptCellX + cryptW) * cellSize, (cryptCellY + cryptD) * cellSize,
            collar = 1.6f
        )
        val storePad = FlatPad(
            storeCellX * cellSize, storeCellY * cellSize,
            (storeCellX + storeW) * cellSize, (storeCellY + storeD) * cellSize,
            collar = 1.6f
        )
        cryptPad.targetZ = rawNoiseZ((cryptPad.minX + cryptPad.maxX) * 0.5f, (cryptPad.minY + cryptPad.maxY) * 0.5f) * 0.4f
        storePad.targetZ = rawNoiseZ((storePad.minX + storePad.maxX) * 0.5f, (storePad.minY + storePad.maxY) * 0.5f) * 0.4f

        fun padBlendWeight(wx: Float, wy: Float, pad: FlatPad): Float {
            val dx = max(max(pad.minX - wx, 0f), wx - pad.maxX)
            val dy = max(max(pad.minY - wy, 0f), wy - pad.maxY)
            val d = hypot(dx, dy)
            if (d <= 0f) return 1f
            if (d >= pad.collar) return 0f
            val t = d / pad.collar
            return 1f - t * t * (3f - 2f * t)
        }

        fun valueNoise2(x: Float, y: Float): Float {
            val ix = floor(x).toInt()
            val iy = floor(y).toInt()
            val fx = x - ix
            val fy = y - iy
            val ux = fx * fx * (3f - 2f * fx)
            val uy = fy * fy * (3f - 2f * fy)
            fun h(ax: Int, ay: Int): Float {
                val n = sin(ax * 127.1f + ay * 311.7f + p1) * 43758.5453f
                return n - floor(n)
            }
            val a = h(ix, iy)
            val b = h(ix + 1, iy)
            val c = h(ix, iy + 1)
            val d = h(ix + 1, iy + 1)
            return (a * (1f - ux) + b * ux) * (1f - uy) + (c * (1f - ux) + d * ux) * uy
        }

        for (sy in 0 until samplesH) {
            val wy = sy * sampleStep - skirt
            for (sx in 0 until samplesW) {
                val wx = sx * sampleStep - skirt
                var z = rawNoiseZ(wx, wy)
                val wC = padBlendWeight(wx, wy, cryptPad)
                if (wC > 0f) z = z * (1f - wC) + cryptPad.targetZ * wC
                val wS = padBlendWeight(wx, wy, storePad)
                if (wS > 0f) z = z * (1f - wS) + storePad.targetZ * wS
                heightGrid[sy * samplesW + sx] = z

                // Splat weights: 0=dirtMud01, 1=autumnGrass01, 2=fallenLeaves01, 3=wetMud02 (roads/puddles)
                val nA = valueNoise2(wx * 0.24f, wy * 0.24f)
                val nB = valueNoise2(wx * 0.52f + 13.7f, wy * 0.52f + 4.3f)
                val gx = floor(wx / cellSize).toInt().coerceIn(0, gridW - 1)
                val gy = floor(wy / cellSize).toInt().coerceIn(0, gridH - 1)

                // Soft distance-to-road factor so road edges blend organically into autumn ground
                val lx = ((wx / cellSize) % secSize + secSize) % secSize
                val ly = ((wy / cellSize) % secSize + secSize) % secSize
                val dRoadX = min(lx, secSize - lx)
                val dRoadY = min(ly, secSize - ly)
                val dRoad = min(dRoadX, dRoadY)
                val roadEdgeNoise = (nB - 0.5f) * 0.55f
                val roadFactor = if (wx in 0f..mapW && wy in 0f..mapH) {
                    (1f - ((dRoad - (roadRing - 0.15f) + roadEdgeNoise) / 0.85f)).coerceIn(0f, 1f)
                } else 0f

                var wMud = 0.26f + nA * 0.24f
                var wGrass = (0.58f - nA * 0.30f).coerceAtLeast(0.10f)
                var wLeaves = (0.28f + (nB - 0.45f) * 0.46f).coerceAtLeast(0.06f)
                var wWet = if (nA > 0.68f && nB > 0.54f) (nA - 0.68f) * 1.4f else 0f

                if (roadFactor > 0f) {
                    val puddle = if (nB > 0.52f) 0.42f + (nB - 0.52f) * 0.70f else 0.18f
                    wMud = wMud * (1f - roadFactor) + 0.52f * roadFactor
                    wWet = max(wWet, roadFactor * puddle)
                    wGrass *= (1f - roadFactor * 0.90f)
                    wLeaves *= (1f - roadFactor * 0.72f)
                }
                if (isRoad(gx, gy) && roadFactor < 0.35f) {
                    wMud += 0.25f
                    wWet += 0.18f
                }

                val sum = (wMud + wGrass + wLeaves + wWet).coerceAtLeast(0.001f)
                val wi = (sy * samplesW + sx) * 4
                splatWeights[wi] = wMud / sum
                splatWeights[wi + 1] = wGrass / sum
                splatWeights[wi + 2] = wLeaves / sum
                splatWeights[wi + 3] = wWet / sum
            }
        }

        fun sampleHeight(wx: Float, wy: Float): Float {
            val fx = ((wx + skirt) / sampleStep).coerceIn(0f, (samplesW - 1.001f))
            val fy = ((wy + skirt) / sampleStep).coerceIn(0f, (samplesH - 1.001f))
            val ix = fx.toInt()
            val iy = fy.toInt()
            val tx = fx - ix
            val ty = fy - iy
            val i00 = iy * samplesW + ix
            val h0 = heightGrid[i00] * (1f - tx) + heightGrid[i00 + 1] * tx
            val h1 = heightGrid[i00 + samplesW] * (1f - tx) + heightGrid[i00 + samplesW + 1] * tx
            return h0 * (1f - ty) + h1 * ty
        }

        // 8. Populate Grave Blocks, Tree Blocks, Corner Torches & Auto-Tiled Fences
        val graveBlocks = mutableListOf<GraveBlockData>()
        val placedGraves = mutableListOf<GraveData>()
        val treeBlocks = mutableListOf<TreeBlockData>()
        val placedTrees = mutableListOf<TreeData>()
        val torches = mutableListOf<BrazierLight>()
        val obstacles = mutableListOf<ObstacleSim>()
        val props = mutableListOf<PropSim>()
        val chests = mutableListOf<ChestSim>()
        val enemies = mutableListOf<EnemySim>()
        var nextObjId = 1000
        var nextBlockId = 1

        // Map of fence cells inside blocks so we can compute exact 4-direction bitmasks
        val fenceGrid = HashMap<FenceCellKey, ObstacleSim>()
        val cornerTorchKeys = HashSet<FenceCellKey>()

        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                val sKind = sectorKinds[sectorIndex(sx, sy)]
                val intX = interiorStartX(sx)
                val intY = interiorStartY(sy)

                when (sKind) {
                    SectorKind.GRAVES -> {
                        val orient = if (rng.nextBoolean()) GraveOrientation.HORIZONTAL else GraveOrientation.VERTICAL
                        val shortSide = rng.nextInt(cfg.graveBlockShortMinCells, cfg.graveBlockShortMaxCells + 1) // 6..8
                        val longSide = rng.nextInt(cfg.graveBlockLongMinCells, cfg.graveBlockLongMaxCells + 1) // 8..14
                        val bw = if (orient == GraveOrientation.HORIZONTAL) longSide else shortSide
                        val bh = if (orient == GraveOrientation.VERTICAL) longSide else shortSide
                        val bx = intX + rng.nextInt(0, interiorSize - bw + 1)
                        val by = intY + rng.nextInt(0, interiorSize - bh + 1)

                        val fenceRoll = rng.nextFloat()
                        val fenceMode = when {
                            fenceRoll < 0.42f -> FenceMode.WOOD
                            fenceRoll < 0.78f -> FenceMode.IRON
                            else -> FenceMode.NONE
                        }
                        val gb = GraveBlockData(
                            id = nextBlockId++,
                            cellX = bx,
                            cellY = by,
                            widthCells = bw,
                            heightCells = bh,
                            orientation = orient,
                            fenceMode = fenceMode,
                            litCornerIndex = -1 // v1.2.1: ALL 4 torches are lit
                        )
                        graveBlocks.add(gb)

                        // Fence ring on outer edge of grave block with centered 2-cell doorway gaps
                        val c00 = FenceCellKey(bx, by)
                        val c10 = FenceCellKey(bx + bw - 1, by)
                        val c01 = FenceCellKey(bx, by + bh - 1)
                        val c11 = FenceCellKey(bx + bw - 1, by + bh - 1)
                        if (fenceMode != FenceMode.NONE) {
                            val fKind = if (fenceMode == FenceMode.WOOD) ObstacleKind.WOOD_FENCE else ObstacleKind.IRON_FENCE
                            val cellType = if (fenceMode == FenceMode.WOOD) CELL_WOOD_FENCE else CELL_IRON_FENCE
                            val gateTopX = bx + (bw - 2) / 2
                            val gateLeftY = by + (bh - 2) / 2
                            val blockFenceKeys = mutableListOf<FenceCellKey>()
                            for (x in bx until bx + bw) {
                                val isCorner = x == bx || x == bx + bw - 1
                                if (isCorner || (x != gateTopX && x != gateTopX + 1)) {
                                    blockFenceKeys.add(FenceCellKey(x, by))
                                    blockFenceKeys.add(FenceCellKey(x, by + bh - 1))
                                }
                            }
                            for (y in by + 1 until by + bh - 1) {
                                if (y != gateLeftY && y != gateLeftY + 1) {
                                    blockFenceKeys.add(FenceCellKey(bx, y))
                                    blockFenceKeys.add(FenceCellKey(bx + bw - 1, y))
                                }
                            }
                            val blockSet = blockFenceKeys.toSet()
                            cornerTorchKeys.add(c00); cornerTorchKeys.add(c10)
                            cornerTorchKeys.add(c01); cornerTorchKeys.add(c11)
                            for (fk in blockSet) {
                                setCell(fk.gx, fk.gy, cellType)
                                var mask = 0
                                if (FenceCellKey(fk.gx, fk.gy - 1) in blockSet) mask = mask or ObstacleSim.FENCE_N
                                if (FenceCellKey(fk.gx + 1, fk.gy) in blockSet) mask = mask or ObstacleSim.FENCE_E
                                if (FenceCellKey(fk.gx, fk.gy + 1) in blockSet) mask = mask or ObstacleSim.FENCE_S
                                if (FenceCellKey(fk.gx - 1, fk.gy) in blockSet) mask = mask or ObstacleSim.FENCE_W
                                val isCornerTorch = fk == c00 || fk == c10 || fk == c01 || fk == c11
                                val wx = cellCenterX(fk.gx)
                                val wy = cellCenterY(fk.gy)
                                val railHalf = if (fKind == ObstacleKind.WOOD_FENCE) cfg.woodFenceRailHalfThickness else cfg.ironFenceRailHalfThickness
                                val obs = ObstacleSim(
                                    id = nextObjId++,
                                    kind = fKind,
                                    x = wx,
                                    z = wy,
                                    halfW = railHalf,
                                    halfD = railHalf,
                                    height = cfg.fenceHeight,
                                    fenceMask = mask,
                                    gridX = fk.gx,
                                    gridY = fk.gy,
                                    cellHalfLen = cellSize * 0.5f,
                                    hasCornerTorch = isCornerTorch
                                )
                                fenceGrid[fk] = obs
                                obstacles.add(obs)
                            }
                        }

                        // 4 corner torches — ALL LIT (mounted on corner fence posts when fenced, poles when NONE)
                        val corners = arrayOf(c00, c10, c01, c11)
                        for (ck in corners) {
                            val tx = cellCenterX(ck.gx)
                            val ty = cellCenterY(ck.gy)
                            torches.add(
                                BrazierLight(
                                    x = tx,
                                    z = ty,
                                    phase = rng.nextFloat() * 6.28f,
                                    wallNormalX = 0f,
                                    wallNormalZ = 0f,
                                    mountY = sampleHeight(tx, ty) + (if (fenceMode != FenceMode.NONE) cfg.fenceTorchMountOffset else 1.45f),
                                    lit = true,
                                    isFreeStanding = true
                                )
                            )
                        }

                        // Graves inside the inner rect on 1x2 plots aligned with orientation (70% fill)
                        val pad = if (fenceMode != FenceMode.NONE) 1 else 0
                        val gx0 = bx + pad
                        val gy0 = by + pad
                        val gx1 = bx + bw - pad
                        val gy1 = by + bh - pad
                        val plotW = if (orient == GraveOrientation.HORIZONTAL) 2 else 1
                        val plotH = if (orient == GraveOrientation.VERTICAL) 2 else 1
                        val yawDeg = if (orient == GraveOrientation.HORIZONTAL) 90f else 0f
                        var py = gy0
                        while (py + plotH <= gy1) {
                            var px = gx0
                            while (px + plotW <= gx1) {
                                if (rng.nextFloat() < cfg.graveFillProb) {
                                    val variant = rng.nextInt(0, cfg.graveVariantCount)
                                    val spec = GRAVE_COLLIDER_SPECS[variant.mod(GRAVE_COLLIDER_SPECS.size)]
                                    val hw = spec.width * 0.5f
                                    val hd = spec.length * 0.5f
                                    val wx = (px + plotW * 0.5f) * cellSize
                                    val wy = (py + plotH * 0.5f) * cellSize
                                    val wz = sampleHeight(wx, wy)
                                    placedGraves.add(
                                        GraveData(
                                            x = wx,
                                            y = wy,
                                            z = wz,
                                            variant = variant,
                                            yawDeg = yawDeg,
                                            halfWidth = hw,
                                            halfDepth = hd,
                                            centerOffsetX = spec.centerOffsetX,
                                            centerOffsetY = spec.centerOffsetY,
                                            subBoxes = spec.boxes
                                        )
                                    )
                                    for (yy in py until py + plotH) {
                                        for (xx in px until px + plotW) {
                                            setCell(xx, yy, CELL_GRAVE_PLOT)
                                        }
                                    }
                                    obstacles.add(
                                        ObstacleSim(
                                            id = nextObjId++,
                                            kind = ObstacleKind.GRAVE_STONE,
                                            x = wx,
                                            z = wy,
                                            halfW = hw,
                                            halfD = hd,
                                            height = 1.0f,
                                            rotY = yawDeg * (PI.toFloat() / 180f),
                                            variant = variant,
                                            subBoxes = spec.boxes
                                        )
                                    )
                                }
                                px += plotW
                            }
                            py += plotH
                        }
                    }

                    SectorKind.TREES -> {
                        val plotsW = rng.nextInt(cfg.treeBlockPlotsMin, cfg.treeBlockPlotsMax + 1) // 3..7
                        val plotsH = rng.nextInt(cfg.treeBlockPlotsMin, cfg.treeBlockPlotsMax + 1) // 3..7
                        val bw = plotsW * 2 // 6..14
                        val bh = plotsH * 2 // 6..14
                        val bx = intX + rng.nextInt(0, interiorSize - bw + 1)
                        val by = intY + rng.nextInt(0, interiorSize - bh + 1)
                        val species = if (rng.nextBoolean()) TreeSpecies.OAK else TreeSpecies.SPRUCE
                        treeBlocks.add(TreeBlockData(nextBlockId++, bx, by, bw, bh, species))

                        // Mandatory non-edge empty corridor row OR column
                        val corridorIsRow = rng.nextBoolean()
                        val corridorIdx = if (corridorIsRow) {
                            rng.nextInt(1, plotsH - 1)
                        } else {
                            rng.nextInt(1, plotsW - 1)
                        }
                        for (py in 0 until plotsH) {
                            for (px in 0 until plotsW) {
                                if (corridorIsRow && py == corridorIdx) continue
                                if (!corridorIsRow && px == corridorIdx) continue
                                if (rng.nextFloat() >= cfg.treeFillProb) continue
                                val gx = bx + px * 2
                                val gy = by + py * 2
                                val wx = (gx + 1.0f) * cellSize + (rng.nextFloat() - 0.5f) * 0.4f
                                val wy = (gy + 1.0f) * cellSize + (rng.nextFloat() - 0.5f) * 0.4f
                                val sc = 0.88f + rng.nextFloat() * 0.34f
                                val trunkR = max(cfg.treeTrunkRadiusMeters * sc.coerceIn(0.85f, 1.18f), 0.21f)
                                placedTrees.add(
                                    TreeData(
                                        x = wx,
                                        y = wy,
                                        z = sampleHeight(wx, wy),
                                        species = species,
                                        scale = sc,
                                        yawDeg = rng.nextFloat() * 360f,
                                        trunkRadius = trunkR,
                                        isOuterForest = false
                                    )
                                )
                                setCell(gx, gy, CELL_TREE_TRUNK)
                                setCell(gx + 1, gy, CELL_TREE_TRUNK)
                                setCell(gx, gy + 1, CELL_TREE_TRUNK)
                                setCell(gx + 1, gy + 1, CELL_TREE_TRUNK)
                                obstacles.add(
                                    ObstacleSim(
                                        id = nextObjId++,
                                        kind = ObstacleKind.TREE_TRUNK,
                                        x = wx,
                                        z = wy,
                                        halfW = trunkR,
                                        halfD = trunkR,
                                        height = 3.6f,
                                        rotY = 0f
                                    )
                                )
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }

        // 9. Outer perimeter iron fence & brick pillars strictly along map boundary edge (outside road cells)
        val pillarStep = 4 * cellSize
        val perimeterInset = 0.22f
        val xSteps = (mapW / pillarStep).toInt().coerceAtLeast(1)
        val ySteps = (mapH / pillarStep).toInt().coerceAtLeast(1)
        val gateMinX = entranceGate.x - entranceGate.widthMeters * 0.5f
        val gateMaxX = entranceGate.x + entranceGate.widthMeters * 0.5f
        for (i in 0..xSteps) {
            val px = i * pillarStep
            val nx = ((i + 1) * pillarStep).coerceAtMost(mapW)
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, px, perimeterInset, 0.36f, 0.36f, 2.5f))
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, px, mapH - perimeterInset, 0.36f, 0.36f, 2.5f))
            if (i < xSteps) {
                val midX = (px + nx) * 0.5f
                val spanHalf = (nx - px) * 0.5f
                val railHalf = cfg.ironFenceRailHalfThickness
                if (midX < gateMinX || midX > gateMaxX) {
                    obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, midX, perimeterInset, spanHalf, railHalf, 2.1f))
                }
                obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, midX, mapH - perimeterInset, spanHalf, railHalf, 2.1f))
            }
        }
        val gateHalfW = entranceGate.widthMeters * 0.5f
        val gateLen = entranceGate.widthMeters
        val gateSubBoxes = listOf(
            // Left and right brick pillars (0.54 x 0.54 m centered at +-len*0.48)
            LocalObb(-gateLen * 0.48f, 0f, 0.27f, 0.27f),
            LocalObb(gateLen * 0.48f, 0f, 0.27f, 0.27f),
            // Iron gate bars/rail (0.10 m thick)
            LocalObb(0f, 0f, gateLen * 0.46f, 0.05f)
        )
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.ENTRANCE_IRON_GATE, entranceGate.x, perimeterInset, gateHalfW, 0.05f, 2.3f, subBoxes = gateSubBoxes))
        for (i in 1 until ySteps) {
            val py = i * pillarStep
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, perimeterInset, py, 0.36f, 0.36f, 2.5f))
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, mapW - perimeterInset, py, 0.36f, 0.36f, 2.5f))
        }
        for (i in 0 until ySteps) {
            val py = i * pillarStep
            val ny = ((i + 1) * pillarStep).coerceAtMost(mapH)
            val midY = (py + ny) * 0.5f
            val spanHalf = (ny - py) * 0.5f
            val railHalf = cfg.ironFenceRailHalfThickness
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, perimeterInset, midY, railHalf, spanHalf, 2.1f))
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, mapW - perimeterInset, midY, railHalf, spanHalf, 2.1f))
        }

        // Visual-only dense forest backdrop beyond the cemetery iron fence
        for (side in 0 until 4) {
            val count = if (side < 2) (gridW / 2) else (gridH / 2)
            for (k in 0..count) {
                val distOut = 3.2f + rng.nextFloat() * 5.0f
                val tx = when (side) {
                    0 -> k * 4.0f + (rng.nextFloat() - 0.5f) * 1.5f
                    1 -> k * 4.0f + (rng.nextFloat() - 0.5f) * 1.5f
                    2 -> -distOut
                    else -> mapW + distOut
                }
                val ty = when (side) {
                    0 -> -distOut
                    1 -> mapH + distOut
                    2 -> k * 4.0f + (rng.nextFloat() - 0.5f) * 1.5f
                    else -> k * 4.0f + (rng.nextFloat() - 0.5f) * 1.5f
                }
                val sp = if (rng.nextFloat() < 0.55f) TreeSpecies.SPRUCE else TreeSpecies.OAK
                placedTrees.add(
                    TreeData(
                        x = tx, y = ty, z = sampleHeight(tx, ty),
                        species = sp, scale = 1.0f + rng.nextFloat() * 0.45f,
                        yawDeg = rng.nextFloat() * 360f, trunkRadius = 0.45f, isOuterForest = true
                    )
                )
            }
        }

        // 10. Crypt & Storehouse physical wall colliders, doors, and guaranteed chests
        val wt = 0.26f
        val cryptMinX = cryptCellX * cellSize
        val cryptMaxX = (cryptCellX + cryptW) * cellSize
        val cryptMinY = cryptCellY * cellSize
        val cryptMaxY = (cryptCellY + cryptD) * cellSize
        val gateHalf = cellSize * 1.0f
        val stairCenterX = (cellCenterX(cryptCellX + 1) + cellCenterX(cryptCellX + 2)) * 0.5f
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, cryptMinX, (cryptMinY + cryptMaxY) * 0.5f, wt, cryptD * cellSize * 0.5f, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, cryptMaxX, (cryptMinY + cryptMaxY) * 0.5f, wt, cryptD * cellSize * 0.5f, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (cryptMinX + cryptMaxX) * 0.5f, cryptMaxY, cryptW * cellSize * 0.5f, wt, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (cryptMinX + (stairCenterX - gateHalf)) * 0.5f, cryptMinY, ((stairCenterX - gateHalf) - cryptMinX) * 0.5f, wt, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, ((stairCenterX + gateHalf) + cryptMaxX) * 0.5f, cryptMinY, (cryptMaxX - (stairCenterX + gateHalf)) * 0.5f, wt, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.CRYPT_GATE, stairCenterX, cryptMinY + wt * 0.2f, gateHalf, 0.11f, 2.75f))

        val stWt = 0.22f
        val stMinX = storeCellX * cellSize
        val stMaxX = (storeCellX + storeW) * cellSize
        val stMinY = storeCellY * cellSize
        val stMaxY = (storeCellY + storeD) * cellSize
        val stDoorX = cellCenterX(storeDoorCellX)
        val stDoorY = if (storeDoorFacingY < 0) stMinY else stMaxY
        val stDoorHalf = cellSize * 0.5f
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, stMinX, (stMinY + stMaxY) * 0.5f, stWt, storeD * cellSize * 0.5f, 2.8f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, stMaxX, (stMinY + stMaxY) * 0.5f, stWt, storeD * cellSize * 0.5f, 2.8f))
        val stSolidY = if (storeDoorFacingY < 0) stMaxY else stMinY
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (stMinX + stMaxX) * 0.5f, stSolidY, storeW * cellSize * 0.5f, stWt, 2.8f))
        if (stDoorX - stDoorHalf > stMinX + 0.05f) {
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (stMinX + (stDoorX - stDoorHalf)) * 0.5f, stDoorY, ((stDoorX - stDoorHalf) - stMinX) * 0.5f, stWt, 2.8f))
        }
        if (stMaxX > stDoorX + stDoorHalf + 0.05f) {
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, ((stDoorX + stDoorHalf) + stMaxX) * 0.5f, stDoorY, (stMaxX - (stDoorX + stDoorHalf)) * 0.5f, stWt, 2.8f))
        }
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.STOREHOUSE_DOOR, stDoorX, stDoorY, stDoorHalf, 0.09f, 2.25f))

        // 2 Guaranteed next-level chests inside the Storehouse
        val chestY = if (storeDoorFacingY < 0) cellCenterY(storeCellY + storeD - 2) else cellCenterY(storeCellY + 1)
        val chestYaw = if (storeDoorFacingY < 0) PI.toFloat() else 0f
        chests.add(ChestSim(nextObjId++, cellCenterX(storeCellX + 1), chestY, yaw = chestYaw, guaranteedNextLevel = true))
        chests.add(ChestSim(nextObjId++, cellCenterX(storeCellX + 2), chestY, yaw = chestYaw, guaranteedNextLevel = true))

        // 11. Yard Crates & Chests strictly inside free 14x14 sector interiors (NEVER on roads)
        val crateCount = rng.nextInt(cfg.yardCrateMin, cfg.yardCrateMax + 1)
        var placedCrates = 0
        for (attempt in 0 until 400) {
            if (placedCrates >= crateCount) break
            val gx = rng.nextInt(1, gridW - 1)
            val gy = rng.nextInt(1, gridH - 1)
            if (isRoad(gx, gy) || cellAt(gx, gy) != CELL_EMPTY) continue
            if (hypot((gx - spawnCellX).toFloat(), (gy - spawnCellY).toFloat()) < 3.0f) continue
            val cx = cellCenterX(gx) + (rng.nextFloat() - 0.5f) * 0.45f
            val cy = cellCenterY(gy) + (rng.nextFloat() - 0.5f) * 0.45f
            if (obstacles.any { it.overlapsCircle(cx, cy, 0.42f) }) continue
            val dropBandage = rng.nextFloat() < cfg.crateBandageChance
            props.add(
                PropSim(
                    id = nextObjId++,
                    kind = PropKind.CRATE,
                    x = cx,
                    z = cy,
                    rotY = rng.nextFloat() * 360f,
                    lootKind = if (dropBandage) LootKind.BANDAGE else null,
                    lootAmount = if (dropBandage) 1 else 0
                )
            )
            placedCrates++
        }

        val yardChestTarget = rng.nextInt(cfg.yardChestMin, cfg.yardChestMax + 1)
        var placedYardChests = 0
        for (attempt in 0 until 300) {
            if (placedYardChests >= yardChestTarget) break
            val gx = rng.nextInt(1, gridW - 1)
            val gy = rng.nextInt(1, gridH - 1)
            if (isRoad(gx, gy) || cellAt(gx, gy) != CELL_EMPTY) continue
            if (hypot((gx - spawnCellX).toFloat(), (gy - spawnCellY).toFloat()) < 10f) continue
            val cx = cellCenterX(gx)
            val cy = cellCenterY(gy)
            if (obstacles.any { it.overlapsCircle(cx, cy, 0.72f) }) continue
            chests.add(ChestSim(nextObjId++, cx, cy, yaw = rng.nextInt(0, 4) * (PI.toFloat() * 0.5f), guaranteedNextLevel = false))
            placedYardChests++
        }

        // 11b. Rich natural cemetery filler between sectors & blocks (boulders, stumps, fallen logs, dry bushes)
        val natureProps = mutableListOf<NaturePropData>()
        val natureTarget = ((sectorCols * sectorRows) * 3.8f).toInt().coerceIn(32, 96)
        var placedNature = 0
        for (attempt in 0 until natureTarget * 10) {
            if (placedNature >= natureTarget) break
            val gx = rng.nextInt(1, gridW - 1)
            val gy = rng.nextInt(1, gridH - 1)
            if (isRoad(gx, gy) || cellAt(gx, gy) != CELL_EMPTY) continue
            if (hypot((gx - spawnCellX).toFloat(), (gy - spawnCellY).toFloat()) < 2.6f) continue
            val wx = cellCenterX(gx) + (rng.nextFloat() - 0.5f) * 0.9f
            val wy = cellCenterY(gy) + (rng.nextFloat() - 0.5f) * 0.9f
            // Keep clear of crypt & storehouse doorways
            if (hypot(wx - cellCenterX(cryptApproachX), wy - cellCenterY(cryptApproachY)) < 3.2f) continue
            if (hypot(wx - cellCenterX(storeDoorCellX), wy - cellCenterY(storeDoorCellY)) < 2.8f) continue
            // Keep clear of crates & chests
            if (props.any { hypot(it.x - wx, it.z - wy) < 1.35f }) continue
            if (chests.any { hypot(it.x - wx, it.z - wy) < 1.6f }) continue
            if (natureProps.any { hypot(it.x - wx, it.y - wy) < 1.65f }) continue

            val roll = rng.nextFloat()
            val kind = when {
                roll < 0.30f -> NaturePropKind.DRY_BUSH
                roll < 0.56f -> NaturePropKind.BOULDER
                roll < 0.80f -> NaturePropKind.STUMP
                else -> NaturePropKind.FALLEN_LOG
            }
            val sc = 0.80f + rng.nextFloat() * 0.45f
            val yawDeg = rng.nextFloat() * 360f
            val yawRad = yawDeg * (PI.toFloat() / 180f)
            val (hw, hd, obsH) = when (kind) {
                NaturePropKind.BOULDER -> Triple(0.42f * sc, 0.36f * sc, 0.62f * sc)
                NaturePropKind.STUMP -> Triple(0.32f * sc, 0.32f * sc, 0.52f * sc)
                NaturePropKind.FALLEN_LOG -> Triple(0.92f * sc, 0.22f * sc, 0.38f * sc)
                NaturePropKind.DRY_BUSH -> Triple(0.45f * sc, 0.45f * sc, 0.72f * sc)
            }
            val probeR = max(hw, hd) + 0.42f
            if (obstacles.any { it.overlapsCircle(wx, wy, probeR) }) continue

            val wz = sampleHeight(wx, wy)
            natureProps.add(
                NaturePropData(
                    x = wx,
                    y = wy,
                    z = wz,
                    kind = kind,
                    scale = sc,
                    yawDeg = yawDeg,
                    halfW = hw,
                    halfD = hd,
                    variant = rng.nextInt(0, 3)
                )
            )
            // Solid colliders for boulders, stumps, and fallen logs; dry bushes stay passable
            when (kind) {
                NaturePropKind.BOULDER -> obstacles.add(
                    ObstacleSim(nextObjId++, ObstacleKind.BOULDER, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                )
                NaturePropKind.STUMP -> obstacles.add(
                    ObstacleSim(nextObjId++, ObstacleKind.STUMP, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                )
                NaturePropKind.FALLEN_LOG -> obstacles.add(
                    ObstacleSim(nextObjId++, ObstacleKind.FALLEN_LOG, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                )
                NaturePropKind.DRY_BUSH -> Unit
            }
            placedNature++
        }

        // 12. Enemies: >= 15 cells from spawn, aggroRadius <= 12 cells
        val minEnemyDistCells = cfg.enemyMinDistFromSpawnCells.toFloat()
        val enemyAggroMeters = cfg.enemyDefaultAggroRadiusCells * cellSize
        fun isValidEnemyPos(gx: Int, gy: Int): Boolean {
            if (!inBounds(gx, gy)) return false
            val k = cellAt(gx, gy)
            if (k != CELL_EMPTY && k != CELL_PATH) return false
            if (hypot((gx - spawnCellX).toFloat(), (gy - spawnCellY).toFloat()) < minEnemyDistCells) return false
            val wx = cellCenterX(gx); val wy = cellCenterY(gy)
            if (obstacles.any { it.overlapsCircle(wx, wy, 0.55f) }) return false
            return true
        }

        // 1 Armored Guard near the Crypt courtyard
        var guardPlaced = false
        for (r in 2..10) {
            if (guardPlaced) break
            for (dy in -r..r) {
                for (dx in -r..r) {
                    val gx = cryptApproachX + dx
                    val gy = cryptApproachY - r + dy
                    if (isValidEnemyPos(gx, gy)) {
                        enemies.add(
                            DungeonGenerator.spawnEnemy(
                                id = nextObjId++, kind = EnemyKind.ARMORED_GUARD,
                                x = cellCenterX(gx), z = cellCenterY(gy),
                                floor = 1, rng = rng, tuning = tuning,
                                aggroRadius = enemyAggroMeters
                            )
                        )
                        guardPlaced = true
                        break
                    }
                }
                if (guardPlaced) break
            }
        }

        // 3-5 Hound Packs (2-3 hounds per pack)
        val houndPacks = rng.nextInt(cfg.houndPackMin, cfg.houndPackMax + 1)
        var packIdSeq = 1
        var packsCreated = 0
        for (attempt in 0 until 320) {
            if (packsCreated >= houndPacks) break
            val gx = rng.nextInt(2, gridW - 2)
            val gy = rng.nextInt(2, gridH - 2)
            if (!isValidEnemyPos(gx, gy)) continue
            val packSize = rng.nextInt(cfg.houndPackSizeMin, cfg.houndPackSizeMax + 1)
            val pid = packIdSeq++
            var spawnedInPack = 0
            val offsets = arrayOf(0 to 0, 1 to 0, 0 to 1, -1 to 0, 0 to -1, 1 to 1)
            for ((ox, oy) in offsets) {
                if (spawnedInPack >= packSize) break
                if (isValidEnemyPos(gx + ox, gy + oy)) {
                    enemies.add(
                        DungeonGenerator.spawnEnemy(
                            id = nextObjId++, kind = EnemyKind.HOUND,
                            x = cellCenterX(gx + ox), z = cellCenterY(gy + oy),
                            floor = 1, rng = rng, tuning = tuning,
                            aggroRadius = enemyAggroMeters, packId = pid
                        )
                    )
                    spawnedInPack++
                }
            }
            if (spawnedInPack >= cfg.houndPackSizeMin) packsCreated++
        }

        // 3-5 Solo Gravediggers
        val gravediggerTarget = rng.nextInt(cfg.gravediggerMin, cfg.gravediggerMax + 1)
        var gravediggersSpawned = 0
        for (attempt in 0 until 260) {
            if (gravediggersSpawned >= gravediggerTarget) break
            val gx = rng.nextInt(2, gridW - 2)
            val gy = rng.nextInt(2, gridH - 2)
            if (!isValidEnemyPos(gx, gy)) continue
            enemies.add(
                DungeonGenerator.spawnEnemy(
                    id = nextObjId++, kind = EnemyKind.GRAVEDIGGER,
                    x = cellCenterX(gx), z = cellCenterY(gy),
                    floor = 1, rng = rng, tuning = tuning,
                    aggroRadius = enemyAggroMeters
                )
            )
            gravediggersSpawned++
        }

        // 13. Build coarse walkableMask (metadata only) & tiles array (ALL in-bounds cells TILE_FLOOR on Level 1;
        // runtime collision & navigation use real object colliders, NEVER whole-cell TILE_WALL blocks!)
        val walkableMask = BooleanArray(gridW * gridH)
        val tiles = ByteArray(gridW * gridH) { TILE_FLOOR }
        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                val k = cellAt(x, y)
                val walkable = when (k) {
                    CELL_EMPTY, CELL_PATH, CELL_CRYPT_FLOOR, CELL_STOREHOUSE_FLOOR,
                    CELL_CRYPT_GATE, CELL_STOREHOUSE_DOOR, CELL_WOOD_FENCE -> true
                    else -> false
                }
                walkableMask[y * gridW + x] = walkable
            }
        }

        // Stairs coordinates inside crypt
        val stairTopY = cellCenterY(cryptCellY + 2)
        val stairBottomY = cellCenterY(cryptCellY + cryptD - 2) + cellSize * 0.25f

        val cryptData = CryptData(
            cellX = cryptCellX, cellY = cryptCellY, widthCells = cryptW, depthCells = cryptD,
            floorZ = cryptPad.targetZ,
            minX = cryptMinX, minY = cryptMinY,
            maxX = cryptMaxX, maxY = cryptMaxY,
            doorX = stairCenterX, doorY = cellCenterY(cryptCellY),
            doorFacingDirY = -1,
            stairTopX = stairCenterX, stairTopY = stairTopY,
            stairBottomX = stairCenterX, stairBottomY = stairBottomY,
            stairWidth = cellSize * 1.9f
        )
        val storehouseData = StorehouseData(
            cellX = storeCellX, cellY = storeCellY, widthCells = storeW, depthCells = storeD,
            floorZ = storePad.targetZ,
            minX = stMinX, minY = stMinY,
            maxX = stMaxX, maxY = stMaxY,
            doorX = cellCenterX(storeDoorCellX), doorY = cellCenterY(storeDoorCellY),
            doorFacingDirY = storeDoorFacingY
        )

        val level1Data = Level1Data(
            seed = seed,
            gridWidth = gridW,
            gridHeight = gridH,
            cellSize = cellSize,
            samplesPerCell = samplesPerCell,
            heightSamplesW = samplesW,
            heightSamplesH = samplesH,
            sampleStepMeters = sampleStep,
            skirtMeters = skirt,
            heightGrid = heightGrid,
            splatWeights = splatWeights,
            walkableMask = walkableMask,
            spawnX = spawnX,
            spawnY = spawnY,
            spawnZ = sampleHeight(spawnX, spawnY),
            entranceGate = entranceGate,
            crypt = cryptData,
            storehouse = storehouseData,
            graveBlocks = graveBlocks,
            graves = placedGraves,
            treeBlocks = treeBlocks,
            trees = placedTrees,
            paths = emptyList(),
            sectorSize = secSize,
            sectorCols = sectorCols,
            sectorRows = sectorRows,
            sectorKinds = sectorKinds.toList(),
            roadMask = roadMask,
            natureProps = natureProps
        )

        return DungeonFloor(
            floorNumber = 1,
            biome = Biome.CEMETERY,
            width = gridW,
            height = gridH,
            tiles = tiles,
            spawnX = spawnX,
            spawnZ = spawnY,
            stairsX = stairCenterX,
            stairsZ = stairBottomY,
            isBossFloor = false,
            braziers = torches,
            props = props,
            enemies = enemies,
            generationId = seed xor (1L shl 32),
            obstacles = obstacles,
            level1 = level1Data,
            chests = chests,
            torchPickup = null // v1.2.1: NO ground torch pickups on Level 1
        )
    }
}
