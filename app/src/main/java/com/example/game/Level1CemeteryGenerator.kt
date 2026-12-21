package com.example.game

import com.example.model.Biome
import com.example.model.DevTuningConfig
import com.example.model.EnemyKind
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Deterministic procedural generator for Location 1 «Кладбище» (Release 1.2.5).
 *
 * Fixed layout:
 * - Map: 98 width x 104 height (1 cell = 1 m), 6x6 grid of 14x14 sectors.
 * - 2-cell inter-sector gaps (wet mud roads), 2-cell L/R/T outer margins (normal ground),
 *   8-cell bottom damper zone at spawn (normal ground).
 * - Far row (r = 5, sy = 0): Crypt and Secret Storehouse in two distinct random sectors,
 *   facing South toward spawn with >= 3 free cells in front inside their sector.
 * - Remaining 34 sectors rolled in order r = 0..5, c = 0..5: Graves 60%, Trees 30%, Empty 10%.
 * - Rules 3a (max 2 grave sectors per group, no adjacent pairs), 3b (<= 3 grave blocks in any 2x2),
 *   3c (>= 1 grave block in r = 0 near spawn).
 * - Shared level-wide grave orientation, 2x3 centered plots, 70% fill; single wood fence (0 exits),
 *   merged 30x14 / 14x30 iron fence (4 random 2-cell exits >= 2 cells from corners), 4 lit corner torches.
 * - Tree blocks: full 14x14 (7x7 2x2 plots), centered trees, 60% fill, 1 species, 1 non-edge empty corridor.
 * - BFS reachability from spawn with hero radius & real colliders (up to 50 seed retries).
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

    private const val MAX_REACHABILITY_RETRIES = 50
    private const val HERO_REACH_RADIUS = 0.25f

    private data class FlatPad(
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
        val collar: Float = 1.6f,
        var targetZ: Float = 0f
    )

    private data class FenceCellKey(val gx: Int, val gy: Int)

    private data class MergedPair(val s1: Pair<Int, Int>, val s2: Pair<Int, Int>)

    fun generate(
        seed: Long,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT,
        cfg: Level1Config = LEVEL1_CONFIG
    ): DungeonFloor {
        var lastFloor: DungeonFloor? = null
        for (attempt in 0 until MAX_REACHABILITY_RETRIES) {
            val attemptSeed = if (attempt == 0) {
                seed
            } else {
                seed xor (attempt.toLong() * 0x517cc1b727220a95L)
            }
            val (floor, ok) = generateAttempt(attemptSeed, seed, tuning, cfg)
            lastFloor = floor
            if (ok) return floor
        }
        return lastFloor!!
    }

    private fun generateAttempt(
        rngSeed: Long,
        logicalSeed: Long,
        tuning: DevTuningConfig,
        cfg: Level1Config
    ): Pair<DungeonFloor, Boolean> {
        val rng = Random(rngSeed)
        val cellSize = cfg.cellSizeMeters
        val sectorCols = Level1Config.SECTOR_COLS // 6
        val sectorRows = Level1Config.SECTOR_ROWS // 6
        val secSize = Level1Config.SECTOR_SIZE_CELLS // 14
        val gapCells = Level1Config.SECTOR_GAP_CELLS // 2
        val marginCells = Level1Config.PERIMETER_MARGIN_CELLS // 2
        val damperZoneCells = cfg.spawnDamperZoneCells // 8
        val sectorStride = secSize + gapCells // 16

        val gridW = Level1Config.MAP_WIDTH_CELLS // 98 = 2 + 6*14 + 5*2 + 2
        val damperStartY = marginCells + sectorRows * secSize + (sectorRows - 1) * gapCells // 96
        val damperEndY = damperStartY + damperZoneCells // 104
        val gridH = Level1Config.MAP_HEIGHT_CELLS // 104
        val mapW = gridW * cellSize
        val mapH = gridH * cellSize

        fun sectorStartX(sx: Int): Int = marginCells + sx * sectorStride
        fun sectorStartY(sy: Int): Int = marginCells + sy * sectorStride

        val cellKinds = ByteArray(gridW * gridH)
        val roadMask = BooleanArray(gridW * gridH)
        val sectorKinds = Array(sectorCols * sectorRows) { SectorKind.EMPTY }
        val assignedSectors = BooleanArray(sectorCols * sectorRows)

        fun inBounds(gx: Int, gy: Int): Boolean = gx in 0 until gridW && gy in 0 until gridH
        fun cellAt(gx: Int, gy: Int): Byte = if (inBounds(gx, gy)) cellKinds[gy * gridW + gx] else CELL_CRYPT_WALL
        fun setCell(gx: Int, gy: Int, kind: Byte) {
            if (inBounds(gx, gy)) cellKinds[gy * gridW + gx] = kind
        }
        fun isRoad(gx: Int, gy: Int): Boolean = inBounds(gx, gy) && roadMask[gy * gridW + gx]
        fun cellCenterX(gx: Int): Float = (gx + 0.5f) * cellSize
        fun cellCenterY(gy: Int): Float = (gy + 0.5f) * cellSize
        fun sectorIndex(sx: Int, sy: Int): Int = sy * sectorCols + sx

        // 1. Mark ONLY 2-cell inter-sector gaps as wet mud roads; margins & damper stay normal ground
        val sectorsMaxCoord = gridW - marginCells // 96 (also == damperStartY)
        for (y in marginCells until sectorsMaxCoord) {
            val relY = y - marginCells
            val inYGap = (relY % sectorStride) >= secSize
            for (x in marginCells until sectorsMaxCoord) {
                val relX = x - marginCells
                val inXGap = (relX % sectorStride) >= secSize
                if (inXGap || inYGap) {
                    val idx = y * gridW + x
                    roadMask[idx] = true
                    cellKinds[idx] = CELL_PATH
                }
            }
        }

        // 2. Spawn at bottom center inside 8-cell damper zone, facing North
        val spawnX = mapW * 0.5f // 49.0m
        val spawnCellX = (spawnX / cellSize).toInt().coerceIn(1, gridW - 2)
        val spawnCellY = damperEndY - 3 // cell 101 -> y = 101.5m
        val spawnY = cellCenterY(spawnCellY)

        val entranceGate = EntranceGateData(
            x = spawnX,
            y = mapH - 0.25f,
            z = 0f,
            horizontal = true,
            widthMeters = cellSize * 4f
        )

        // 3. Far row (r = 5 -> sy = 0): Crypt & Secret Storehouse in two distinct random sectors
        val cryptW = cfg.cryptWidthCells // 4
        val cryptD = cfg.cryptDepthCells // 6
        val storeW = cfg.storehouseWidthCells // 4
        val storeD = cfg.storehouseDepthCells // 4

        val cryptSx = rng.nextInt(0, sectorCols)
        val storeCandidates = (0 until sectorCols).filter { it != cryptSx }
        val storeSx = storeCandidates[rng.nextInt(storeCandidates.size)]

        sectorKinds[sectorIndex(cryptSx, 0)] = SectorKind.CRYPT
        assignedSectors[sectorIndex(cryptSx, 0)] = true
        sectorKinds[sectorIndex(storeSx, 0)] = SectorKind.STOREHOUSE
        assignedSectors[sectorIndex(storeSx, 0)] = true

        // South-facing buildings with >= 3 free cells in front inside their 14x14 sector (y in 2..15)
        val cryptCellX = sectorStartX(cryptSx) + (secSize - cryptW) / 2
        val cryptMaxStartY = sectorStartY(0) + secSize - cryptD - 3 // 2 + 14 - 6 - 3 = 7
        val cryptCellY = rng.nextInt(sectorStartY(0) + 1, cryptMaxStartY + 1) // 3..7

        for (y in cryptCellY until cryptCellY + cryptD) {
            for (x in cryptCellX until cryptCellX + cryptW) {
                val isBorder = x == cryptCellX || x == cryptCellX + cryptW - 1 ||
                    y == cryptCellY || y == cryptCellY + cryptD - 1
                val isGateCell = y == cryptCellY + cryptD - 1 && (x == cryptCellX + 1 || x == cryptCellX + 2)
                when {
                    isGateCell -> setCell(x, y, CELL_CRYPT_GATE)
                    isBorder -> setCell(x, y, CELL_CRYPT_WALL)
                    else -> setCell(x, y, CELL_CRYPT_FLOOR)
                }
            }
        }
        val cryptApproachX = cryptCellX + 1
        val cryptApproachY = cryptCellY + cryptD

        val storeCellX = sectorStartX(storeSx) + (secSize - storeW) / 2
        val storeMaxStartY = sectorStartY(0) + secSize - storeD - 3 // 2 + 14 - 4 - 3 = 9
        val storeCellY = rng.nextInt(sectorStartY(0) + 1, storeMaxStartY + 1) // 3..9
        val storeDoorCellX = storeCellX + 1 + rng.nextInt(0, 2)
        val storeDoorCellY = storeCellY + storeD - 1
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
        val storeApproachY = storeDoorCellY + 1

        // 4. Assign remaining 34 sectors in order: r = 0 -> 5 (sy = 5 downTo 0), c = 0 -> 5
        fun orthogonalGraveNeighbors(sx: Int, sy: Int): List<Pair<Int, Int>> {
            val out = ArrayList<Pair<Int, Int>>(4)
            for ((dx, dy) in arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                val nx = sx + dx
                val ny = sy + dy
                if (nx in 0 until sectorCols && ny in 0 until sectorRows &&
                    sectorKinds[sectorIndex(nx, ny)] == SectorKind.GRAVES
                ) {
                    out.add(nx to ny)
                }
            }
            return out
        }

        fun canPlaceGravesAt(sx: Int, sy: Int): Boolean {
            // Condition 3a: orthogonal component size <= 2 (so no 3+ chains/L-shapes, no adjacent pairs)
            val neigh = orthogonalGraveNeighbors(sx, sy)
            if (neigh.size >= 2) return false
            if (neigh.size == 1) {
                val (nx, ny) = neigh[0]
                val neighborHasOtherGrave = orthogonalGraveNeighbors(nx, ny).any { it.first != sx || it.second != sy }
                if (neighborHasOtherGrave) return false
            }
            // Condition 3b: every 2x2 window containing (sx, sy) has max 3 grave blocks
            for (wy in (sy - 1)..sy) {
                for (wx in (sx - 1)..sx) {
                    if (wx !in 0 until sectorCols - 1 || wy !in 0 until sectorRows - 1) continue
                    var count = 1 // counting candidate (sx, sy)
                    for (dy in 0..1) {
                        for (dx in 0..1) {
                            val cx = wx + dx
                            val cy = wy + dy
                            if ((cx != sx || cy != sy) && sectorKinds[sectorIndex(cx, cy)] == SectorKind.GRAVES) {
                                count++
                            }
                        }
                    }
                    if (count > 3) return false
                }
            }
            return true
        }

        val pGraves = cfg.sectorPGraves // 0.60
        val pTreesEnd = pGraves + cfg.sectorPTrees // 0.90
        val treeFallbackProb = cfg.sectorPTrees / (cfg.sectorPTrees + cfg.sectorPEmpty) // 0.75

        for (r in 0 until sectorRows) {
            val sy = sectorRows - 1 - r // r = 0 -> sy = 5 (near spawn), r = 5 -> sy = 0 (far row)
            for (c in 0 until sectorCols) {
                val sIdx = sectorIndex(c, sy)
                if (assignedSectors[sIdx]) continue
                val roll = rng.nextFloat()
                val desired = when {
                    roll < pGraves -> SectorKind.GRAVES
                    roll < pTreesEnd -> SectorKind.TREES
                    else -> SectorKind.EMPTY
                }
                sectorKinds[sIdx] = if (desired == SectorKind.GRAVES && !canPlaceGravesAt(c, sy)) {
                    if (rng.nextFloat() < treeFallbackProb) SectorKind.TREES else SectorKind.EMPTY
                } else {
                    desired
                }
                assignedSectors[sIdx] = true
            }
            // Condition 3c: row r = 0 (sy = 5) must have at least 1 grave block
            if (r == 0) {
                val hasGraveInRow0 = (0 until sectorCols).any { sectorKinds[sectorIndex(it, sy)] == SectorKind.GRAVES }
                if (!hasGraveInRow0) {
                    val validCols = (0 until sectorCols).filter { canPlaceGravesAt(it, sy) }
                    val pickC = if (validCols.isNotEmpty()) validCols[rng.nextInt(validCols.size)] else rng.nextInt(0, sectorCols)
                    sectorKinds[sectorIndex(pickC, sy)] = SectorKind.GRAVES
                }
            }
        }

        // 5. Partition GRAVES sectors into orthogonal MergedPairs (30x14 / 14x30) and Singles (14x14)
        val mergedSectors = mutableSetOf<Pair<Int, Int>>()
        val mergedPairs = mutableListOf<MergedPair>()
        val singleGraveSectors = mutableListOf<Pair<Int, Int>>()

        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                if (sectorKinds[sectorIndex(sx, sy)] != SectorKind.GRAVES) continue
                val sec = sx to sy
                if (sec in mergedSectors) continue
                val right = (sx + 1) to sy
                val down = sx to (sy + 1)
                when {
                    sx + 1 < sectorCols && sectorKinds[sectorIndex(sx + 1, sy)] == SectorKind.GRAVES -> {
                        mergedSectors.add(sec)
                        mergedSectors.add(right)
                        mergedPairs.add(MergedPair(sec, right))
                    }
                    sy + 1 < sectorRows && sectorKinds[sectorIndex(sx, sy + 1)] == SectorKind.GRAVES -> {
                        mergedSectors.add(sec)
                        mergedSectors.add(down)
                        mergedPairs.add(MergedPair(sec, down))
                    }
                    else -> singleGraveSectors.add(sec)
                }
            }
        }
        val mergedGraveSectorIndices = mergedSectors.map { sectorIndex(it.first, it.second) }.toSet()

        // 6. Heightmap generation (sampleStep = 0.5 m, 2 samples per cell)
        val samplesPerCell = 2
        val sampleStep = cellSize / samplesPerCell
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

        // Build grave blocks, tree blocks, perimeter, landmarks before finalizing terrain splat weights
        // so that merged block interiors have roadMask = false before splatting!
        val graveBlocks = mutableListOf<GraveBlockData>()
        val placedGraves = mutableListOf<GraveData>()
        val treeBlocks = mutableListOf<TreeBlockData>()
        val placedTrees = mutableListOf<TreeData>()
        val obstacles = mutableListOf<ObstacleSim>()
        val fenceGrid = mutableMapOf<FenceCellKey, ObstacleSim>()
        val torches = mutableListOf<BrazierLight>()
        val props = mutableListOf<PropSim>()
        val chests = mutableListOf<ChestSim>()
        val enemies = mutableListOf<EnemySim>()
        val mergedExitCenters = mutableListOf<Pair<Float, Float>>()

        var nextBlockId = 1
        var nextObjId = 1

        // Precompute terrain height sampler (independent of splat weights)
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

        // 7. Build Grave Blocks (shared orientation rolled once for the entire level)
        val levelGraveOrientation = if (rng.nextBoolean()) GraveOrientation.HORIZONTAL else GraveOrientation.VERTICAL

        fun buildGraveBlock(
            bx: Int,
            by: Int,
            bw: Int,
            bh: Int,
            fenceMode: FenceMode,
            orientation: GraveOrientation
        ) {
            val gb = GraveBlockData(
                id = nextBlockId++,
                cellX = bx,
                cellY = by,
                widthCells = bw,
                heightCells = bh,
                orientation = orientation,
                fenceMode = fenceMode,
                litCornerIndex = -1
            )
            graveBlocks.add(gb)

            // Clear any absorbed 2-cell gap inside merged blocks back to normal ground
            for (yy in by until by + bh) {
                for (xx in bx until bx + bw) {
                    setCell(xx, yy, CELL_EMPTY)
                    roadMask[yy * gridW + xx] = false
                }
            }

            val fKind = if (fenceMode == FenceMode.WOOD) ObstacleKind.WOOD_FENCE else ObstacleKind.IRON_FENCE
            val cellType = if (fenceMode == FenceMode.WOOD) CELL_WOOD_FENCE else CELL_IRON_FENCE
            val hasExits = fenceMode == FenceMode.IRON

            // Merged blocks have 4 exits (1 per side, width 2 cells, >= 2 fence cells from corners).
            // Single wood blocks have 0 exits.
            val gateTopX = if (hasExits) rng.nextInt(bx + 3, bx + bw - 4) else -100
            val gateBottomX = if (hasExits) rng.nextInt(bx + 3, bx + bw - 4) else -100
            val gateLeftY = if (hasExits) rng.nextInt(by + 3, by + bh - 4) else -100
            val gateRightY = if (hasExits) rng.nextInt(by + 3, by + bh - 4) else -100

            if (hasExits) {
                mergedExitCenters.add(((gateTopX + 1f) * cellSize) to ((by + 0.5f) * cellSize))
                mergedExitCenters.add(((gateBottomX + 1f) * cellSize) to ((by + bh - 0.5f) * cellSize))
                mergedExitCenters.add(((bx + 0.5f) * cellSize) to ((gateLeftY + 1f) * cellSize))
                mergedExitCenters.add(((bx + bw - 0.5f) * cellSize) to ((gateRightY + 1f) * cellSize))
            }

            val blockFenceKeys = mutableListOf<FenceCellKey>()
            val c00 = FenceCellKey(bx, by)
            val c10 = FenceCellKey(bx + bw - 1, by)
            val c01 = FenceCellKey(bx, by + bh - 1)
            val c11 = FenceCellKey(bx + bw - 1, by + bh - 1)

            // North and South sides
            for (x in bx until bx + bw) {
                val isCorner = x == bx || x == bx + bw - 1
                if (isCorner || !hasExits || (x != gateTopX && x != gateTopX + 1)) {
                    blockFenceKeys.add(FenceCellKey(x, by))
                }
                if (isCorner || !hasExits || (x != gateBottomX && x != gateBottomX + 1)) {
                    blockFenceKeys.add(FenceCellKey(x, by + bh - 1))
                }
            }
            // West and East sides
            for (y in by + 1 until by + bh - 1) {
                if (!hasExits || (y != gateLeftY && y != gateLeftY + 1)) {
                    blockFenceKeys.add(FenceCellKey(bx, y))
                }
                if (!hasExits || (y != gateRightY && y != gateRightY + 1)) {
                    blockFenceKeys.add(FenceCellKey(bx + bw - 1, y))
                }
            }

            val blockSet = blockFenceKeys.toSet()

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

            // 4 lit torches at fence corners
            for (ck in arrayOf(c00, c10, c01, c11)) {
                val tx = cellCenterX(ck.gx)
                val ty = cellCenterY(ck.gy)
                torches.add(
                    BrazierLight(
                        x = tx,
                        z = ty,
                        phase = rng.nextFloat() * 6.28f,
                        wallNormalX = 0f,
                        wallNormalZ = 0f,
                        mountY = sampleHeight(tx, ty) + cfg.fenceTorchMountOffset,
                        lit = true,
                        isFreeStanding = true
                    )
                )
            }

            // Fill inner area (12x12, 28x12, or 12x28) with center-aligned 2x3 / 3x2 grave plots (70% fill)
            val gx0 = bx + 1
            val gy0 = by + 1
            val innerW = bw - 2
            val innerH = bh - 2
            val plotW = if (orientation == GraveOrientation.HORIZONTAL) 3 else 2
            val plotH = if (orientation == GraveOrientation.VERTICAL) 3 else 2
            val yawDeg = if (orientation == GraveOrientation.HORIZONTAL) 90f else 0f

            val plotCols = innerW / plotW
            val plotRows = innerH / plotH
            val startPlotX = gx0 + (innerW - plotCols * plotW) * 0.5f
            val startPlotY = gy0 + (innerH - plotRows * plotH) * 0.5f

            for (cy in 0 until plotRows) {
                val pyF = startPlotY + cy * plotH
                for (cx in 0 until plotCols) {
                    val pxF = startPlotX + cx * plotW
                    if (rng.nextFloat() < cfg.graveFillProb) {
                        val variant = rng.nextInt(0, cfg.graveVariantCount)
                        val spec = GRAVE_COLLIDER_SPECS[variant.mod(GRAVE_COLLIDER_SPECS.size)]
                        val hw = spec.width * 0.5f
                        val hd = spec.length * 0.5f
                        val wx = (pxF + plotW * 0.5f) * cellSize
                        val wy = (pyF + plotH * 0.5f) * cellSize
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
                        val minCellX = floor(pxF + 0.01f).toInt().coerceIn(gx0, gx0 + innerW - 1)
                        val maxCellX = (ceil(pxF + plotW - 0.01f).toInt() - 1).coerceIn(minCellX, gx0 + innerW - 1)
                        val minCellY = floor(pyF + 0.01f).toInt().coerceIn(gy0, gy0 + innerH - 1)
                        val maxCellY = (ceil(pyF + plotH - 0.01f).toInt() - 1).coerceIn(minCellY, gy0 + innerH - 1)
                        for (yy in minCellY..maxCellY) {
                            for (xx in minCellX..maxCellX) {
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
                }
            }
        }

        for (pair in mergedPairs) {
            val (s1, s2) = pair
            val isHoriz = s1.second == s2.second
            val minSx = minOf(s1.first, s2.first)
            val minSy = minOf(s1.second, s2.second)
            val bx = sectorStartX(minSx)
            val by = sectorStartY(minSy)
            val bw = if (isHoriz) secSize * 2 + gapCells else secSize
            val bh = if (isHoriz) secSize else secSize * 2 + gapCells
            buildGraveBlock(bx, by, bw, bh, FenceMode.IRON, levelGraveOrientation)
        }

        for (sec in singleGraveSectors) {
            val bx = sectorStartX(sec.first)
            val by = sectorStartY(sec.second)
            buildGraveBlock(bx, by, secSize, secSize, FenceMode.WOOD, levelGraveOrientation)
        }

        // Compute terrain splat weights after merged grave blocks clear absorbed road gaps
        for (sy in 0 until samplesH) {
            val wy = sy * sampleStep - skirt
            val gy = floor(wy / cellSize).toInt().coerceIn(0, gridH - 1)
            for (sx in 0 until samplesW) {
                val wx = sx * sampleStep - skirt
                val nA = valueNoise2(wx * 0.24f, wy * 0.24f)
                val nB = valueNoise2(wx * 0.52f + 13.7f, wy * 0.52f + 4.3f)
                val gx = floor(wx / cellSize).toInt().coerceIn(0, gridW - 1)

                var wMud = 0.26f + nA * 0.24f
                var wGrass = (0.58f - nA * 0.30f).coerceAtLeast(0.10f)
                var wLeaves = (0.28f + (nB - 0.45f) * 0.46f).coerceAtLeast(0.06f)
                var wWet = if (nA > 0.68f && nB > 0.54f) (nA - 0.68f) * 1.4f else 0f

                if (isRoad(gx, gy)) {
                    val puddle = if (nB > 0.52f) 0.42f + (nB - 0.52f) * 0.70f else 0.18f
                    wMud += 0.35f
                    wWet = max(wWet, puddle)
                    wGrass *= 0.45f
                    wLeaves *= 0.60f
                }

                val sum = (wMud + wGrass + wLeaves + wWet).coerceAtLeast(0.001f)
                val wi = (sy * samplesW + sx) * 4
                splatWeights[wi] = wMud / sum
                splatWeights[wi + 1] = wGrass / sum
                splatWeights[wi + 2] = wLeaves / sum
                splatWeights[wi + 3] = wWet / sum
            }
        }

        // 8. Build Tree blocks: full 14x14 sector = 7x7 plots of 2x2, thinned bare trees (28% fill),
        // passable bare bushes in empty non-corridor plots, 1 species per block, 1 non-edge corridor always empty.
        val natureProps = mutableListOf<NaturePropData>()
        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                if (sectorKinds[sectorIndex(sx, sy)] != SectorKind.TREES) continue
                val bx = sectorStartX(sx)
                val by = sectorStartY(sy)
                val bw = secSize
                val bh = secSize
                val species = if (rng.nextBoolean()) TreeSpecies.OAK else TreeSpecies.SPRUCE
                treeBlocks.add(TreeBlockData(nextBlockId++, bx, by, bw, bh, species))

                val plotsW = secSize / 2 // 7
                val plotsH = secSize / 2 // 7
                val corridorIsRow = rng.nextBoolean()
                val corridorIdx = rng.nextInt(1, plotsW - 1) // 1..5 (strictly non-edge)

                for (py in 0 until plotsH) {
                    for (px in 0 until plotsW) {
                        if (corridorIsRow && py == corridorIdx) continue
                        if (!corridorIsRow && px == corridorIdx) continue
                        val gx = bx + px * 2
                        val gy = by + py * 2
                        if (rng.nextFloat() < cfg.treeFillProb) {
                            val wx = (gx + 1.0f) * cellSize
                            val wy = (gy + 1.0f) * cellSize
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
                        } else if (rng.nextFloat() < cfg.treeSectorBushProb) {
                            val jx = (rng.nextFloat() - 0.5f) * 0.70f * cellSize
                            val jy = (rng.nextFloat() - 0.5f) * 0.70f * cellSize
                            val wx = (gx + 1.0f) * cellSize + jx
                            val wy = (gy + 1.0f) * cellSize + jy
                            val sc = 0.82f + rng.nextFloat() * 0.48f
                            val yawDeg = rng.nextFloat() * 360f
                            natureProps.add(
                                NaturePropData(
                                    x = wx,
                                    y = wy,
                                    z = sampleHeight(wx, wy),
                                    kind = NaturePropKind.DRY_BUSH,
                                    scale = sc,
                                    yawDeg = yawDeg,
                                    halfW = 0.45f * sc,
                                    halfD = 0.45f * sc,
                                    variant = rng.nextInt(0, 3)
                                )
                            )
                        }
                    }
                }
            }
        }

        // 9. Outer perimeter iron fence & brick pillars along 98x104 boundary
        val pillarStep = 4 * cellSize
        val perimeterInset = 0.22f
        val xSteps = ceil(mapW / pillarStep).toInt().coerceAtLeast(1)
        val ySteps = ceil(mapH / pillarStep).toInt().coerceAtLeast(1)
        val gateMinX = entranceGate.x - entranceGate.widthMeters * 0.5f // 47.0
        val gateMaxX = entranceGate.x + entranceGate.widthMeters * 0.5f // 51.0

        for (i in 0..xSteps) {
            val px = (i * pillarStep).coerceAtMost(mapW)
            val nx = ((i + 1) * pillarStep).coerceAtMost(mapW)
            // North pillar always; South pillar omitted inside entrance gate opening
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, px, perimeterInset, 0.36f, 0.36f, 2.5f))
            if (px < gateMinX - 0.35f || px > gateMaxX + 0.35f) {
                obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, px, mapH - perimeterInset, 0.36f, 0.36f, 2.5f))
            }
            if (i < xSteps) {
                val midX = (px + nx) * 0.5f
                val spanHalf = (nx - px) * 0.5f
                val railHalf = cfg.ironFenceRailHalfThickness
                obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, midX, perimeterInset, spanHalf, railHalf, 2.1f))
                // South boundary clipped cleanly around entrance gate [gateMinX, gateMaxX]
                if (nx <= gateMinX || px >= gateMaxX) {
                    obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, midX, mapH - perimeterInset, spanHalf, railHalf, 2.1f))
                } else {
                    if (gateMinX - px > 0.1f) {
                        val lMid = (px + gateMinX) * 0.5f
                        val lHalf = (gateMinX - px) * 0.5f
                        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, lMid, mapH - perimeterInset, lHalf, railHalf, 2.1f))
                    }
                    if (nx - gateMaxX > 0.1f) {
                        val rMid = (gateMaxX + nx) * 0.5f
                        val rHalf = (nx - gateMaxX) * 0.5f
                        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, rMid, mapH - perimeterInset, rHalf, railHalf, 2.1f))
                    }
                }
            }
        }

        // Entrance gate centered in South boundary
        val gateHalfW = entranceGate.widthMeters * 0.5f
        val gateLen = entranceGate.widthMeters
        val gateSubBoxes = listOf(
            LocalObb(-gateLen * 0.48f, 0f, 0.27f, 0.27f),
            LocalObb(gateLen * 0.48f, 0f, 0.27f, 0.27f),
            LocalObb(0f, 0f, gateLen * 0.46f, 0.05f)
        )
        obstacles.add(
            ObstacleSim(
                id = nextObjId++,
                kind = ObstacleKind.ENTRANCE_IRON_GATE,
                x = entranceGate.x,
                z = mapH - perimeterInset,
                halfW = gateHalfW,
                halfD = 0.05f,
                height = 2.3f,
                subBoxes = gateSubBoxes
            )
        )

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

        // Outer-perimeter decorative forest intentionally removed (hidden in dense distance fog).

        // 10. Crypt & Storehouse physical wall colliders, doors, and guaranteed 2 storehouse chests
        val wt = 0.26f
        val cryptMinX = cryptCellX * cellSize
        val cryptMaxX = (cryptCellX + cryptW) * cellSize
        val cryptMinY = cryptCellY * cellSize
        val cryptMaxY = (cryptCellY + cryptD) * cellSize
        val cryptGateHalf = cellSize * 1.0f
        val stairCenterX = (cellCenterX(cryptCellX + 1) + cellCenterX(cryptCellX + 2)) * 0.5f

        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, cryptMinX, (cryptMinY + cryptMaxY) * 0.5f, wt, cryptD * cellSize * 0.5f, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, cryptMaxX, (cryptMinY + cryptMaxY) * 0.5f, wt, cryptD * cellSize * 0.5f, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (cryptMinX + cryptMaxX) * 0.5f, cryptMinY, cryptW * cellSize * 0.5f, wt, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (cryptMinX + (stairCenterX - cryptGateHalf)) * 0.5f, cryptMaxY, ((stairCenterX - cryptGateHalf) - cryptMinX) * 0.5f, wt, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, ((stairCenterX + cryptGateHalf) + cryptMaxX) * 0.5f, cryptMaxY, (cryptMaxX - (stairCenterX + cryptGateHalf)) * 0.5f, wt, 3.5f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.CRYPT_GATE, stairCenterX, cryptMaxY, cryptGateHalf, 0.11f, 2.75f))

        val stWt = 0.22f
        val stMinX = storeCellX * cellSize
        val stMaxX = (storeCellX + storeW) * cellSize
        val stMinY = storeCellY * cellSize
        val stMaxY = (storeCellY + storeD) * cellSize
        val stDoorX = cellCenterX(storeDoorCellX)
        val stDoorY = stMaxY
        val stDoorHalf = cellSize * 0.5f

        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, stMinX, (stMinY + stMaxY) * 0.5f, stWt, storeD * cellSize * 0.5f, 2.8f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, stMaxX, (stMinY + stMaxY) * 0.5f, stWt, storeD * cellSize * 0.5f, 2.8f))
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (stMinX + stMaxX) * 0.5f, stMinY, storeW * cellSize * 0.5f, stWt, 2.8f))
        if (stDoorX - stDoorHalf > stMinX + 0.05f) {
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, (stMinX + (stDoorX - stDoorHalf)) * 0.5f, stDoorY, ((stDoorX - stDoorHalf) - stMinX) * 0.5f, stWt, 2.8f))
        }
        if (stMaxX > stDoorX + stDoorHalf + 0.05f) {
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.WALL_SEGMENT, ((stDoorX + stDoorHalf) + stMaxX) * 0.5f, stDoorY, (stMaxX - (stDoorX + stDoorHalf)) * 0.5f, stWt, 2.8f))
        }
        obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.STOREHOUSE_DOOR, stDoorX, stDoorY, stDoorHalf, 0.09f, 2.25f))

        val storeChestY = cellCenterY(storeCellY + 1)
        chests.add(ChestSim(nextObjId++, cellCenterX(storeCellX + 1), storeChestY, yaw = 0f, guaranteedNextLevel = true))
        chests.add(ChestSim(nextObjId++, cellCenterX(storeCellX + 2), storeChestY, yaw = 0f, guaranteedNextLevel = true))

        // Helper: check if cell is inside any closed wooden fence grave block
        fun isInsideClosedWoodBlock(gx: Int, gy: Int): Boolean {
            for (gb in graveBlocks) {
                if (gb.fenceMode == FenceMode.WOOD &&
                    gx in gb.cellX until (gb.cellX + gb.widthCells) &&
                    gy in gb.cellY until (gb.cellY + gb.heightCells)
                ) {
                    return true
                }
            }
            return false
        }

        fun isInsideAnyGraveBlock(gx: Int, gy: Int): Boolean {
            for (gb in graveBlocks) {
                if (gx in gb.cellX until (gb.cellX + gb.widthCells) &&
                    gy in gb.cellY until (gb.cellY + gb.heightCells)
                ) {
                    return true
                }
            }
            return false
        }

        fun isNearEntranceOrExit(wx: Float, wy: Float): Boolean {
            if (wx in (cryptMinX - 0.5f)..(cryptMaxX + 0.5f) && wy in cryptMaxY..(cryptMaxY + 3.2f)) return true
            if (wx in (stMinX - 0.5f)..(stMaxX + 0.5f) && wy in stMaxY..(stMaxY + 3.2f)) return true
            for ((ex, ey) in mergedExitCenters) {
                if (hypot(wx - ex, wy - ey) < 2.2f) return true
            }
            return false
        }

        // Spatial buckets for fast hero-radius collision queries
        val staticBuckets = Array(gridW * gridH) { ArrayList<ObstacleSim>(2) }
        fun addObstacleToBuckets(obs: ObstacleSim) {
            val (hx, hz) = obs.boundingHalfExtents()
            val pad = hx.coerceAtLeast(hz) + 1.0f
            val x0 = floor((obs.x - pad) / cellSize).toInt().coerceIn(0, gridW - 1)
            val x1 = floor((obs.x + pad) / cellSize).toInt().coerceIn(0, gridW - 1)
            val y0 = floor((obs.z - pad) / cellSize).toInt().coerceIn(0, gridH - 1)
            val y1 = floor((obs.z + pad) / cellSize).toInt().coerceIn(0, gridH - 1)
            for (by in y0..y1) {
                val rowOff = by * gridW
                for (bx in x0..x1) {
                    staticBuckets[rowOff + bx].add(obs)
                }
            }
        }
        for (obs in obstacles) addObstacleToBuckets(obs)

        fun overlapsStaticObstacles(wx: Float, wy: Float, r: Float): Boolean {
            val gx = floor(wx / cellSize).toInt().coerceIn(0, gridW - 1)
            val gy = floor(wy / cellSize).toInt().coerceIn(0, gridH - 1)
            val list = staticBuckets[gy * gridW + gx]
            for (i in list.indices) {
                if (list[i].overlapsCircle(wx, wy, r)) return true
            }
            return false
        }

        fun isCellStructurallyBlocked(gx: Int, gy: Int): Boolean {
            val k = cellAt(gx, gy)
            val isOuter = gx < 1 || gx >= gridW - 1 || gy < 1 || gy >= gridH - 1
            val isGate = (gx in (spawnCellX - 2)..(spawnCellX + 1)) && (gy >= gridH - 2)
            val isOuterFenceObstacle = isOuter && !isGate
            if (isOuterFenceObstacle) return true
            return k == CELL_CRYPT_WALL || k == CELL_STOREHOUSE_WALL ||
                k == CELL_CRYPT_GATE || k == CELL_STOREHOUSE_DOOR ||
                k == CELL_WOOD_FENCE || k == CELL_IRON_FENCE
        }

        // Initial static BFS from spawn to determine closed enclosures (e.g. wood fences) BEFORE placing crates/chests
        fun runReachabilityBfs(includePropsAndChests: Boolean): BooleanArray {
            val degToRad = PI.toFloat() / 180f
            fun pointClear(wx: Float, wy: Float): Boolean {
                if (wx < HERO_REACH_RADIUS || wx > mapW - HERO_REACH_RADIUS ||
                    wy < HERO_REACH_RADIUS || wy > mapH - HERO_REACH_RADIUS
                ) {
                    return false
                }
                if (overlapsStaticObstacles(wx, wy, HERO_REACH_RADIUS)) return false
                if (includePropsAndChests) {
                    for (i in props.indices) {
                        val p = props[i]
                        if (overlapsRotatedBox(wx, wy, HERO_REACH_RADIUS, p.x, p.z, p.rotY * degToRad, cfg.crateHalfSize, cfg.crateHalfSize)) {
                            return false
                        }
                    }
                    for (i in chests.indices) {
                        val c = chests[i]
                        if (overlapsRotatedBox(wx, wy, HERO_REACH_RADIUS, c.x, c.z, c.yaw, cfg.chestHalfWidth, cfg.chestHalfDepth)) {
                            return false
                        }
                    }
                }
                return true
            }

            val visited = BooleanArray(gridW * gridH)
            val q = ArrayDeque<Int>()
            val startX = spawnCellX
            val startY = spawnCellY
            val startIdx = startY * gridW + startX
            if (!isCellStructurallyBlocked(startX, startY) && pointClear(cellCenterX(startX), cellCenterY(startY))) {
                visited[startIdx] = true
                q.add(startIdx)
            }
            while (q.isNotEmpty()) {
                val idx = q.removeFirst()
                val cx = idx % gridW
                val cy = idx / gridW
                val cwx = cellCenterX(cx)
                val cwy = cellCenterY(cy)
                for ((dx, dy) in arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = cx + dx
                    val ny = cy + dy
                    if (nx !in 0 until gridW || ny !in 0 until gridH) continue
                    val nIdx = ny * gridW + nx
                    if (visited[nIdx]) continue
                    if (isCellStructurallyBlocked(nx, ny)) continue
                    val nwx = cellCenterX(nx)
                    val nwy = cellCenterY(ny)
                    val mwx = (cwx + nwx) * 0.5f
                    val mwy = (cwy + nwy) * 0.5f
                    if (pointClear(nwx, nwy) && pointClear(mwx, mwy)) {
                        visited[nIdx] = true
                        q.add(nIdx)
                    }
                }
            }
            return visited
        }

        val staticVisited = runReachabilityBfs(includePropsAndChests = false)

        // 11. Crates & Yard Chests: reachable cells outside damper zone, not on collisions or roads or closed fences
        val yardCrateCount = rng.nextInt(cfg.yardCrateMin, cfg.yardCrateMax + 1)
        var placedCrates = 0
        for (attempt in 0 until yardCrateCount * 20) {
            if (placedCrates >= yardCrateCount) break
            val gx = rng.nextInt(marginCells, gridW - marginCells)
            val gy = rng.nextInt(marginCells, damperStartY)
            if (!staticVisited[gy * gridW + gx]) continue
            if (cellAt(gx, gy) != CELL_EMPTY || roadMask[gy * gridW + gx] || isInsideClosedWoodBlock(gx, gy)) continue
            val cx = cellCenterX(gx)
            val cy = cellCenterY(gy)
            if (isNearEntranceOrExit(cx, cy)) continue
            if (overlapsStaticObstacles(cx, cy, 0.85f)) continue
            if (props.any { hypot(it.x - cx, it.z - cy) < 1.2f }) continue
            val hasBandage = rng.nextFloat() < cfg.crateBandageChance
            props.add(
                PropSim(
                    id = nextObjId++,
                    kind = PropKind.CRATE,
                    x = cx,
                    z = cy,
                    rotY = rng.nextFloat() * 360f,
                    lootKind = if (hasBandage) LootKind.BANDAGE else null,
                    lootAmount = if (hasBandage) 1 else 0
                )
            )
            placedCrates++
        }

        val yardChestCount = rng.nextInt(cfg.yardChestMin, cfg.yardChestMax + 1)
        var placedYardChests = 0
        for (attempt in 0 until yardChestCount * 20) {
            if (placedYardChests >= yardChestCount) break
            val gx = rng.nextInt(marginCells, gridW - marginCells)
            val gy = rng.nextInt(marginCells, damperStartY)
            if (!staticVisited[gy * gridW + gx]) continue
            if (cellAt(gx, gy) != CELL_EMPTY || roadMask[gy * gridW + gx] || isInsideClosedWoodBlock(gx, gy)) continue
            val cx = cellCenterX(gx)
            val cy = cellCenterY(gy)
            if (isNearEntranceOrExit(cx, cy)) continue
            if (overlapsStaticObstacles(cx, cy, 0.90f)) continue
            if (props.any { hypot(it.x - cx, it.z - cy) < 1.3f }) continue
            if (chests.any { hypot(it.x - cx, it.z - cy) < 2.0f }) continue
            if (torches.any { hypot(it.x - cx, it.z - cy) < 2.5f }) continue
            chests.add(ChestSim(nextObjId++, cx, cy, yaw = rng.nextInt(0, 4) * (PI.toFloat() * 0.5f), guaranteedNextLevel = false))
            placedYardChests++
        }

        // 12. Nature props:
        // a) Damper zone (gy in 96..103): strictly decorative elements, zero enemies/chests/crates/blocks/torches
        // Additional yard & damper nature props append to natureProps declared in section 8.
        val damperPropTarget = rng.nextInt(20, 32)
        var placedDamper = 0
        for (attempt in 0 until damperPropTarget * 12) {
            if (placedDamper >= damperPropTarget) break
            val gx = rng.nextInt(2, gridW - 2)
            val gy = rng.nextInt(damperStartY, damperEndY)
            val wx = cellCenterX(gx) + (rng.nextFloat() - 0.5f) * 0.6f
            val wy = cellCenterY(gy) + (rng.nextFloat() - 0.5f) * 0.6f
            if (hypot(wx - spawnX, wy - spawnY) < 3.2f) continue
            if (hypot(wx - entranceGate.x, wy - (mapH - perimeterInset)) < 3.5f) continue
            if (natureProps.any { hypot(it.x - wx, it.y - wy) < 1.4f }) continue

            val roll = rng.nextFloat()
            val kind = when {
                roll < 0.35f -> NaturePropKind.DRY_BUSH
                roll < 0.60f -> NaturePropKind.BOULDER
                roll < 0.82f -> NaturePropKind.STUMP
                else -> NaturePropKind.FALLEN_LOG
            }
            val sc = 0.80f + rng.nextFloat() * 0.40f
            val yawDeg = rng.nextFloat() * 360f
            val yawRad = yawDeg * (PI.toFloat() / 180f)
            val (hw, hd, obsH) = when (kind) {
                NaturePropKind.BOULDER -> Triple(0.42f * sc, 0.36f * sc, 0.62f * sc)
                NaturePropKind.STUMP -> Triple(0.32f * sc, 0.32f * sc, 0.52f * sc)
                NaturePropKind.FALLEN_LOG -> Triple(0.92f * sc, 0.22f * sc, 0.38f * sc)
                NaturePropKind.DRY_BUSH -> Triple(0.45f * sc, 0.45f * sc, 0.72f * sc)
            }
            val probeR = max(hw, hd) + 0.70f
            if (overlapsStaticObstacles(wx, wy, probeR)) continue

            val wz = sampleHeight(wx, wy)
            natureProps.add(
                NaturePropData(
                    x = wx, y = wy, z = wz,
                    kind = kind, scale = sc, yawDeg = yawDeg,
                    halfW = hw, halfD = hd, variant = rng.nextInt(0, 3)
                )
            )
            val obs = when (kind) {
                NaturePropKind.BOULDER -> ObstacleSim(nextObjId++, ObstacleKind.BOULDER, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                NaturePropKind.STUMP -> ObstacleSim(nextObjId++, ObstacleKind.STUMP, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                NaturePropKind.FALLEN_LOG -> ObstacleSim(nextObjId++, ObstacleKind.FALLEN_LOG, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                NaturePropKind.DRY_BUSH -> null
            }
            if (obs != null) {
                obstacles.add(obs)
                addObstacleToBuckets(obs)
            }
            placedDamper++
        }

        // b) Decorative nature props across the yard outside damper
        val mainPropTarget = rng.nextInt(32, 54)
        var placedMain = 0
        for (attempt in 0 until mainPropTarget * 12) {
            if (placedMain >= mainPropTarget) break
            val gx = rng.nextInt(marginCells, gridW - marginCells)
            val gy = rng.nextInt(marginCells, damperStartY)
            if (!staticVisited[gy * gridW + gx]) continue
            if (cellAt(gx, gy) != CELL_EMPTY || roadMask[gy * gridW + gx] || isInsideClosedWoodBlock(gx, gy)) continue
            val wx = cellCenterX(gx) + (rng.nextFloat() - 0.5f) * 0.6f
            val wy = cellCenterY(gy) + (rng.nextFloat() - 0.5f) * 0.6f
            if (isNearEntranceOrExit(wx, wy)) continue
            if (hypot(wx - cryptApproachX.toFloat(), wy - cryptApproachY.toFloat()) < 3.4f) continue
            if (hypot(wx - storeApproachX.toFloat(), wy - storeApproachY.toFloat()) < 3.0f) continue
            if (natureProps.any { hypot(it.x - wx, it.y - wy) < 1.6f }) continue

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
            val maxHalf = max(hw, hd)
            if (props.any { hypot(it.x - wx, it.z - wy) < maxHalf + 1.05f }) continue
            if (chests.any { hypot(it.x - wx, it.z - wy) < maxHalf + 1.25f }) continue
            val probeR = maxHalf + 0.75f
            if (overlapsStaticObstacles(wx, wy, probeR)) continue

            val wz = sampleHeight(wx, wy)
            natureProps.add(
                NaturePropData(
                    x = wx, y = wy, z = wz,
                    kind = kind, scale = sc, yawDeg = yawDeg,
                    halfW = hw, halfD = hd, variant = rng.nextInt(0, 3)
                )
            )
            val obs = when (kind) {
                NaturePropKind.BOULDER -> ObstacleSim(nextObjId++, ObstacleKind.BOULDER, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                NaturePropKind.STUMP -> ObstacleSim(nextObjId++, ObstacleKind.STUMP, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                NaturePropKind.FALLEN_LOG -> ObstacleSim(nextObjId++, ObstacleKind.FALLEN_LOG, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3))
                NaturePropKind.DRY_BUSH -> null
            }
            if (obs != null) {
                obstacles.add(obs)
                addObstacleToBuckets(obs)
            }
            placedMain++
        }

        // 13. Final hero-radius BFS reachability check across ALL obstacles, props, chests
        val finalVisited = runReachabilityBfs(includePropsAndChests = true)
        val finalStaticVisited = runReachabilityBfs(includePropsAndChests = false)

        fun isCellVisited(gx: Int, gy: Int): Boolean =
            gx in 0 until gridW && gy in 0 until gridH && finalVisited[gy * gridW + gx]

        val cryptReachable = isCellVisited(cryptCellX + 1, cryptCellY + cryptD) ||
            isCellVisited(cryptCellX + 2, cryptCellY + cryptD)
        val storeReachable = isCellVisited(storeDoorCellX, storeDoorCellY + 1)

        val torchPickupRad = cfg.torchPickupRadiusMeters
        var torchReachable = false
        for (b in torches) {
            if (!b.lit) continue
            val tx = floor(b.x / cellSize).toInt()
            val ty = floor(b.z / cellSize).toInt()
            outerTorch@ for (dy in -2..2) {
                for (dx in -2..2) {
                    val cx = tx + dx
                    val cy = ty + dy
                    if (isCellVisited(cx, cy) && hypot(cellCenterX(cx) - b.x, cellCenterY(cy) - b.z) <= torchPickupRad) {
                        torchReachable = true
                        break@outerTorch
                    }
                }
            }
            if (torchReachable) break
        }

        // 14. Enemies (spawned only on reachable cells outside damper zone and outside closed fences):
        // a) 1 Armored Guard on road gap between farthest two sector rows (r = 5 / sy = 0 and r = 4 / sy = 1 -> gy in 16..17),
        //    random X >= 4 cells from outer fence
        val guardMinX = 4.5f * cellSize
        val guardMaxX = mapW - 4.5f * cellSize
        val guardGapMinY = sectorStartY(0) + secSize // 16
        val guardGapMaxY = sectorStartY(1) - 1 // 17
        var guardX = -1f
        var guardY = -1f

        fun isGuardSpotValid(wx: Float, wy: Float): Boolean {
            val gx = floor(wx / cellSize).toInt()
            val gy = floor(wy / cellSize).toInt()
            if (gy !in guardGapMinY..guardGapMaxY) return false
            if (!isCellVisited(gx, gy)) return false
            if (!roadMask[gy * gridW + gx]) return false
            if (isInsideAnyGraveBlock(gx, gy)) return false
            if (overlapsStaticObstacles(wx, wy, 0.70f)) return false
            if (props.any { hypot(it.x - wx, it.z - wy) < 1.0f }) return false
            if (chests.any { hypot(it.x - wx, it.z - wy) < 1.0f }) return false
            return true
        }

        for (att in 0 until 250) {
            val cx = guardMinX + rng.nextFloat() * (guardMaxX - guardMinX)
            val cy = (guardGapMinY + 0.35f + rng.nextFloat() * 1.30f) * cellSize
            if (isGuardSpotValid(cx, cy)) {
                guardX = cx
                guardY = cy
                break
            }
        }
        if (guardX < 0f) {
            // Deterministic fallback scan across the gap
            for (gx in 5 until gridW - 5) {
                for (gy in guardGapMinY..guardGapMaxY) {
                    val cx = cellCenterX(gx)
                    val cy = cellCenterY(gy)
                    if (isGuardSpotValid(cx, cy)) {
                        guardX = cx
                        guardY = cy
                        break
                    }
                }
                if (guardX >= 0f) break
            }
        }
        if (guardX < 0f) {
            guardX = mapW * 0.5f
            guardY = (guardGapMinY + 1.0f) * cellSize
        }
        enemies.add(
            DungeonGenerator.spawnEnemy(
                id = nextObjId++,
                kind = EnemyKind.ARMORED_GUARD,
                x = guardX,
                z = guardY,
                floor = 1,
                rng = rng,
                tuning = tuning,
                aggroRadius = cfg.enemyDefaultAggroRadiusCells * cellSize
            )
        )

        // b) Hound packs and Gravediggers across reachable yard cells, >= 15 cells from spawn,
        //    not in damper zone, not on collisions, and not inside closed fences
        val minEnemyDistM = cfg.enemyMinDistFromSpawnCells * cellSize

        fun isValidEnemySpot(gx: Int, gy: Int, radius: Float): Boolean {
            if (gy !in marginCells until damperStartY) return false
            if (gx !in marginCells until gridW - marginCells) return false
            if (!isCellVisited(gx, gy)) return false
            val k = cellAt(gx, gy)
            if (k != CELL_EMPTY && k != CELL_PATH) return false
            if (isInsideClosedWoodBlock(gx, gy)) return false
            val wx = cellCenterX(gx)
            val wy = cellCenterY(gy)
            if (hypot(wx - spawnX, wy - spawnY) < minEnemyDistM) return false
            if (overlapsStaticObstacles(wx, wy, radius + 0.25f)) return false
            if (props.any { hypot(it.x - wx, it.z - wy) < 0.85f }) return false
            if (chests.any { hypot(it.x - wx, it.z - wy) < 0.95f }) return false
            return true
        }

        val houndPacks = rng.nextInt(cfg.houndPackMin, cfg.houndPackMax + 1)
        for (pack in 0 until houndPacks) {
            var anchorX = -1
            var anchorY = -1
            for (att in 0 until 200) {
                val gx = rng.nextInt(marginCells, gridW - marginCells)
                val gy = rng.nextInt(marginCells, damperStartY)
                if (isValidEnemySpot(gx, gy, EnemyKind.HOUND.radius)) {
                    anchorX = gx
                    anchorY = gy
                    break
                }
            }
            if (anchorX < 0) continue
            val packSize = rng.nextInt(cfg.houndPackSizeMin, cfg.houndPackSizeMax + 1)
            for (member in 0 until packSize) {
                for (mAtt in 0 until 30) {
                    val dx = if (member == 0 && mAtt == 0) 0 else rng.nextInt(-2, 3)
                    val dy = if (member == 0 && mAtt == 0) 0 else rng.nextInt(-2, 3)
                    val ex = (anchorX + dx).coerceIn(marginCells, gridW - marginCells - 1)
                    val ey = (anchorY + dy).coerceIn(marginCells, damperStartY - 1)
                    if (!isCellVisited(ex, ey) || isInsideClosedWoodBlock(ex, ey)) continue
                    val ek = cellAt(ex, ey)
                    if (ek != CELL_EMPTY && ek != CELL_PATH) continue
                    val wx = cellCenterX(ex) + (rng.nextFloat() - 0.5f) * 0.35f
                    val wy = cellCenterY(ey) + (rng.nextFloat() - 0.5f) * 0.35f
                    if (hypot(wx - spawnX, wy - spawnY) < minEnemyDistM) continue
                    if (overlapsStaticObstacles(wx, wy, EnemyKind.HOUND.radius + 0.15f)) continue
                    if (props.any { hypot(it.x - wx, it.z - wy) < 0.75f }) continue
                    if (chests.any { hypot(it.x - wx, it.z - wy) < 0.85f }) continue
                    enemies.add(
                        DungeonGenerator.spawnEnemy(
                            id = nextObjId++,
                            kind = EnemyKind.HOUND,
                            x = wx,
                            z = wy,
                            floor = 1,
                            rng = rng,
                            tuning = tuning,
                            aggroRadius = cfg.enemyDefaultAggroRadiusCells * cellSize,
                            packId = pack
                        )
                    )
                    break
                }
            }
        }

        val diggerCount = rng.nextInt(cfg.gravediggerMin, cfg.gravediggerMax + 1)
        var placedDiggers = 0
        for (att in 0 until diggerCount * 25) {
            if (placedDiggers >= diggerCount) break
            val gx = rng.nextInt(marginCells, gridW - marginCells)
            val gy = rng.nextInt(marginCells, damperStartY)
            if (!isValidEnemySpot(gx, gy, EnemyKind.GRAVEDIGGER.radius)) continue
            val wx = cellCenterX(gx)
            val wy = cellCenterY(gy)
            enemies.add(
                DungeonGenerator.spawnEnemy(
                    id = nextObjId++,
                    kind = EnemyKind.GRAVEDIGGER,
                    x = wx,
                    z = wy,
                    floor = 1,
                    rng = rng,
                    tuning = tuning,
                    aggroRadius = cfg.enemyDefaultAggroRadiusCells * cellSize
                )
            )
            placedDiggers++
        }

        // 15. Build final walkableMask (aligned with hero-radius BFS & real obstacles) and DungeonFloor
        val walkableMask = BooleanArray(gridW * gridH)
        val tiles = ByteArray(gridW * gridH) { TILE_FLOOR }
        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                val idx = y * gridW + x
                val wx = cellCenterX(x)
                val wy = cellCenterY(y)
                walkableMask[idx] = !isCellStructurallyBlocked(x, y) &&
                    !overlapsStaticObstacles(wx, wy, HERO_REACH_RADIUS)
            }
        }
        walkableMask[spawnCellY * gridW + spawnCellX] = true

        val stairTopY = cellCenterY(cryptCellY + cryptD - 2)
        val stairBottomY = cellCenterY(cryptCellY + 1) + cellSize * 0.25f

        val cryptData = CryptData(
            cellX = cryptCellX, cellY = cryptCellY, widthCells = cryptW, depthCells = cryptD,
            floorZ = cryptPad.targetZ,
            minX = cryptCellX * cellSize, minY = cryptCellY * cellSize,
            maxX = (cryptCellX + cryptW) * cellSize, maxY = (cryptCellY + cryptD) * cellSize,
            doorX = stairCenterX, doorY = cellCenterY(cryptCellY + cryptD - 1),
            doorFacingDirY = 1,
            stairTopX = stairCenterX, stairTopY = stairTopY,
            stairBottomX = stairCenterX, stairBottomY = stairBottomY,
            stairWidth = cellSize * 1.9f
        )
        val storehouseData = StorehouseData(
            cellX = storeCellX, cellY = storeCellY, widthCells = storeW, depthCells = storeD,
            floorZ = storePad.targetZ,
            minX = storeCellX * cellSize, minY = storeCellY * cellSize,
            maxX = (storeCellX + storeW) * cellSize, maxY = (storeCellY + storeD) * cellSize,
            doorX = cellCenterX(storeDoorCellX), doorY = cellCenterY(storeDoorCellY),
            doorFacingDirY = 1
        )

        val propsReachable = props.all { p ->
            val gx = floor(p.x / cellSize).toInt().coerceIn(0, gridW - 1)
            val gy = floor(p.z / cellSize).toInt().coerceIn(0, gridH - 1)
            finalStaticVisited[gy * gridW + gx]
        }
        val yardChestsReachable = chests.filter { !it.guaranteedNextLevel }.all { c ->
            val gx = floor(c.x / cellSize).toInt().coerceIn(0, gridW - 1)
            val gy = floor(c.z / cellSize).toInt().coerceIn(0, gridH - 1)
            finalStaticVisited[gy * gridW + gx]
        }
        val cryptDot = cryptData.doorFacingDirY * (spawnY - cryptData.doorY)
        val storeDot = storehouseData.doorFacingDirY * (spawnY - storehouseData.doorY)
        val allReachable = cryptReachable && storeReachable && torchReachable &&
            propsReachable && yardChestsReachable && cryptDot > 0f && storeDot > 0f

        val level1Data = Level1Data(
            seed = logicalSeed,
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
            sectorOriginXCells = marginCells,
            sectorOriginYCells = marginCells,
            sectorGapCells = gapCells,
            sectorKinds = sectorKinds.toList(),
            mergedGraveSectorIndices = mergedGraveSectorIndices,
            roadMask = roadMask,
            natureProps = natureProps
        )

        val floor = DungeonFloor(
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
            generationId = logicalSeed xor (1L shl 32),
            obstacles = obstacles,
            level1 = level1Data,
            chests = chests,
            torchPickup = null
        )
        return floor to allReachable
    }
}
