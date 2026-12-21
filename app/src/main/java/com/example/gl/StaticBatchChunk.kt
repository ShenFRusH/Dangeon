package com.example.gl

import com.example.game.CutawayController
import com.example.game.DungeonFloor
import com.example.game.Level1Data
import com.example.game.NaturePropKind
import com.example.game.ObstacleKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class StaticBatchDraw(
    val mesh: BatchedGlMesh,
    val texId: Int,
    val spec: Float,
    val isCuttable: Boolean,
    val isFence: Boolean,
    val alphaCutoff: Float,
    val isTree: Boolean = false
) {
    fun dispose() {
        mesh.dispose()
    }
}

class StaticBatchChunk(
    val centerX: Float,
    val centerZ: Float,
    val boundingRadius: Float,
    val draws: List<StaticBatchDraw>
) {
    fun dispose() {
        for (d in draws) d.dispose()
    }
}

/**
 * Pure-Kotlin predicate deciding which Level 1 obstacles can be statically batched into
 * immutable world-space chunks.
 *
 * CRITICAL: Destructible objects (`WOOD_FENCE`, `STOREHOUSE_DOOR`, `CRYPT_GATE`) and crates/chests
 * MUST return `false` so their HP, hitShake, hitFlash, break animation, debris, and dynamic
 * neighbor `fenceMask` updates keep working identically.
 */
fun isStaticBatchableObstacle(kind: ObstacleKind): Boolean = when (kind) {
    ObstacleKind.GRAVE_STONE,
    ObstacleKind.IRON_FENCE,
    ObstacleKind.BRICK_PILLAR,
    ObstacleKind.ENTRANCE_IRON_GATE,
    ObstacleKind.BOULDER,
    ObstacleKind.STUMP,
    ObstacleKind.FALLEN_LOG -> true

    ObstacleKind.WOOD_FENCE,
    ObstacleKind.STOREHOUSE_DOOR,
    ObstacleKind.CRYPT_GATE,
    ObstacleKind.RUBBLE,
    ObstacleKind.WALL_SEGMENT,
    ObstacleKind.TREE_TRUNK -> false
}

private data class BatchBucketKey(
    val texId: Int,
    val specTenths: Int,
    val isCuttable: Boolean,
    val isFence: Boolean,
    val alphaCutHundredths: Int,
    val isTree: Boolean
)

internal fun buildStaticBatchChunks(
    l1: Level1Data,
    floor: DungeonFloor,
    textures: TextureAtlas,
    grid: Level1SpatialGrid
): List<StaticBatchChunk> {
    val chunks = ArrayList<StaticBatchChunk>(grid.chunkCount)
    val t = BatchTransform()

    for (cy in 0 until grid.chunkRows) {
        for (cx in 0 until grid.chunkCols) {
            val cIdx = cy * grid.chunkCols + cx
            val buckets = LinkedHashMap<BatchBucketKey, ColorVertexAcc>()

            fun accFor(
                texId: Int,
                spec: Float,
                isCuttable: Boolean,
                isFence: Boolean,
                alphaCutoff: Float = 0f,
                isTree: Boolean = false
            ): ColorVertexAcc {
                val key = BatchBucketKey(
                    texId = texId,
                    specTenths = (spec * 10f).roundToInt(),
                    isCuttable = isCuttable,
                    isFence = isFence,
                    alphaCutHundredths = (alphaCutoff * 100f).roundToInt(),
                    isTree = isTree
                )
                return buckets.getOrPut(key) { ColorVertexAcc(1024) }
            }

            val oIndices = grid.obstacleChunks[cIdx]
            for (oi in oIndices) {
                val o = floor.obstacles[oi]
                if (!isStaticBatchableObstacle(o.kind)) continue
                val groundY = l1.terrainZ(o.x, o.z)
                val yawDeg = o.rotY * (180f / PI.toFloat())
                val w = o.halfW * 2f
                val d = o.halfD * 2f
                val h = o.height

                when (o.kind) {
                    ObstacleKind.GRAVE_STONE -> {
                        val idx = o.variant.mod(textures.graveTextures.size)
                        val acc = accFor(textures.graveTextures[idx], 0.12f, isCuttable = false, isFence = false)
                        acc.addRawObj(textures.graveRawData[idx], o.x, groundY - 0.03f, o.z, o.rotY, 0.90f, 0.88f, 0.84f)
                    }
                    ObstacleKind.IRON_FENCE -> {
                        val cuttable = CutawayController.isCuttableObstacle(o)
                        val acc = accFor(textures.ironFenceAtlasTex, 0.56f, isCuttable = cuttable, isFence = true)
                        t.identity()
                        t.translate(o.x, groundY, o.z)
                        if (yawDeg != 0f) t.rotateY(yawDeg)
                        appendIronFenceGeometry(
                            acc = acc,
                            t = t,
                            o = o,
                            uRust0 = TextureAtlas.atlasU0(0, 2), uRust1 = TextureAtlas.atlasU1(0, 2),
                            uFence0 = TextureAtlas.atlasU0(1, 2), uFence1 = TextureAtlas.atlasU1(1, 2),
                            cylSegments = 10
                        )
                    }
                    ObstacleKind.BRICK_PILLAR -> {
                        val accBrick = accFor(textures.brickPillar, 0.08f, isCuttable = true, isFence = false)
                        t.identity()
                        t.translate(o.x, groundY, o.z)
                        if (yawDeg != 0f) t.rotateY(yawDeg)
                        t.push(); t.translate(0f, h * 0.5f - 0.2f, 0f); t.scale(w, h + 0.4f, d)
                        accBrick.addBox(t, 0.86f, 0.82f, 0.78f); t.pop()

                        val accCap = accFor(textures.mossyStone, 0.10f, isCuttable = true, isFence = false)
                        t.push(); t.translate(0f, h + 0.06f, 0f); t.scale(w * 1.16f, 0.16f, d * 1.16f)
                        accCap.addBox(t, 0.80f, 0.78f, 0.74f); t.pop()
                    }
                    ObstacleKind.ENTRANCE_IRON_GATE -> {
                        val horiz = w >= d
                        val len = if (horiz) w else d
                        val pH = h + 0.65f
                        val accBrick = accFor(textures.brickPillar, 0.10f, isCuttable = true, isFence = false)
                        val accFence = accFor(textures.ironFence, 0.58f, isCuttable = true, isFence = false)
                        val accRust = accFor(textures.rustedIron, 0.62f, isCuttable = true, isFence = false)
                        t.identity()
                        t.translate(o.x, groundY, o.z)
                        if (yawDeg != 0f) t.rotateY(yawDeg)
                        if (horiz) {
                            t.push(); t.translate(-len * 0.48f, pH * 0.5f, 0f); t.scale(0.54f, pH, 0.54f); accBrick.addBox(t, 0.88f, 0.84f, 0.80f); t.pop()
                            t.push(); t.translate(len * 0.48f, pH * 0.5f, 0f); t.scale(0.54f, pH, 0.54f); accBrick.addBox(t, 0.88f, 0.84f, 0.80f); t.pop()
                            t.push(); t.translate(0f, h * 0.25f, 0f); t.scale(len * 0.92f, 0.08f, 0.08f); accFence.addBox(t, 0.70f, 0.68f, 0.66f); t.pop()
                            t.push(); t.translate(0f, h * 0.88f, 0f); t.scale(len * 0.92f, 0.10f, 0.10f); accFence.addBox(t, 0.70f, 0.68f, 0.66f); t.pop()
                            t.push(); t.translate(0f, h * 1.12f, 0f); t.scale(len * 0.72f, 0.12f, 0.10f); accRust.addBox(t, 0.68f, 0.64f, 0.62f); t.pop()
                            for (i in 0..8) {
                                val bx = -len * 0.40f + (len * 0.80f) * i / 8f
                                t.push(); t.translate(bx, h * 0.52f, 0f); t.scale(0.055f, h * 1.06f, 0.055f); accRust.addBox(t, 0.66f, 0.64f, 0.62f); t.pop()
                            }
                        } else {
                            t.push(); t.translate(0f, pH * 0.5f, -len * 0.48f); t.scale(0.54f, pH, 0.54f); accBrick.addBox(t, 0.88f, 0.84f, 0.80f); t.pop()
                            t.push(); t.translate(0f, pH * 0.5f, len * 0.48f); t.scale(0.54f, pH, 0.54f); accBrick.addBox(t, 0.88f, 0.84f, 0.80f); t.pop()
                            t.push(); t.translate(0f, h * 0.25f, 0f); t.scale(0.08f, 0.08f, len * 0.92f); accFence.addBox(t, 0.70f, 0.68f, 0.66f); t.pop()
                            t.push(); t.translate(0f, h * 0.88f, 0f); t.scale(0.10f, 0.10f, len * 0.92f); accFence.addBox(t, 0.70f, 0.68f, 0.66f); t.pop()
                            t.push(); t.translate(0f, h * 1.12f, 0f); t.scale(0.10f, 0.12f, len * 0.72f); accRust.addBox(t, 0.68f, 0.64f, 0.62f); t.pop()
                            for (i in 0..8) {
                                val bz = -len * 0.40f + (len * 0.80f) * i / 8f
                                t.push(); t.translate(0f, h * 0.52f, bz); t.scale(0.055f, h * 1.06f, 0.055f); accRust.addBox(t, 0.66f, 0.64f, 0.62f); t.pop()
                            }
                        }
                    }
                    ObstacleKind.BOULDER -> {
                        val accMoss = accFor(textures.mossyStone, 0.08f, isCuttable = false, isFence = false)
                        val accWall = accFor(textures.stoneWall, 0.06f, isCuttable = false, isFence = false)
                        t.identity()
                        t.translate(o.x, groundY, o.z)
                        if (yawDeg != 0f) t.rotateY(yawDeg)
                        t.push(); t.translate(0f, h * 0.38f, 0f); t.rotateY(8f); t.rotateX(6f); t.rotateZ(-5f); t.scale(w * 0.92f, h * 0.85f, d * 0.88f)
                        accMoss.addBox(t, 0.76f, 0.75f, 0.72f); t.pop()
                        t.push(); t.translate(-w * 0.22f, h * 0.26f, d * 0.18f); t.rotateY(-24f); t.rotateX(-8f); t.rotateZ(11f); t.scale(w * 0.52f, h * 0.58f, d * 0.54f)
                        accMoss.addBox(t, 0.68f, 0.69f, 0.65f); t.pop()
                        t.push(); t.translate(w * 0.24f, h * 0.22f, -d * 0.16f); t.rotateY(34f); t.rotateX(9f); t.rotateZ(-9f); t.scale(w * 0.48f, h * 0.50f, d * 0.48f)
                        accWall.addBox(t, 0.64f, 0.63f, 0.60f); t.pop()
                    }
                    ObstacleKind.STUMP -> {
                        val accBark = accFor(textures.oakBark, 0.04f, isCuttable = false, isFence = false)
                        val accWood = accFor(textures.weatheredWood, 0.05f, isCuttable = false, isFence = false)
                        t.identity()
                        t.translate(o.x, groundY, o.z)
                        if (yawDeg != 0f) t.rotateY(yawDeg)
                        t.push(); t.translate(0f, h * 0.45f, 0f); t.scale(w * 0.92f, h, d * 0.92f)
                        accBark.addCylinder(t, 12, 0.74f, 0.64f, 0.54f); t.pop()
                        t.push(); t.translate(0f, h * 0.94f, 0f); t.scale(w * 0.84f, 0.04f, d * 0.84f)
                        accWood.addCylinder(t, 12, 0.90f, 0.76f, 0.56f); t.pop()
                        for (ri in 0..3) {
                            val ang = ri * 90f + 22f
                            val rad = ang * (PI.toFloat() / 180f)
                            t.push()
                            t.translate(cos(rad) * w * 0.40f, h * 0.14f, sin(rad) * d * 0.40f)
                            t.rotateY(-ang); t.rotateZ(34f)
                            t.scale(w * 0.34f, h * 0.38f, w * 0.24f)
                            accBark.addCylinder(t, 8, 0.68f, 0.59f, 0.49f)
                            t.pop()
                        }
                    }
                    ObstacleKind.FALLEN_LOG -> {
                        val accBark = accFor(textures.oakBark, 0.04f, isCuttable = false, isFence = false)
                        val accWood = accFor(textures.weatheredWood, 0.04f, isCuttable = false, isFence = false)
                        t.identity()
                        t.translate(o.x, groundY, o.z)
                        if (yawDeg != 0f) t.rotateY(yawDeg)
                        t.push(); t.translate(0f, h * 0.44f, 0f); t.rotateZ(90f); t.scale(d * 1.02f, w * 0.96f, d * 1.02f)
                        accBark.addCylinder(t, 12, 0.70f, 0.60f, 0.49f); t.pop()
                        t.push(); t.translate(-w * 0.48f, h * 0.44f, 0f); t.rotateZ(90f); t.scale(d * 0.92f, 0.05f, d * 0.92f)
                        accWood.addCylinder(t, 12, 0.86f, 0.72f, 0.52f); t.pop()
                        t.push(); t.translate(w * 0.48f, h * 0.44f, 0f); t.rotateZ(90f); t.scale(d * 0.82f, 0.05f, d * 0.82f)
                        accWood.addCylinder(t, 12, 0.82f, 0.68f, 0.49f); t.pop()
                        t.push(); t.translate(w * 0.14f, h * 0.82f, d * 0.22f); t.rotateX(38f); t.rotateZ(-22f); t.scale(d * 0.42f, d * 1.15f, d * 0.42f)
                        accBark.addCylinder(t, 8, 0.68f, 0.58f, 0.47f); t.pop()
                    }
                    else -> Unit
                }
            }

            // Free-standing standing torch poles (indestructible, never cutaway)
            val bIndices = grid.brazierChunks[cIdx]
            for (bi in bIndices) {
                val b = floor.braziers[bi]
                if (!b.isFreeStanding) continue
                val groundY = l1.terrainZ(b.x, b.z)
                val fh = (b.mountY - groundY).coerceIn(1.3f, 2.2f)
                val accPole = accFor(textures.torchTex, 0.14f, isCuttable = false, isFence = false)
                val accIron = accFor(textures.rustedIron, 0.50f, isCuttable = false, isFence = false)
                val accHead = accFor(textures.iron, 0.25f, isCuttable = false, isFence = false)
                t.identity()
                t.translate(b.x, groundY, b.z)
                t.push(); t.translate(0f, fh * 0.5f, 0f); t.scale(0.075f, fh, 0.075f); accPole.addCylinder(t, 10, 0.72f, 0.58f, 0.46f); t.pop()
                t.push(); t.translate(0f, 0.14f, 0f); t.scale(0.18f, 0.28f, 0.18f); accIron.addCylinder(t, 10, 0.52f, 0.50f, 0.48f); t.pop()
                t.push(); t.translate(0f, fh + 0.02f, 0f); t.scale(0.19f, 0.10f, 0.19f); accIron.addCylinder(t, 10, 0.56f, 0.52f, 0.48f); t.pop()
                if (b.lit) {
                    t.push(); t.translate(0f, fh + 0.10f, 0f); t.scale(0.14f, 0.11f, 0.14f); accHead.addCylinder(t, 10, 0.95f, 0.38f, 0.10f); t.pop()
                }
            }

            // Bare autumn trees (opaque bark, cuttable, zero discard)
            val tIndices = grid.treeChunks[cIdx]
            for (ti in tIndices) {
                val tree = l1.trees[ti]
                val accTree = accFor(textures.oakBark, 0.04f, isCuttable = true, isFence = false, alphaCutoff = 0f, isTree = true)
                val sc = tree.scale.coerceAtLeast(0.1f)
                val baseDLocal = kotlin.math.max(tree.trunkRadius * 2.15f, 0.46f) / sc
                t.identity()
                t.translate(tree.x, tree.z, tree.y)
                if (tree.yawDeg != 0f) t.rotateY(tree.yawDeg)
                t.scale(sc, sc, sc)
                appendBareTreeGeometry(accTree, t, tree.species, baseDLocal)
            }

            // Bare twig bushes (indestructible, non-cuttable, opaque bark, zero discard)
            val npIndices = grid.naturePropChunks[cIdx]
            for (ni in npIndices) {
                val np = l1.natureProps[ni]
                if (np.kind != NaturePropKind.DRY_BUSH) continue
                val accBush = accFor(textures.oakBark, 0.04f, isCuttable = false, isFence = false, alphaCutoff = 0f, isTree = false)
                t.identity()
                t.translate(np.x, np.z, np.y)
                if (np.yawDeg != 0f) t.rotateY(np.yawDeg)
                appendBareBushGeometry(accBush, t, np.scale, np.variant)
            }

            val draws = ArrayList<StaticBatchDraw>(buckets.size)
            for ((key, acc) in buckets) {
                if (acc.floatCount == 0) continue
                draws.add(
                    StaticBatchDraw(
                        mesh = BatchedGlMesh(acc.toArray()),
                        texId = key.texId,
                        spec = key.specTenths / 10f,
                        isCuttable = key.isCuttable,
                        isFence = key.isFence,
                        alphaCutoff = key.alphaCutHundredths / 100f,
                        isTree = key.isTree
                    )
                )
            }
            chunks.add(
                StaticBatchChunk(
                    centerX = grid.chunkCenterX(cx),
                    centerZ = grid.chunkCenterZ(cy),
                    boundingRadius = grid.chunkBoundingRadius,
                    draws = draws
                )
            )
        }
    }
    return chunks
}
