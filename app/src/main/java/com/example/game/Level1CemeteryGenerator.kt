package com.example.game

import com.example.model.Biome
import com.example.model.DevTuningConfig
import com.example.model.EnemyKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Deterministic procedural generator for Location 1 «Кладбище» (Release 1.2.5).
 *
 * Layout logic:
 * - 7x7 sectors of 14x14 cells (98x98), with an 8-cell damper zone to the South.
 * - The outer fence is 2 cells beyond the sector area and damper zone.
 * - Character spawns at the bottom (South) of the location.
 * - The damper zone contains strictly decorative elements (bushes, boulders, stumps, fallen logs); zero enemies.
 * - Far row (Row 0): one sector contains Secret Storehouse (4x4 with 2 chests),
 *   another sector contains Crypt (4x6 for level transition).
 * - Between Row 0 and Row 1 spawns 1 Armored Guard.
 * - Sectors roll: Graves (60%), Trees (30%), Empty (10%).
 * - In any 2x2 sector quadrant, maximum 3 can be grave blocks.
 * - If 2 adjacent sectors roll Graves, they merge into a single combined block with a metallic fence,
 *   having 4 exits (1 on each side, 2 cells wide, >= 2 cells from corners).
 * - No merged block can appear adjacent to another merged block.
 * - Single (unmerged) grave blocks are enclosed by a wooden fence (4 exits, 2 cells each).
 * - Graves generate in 2x3 plots, centered, with long side parallel to the long side of the plot.
 * - Groups of hounds and single guards spawn randomly across the map, outside the damper zone.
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
        val sectorCols = cfg.sectorWidthMax
        val sectorRows = cfg.sectorHeightMax
        val secSize = cfg.sectorSizeCells
        val perimeterGapCells = 2
        val damperZoneCells = cfg.spawnDamperZoneCells
        val sectorAreaWidth = sectorCols * secSize
        val sectorAreaHeight = sectorRows * secSize
        val gridW = sectorAreaWidth + perimeterGapCells * 2
        val damperStartY = perimeterGapCells + sectorAreaHeight
        val damperEndY = damperStartY + damperZoneCells
        val gridH = damperEndY + perimeterGapCells
        val mapW = gridW * cellSize
        val mapH = gridH * cellSize

        fun sectorStartX(sx: Int): Int = perimeterGapCells + sx * secSize
        fun sectorStartY(sy: Int): Int = perimeterGapCells + sy * secSize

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

        // 1. Mark margins and corridors as initial paths
        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                val isLeftMargin = x < perimeterGapCells
                val isRightMargin = x >= gridW - perimeterGapCells
                if (isLeftMargin || isRightMargin) {
                    val idx = y * gridW + x
                    roadMask[idx] = true
                    cellKinds[idx] = CELL_PATH
                }
            }
        }

        // 2. Spawn point at the bottom of the location, entrance gate along South border
        val spawnCellX = gridW / 2
        val spawnCellY = gridH - perimeterGapCells - 1
        val spawnX = cellCenterX(spawnCellX)
        val spawnY = cellCenterY(spawnCellY)

        val entranceGate = EntranceGateData(
            x = spawnX,
            y = mapH - 0.25f,
            z = 0f,
            horizontal = true,
            widthMeters = cellSize * 4f
        )

        // 3. Far row (Row 0, Y in 0..13): Crypt and Secret Storehouse
        val cryptW = cfg.cryptWidthCells // 4
        val cryptD = cfg.cryptDepthCells // 6
        val storeW = cfg.storehouseWidthCells // 4
        val storeD = cfg.storehouseDepthCells // 4

        val cryptSx = rng.nextInt(0, sectorCols)
        val storeCandidates = (0 until sectorCols).filter { it != cryptSx }
        // Prefer at least 2 sectors apart if possible for good separation across the row
        val separatedStore = storeCandidates.filter { abs(it - cryptSx) >= 2 }
        val storeSx = if (separatedStore.isNotEmpty()) {
            separatedStore[rng.nextInt(separatedStore.size)]
        } else {
            storeCandidates[rng.nextInt(storeCandidates.size)]
        }

        sectorKinds[sectorIndex(cryptSx, 0)] = SectorKind.CRYPT
        sectorKinds[sectorIndex(storeSx, 0)] = SectorKind.STOREHOUSE

        val cryptCellX = sectorStartX(cryptSx) + (secSize - cryptW) / 2
        val cryptCellY = rng.nextInt(2, 5)
        val cryptCenterCellsX = cryptCellX + cryptW * 0.5f
        val cryptCenterCellsY = cryptCellY + cryptD * 0.5f

        // Crypt layout with South-facing doorway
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

        // Storehouse layout with South-facing doorway
        val storeCellX = sectorStartX(storeSx) + (secSize - storeW) / 2
        val storeCellY = rng.nextInt(3, 7)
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

        // 4. Assign remaining sectors: Graves 60%, Trees 30%, Empty 10%
        val pGraves = cfg.sectorPGraves // 0.60
        val pTreesEnd = pGraves + cfg.sectorPTrees // 0.90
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

        // Enforce rule: "В 4 соседних секторах могут быть максимум 3 блока могил."
        for (sy in 0 until sectorRows - 1) {
            for (sx in 0 until sectorCols - 1) {
                val coords = listOf(sx to sy, sx + 1 to sy, sx to sy + 1, sx + 1 to sy + 1)
                val graveCount = coords.count { sectorKinds[sectorIndex(it.first, it.second)] == SectorKind.GRAVES }
                if (graveCount == 4) {
                    val pick = coords[rng.nextInt(coords.size)]
                    sectorKinds[sectorIndex(pick.first, pick.second)] = if (rng.nextBoolean()) SectorKind.TREES else SectorKind.EMPTY
                }
            }
        }

        // Guarantee at least one GRAVES sector in Row 2 or Row 3 near spawn
        val hasGraveNearSpawn = (2 until sectorRows).any { sy ->
            (0 until sectorCols).any { sx -> sectorKinds[sectorIndex(sx, sy)] == SectorKind.GRAVES }
        }
        if (!hasGraveNearSpawn) {
            val randomSx = rng.nextInt(0, sectorCols)
            sectorKinds[sectorIndex(randomSx, 3)] = SectorKind.GRAVES
        }

        // 5. Merge adjacent grave sectors into combined blocks with metal fences
        data class MergedPair(val s1: Pair<Int, Int>, val s2: Pair<Int, Int>)
        val candidatePairs = mutableListOf<MergedPair>()
        // Horizontal pairs
        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols - 1) {
                if (sectorKinds[sectorIndex(sx, sy)] == SectorKind.GRAVES &&
                    sectorKinds[sectorIndex(sx + 1, sy)] == SectorKind.GRAVES
                ) {
                    candidatePairs.add(MergedPair(sx to sy, (sx + 1) to sy))
                }
            }
        }
        // Vertical pairs
        for (sy in 0 until sectorRows - 1) {
            for (sx in 0 until sectorCols) {
                if (sectorKinds[sectorIndex(sx, sy)] == SectorKind.GRAVES &&
                    sectorKinds[sectorIndex(sx, sy + 1)] == SectorKind.GRAVES
                ) {
                    candidatePairs.add(MergedPair(sx to sy, sx to (sy + 1)))
                }
            }
        }
        candidatePairs.shuffle(rng)

        val mergedSectors = mutableSetOf<Pair<Int, Int>>()
        val mergedPairs = mutableListOf<MergedPair>()

        fun touchesMerged(sec: Pair<Int, Int>, partner: Pair<Int, Int>): Boolean {
            val (cx, cy) = sec
            for ((dx, dy) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                val n = (cx + dx) to (cy + dy)
                if (n != partner && n in mergedSectors) return true
            }
            return false
        }

        for (pair in candidatePairs) {
            val (s1, s2) = pair
            if (s1 in mergedSectors || s2 in mergedSectors) continue
            if (touchesMerged(s1, s2) || touchesMerged(s2, s1)) continue
            mergedSectors.add(s1)
            mergedSectors.add(s2)
            mergedPairs.add(pair)
        }

        val singleGraveSectors = mutableListOf<Pair<Int, Int>>()
        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                val sec = sx to sy
                if (sectorKinds[sectorIndex(sx, sy)] == SectorKind.GRAVES && sec !in mergedSectors) {
                    singleGraveSectors.add(sec)
                }
            }
        }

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

                val nA = valueNoise2(wx * 0.24f, wy * 0.24f)
                val nB = valueNoise2(wx * 0.52f + 13.7f, wy * 0.52f + 4.3f)
                val gx = floor(wx / cellSize).toInt().coerceIn(0, gridW - 1)
                val gy = floor(wy / cellSize).toInt().coerceIn(0, gridH - 1)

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

        // 7. Data collections for floor assembly
        val graveBlocks = mutableListOf<GraveBlockData>()
        val placedGraves = mutableListOf<GraveData>()
        val treeBlocks = mutableListOf<TreeBlockData>()
        val placedTrees = mutableListOf<TreeData>()
        val obstacles = mutableListOf<ObstacleSim>()
        val fenceGrid = mutableMapOf<FenceCellKey, ObstacleSim>()
        val cornerTorchKeys = mutableSetOf<FenceCellKey>()
        val torches = mutableListOf<BrazierLight>()
        val props = mutableListOf<PropSim>()
        val chests = mutableListOf<ChestSim>()
        val enemies = mutableListOf<EnemySim>()

        var nextBlockId = 1
        var nextObjId = 1

        // Helper: Build a grave block with fence and 2x3 plots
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
                litCornerIndex = -1 // All 4 torches lit
            )
            graveBlocks.add(gb)

            val fKind = if (fenceMode == FenceMode.WOOD) ObstacleKind.WOOD_FENCE else ObstacleKind.IRON_FENCE
            val cellType = if (fenceMode == FenceMode.WOOD) CELL_WOOD_FENCE else CELL_IRON_FENCE

            // 4 exits, 1 on each side (each 2 cells wide, centered >= 2 cells from corners)
            val gateTopX = bx + (bw - 2) / 2
            val gateBottomX = bx + (bw - 2) / 2
            val gateLeftY = by + (bh - 2) / 2
            val gateRightY = by + (bh - 2) / 2

            val blockFenceKeys = mutableListOf<FenceCellKey>()
            val c00 = FenceCellKey(bx, by)
            val c10 = FenceCellKey(bx + bw - 1, by)
            val c01 = FenceCellKey(bx, by + bh - 1)
            val c11 = FenceCellKey(bx + bw - 1, by + bh - 1)

            // North side (y = by) and South side (y = by + bh - 1)
            for (x in bx until bx + bw) {
                val isCorner = x == bx || x == bx + bw - 1
                if (isCorner || (x != gateTopX && x != gateTopX + 1)) {
                    blockFenceKeys.add(FenceCellKey(x, by))
                }
                if (isCorner || (x != gateBottomX && x != gateBottomX + 1)) {
                    blockFenceKeys.add(FenceCellKey(x, by + bh - 1))
                }
            }
            // West side (x = bx) and East side (x = bx + bw - 1)
            for (y in by + 1 until by + bh - 1) {
                if (y != gateLeftY && y != gateLeftY + 1) {
                    blockFenceKeys.add(FenceCellKey(bx, y))
                }
                if (y != gateRightY && y != gateRightY + 1) {
                    blockFenceKeys.add(FenceCellKey(bx + bw - 1, y))
                }
            }

            val blockSet = blockFenceKeys.toSet()
            cornerTorchKeys.add(c00); cornerTorchKeys.add(c10)
            cornerTorchKeys.add(c01); cornerTorchKeys.add(c11)

            for (fk in blockSet) {
                setCell(fk.gx, fk.gy, cellType)
                roadMask[fk.gy * gridW + fk.gx] = false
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

            // Exits are marked as walkable roads
            for (x in gateTopX..gateTopX + 1) { setCell(x, by, CELL_PATH); roadMask[by * gridW + x] = true }
            for (x in gateBottomX..gateBottomX + 1) { setCell(x, by + bh - 1, CELL_PATH); roadMask[(by + bh - 1) * gridW + x] = true }
            for (y in gateLeftY..gateLeftY + 1) { setCell(bx, y, CELL_PATH); roadMask[y * gridW + bx] = true }
            for (y in gateRightY..gateRightY + 1) { setCell(bx + bw - 1, y, CELL_PATH); roadMask[y * gridW + (bx + bw - 1)] = true }

            // 4 corner torches — ALL LIT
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

            // Fill interior with graves on 2x3 (or 3x2) plots (70% fill)
            val gx0 = bx + 1
            val gy0 = by + 1
            val gx1 = bx + bw - 1
            val gy1 = by + bh - 1

            val plotW = if (orientation == GraveOrientation.HORIZONTAL) 3 else 2
            val plotH = if (orientation == GraveOrientation.VERTICAL) 3 else 2
            val yawDeg = if (orientation == GraveOrientation.HORIZONTAL) 90f else 0f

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
                                roadMask[yy * gridW + xx] = false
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

        // Build merged grave blocks (metallic fence)
        for (pair in mergedPairs) {
            val (s1, s2) = pair
            val isHoriz = s1.second == s2.second
            val minSx = minOf(s1.first, s2.first)
            val minSy = minOf(s1.second, s2.second)
            val bx = sectorStartX(minSx)
            val by = sectorStartY(minSy)
            val bw = if (isHoriz) secSize * 2 else secSize
            val bh = if (isHoriz) secSize else secSize * 2
            val orient = if (isHoriz) GraveOrientation.HORIZONTAL else GraveOrientation.VERTICAL
            buildGraveBlock(bx, by, bw, bh, FenceMode.IRON, orient)
        }

        // Build single grave blocks (wooden fence)
        for (sec in singleGraveSectors) {
            val bx = sectorStartX(sec.first)
            val by = sectorStartY(sec.second)
            val orient = if (rng.nextBoolean()) GraveOrientation.HORIZONTAL else GraveOrientation.VERTICAL
            buildGraveBlock(bx, by, secSize, secSize, FenceMode.WOOD, orient)
        }

        // 8. Build Tree blocks
        for (sy in 0 until sectorRows) {
            for (sx in 0 until sectorCols) {
                if (sectorKinds[sectorIndex(sx, sy)] != SectorKind.TREES) continue
                val bx = sectorStartX(sx)
                val by = sectorStartY(sy)
                val bw = secSize
                val bh = secSize
                val species = if (rng.nextBoolean()) TreeSpecies.OAK else TreeSpecies.SPRUCE
                treeBlocks.add(TreeBlockData(nextBlockId++, bx, by, bw, bh, species))

                val plotsW = 6
                val plotsH = 6
                val corridorIsRow = rng.nextBoolean()
                val corridorIdx = rng.nextInt(1, 5)

                for (py in 0 until plotsH) {
                    for (px in 0 until plotsW) {
                        if (corridorIsRow && py == corridorIdx) continue
                        if (!corridorIsRow && px == corridorIdx) continue
                        if (rng.nextFloat() >= cfg.treeFillProb) continue
                        val gx = bx + 1 + px * 2
                        val gy = by + 1 + py * 2
                        val wx = (gx + 1.0f) * cellSize + (rng.nextFloat() - 0.5f) * 0.35f
                        val wy = (gy + 1.0f) * cellSize + (rng.nextFloat() - 0.5f) * 0.35f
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
                        roadMask[gy * gridW + gx] = false
                        roadMask[gy * gridW + gx + 1] = false
                        roadMask[(gy + 1) * gridW + gx] = false
                        roadMask[(gy + 1) * gridW + gx + 1] = false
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
        }

        // 9. Outer perimeter iron fence & brick pillars along the map boundary
        val pillarStep = 4 * cellSize
        val perimeterInset = 0.22f
        val xSteps = ceil(mapW / pillarStep).toInt().coerceAtLeast(1)
        val ySteps = ceil(mapH / pillarStep).toInt().coerceAtLeast(1)
        val gateMinX = entranceGate.x - entranceGate.widthMeters * 0.5f
        val gateMaxX = entranceGate.x + entranceGate.widthMeters * 0.5f

        // North boundary (solid) and South boundary (with entrance gate)
        for (i in 0..xSteps) {
            val px = (i * pillarStep).coerceAtMost(mapW)
            val nx = ((i + 1) * pillarStep).coerceAtMost(mapW)
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, px, perimeterInset, 0.36f, 0.36f, 2.5f))
            obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BRICK_PILLAR, px, mapH - perimeterInset, 0.36f, 0.36f, 2.5f))
            if (i < xSteps) {
                val midX = (px + nx) * 0.5f
                val spanHalf = (nx - px) * 0.5f
                val railHalf = cfg.ironFenceRailHalfThickness
                // North side: solid fence
                obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, midX, perimeterInset, spanHalf, railHalf, 2.1f))
                // South side: gate opening
                if (midX < gateMinX || midX > gateMaxX) {
                    obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.IRON_FENCE, midX, mapH - perimeterInset, spanHalf, railHalf, 2.1f))
                }
            }
        }

        // Entrance Gate at South border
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

        // West and East boundaries (solid)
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

        // Visual-only forest beyond the cemetery boundary
        for (side in 0 until 4) {
            val count = gridW / 2
            for (i in 0 until count) {
                val frac = (i + 0.5f) / count
                val d = 2.4f + rng.nextFloat() * 7.5f
                val (tx, ty) = when (side) {
                    0 -> (frac * mapW) to (-d)
                    1 -> (frac * mapW) to (mapH + d)
                    2 -> (-d) to (frac * mapH)
                    else -> (mapW + d) to (frac * mapH)
                }
                val species = if (rng.nextBoolean()) TreeSpecies.OAK else TreeSpecies.SPRUCE
                placedTrees.add(
                    TreeData(
                        x = tx,
                        y = ty,
                        z = sampleHeight(tx, ty),
                        species = species,
                        scale = 1.0f + rng.nextFloat() * 0.45f,
                        yawDeg = rng.nextFloat() * 360f,
                        trunkRadius = 0.32f,
                        isOuterForest = true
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

        // Yard crates & chests outside the damper zone
        val yardCrateCount = rng.nextInt(cfg.yardCrateMin, cfg.yardCrateMax + 1)
        var placedCrates = 0
        for (attempt in 0 until yardCrateCount * 12) {
            if (placedCrates >= yardCrateCount) break
            val gx = rng.nextInt(1, gridW - 1)
            val gy = rng.nextInt(1, damperStartY)
            if (cellAt(gx, gy) != CELL_EMPTY || roadMask[gy * gridW + gx]) continue
            val cx = cellCenterX(gx)
            val cy = cellCenterY(gy)
            if (obstacles.any { it.overlapsCircle(cx, cy, 0.65f) }) continue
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
        for (attempt in 0 until yardChestCount * 12) {
            if (placedYardChests >= yardChestCount) break
            val gx = rng.nextInt(1, gridW - 1)
            val gy = rng.nextInt(1, damperStartY)
            if (cellAt(gx, gy) != CELL_EMPTY || roadMask[gy * gridW + gx]) continue
            val cx = cellCenterX(gx)
            val cy = cellCenterY(gy)
            if (obstacles.any { it.overlapsCircle(cx, cy, 0.72f) }) continue
            if (torches.any { hypot(it.x - cx, it.z - cy) < 2.5f }) continue
            chests.add(ChestSim(nextObjId++, cx, cy, yaw = rng.nextInt(0, 4) * (PI.toFloat() * 0.5f), guaranteedNextLevel = false))
            placedYardChests++
        }

        // 11. Nature props:
        // a) Dedicated damper zone props
        val natureProps = mutableListOf<NaturePropData>()
        val damperPropTarget = rng.nextInt(20, 32)
        var placedDamper = 0
        for (attempt in 0 until damperPropTarget * 10) {
            if (placedDamper >= damperPropTarget) break
            val gx = rng.nextInt(4, gridW - 4) // inside damper zone, outside side road margins
            val gy = rng.nextInt(damperStartY, damperEndY)
            val wx = cellCenterX(gx) + (rng.nextFloat() - 0.5f) * 0.6f
            val wy = cellCenterY(gy) + (rng.nextFloat() - 0.5f) * 0.6f
            // Keep clear of player spawn and entrance gate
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
            val probeR = max(hw, hd) + 0.35f
            if (obstacles.any { it.overlapsCircle(wx, wy, probeR) }) continue

            val wz = sampleHeight(wx, wy)
            natureProps.add(
                NaturePropData(
                    x = wx, y = wy, z = wz,
                    kind = kind, scale = sc, yawDeg = yawDeg,
                    halfW = hw, halfD = hd, variant = rng.nextInt(0, 3)
                )
            )
            when (kind) {
                NaturePropKind.BOULDER -> obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BOULDER, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3)))
                NaturePropKind.STUMP -> obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.STUMP, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3)))
                NaturePropKind.FALLEN_LOG -> obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.FALLEN_LOG, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3)))
                NaturePropKind.DRY_BUSH -> Unit
            }
            placedDamper++
        }

        // b) Natural fillers across the rest of the map
        val mainPropTarget = rng.nextInt(32, 54)
        var placedMain = 0
        for (attempt in 0 until mainPropTarget * 10) {
            if (placedMain >= mainPropTarget) break
            val gx = rng.nextInt(1, gridW - 1)
            val gy = rng.nextInt(1, damperStartY)
            if (cellAt(gx, gy) != CELL_EMPTY || roadMask[gy * gridW + gx]) continue
            val wx = cellCenterX(gx) + (rng.nextFloat() - 0.5f) * 0.7f
            val wy = cellCenterY(gy) + (rng.nextFloat() - 0.5f) * 0.7f
            if (hypot(wx - cryptApproachX.toFloat(), wy - cryptApproachY.toFloat()) < 3.2f) continue
            if (hypot(wx - storeApproachX.toFloat(), wy - storeApproachY.toFloat()) < 2.8f) continue
            if (props.any { hypot(it.x - wx, it.z - wy) < 1.35f }) continue
            if (chests.any { hypot(it.x - wx, it.z - wy) < 1.6f }) continue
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
            val probeR = max(hw, hd) + 0.42f
            if (obstacles.any { it.overlapsCircle(wx, wy, probeR) }) continue

            val wz = sampleHeight(wx, wy)
            natureProps.add(
                NaturePropData(
                    x = wx, y = wy, z = wz,
                    kind = kind, scale = sc, yawDeg = yawDeg,
                    halfW = hw, halfD = hd, variant = rng.nextInt(0, 3)
                )
            )
            when (kind) {
                NaturePropKind.BOULDER -> obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.BOULDER, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3)))
                NaturePropKind.STUMP -> obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.STUMP, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3)))
                NaturePropKind.FALLEN_LOG -> obstacles.add(ObstacleSim(nextObjId++, ObstacleKind.FALLEN_LOG, wx, wy, hw, hd, obsH, rotY = yawRad, variant = rng.nextInt(0, 3)))
                NaturePropKind.DRY_BUSH -> Unit
            }
            placedMain++
        }

        // 12. Enemies:
        // a) 1 Armored Guard strictly between the last (Row 0) and penultimate (Row 1) row of sections
        val guardY = sectorStartY(1).toFloat()
        var guardX = gridW * 0.5f
        for (dx in 0..20) {
            val candidateX1 = 32f + dx
            val candidateX2 = 32f - dx
            if (candidateX1 in perimeterGapCells.toFloat()..(gridW - perimeterGapCells).toFloat() && !obstacles.any { it.overlapsCircle(candidateX1, guardY, 0.65f) }) {
                guardX = candidateX1
                break
            }
            if (candidateX2 in perimeterGapCells.toFloat()..(gridW - perimeterGapCells).toFloat() && !obstacles.any { it.overlapsCircle(candidateX2, guardY, 0.65f) }) {
                guardX = candidateX2
                break
            }
        }
        val guardSim = DungeonGenerator.spawnEnemy(
            id = nextObjId++,
            kind = EnemyKind.ARMORED_GUARD,
            x = guardX,
            z = guardY,
            floor = 1,
            rng = rng,
            tuning = tuning,
            aggroRadius = cfg.enemyDefaultAggroRadiusCells * cellSize
        )
        enemies.add(guardSim)

        // b) Hound packs and single guards across the map, NOT in damper zone
        fun isValidEnemySpot(gx: Int, gy: Int): Boolean {
            if (gy >= damperStartY || gy < 1 || gx < 1 || gx >= gridW - 1) return false
            val k = cellAt(gx, gy)
            if (k != CELL_EMPTY && k != CELL_PATH) return false
            if (hypot((gx - spawnCellX).toFloat(), (gy - spawnCellY).toFloat()) < 15f) return false
            val wx = cellCenterX(gx); val wy = cellCenterY(gy)
            if (obstacles.any { it.overlapsCircle(wx, wy, 0.55f) }) return false
            return true
        }

        val houndPacks = rng.nextInt(cfg.houndPackMin, cfg.houndPackMax + 1)
        for (pack in 0 until houndPacks) {
            var anchorX = -1; var anchorY = -1
            for (att in 0 until 150) {
                val gx = rng.nextInt(2, gridW - 2)
                val gy = rng.nextInt(2, damperStartY - 2)
                if (isValidEnemySpot(gx, gy)) {
                    anchorX = gx; anchorY = gy
                    break
                }
            }
            if (anchorX < 0) continue
            val packSize = rng.nextInt(cfg.houndPackSizeMin, cfg.houndPackSizeMax + 1)
            for (member in 0 until packSize) {
                for (mAtt in 0 until 20) {
                    val dx = if (member == 0 && mAtt == 0) 0 else rng.nextInt(-2, 3)
                    val dy = if (member == 0 && mAtt == 0) 0 else rng.nextInt(-2, 3)
                    val ex = (anchorX + dx).coerceIn(2, gridW - 3)
                    val ey = (anchorY + dy).coerceIn(2, damperStartY - 2)
                    val wx = cellCenterX(ex) + (rng.nextFloat() - 0.5f) * 0.4f
                    val wy = cellCenterY(ey) + (rng.nextFloat() - 0.5f) * 0.4f
                    if (!obstacles.any { it.overlapsCircle(wx, wy, 0.45f) } && ey < damperStartY) {
                        enemies.add(
                            DungeonGenerator.spawnEnemy(
                                id = nextObjId++, kind = EnemyKind.HOUND,
                                x = wx, z = wy, floor = 1, rng = rng, tuning = tuning,
                                aggroRadius = cfg.enemyDefaultAggroRadiusCells * cellSize,
                                packId = pack
                            )
                        )
                        break
                    }
                }
            }
        }

        val diggerCount = rng.nextInt(cfg.gravediggerMin, cfg.gravediggerMax + 1)
        var placedDiggers = 0
        for (att in 0 until diggerCount * 15) {
            if (placedDiggers >= diggerCount) break
            val gx = rng.nextInt(2, gridW - 2)
            val gy = rng.nextInt(2, damperStartY - 2)
            if (!isValidEnemySpot(gx, gy)) continue
            val wx = cellCenterX(gx)
            val wy = cellCenterY(gy)
            enemies.add(
                DungeonGenerator.spawnEnemy(
                    id = nextObjId++, kind = EnemyKind.GRAVEDIGGER,
                    x = wx, z = wy, floor = 1, rng = rng, tuning = tuning,
                    aggroRadius = cfg.enemyDefaultAggroRadiusCells * cellSize
                )
            )
            placedDiggers++
        }

        // 13. Build final walkableMask and DungeonFloor
        val walkableMask = BooleanArray(gridW * gridH)
        val tiles = ByteArray(gridW * gridH)
        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                val k = cellAt(x, y)
                val isOuter = x < 1 || x >= gridW - 1 || y < 1 || y >= gridH - 1
                val isGate = (x in (spawnCellX - 1)..(spawnCellX + 2)) && (y >= gridH - 2)
                val isOuterFenceObstacle = isOuter && !isGate

                val walkable = when {
                    isOuterFenceObstacle -> false
                    k == CELL_CRYPT_WALL || k == CELL_STOREHOUSE_WALL -> false
                    k == CELL_IRON_FENCE || k == CELL_TREE_TRUNK -> false
                    else -> true
                }
                walkableMask[y * gridW + x] = walkable
                tiles[y * gridW + x] = TILE_FLOOR
            }
        }

        // Stairs coordinates inside crypt
        val stairTopY = cellCenterY(cryptCellY + cryptD - 2)
        val stairBottomY = cellCenterY(cryptCellY + 1) + cellSize * 0.25f

        val cryptData = CryptData(
            cellX = cryptCellX, cellY = cryptCellY, widthCells = cryptW, depthCells = cryptD,
            floorZ = cryptPad.targetZ,
            minX = cryptCellX * cellSize, minY = cryptCellY * cellSize,
            maxX = (cryptCellX + cryptW) * cellSize, maxY = (cryptCellY + cryptD) * cellSize,
            doorX = stairCenterX, doorY = cellCenterY(cryptCellY + cryptD - 1),
            doorFacingDirY = 1, // Facing South towards the approaching player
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
            sectorOriginXCells = perimeterGapCells,
            sectorOriginYCells = perimeterGapCells,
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
            torchPickup = null
        )
    }
}
