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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Deterministic procedural generator for Location 1 «Кладбище» (Release 1.2.0).
 *
 * Pure-data output: operates strictly in ground plane X/Y, vertical +Z up (meters),
 * driven 100% by `kotlin.random.Random(seed)`. No rendering calls or OpenGL dependencies.
 */
object Level1CemeteryGenerator {

    private const val CELL_EMPTY: Byte = 0
    private const val CELL_PATH: Byte = 1
    private const val CELL_PERIMETER_WALL: Byte = 2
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

    fun generate(
        seed: Long,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT,
        cfg: Level1Config = LEVEL1_CONFIG
    ): DungeonFloor {
        val rng = Random(seed)
        val cellSize = cfg.cellSizeMeters
        val gridW = rng.nextInt(cfg.mapMinCells, cfg.mapMaxCells + 1)
        val gridH = rng.nextInt(cfg.mapMinCells, cfg.mapMaxCells + 1)

        val cellKinds = ByteArray(gridW * gridH)
        val reserved = BooleanArray(gridW * gridH)

        fun inBounds(gx: Int, gy: Int): Boolean = gx in 0 until gridW && gy in 0 until gridH
        fun cellAt(gx: Int, gy: Int): Byte = if (inBounds(gx, gy)) cellKinds[gy * gridW + gx] else CELL_PERIMETER_WALL
        fun setCell(gx: Int, gy: Int, kind: Byte) {
            if (inBounds(gx, gy)) cellKinds[gy * gridW + gx] = kind
        }
        fun isReserved(gx: Int, gy: Int): Boolean = !inBounds(gx, gy) || reserved[gy * gridW + gx]
        fun reserveRect(x0: Int, y0: Int, w: Int, h: Int) {
            for (y in y0 until y0 + h) {
                for (x in x0 until x0 + w) {
                    if (inBounds(x, y)) reserved[y * gridW + x] = true
                }
            }
        }
        fun cellCenterX(gx: Int): Float = (gx + 0.5f) * cellSize
        fun cellCenterY(gy: Int): Float = (gy + 0.5f) * cellSize

        // 1. Perimeter brick pillars & iron fence on outer ring
        for (x in 0 until gridW) {
            setCell(x, 0, CELL_PERIMETER_WALL)
            setCell(x, gridH - 1, CELL_PERIMETER_WALL)
        }
        for (y in 0 until gridH) {
            setCell(0, y, CELL_PERIMETER_WALL)
            setCell(gridW - 1, y, CELL_PERIMETER_WALL)
        }
        reserveRect(0, 0, gridW, 2)
        reserveRect(0, gridH - 2, gridW, 2)
        reserveRect(0, 0, 2, gridH)
        reserveRect(gridW - 2, 0, 2, gridH)

        // 2. Spawn zone in NW/W corner + decorative non-opening entrance iron gate on y=0
        val spawnCellX = rng.nextInt(3, 6)
        val spawnCellY = rng.nextInt(3, 6)
        val spawnX = cellCenterX(spawnCellX)
        val spawnY = cellCenterY(spawnCellY)
        reserveRect((spawnCellX - 3).coerceAtLeast(1), (spawnCellY - 3).coerceAtLeast(1), 7, 7)

        val entranceGate = EntranceGateData(
            x = spawnX,
            y = cellSize * 0.5f,
            z = 0f,
            horizontal = true,
            widthMeters = cellSize * 2f
        )

        // 3. Crypt (4x6 cells) placed at distance >= 0.75 * mapDiagonal from spawn
        val mapDiagCells = hypot(gridW.toFloat(), gridH.toFloat())
        val minCryptDistCells = cfg.cryptMinDistDiagFraction * mapDiagCells
        val cryptW = cfg.cryptWidthCells
        val cryptD = cfg.cryptDepthCells
        var cryptCellX = (gridW - cryptW - rng.nextInt(2, 6)).coerceIn(2, gridW - cryptW - 2)
        var cryptCellY = (gridH - cryptD - rng.nextInt(2, 6)).coerceIn(2, gridH - cryptD - 2)
        // Ensure strict >= 0.75 * diag invariant
        for (attempt in 0 until 40) {
            val candX = (gridW - cryptW - rng.nextInt(2, 7)).coerceIn(2, gridW - cryptW - 2)
            val candY = (gridH - cryptD - rng.nextInt(2, 7)).coerceIn(2, gridH - cryptD - 2)
            val d = hypot(candX + cryptW * 0.5f - spawnCellX, candY + cryptD * 0.5f - spawnCellY)
            if (d >= minCryptDistCells) {
                cryptCellX = candX
                cryptCellY = candY
                break
            }
        }
        if (hypot(cryptCellX + cryptW * 0.5f - spawnCellX, cryptCellY + cryptD * 0.5f - spawnCellY) < minCryptDistCells) {
            cryptCellX = (gridW - cryptW - 2).coerceAtLeast(2)
            cryptCellY = (gridH - cryptD - 2).coerceAtLeast(2)
        }

        // Carve Crypt 4x6: north side (-Y) has 2-cell double wooden gate, stairs descend south (+Y)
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
        reserveRect(cryptCellX - 2, cryptCellY - 3, cryptW + 4, cryptD + 5)

        val cryptApproachX = cryptCellX + 1
        val cryptApproachY = cryptCellY - 1
        setCell(cryptApproachX, cryptApproachY, CELL_PATH)
        setCell(cryptApproachX + 1, cryptApproachY, CELL_PATH)

        // 4. Secret Storehouse (4x4 cells), >= 15 cells from crypt & >= 10 cells from spawn
        val storeW = cfg.storehouseWidthCells
        val storeD = cfg.storehouseDepthCells
        var storeCellX = rng.nextInt(gridW - 14, gridW - 7)
        var storeCellY = rng.nextInt(5, gridH / 2 - 2)
        for (attempt in 0 until 120) {
            val cx = rng.nextInt(4, gridW - storeW - 4)
            val cy = rng.nextInt(4, gridH - storeD - 4)
            val cCenterX = cx + storeW * 0.5f
            val cCenterY = cy + storeD * 0.5f
            val distCrypt = hypot(cCenterX - (cryptCellX + cryptW * 0.5f), cCenterY - (cryptCellY + cryptD * 0.5f))
            val distSpawn = hypot(cCenterX - spawnCellX, cCenterY - spawnCellY)
            if (distCrypt >= cfg.storehouseMinDistFromCryptCells && distSpawn >= 11f) {
                var overlaps = false
                for (yy in cy - 2 until cy + storeD + 2) {
                    for (xx in cx - 2 until cx + storeW + 2) {
                        if (isReserved(xx, yy)) {
                            overlaps = true
                            break
                        }
                    }
                    if (overlaps) break
                }
                if (!overlaps) {
                    storeCellX = cx
                    storeCellY = cy
                    break
                }
            }
        }
        // Carve Storehouse 4x4: 1-cell 50 HP wooden door on south or north wall toward yard center
        val storeDoorFacingY = if (storeCellY > gridH / 2) -1 else 1
        val storeDoorCellX = storeCellX + 1
        val storeDoorCellY = if (storeDoorFacingY < 0) storeCellY else storeCellY + storeD - 1
        for (y in storeCellY until storeCellY + storeD) {
            for (x in storeCellX until storeCellX + storeW) {
                val isBorder = x == storeCellX || x == storeCellX + storeW - 1 ||
                    y == storeCellY || y == storeCellY + storeD - 1
                when {
                    x == storeDoorCellX && y == storeDoorCellY -> setCell(x, y, CELL_STOREHOUSE_DOOR)
                    isBorder -> setCell(x, y, CELL_STOREHOUSE_WALL)
                    else -> setCell(x, y, CELL_STOREHOUSE_FLOOR)
                }
            }
        }
        reserveRect(storeCellX - 2, storeCellY - 2, storeW + 4, storeD + 4)

        val storeApproachX = storeDoorCellX
        val storeApproachY = (storeDoorCellY + storeDoorFacingY).coerceIn(2, gridH - 3)
        setCell(storeApproachX, storeApproachY, CELL_PATH)

        // 5. Dirt Path Network connecting Spawn -> Mid crossroads -> Crypt, plus branch near Storehouse
        val pathCells = HashSet<Int>(256)
        val pathPolylines = ArrayList<List<Pair<Float, Float>>>(4)

        fun carvePathBetween(sx: Int, sy: Int, ex: Int, ey: Int, wiggleSeed: Int): List<Pair<Float, Float>> {
            val pts = ArrayList<Pair<Float, Float>>(64)
            var x = sx
            var y = sy
            var steps = 0
            while ((x != ex || y != ey) && steps++ < gridW * gridH) {
                if (cellAt(x, y) == CELL_EMPTY || cellAt(x, y) == CELL_PATH) {
                    setCell(x, y, CELL_PATH)
                    pathCells.add(y * gridW + x)
                }
                pts.add(cellCenterX(x) to cellCenterY(y))

                val dx = ex - x
                val dy = ey - y
                val stepX = dx.coerceIn(-1, 1)
                val stepY = dy.coerceIn(-1, 1)

                val options = ArrayList<Pair<Int, Int>>(2)
                if (stepX != 0) options.add(x + stepX to y)
                if (stepY != 0) options.add(x to y + stepY)
                if (options.isEmpty()) break

                // Prefer clear cells, otherwise slight organic meander
                val pick = if (options.size == 2) {
                    val a = options[0]
                    val b = options[1]
                    val aBlocked = cellAt(a.first, a.second).let {
                        it == CELL_CRYPT_WALL || it == CELL_STOREHOUSE_WALL || it == CELL_PERIMETER_WALL
                    }
                    val bBlocked = cellAt(b.first, b.second).let {
                        it == CELL_CRYPT_WALL || it == CELL_STOREHOUSE_WALL || it == CELL_PERIMETER_WALL
                    }
                    when {
                        aBlocked && !bBlocked -> b
                        bBlocked && !aBlocked -> a
                        else -> {
                            val preferX = abs(dx) > abs(dy)
                            if (((steps + wiggleSeed) % 5 == 0) && rng.nextFloat() < 0.65f) {
                                if (preferX) b else a
                            } else {
                                if (preferX) a else b
                            }
                        }
                    }
                } else options[0]

                x = pick.first.coerceIn(2, gridW - 3)
                y = pick.second.coerceIn(2, gridH - 3)
            }
            if (cellAt(ex, ey) == CELL_EMPTY) {
                setCell(ex, ey, CELL_PATH)
                pathCells.add(ey * gridW + ex)
            }
            pts.add(cellCenterX(ex) to cellCenterY(ey))
            return pts
        }

        val midCrossX = rng.nextInt(gridW / 2 - 4, gridW / 2 + 5)
        val midCrossY = rng.nextInt(gridH / 2 - 4, gridH / 2 + 5)
        pathPolylines.add(carvePathBetween(spawnCellX, spawnCellY, midCrossX, midCrossY, 1))
        pathPolylines.add(carvePathBetween(midCrossX, midCrossY, cryptApproachX, cryptApproachY, 3))

        // Secondary flanking road so player can explore wide courtyard loops
        val sideCrossX = rng.nextInt(gridW / 4, gridW / 2)
        val sideCrossY = rng.nextInt(gridH / 2 + 2, gridH - 9)
        pathPolylines.add(carvePathBetween(spawnCellX, spawnCellY, sideCrossX, sideCrossY, 5))
        pathPolylines.add(carvePathBetween(sideCrossX, sideCrossY, cryptApproachX, cryptApproachY, 7))

        // Subtle overgrown spur reaching 3 cells shy of the secret storehouse
        val storeNearX = (storeApproachX + (if (storeApproachX > midCrossX) -3 else 3)).coerceIn(3, gridW - 4)
        val storeNearY = storeApproachY
        pathPolylines.add(carvePathBetween(midCrossX, midCrossY, storeNearX, storeNearY, 11))

        fun isOnPathBuffer(gx: Int, gy: Int): Boolean {
            for (dy in -1..1) {
                for (dx in -1..1) {
                    if ((gy + dy) * gridW + (gx + dx) in pathCells) return true
                }
            }
            return false
        }

        // 6. Grave Blocks (4..8 x 4..8, 1x2 plots, single orientation per block)
        val graveBlocks = ArrayList<GraveBlockData>(10)
        val graves = ArrayList<GraveData>(96)
        val graveTargetCount = rng.nextInt(cfg.graveBlockTargetMin, cfg.graveBlockTargetMax + 1)
        var blockIdSeq = 1
        var fenceWoodCount = 0
        var fenceIronCount = 0

        for (attempt in 0 until 240) {
            if (graveBlocks.size >= graveTargetCount) break
            val bw = rng.nextInt(cfg.graveBlockMinCells, cfg.graveBlockMaxCells + 1)
            val bh = rng.nextInt(cfg.graveBlockMinCells, cfg.graveBlockMaxCells + 1)
            val bx = rng.nextInt(3, gridW - bw - 3)
            val by = rng.nextInt(3, gridH - bh - 3)

            var blocked = false
            for (y in by until by + bh) {
                for (x in bx until bx + bw) {
                    if (isReserved(x, y) || (y * gridW + x) in pathCells) {
                        blocked = true
                        break
                    }
                }
                if (blocked) break
            }
            if (blocked) continue

            val orient = if (rng.nextBoolean()) GraveOrientation.HORIZONTAL else GraveOrientation.VERTICAL
            val fenceMode = when {
                fenceWoodCount == 0 -> FenceMode.WOOD
                fenceIronCount == 0 -> FenceMode.IRON
                else -> when (rng.nextInt(100)) {
                    in 0..42 -> FenceMode.WOOD
                    in 43..76 -> FenceMode.IRON
                    else -> FenceMode.NONE
                }
            }
            if (fenceMode == FenceMode.WOOD) fenceWoodCount++
            if (fenceMode == FenceMode.IRON) fenceIronCount++

            // Find corner nearest to main path network for the single lit corner torch
            val cornerCoords = arrayOf(
                bx to by,
                (bx + bw - 1) to by,
                bx to (by + bh - 1),
                (bx + bw - 1) to (by + bh - 1)
            )
            var bestCorner = 0
            var bestDist = Float.MAX_VALUE
            for (cIdx in 0 until 4) {
                val (cx, cy) = cornerCoords[cIdx]
                for (pKey in pathCells) {
                    val px = pKey % gridW
                    val py = pKey / gridW
                    val d = hypot((cx - px).toFloat(), (cy - py).toFloat())
                    if (d < bestDist) {
                        bestDist = d
                        bestCorner = cIdx
                    }
                }
            }

            graveBlocks.add(
                GraveBlockData(
                    id = blockIdSeq++,
                    cellX = bx,
                    cellY = by,
                    widthCells = bw,
                    heightCells = bh,
                    orientation = orient,
                    fenceMode = fenceMode,
                    litCornerIndex = bestCorner
                )
            )
            reserveRect(bx - 1, by - 1, bw + 2, bh + 2)

            // Fence perimeter with two clear entrance gaps on opposite sides
            val gateTopX = bx + bw / 2
            val gateLeftY = by + bh / 2
            if (fenceMode != FenceMode.NONE) {
                val fenceKind = if (fenceMode == FenceMode.WOOD) CELL_WOOD_FENCE else CELL_IRON_FENCE
                for (x in bx until bx + bw) {
                    if (x != gateTopX) {
                        setCell(x, by, fenceKind)
                        setCell(x, by + bh - 1, fenceKind)
                    }
                }
                for (y in by + 1 until by + bh - 1) {
                    if (y != gateLeftY) {
                        setCell(bx, y, fenceKind)
                        setCell(bx + bw - 1, y, fenceKind)
                    }
                }
            }

            // Place graves inside interior using 1x2 plot cadence + single block orientation
            val innerX0 = bx + 1
            val innerY0 = by + 1
            val innerX1 = bx + bw - 1
            val innerY1 = by + bh - 1
            if (orient == GraveOrientation.VERTICAL) {
                var x = innerX0
                while (x < innerX1) {
                    var y = innerY0
                    while (y + 1 < innerY1) {
                        if (rng.nextFloat() < 0.78f) {
                            setCell(x, y, CELL_GRAVE_PLOT)
                            setCell(x, y + 1, CELL_GRAVE_PLOT)
                            val variant = rng.nextInt(0, cfg.graveVariantCount)
                            val gx = cellCenterX(x) + (rng.nextFloat() - 0.5f) * 0.14f
                            val gy = (cellCenterY(y) + cellCenterY(y + 1)) * 0.5f
                            graves.add(
                                GraveData(
                                    x = gx,
                                    y = gy,
                                    z = 0f,
                                    variant = variant,
                                    yawDeg = 0f,
                                    halfWidth = 0.52f,
                                    halfDepth = 0.96f
                                )
                            )
                        }
                        y += 3
                    }
                    x += 2
                }
            } else {
                var y = innerY0
                while (y < innerY1) {
                    var x = innerX0
                    while (x + 1 < innerX1) {
                        if (rng.nextFloat() < 0.78f) {
                            setCell(x, y, CELL_GRAVE_PLOT)
                            setCell(x + 1, y, CELL_GRAVE_PLOT)
                            val variant = rng.nextInt(0, cfg.graveVariantCount)
                            val gx = (cellCenterX(x) + cellCenterX(x + 1)) * 0.5f
                            val gy = cellCenterY(y) + (rng.nextFloat() - 0.5f) * 0.14f
                            graves.add(
                                GraveData(
                                    x = gx,
                                    y = gy,
                                    z = 0f,
                                    variant = variant,
                                    yawDeg = 90f,
                                    halfWidth = 0.96f,
                                    halfDepth = 0.52f
                                )
                            )
                        }
                        x += 3
                    }
                    y += 2
                }
            }
        }

        // 7. Tree Blocks (5..9 x 5..9 of 2x2 plots, oak or spruce per block)
        val treeBlocks = ArrayList<TreeBlockData>(8)
        val trees = ArrayList<TreeData>(96)
        val treeTargetCount = rng.nextInt(cfg.treeBlockTargetMin, cfg.treeBlockTargetMax + 1)
        var treeBlockId = 1

        for (attempt in 0 until 200) {
            if (treeBlocks.size >= treeTargetCount) break
            val tw = rng.nextInt(cfg.treeBlockMinCells, cfg.treeBlockMaxCells + 1)
            val th = rng.nextInt(cfg.treeBlockMinCells, cfg.treeBlockMaxCells + 1)
            val tx = rng.nextInt(3, gridW - tw - 3)
            val ty = rng.nextInt(3, gridH - th - 3)

            var blocked = false
            for (y in ty until ty + th) {
                for (x in tx until tx + tw) {
                    if (isReserved(x, y) || (y * gridW + x) in pathCells) {
                        blocked = true
                        break
                    }
                }
                if (blocked) break
            }
            if (blocked) continue

            val species = if (rng.nextBoolean()) TreeSpecies.OAK else TreeSpecies.SPRUCE
            treeBlocks.add(TreeBlockData(treeBlockId++, tx, ty, tw, th, species))
            reserveRect(tx - 1, ty - 1, tw + 2, th + 2)

            var y = ty
            while (y + 1 < ty + th) {
                var x = tx
                while (x + 1 < tx + tw) {
                    if (rng.nextFloat() < 0.72f) {
                        val trunkCellX = x + rng.nextInt(0, 2)
                        val trunkCellY = y + rng.nextInt(0, 2)
                        if (cellAt(trunkCellX, trunkCellY) == CELL_EMPTY && !isOnPathBuffer(trunkCellX, trunkCellY)) {
                            setCell(trunkCellX, trunkCellY, CELL_TREE_TRUNK)
                            trees.add(
                                TreeData(
                                    x = cellCenterX(trunkCellX) + (rng.nextFloat() - 0.5f) * 0.25f,
                                    y = cellCenterY(trunkCellY) + (rng.nextFloat() - 0.5f) * 0.25f,
                                    z = 0f,
                                    species = species,
                                    scale = 0.88f + rng.nextFloat() * 0.34f,
                                    yawDeg = rng.nextFloat() * 360f,
                                    trunkRadius = cfg.treeTrunkRadiusMeters,
                                    isOuterForest = false
                                )
                            )
                        }
                    }
                    x += 2
                }
                y += 2
            }
        }

        // Dense dark autumn forest ring outside the cemetery fence
        val skirt = cfg.outerSkirtCells * cellSize
        val mapW = gridW * cellSize
        val mapH = gridH * cellSize
        for (ring in 0 until 78) {
            val side = ring % 4
            val wx: Float
            val wy: Float
            when (side) {
                0 -> {
                    wx = rng.nextFloat() * (mapW + skirt * 1.4f) - skirt * 0.7f
                    wy = -rng.nextFloat() * (skirt * 0.78f) - 1.6f
                }
                1 -> {
                    wx = rng.nextFloat() * (mapW + skirt * 1.4f) - skirt * 0.7f
                    wy = mapH + rng.nextFloat() * (skirt * 0.78f) + 1.6f
                }
                2 -> {
                    wx = -rng.nextFloat() * (skirt * 0.78f) - 1.6f
                    wy = rng.nextFloat() * (mapH + skirt * 1.0f) - skirt * 0.5f
                }
                else -> {
                    wx = mapW + rng.nextFloat() * (skirt * 0.78f) + 1.6f
                    wy = rng.nextFloat() * (mapH + skirt * 1.0f) - skirt * 0.5f
                }
            }
            trees.add(
                TreeData(
                    x = wx,
                    y = wy,
                    z = 0f,
                    species = if (rng.nextFloat() < 0.55f) TreeSpecies.SPRUCE else TreeSpecies.OAK,
                    scale = 1.0f + rng.nextFloat() * 0.45f,
                    yawDeg = rng.nextFloat() * 360f,
                    trunkRadius = cfg.treeTrunkRadiusMeters,
                    isOuterForest = true
                )
            )
        }

        // 8. Build Heightmap Z = f(x, y) (amplitude +-0.40m, slope <= 25 deg, flat pads!)
        val samplesPerCell = 2
        val sampleStep = cellSize / samplesPerCell // 1.0m
        val extraSkirtSamples = (skirt / sampleStep).roundToInt()
        val samplesW = gridW * samplesPerCell + extraSkirtSamples * 2 + 1
        val samplesH = gridH * samplesPerCell + extraSkirtSamples * 2 + 1
        val heightGrid = FloatArray(samplesW * samplesH)
        val noiseSeed = seed.toInt() xor (seed ushr 32).toInt()

        fun hash2(ix: Int, iy: Int): Float {
            var h = ix * 374761393 + iy * 668265263 + noiseSeed * 1442695041
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
        }
        fun vNoise(x: Float, y: Float): Float {
            val ix = floor(x).toInt()
            val iy = floor(y).toInt()
            val fx = x - ix
            val fy = y - iy
            val ux = fx * fx * (3f - 2f * fx)
            val uy = fy * fy * (3f - 2f * fy)
            val a = hash2(ix, iy)
            val b = hash2(ix + 1, iy)
            val c = hash2(ix, iy + 1)
            val d = hash2(ix + 1, iy + 1)
            val ab = a + (b - a) * ux
            val cd = c + (d - c) * ux
            return (ab + (cd - ab) * uy) * 2f - 1f
        }
        fun fbmZ(wx: Float, wy: Float): Float {
            val h = vNoise(wx * 0.055f, wy * 0.055f) * 0.65f +
                vNoise(wx * 0.13f + 19.3f, wy * 0.13f - 7.1f) * 0.35f
            return (h * cfg.heightAmplitudeMeters).coerceIn(-cfg.heightAmplitudeMeters, cfg.heightAmplitudeMeters)
        }

        for (sy in 0 until samplesH) {
            val wy = sy * sampleStep - skirt
            for (sx in 0 until samplesW) {
                val wx = sx * sampleStep - skirt
                heightGrid[sy * samplesW + sx] = fbmZ(wx, wy)
            }
        }

        // Collect all Flat Pads (Spawn, Crypt, Storehouse, Graves, Trees)
        val pads = ArrayList<FlatPad>(graves.size + trees.size + 4)
        pads.add(FlatPad(spawnX - 3.5f, spawnY - 3.5f, spawnX + 3.5f, spawnY + 3.5f, collar = 2.2f))
        pads.add(
            FlatPad(
                minX = cryptCellX * cellSize - 0.6f,
                minY = cryptCellY * cellSize - 2.2f,
                maxX = (cryptCellX + cryptW) * cellSize + 0.6f,
                maxY = (cryptCellY + cryptD) * cellSize + 0.6f,
                collar = 2.4f
            )
        )
        pads.add(
            FlatPad(
                minX = storeCellX * cellSize - 0.6f,
                minY = storeCellY * cellSize - 1.8f,
                maxX = (storeCellX + storeW) * cellSize + 0.6f,
                maxY = (storeCellY + storeD) * cellSize + 1.8f,
                collar = 2.0f
            )
        )
        for (g in graves) {
            pads.add(
                FlatPad(
                    g.x - g.halfWidth - 0.15f,
                    g.y - g.halfDepth - 0.15f,
                    g.x + g.halfWidth + 0.15f,
                    g.y + g.halfDepth + 0.15f,
                    collar = 1.1f
                )
            )
        }
        for (t in trees) {
            if (!t.isOuterForest) {
                pads.add(FlatPad(t.x - 0.7f, t.y - 0.7f, t.x + 0.7f, t.y + 0.7f, collar = 1.4f))
            }
        }
        for (p in pads) {
            p.targetZ = fbmZ((p.minX + p.maxX) * 0.5f, (p.minY + p.maxY) * 0.5f)
                .coerceIn(-cfg.heightAmplitudeMeters * 0.65f, cfg.heightAmplitudeMeters * 0.65f)
        }

        // Smoothly flatten pads (weight = 1 inside pad -> slope strictly 0)
        val padLockMask = BooleanArray(samplesW * samplesH)
        for (sy in 0 until samplesH) {
            val wy = sy * sampleStep - skirt
            for (sx in 0 until samplesW) {
                val wx = sx * sampleStep - skirt
                var bestW = 0f
                var bestZ = heightGrid[sy * samplesW + sx]
                for (p in pads) {
                    val dx = max(0f, max(p.minX - wx, wx - p.maxX))
                    val dy = max(0f, max(p.minY - wy, wy - p.maxY))
                    val dist = hypot(dx, dy)
                    if (dist < p.collar) {
                        val t = 1f - (dist / p.collar)
                        val w = t * t * (3f - 2f * t)
                        if (w > bestW) {
                            bestW = w
                            bestZ = p.targetZ
                        }
                    }
                }
                if (bestW > 0f) {
                    val idx = sy * samplesW + sx
                    heightGrid[idx] = heightGrid[idx] * (1f - bestW) + bestZ * bestW
                    if (bestW >= 0.999f) padLockMask[idx] = true
                }
            }
        }

        // Gentle slope-limiting pass keeping max slope safely <= 22 deg (< 25 deg cap)
        val maxStepDelta = sampleStep * kotlin.math.tan(Math.toRadians(21.0)).toFloat()
        repeat(3) {
            for (sy in 1 until samplesH - 1) {
                for (sx in 1 until samplesW - 1) {
                    val idx = sy * samplesW + sx
                    if (padLockMask[idx]) continue
                    var h = heightGrid[idx]
                    val avg = (heightGrid[idx - 1] + heightGrid[idx + 1] +
                        heightGrid[idx - samplesW] + heightGrid[idx + samplesW]) * 0.25f
                    val diff = h - avg
                    if (abs(diff) > maxStepDelta) {
                        h = avg + (if (diff > 0f) maxStepDelta else -maxStepDelta)
                    }
                    heightGrid[idx] = h.coerceIn(-cfg.heightAmplitudeMeters, cfg.heightAmplitudeMeters)
                }
            }
        }

        fun sampleHeight(wx: Float, wy: Float): Float {
            val fx = ((wx + skirt) / sampleStep).coerceIn(0f, (samplesW - 1.001f))
            val fy = ((wy + skirt) / sampleStep).coerceIn(0f, (samplesH - 1.001f))
            val ix = fx.toInt(); val iy = fy.toInt()
            val tx = fx - ix; val ty = fy - iy
            val i00 = iy * samplesW + ix
            val h0 = heightGrid[i00] * (1f - tx) + heightGrid[i00 + 1] * tx
            val h1 = heightGrid[i00 + samplesW] * (1f - tx) + heightGrid[i00 + samplesW + 1] * tx
            return h0 * (1f - ty) + h1 * ty
        }

        // Update grave & tree Z positions from final heightmap
        val placedGraves = graves.map { g -> g.copy(z = sampleHeight(g.x, g.y)) }
        val placedTrees = trees.map { t -> t.copy(z = sampleHeight(t.x, t.y)) }

        // 9. Compute 4-channel terrain splat weights [mud01, grass01, leaves01, wetMud02]
        val splatWeights = FloatArray(samplesW * samplesH * 4)
        for (sy in 0 until samplesH) {
            val wy = sy * sampleStep - skirt
            val gy = floor(wy / cellSize).toInt().coerceIn(0, gridH - 1)
            for (sx in 0 until samplesW) {
                val wx = sx * sampleStep - skirt
                val gx = floor(wx / cellSize).toInt().coerceIn(0, gridW - 1)
                val h = heightGrid[sy * samplesW + sx]
                val k = cellAt(gx, gy)
                val nLeaf = (vNoise(wx * 0.16f + 5.1f, wy * 0.16f - 8.3f) * 0.5f + 0.5f)
                val nPuddle = (vNoise(wx * 0.22f - 13.7f, wy * 0.22f + 4.9f) * 0.5f + 0.5f)

                var wMud = 0.20f
                var wGrass = 0.45f
                var wLeaves = 0.28f * (0.4f + nLeaf * 0.8f)
                var wWet = if (h < -0.09f) (0.28f + nPuddle * 0.48f) else 0.04f

                if (k == CELL_PATH || isOnPathBuffer(gx, gy) && k == CELL_EMPTY) {
                    wMud = if (k == CELL_PATH) 0.78f else 0.44f
                    wGrass = if (k == CELL_PATH) 0.08f else 0.26f
                    wLeaves = if (k == CELL_PATH) 0.12f else 0.24f
                    wWet = if (h < -0.10f) 0.18f else 0.08f
                } else if (k == CELL_GRAVE_PLOT) {
                    wMud = 0.18f; wGrass = 0.36f; wLeaves = 0.42f; wWet = 0.04f
                } else if (k == CELL_TREE_TRUNK) {
                    wMud = 0.12f; wGrass = 0.18f; wLeaves = 0.66f; wWet = 0.04f
                }
                if (wx < 0f || wy < 0f || wx > mapW || wy > mapH) {
                    wMud = 0.15f; wGrass = 0.22f; wLeaves = 0.55f; wWet = 0.08f
                }

                val sum = max(wMud + wGrass + wLeaves + wWet, 0.001f)
                val base = (sy * samplesW + sx) * 4
                splatWeights[base] = wMud / sum
                splatWeights[base + 1] = wGrass / sum
                splatWeights[base + 2] = wLeaves / sum
                splatWeights[base + 3] = wWet / sum
            }
        }

        // 10. Assemble Simulation Obstacles, Torches, Crates, Chests, TorchPickup & Enemies
        val obstacles = ArrayList<ObstacleSim>(256)
        val torches = ArrayList<BrazierLight>(48)
        val props = ArrayList<PropSim>(24)
        val chests = ArrayList<ChestSim>(6)
        val enemies = ArrayList<EnemySim>(32)
        var nextObjId = 100

        // Perimeter brick pillars & iron fence obstacles (every 2 cells pillar + fence span, decorative gate gap handled visually)
        for (x in 0 until gridW) {
            val wx = cellCenterX(x)
            val isTopGate = x == spawnCellX || x == spawnCellX + 1
            if (isTopGate) {
                obstacles.add(
                    ObstacleSim(
                        id = nextObjId++, kind = ObstacleKind.ENTRANCE_IRON_GATE,
                        x = wx, z = cellCenterY(0), halfW = cellSize * 0.5f, halfD = 0.26f, height = 2.6f
                    )
                )
            } else {
                val isPillar = x % 3 == 0
                obstacles.add(
                    ObstacleSim(
                        id = nextObjId++,
                        kind = if (isPillar) ObstacleKind.BRICK_PILLAR else ObstacleKind.IRON_FENCE,
                        x = wx, z = cellCenterY(0), halfW = cellSize * 0.5f, halfD = if (isPillar) 0.36f else 0.20f, height = 2.5f
                    )
                )
            }
            obstacles.add(
                ObstacleSim(
                    id = nextObjId++,
                    kind = if (x % 3 == 0) ObstacleKind.BRICK_PILLAR else ObstacleKind.IRON_FENCE,
                    x = wx, z = cellCenterY(gridH - 1), halfW = cellSize * 0.5f, halfD = if (x % 3 == 0) 0.36f else 0.20f, height = 2.5f
                )
            )
        }
        for (y in 1 until gridH - 1) {
            val wy = cellCenterY(y)
            val isPillar = y % 3 == 0
            obstacles.add(
                ObstacleSim(
                    id = nextObjId++,
                    kind = if (isPillar) ObstacleKind.BRICK_PILLAR else ObstacleKind.IRON_FENCE,
                    x = cellCenterX(0), z = wy, halfW = if (isPillar) 0.36f else 0.20f, halfD = cellSize * 0.5f, height = 2.5f
                )
            )
            obstacles.add(
                ObstacleSim(
                    id = nextObjId++,
                    kind = if (isPillar) ObstacleKind.BRICK_PILLAR else ObstacleKind.IRON_FENCE,
                    x = cellCenterX(gridW - 1), z = wy, halfW = if (isPillar) 0.36f else 0.20f, halfD = cellSize * 0.5f, height = 2.5f
                )
            )
        }

        // Crypt walls & 2-cell 70 HP Double Wooden Gate (player-only damage)
        val cryptPadZ = sampleHeight(cellCenterX(cryptCellX + 1), cellCenterY(cryptCellY + 1))
        for (y in cryptCellY until cryptCellY + cryptD) {
            for (x in cryptCellX until cryptCellX + cryptW) {
                when (cellAt(x, y)) {
                    CELL_CRYPT_WALL -> obstacles.add(
                        ObstacleSim(
                            id = nextObjId++, kind = ObstacleKind.WALL_SEGMENT,
                            x = cellCenterX(x), z = cellCenterY(y),
                            halfW = cellSize * 0.48f, halfD = cellSize * 0.48f, height = 3.5f
                        )
                    )
                    CELL_CRYPT_GATE -> if (x == cryptCellX + 1) {
                        // Single cohesive 2-cell (4m) double gate collider centered between x+1 and x+2
                        obstacles.add(
                            ObstacleSim(
                                id = nextObjId++, kind = ObstacleKind.CRYPT_GATE,
                                x = (cellCenterX(x) + cellCenterX(x + 1)) * 0.5f,
                                z = cellCenterY(y),
                                halfW = cellSize * 0.96f, halfD = 0.28f, height = 2.8f
                            )
                        )
                    }
                }
            }
        }
        // Two lit torches flanking the Crypt entrance
        torches.add(
            BrazierLight(
                x = cellCenterX(cryptCellX), z = cellCenterY(cryptCellY) - cellSize * 0.62f,
                phase = 0.4f, wallNormalX = 0f, wallNormalZ = -1f, mountY = cryptPadZ + 1.85f,
                lit = true, isFreeStanding = true
            )
        )
        torches.add(
            BrazierLight(
                x = cellCenterX(cryptCellX + cryptW - 1), z = cellCenterY(cryptCellY) - cellSize * 0.62f,
                phase = 2.1f, wallNormalX = 0f, wallNormalZ = -1f, mountY = cryptPadZ + 1.85f,
                lit = true, isFreeStanding = true
            )
        )

        // Storehouse walls & 50 HP Wooden Door + 2 guaranteed Level 2 Gear Chests inside!
        val storePadZ = sampleHeight(cellCenterX(storeCellX + 1), cellCenterY(storeCellY + 1))
        for (y in storeCellY until storeCellY + storeD) {
            for (x in storeCellX until storeCellX + storeW) {
                when (cellAt(x, y)) {
                    CELL_STOREHOUSE_WALL -> obstacles.add(
                        ObstacleSim(
                            id = nextObjId++, kind = ObstacleKind.WALL_SEGMENT,
                            x = cellCenterX(x), z = cellCenterY(y),
                            halfW = cellSize * 0.48f, halfD = cellSize * 0.48f, height = 2.8f
                        )
                    )
                    CELL_STOREHOUSE_DOOR -> obstacles.add(
                        ObstacleSim(
                            id = nextObjId++, kind = ObstacleKind.STOREHOUSE_DOOR,
                            x = cellCenterX(x), z = cellCenterY(y),
                            halfW = cellSize * 0.46f, halfD = 0.24f, height = 2.4f
                        )
                    )
                }
            }
        }
        val chestRowY = if (storeDoorFacingY < 0) storeCellY + storeD - 2 else storeCellY + 1
        chests.add(
            ChestSim(
                id = nextObjId++,
                x = cellCenterX(storeCellX + 1),
                z = cellCenterY(chestRowY),
                yaw = if (storeDoorFacingY < 0) PI.toFloat() else 0f,
                guaranteedNextLevel = true
            )
        )
        chests.add(
            ChestSim(
                id = nextObjId++,
                x = cellCenterX(storeCellX + 2),
                z = cellCenterY(chestRowY),
                yaw = if (storeDoorFacingY < 0) PI.toFloat() else 0f,
                guaranteedNextLevel = true
            )
        )

        // Grave block fences, 4 corner torches (1 lit, 3 unlit), and grave collision boxes
        for (gb in graveBlocks) {
            if (gb.fenceMode != FenceMode.NONE) {
                val fKind = if (gb.fenceMode == FenceMode.WOOD) ObstacleKind.WOOD_FENCE else ObstacleKind.IRON_FENCE
                val gateTopX = gb.cellX + gb.widthCells / 2
                val gateLeftY = gb.cellY + gb.heightCells / 2
                for (x in gb.cellX until gb.cellX + gb.widthCells) {
                    if (x != gateTopX) {
                        obstacles.add(ObstacleSim(nextObjId++, fKind, cellCenterX(x), cellCenterY(gb.cellY), cellSize * 0.48f, 0.16f, 1.15f))
                        obstacles.add(ObstacleSim(nextObjId++, fKind, cellCenterX(x), cellCenterY(gb.cellY + gb.heightCells - 1), cellSize * 0.48f, 0.16f, 1.15f))
                    }
                }
                for (y in gb.cellY + 1 until gb.cellY + gb.heightCells - 1) {
                    if (y != gateLeftY) {
                        obstacles.add(ObstacleSim(nextObjId++, fKind, cellCenterX(gb.cellX), cellCenterY(y), 0.16f, cellSize * 0.48f, 1.15f))
                        obstacles.add(ObstacleSim(nextObjId++, fKind, cellCenterX(gb.cellX + gb.widthCells - 1), cellCenterY(y), 0.16f, cellSize * 0.48f, 1.15f))
                    }
                }
            }
            val corners = arrayOf(
                cellCenterX(gb.cellX) to cellCenterY(gb.cellY),
                cellCenterX(gb.cellX + gb.widthCells - 1) to cellCenterY(gb.cellY),
                cellCenterX(gb.cellX) to cellCenterY(gb.cellY + gb.heightCells - 1),
                cellCenterX(gb.cellX + gb.widthCells - 1) to cellCenterY(gb.cellY + gb.heightCells - 1)
            )
            for (cIdx in 0 until 4) {
                val (tx, ty) = corners[cIdx]
                torches.add(
                    BrazierLight(
                        x = tx, z = ty,
                        phase = rng.nextFloat() * 6.28f,
                        wallNormalX = 0f, wallNormalZ = 0f,
                        mountY = sampleHeight(tx, ty) + 1.45f,
                        lit = (cIdx == gb.litCornerIndex),
                        isFreeStanding = true
                    )
                )
            }
        }
        for (g in placedGraves) {
            obstacles.add(
                ObstacleSim(
                    id = nextObjId++,
                    kind = ObstacleKind.GRAVE_STONE,
                    x = g.x,
                    z = g.y,
                    halfW = g.halfWidth,
                    halfD = g.halfDepth,
                    height = 1.0f,
                    rotY = g.yawDeg * (PI.toFloat() / 180f),
                    variant = g.variant
                )
            )
        }
        for (t in placedTrees) {
            if (!t.isOuterForest) {
                obstacles.add(
                    ObstacleSim(
                        id = nextObjId++,
                        kind = ObstacleKind.TREE_TRUNK,
                        x = t.x,
                        z = t.y,
                        halfW = t.trunkRadius,
                        halfD = t.trunkRadius,
                        height = 3.6f,
                        rotY = t.yawDeg * (PI.toFloat() / 180f)
                    )
                )
            }
        }

        // Collectible Torch on ground near spawn path
        val torchPickX = cellCenterX(spawnCellX + 2)
        val torchPickY = cellCenterY(spawnCellY + 1)
        val torchPickup = TorchPickupSim(x = torchPickX, z = torchPickY, picked = false)

        // Yard Crates ONLY (no barrels on Level 1), never on paths
        val crateCount = rng.nextInt(cfg.yardCrateMin, cfg.yardCrateMax + 1)
        var placedCrates = 0
        for (attempt in 0 until 200) {
            if (placedCrates >= crateCount) break
            val gx = rng.nextInt(3, gridW - 3)
            val gy = rng.nextInt(3, gridH - 3)
            if (cellAt(gx, gy) != CELL_EMPTY || isOnPathBuffer(gx, gy)) continue
            val cx = cellCenterX(gx) + (rng.nextFloat() - 0.5f) * 0.4f
            val cy = cellCenterY(gy) + (rng.nextFloat() - 0.5f) * 0.4f
            if (obstacles.any { it.overlapsCircle(cx, cy, 0.55f) }) continue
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

        // Optional 1-2 yard chests in open clearings
        val yardChestTarget = rng.nextInt(cfg.yardChestMin, cfg.yardChestMax + 1)
        var placedYardChests = 0
        for (attempt in 0 until 120) {
            if (placedYardChests >= yardChestTarget) break
            val gx = rng.nextInt(6, gridW - 6)
            val gy = rng.nextInt(6, gridH - 6)
            if (cellAt(gx, gy) != CELL_EMPTY) continue
            if (hypot((gx - spawnCellX).toFloat(), (gy - spawnCellY).toFloat()) < 10f) continue
            val cx = cellCenterX(gx)
            val cy = cellCenterY(gy)
            if (obstacles.any { it.overlapsCircle(cx, cy, 0.85f) }) continue
            chests.add(ChestSim(nextObjId++, cx, cy, yaw = rng.nextInt(0, 4) * (PI.toFloat() * 0.5f), guaranteedNextLevel = false))
            placedYardChests++
        }

        // 11. Enemies: >= 15 cells from spawn, aggroRadius <= 12 cells (converted to meters)
        val minEnemyDistCells = cfg.enemyMinDistFromSpawnCells.toFloat()
        val enemyAggroMeters = cfg.enemyDefaultAggroRadiusCells * cellSize // 8.5 * 2 = 17m (<= 24m)
        fun isValidEnemyPos(gx: Int, gy: Int): Boolean {
            if (!inBounds(gx, gy)) return false
            val k = cellAt(gx, gy)
            if (k != CELL_EMPTY && k != CELL_PATH) return false
            if (hypot((gx - spawnCellX).toFloat(), (gy - spawnCellY).toFloat()) < minEnemyDistCells) return false
            val wx = cellCenterX(gx); val wy = cellCenterY(gy)
            if (obstacles.any { it.overlapsCircle(wx, wy, 0.65f) }) return false
            return true
        }

        // 1 Armored Guard near the Crypt courtyard
        var guardPlaced = false
        for (r in 2..8) {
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

        // 3-5 Hound Packs (2-3 hounds per pack, cohesive packId)
        val houndPacks = rng.nextInt(cfg.houndPackMin, cfg.houndPackMax + 1)
        var packIdSeq = 1
        var packsCreated = 0
        for (attempt in 0 until 220) {
            if (packsCreated >= houndPacks) break
            val gx = rng.nextInt(4, gridW - 4)
            val gy = rng.nextInt(4, gridH - 4)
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
        for (attempt in 0 until 200) {
            if (gravediggersSpawned >= gravediggerTarget) break
            val gx = rng.nextInt(4, gridW - 4)
            val gy = rng.nextInt(4, gridH - 4)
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

        // 12. Build walkableMask & Tile Array (for A* & boundary lookups) + BFS Guarantee
        val walkableMask = BooleanArray(gridW * gridH)
        val tiles = ByteArray(gridW * gridH)
        for (y in 0 until gridH) {
            for (x in 0 until gridW) {
                val k = cellAt(x, y)
                val walkable = when (k) {
                    CELL_EMPTY, CELL_PATH, CELL_CRYPT_FLOOR, CELL_STOREHOUSE_FLOOR,
                    CELL_CRYPT_GATE, CELL_STOREHOUSE_DOOR, CELL_WOOD_FENCE -> true
                    else -> false
                }
                walkableMask[y * gridW + x] = walkable
                tiles[y * gridW + x] = if (walkable) TILE_FLOOR else TILE_WALL
            }
        }

        // Guarantee reachability from spawn -> crypt & storehouse doors (break obstructing fences if any edge seed clipped)
        fun bfsReachable(): BooleanArray {
            val vis = BooleanArray(gridW * gridH)
            val q = ArrayDeque<Int>(gridW * gridH / 2)
            val startIdx = spawnCellY * gridW + spawnCellX
            vis[startIdx] = true
            q.addLast(startIdx)
            val dirs = intArrayOf(1, 0, -1, 0, 0, 1, 0, -1)
            while (q.isNotEmpty()) {
                val cur = q.removeFirst()
                val cx = cur % gridW
                val cy = cur / gridW
                for (d in 0 until 4) {
                    val nx = cx + dirs[d * 2]
                    val ny = cy + dirs[d * 2 + 1]
                    if (inBounds(nx, ny)) {
                        val nIdx = ny * gridW + nx
                        if (!vis[nIdx] && walkableMask[nIdx]) {
                            vis[nIdx] = true
                            q.addLast(nIdx)
                        }
                    }
                }
            }
            return vis
        }
        val reach = bfsReachable()
        if (!reach[cryptApproachY * gridW + cryptApproachX] || !reach[storeApproachY * gridW + storeApproachX]) {
            // Clear pathCells explicitly so primary arteries never stall on iron fences
            for (pIdx in pathCells) {
                val px = pIdx % gridW; val py = pIdx / gridW
                val k = cellAt(px, py)
                if (k == CELL_IRON_FENCE || k == CELL_WOOD_FENCE || k == CELL_TREE_TRUNK) {
                    setCell(px, py, CELL_PATH)
                    walkableMask[pIdx] = true
                    tiles[pIdx] = TILE_FLOOR
                    val wx = cellCenterX(px); val wy = cellCenterY(py)
                    obstacles.removeAll { hypot(it.x - wx, it.z - wy) < cellSize * 0.6f }
                }
            }
        }

        // Stairs coordinates inside crypt (center of descending staircase)
        val stairCenterX = (cellCenterX(cryptCellX + 1) + cellCenterX(cryptCellX + 2)) * 0.5f
        val stairTopY = cellCenterY(cryptCellY + 2)
        val stairBottomY = cellCenterY(cryptCellY + cryptD - 2) + cellSize * 0.25f

        val cryptData = CryptData(
            cellX = cryptCellX, cellY = cryptCellY, widthCells = cryptW, depthCells = cryptD,
            floorZ = cryptPadZ,
            minX = cryptCellX * cellSize, minY = cryptCellY * cellSize,
            maxX = (cryptCellX + cryptW) * cellSize, maxY = (cryptCellY + cryptD) * cellSize,
            doorX = stairCenterX, doorY = cellCenterY(cryptCellY),
            doorFacingDirY = -1,
            stairTopX = stairCenterX, stairTopY = stairTopY,
            stairBottomX = stairCenterX, stairBottomY = stairBottomY,
            stairWidth = cellSize * 1.9f
        )
        val storehouseData = StorehouseData(
            cellX = storeCellX, cellY = storeCellY, widthCells = storeW, depthCells = storeD,
            floorZ = storePadZ,
            minX = storeCellX * cellSize, minY = storeCellY * cellSize,
            maxX = (storeCellX + storeW) * cellSize, maxY = (storeCellY + storeD) * cellSize,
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
            paths = pathPolylines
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
            torchPickup = torchPickup
        )
    }
}
