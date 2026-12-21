package com.example.gl

import com.example.game.TreeData
import com.example.game.TreeSpecies
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Step B2: Caches 1-draw-call merged GL meshes for oak & spruce trees (trunk + roots + foliage cards)
 * using horizontal POT bark/foliage texture atlases (`oakTreeAtlasTex`, `spruceTreeAtlasTex`).
 */
class TreeMeshCache {
    private val cache = HashMap<Int, BatchedGlMesh>(12)

    fun getOrBuild(tree: TreeData): BatchedGlMesh {
        val sc = tree.scale.coerceAtLeast(0.1f)
        val baseDLocal = max(tree.trunkRadius * 2.15f, 0.46f) / sc
        val ratioBucket = ((baseDLocal * 12f).roundToInt()).coerceIn(2, 16)
        val key = (tree.species.ordinal shl 8) or ratioBucket
        cache[key]?.let { return it }

        val acc = ColorVertexAcc(4096)
        val t = BatchTransform()
        t.identity()
        val uBark0 = TextureAtlas.atlasU0(0, 2)
        val uBark1 = TextureAtlas.atlasU1(0, 2)
        val uFol0 = TextureAtlas.atlasU0(1, 2)
        val uFol1 = TextureAtlas.atlasU1(1, 2)

        val trunkH = if (tree.species == TreeSpecies.OAK) 3.55f else 4.55f
        val baseD = ratioBucket / 12f
        val cylSegs = 12

        // 4 flared root buttresses
        for (ri in 0..3) {
            val ang = ri * 90f + 18f
            val rad = ang * (PI.toFloat() / 180f)
            t.push()
            t.rotateY(ang)
            t.translate(baseD * 0.36f, 0.24f, 0f)
            t.rotateZ(32f)
            t.scale(baseD * 0.40f, 0.88f, baseD * 0.40f)
            acc.addCylinder(t, cylSegs, 0.64f, 0.56f, 0.48f, uBark0, uBark1)
            t.pop()

            t.push()
            t.rotateY(ang)
            t.translate(baseD * 0.58f + cos(rad) * 0.02f, 0.08f, 0f)
            t.rotateZ(68f)
            t.scale(baseD * 0.24f, 0.56f, baseD * 0.24f)
            acc.addCylinder(t, cylSegs, 0.58f, 0.51f, 0.44f, uBark0, uBark1)
            t.pop()
        }

        if (tree.species == TreeSpecies.OAK) {
            t.push()
            t.translate(0f, trunkH * 0.28f - 0.10f, 0f)
            t.rotateZ(3f)
            t.scale(baseD * 0.96f, trunkH * 0.60f, baseD * 0.96f)
            acc.addCylinder(t, cylSegs, 0.74f, 0.66f, 0.56f, uBark0, uBark1)
            t.pop()

            t.push()
            t.translate(-0.06f, trunkH * 0.62f, 0.02f)
            t.rotateZ(-4f)
            t.scale(baseD * 0.68f, trunkH * 0.42f, baseD * 0.68f)
            acc.addCylinder(t, cylSegs, 0.72f, 0.64f, 0.54f, uBark0, uBark1)
            t.pop()

            for (bi in OAK_BOUGH_ANGLES.indices) {
                val bAng = OAK_BOUGH_ANGLES[bi]
                val bPitch = if (bi % 2 == 0) 36f else 44f
                val bLen = 1.35f + (bi % 2) * 0.25f
                t.push()
                t.rotateY(bAng)
                t.translate(0.42f, trunkH * 0.72f + (bi % 2) * 0.18f, 0f)
                t.rotateZ(-bPitch)
                t.scale(baseD * 0.34f, bLen, baseD * 0.34f)
                acc.addCylinder(t, 10, 0.68f, 0.60f, 0.50f, uBark0, uBark1)
                t.pop()
            }

            val baseY = trunkH * 0.70f
            val crownW = 3.35f
            val crownH = 2.75f
            for (i in 0..3) {
                val ang = i * 45f
                val sr = OAK_SHADE_R[i]; val sg = OAK_SHADE_G[i]; val sb = OAK_SHADE_B[i]
                t.push()
                t.translate(0f, baseY - 0.12f, 0f)
                t.rotateY(ang)
                t.rotateX(if (i % 2 == 0) 14f else -14f)
                t.scale(crownW, crownH, 1f)
                acc.addVerticalQuad(t, sr, sg, sb, uFol0, uFol1)
                t.pop()
            }
            for (ci in 0..2) {
                val ox = OAK_CLUSTER_X[ci]; val oy = OAK_CLUSTER_Y[ci]; val oz = OAK_CLUSTER_Z[ci]
                val cScale = if (ci == 2) 0.76f else 0.70f
                val si = (ci + 1) % 4
                val sr = OAK_SHADE_R[si]; val sg = OAK_SHADE_G[si]; val sb = OAK_SHADE_B[si]
                for (ai in 0..1) {
                    val a = OAK_CLUSTER_ANGLES[ai]
                    t.push()
                    t.translate(ox, baseY + oy, oz)
                    t.rotateY(a + ci * 33f)
                    t.rotateX(20f)
                    t.scale(crownW * cScale, crownH * cScale, 1f)
                    acc.addVerticalQuad(t, sr, sg, sb, uFol0, uFol1)
                    t.pop()
                }
            }
        } else {
            t.push()
            t.translate(0f, trunkH * 0.30f - 0.10f, 0f)
            t.scale(baseD * 0.88f, trunkH * 0.64f, baseD * 0.88f)
            acc.addCylinder(t, cylSegs, 0.68f, 0.60f, 0.52f, uBark0, uBark1)
            t.pop()

            t.push()
            t.translate(0f, trunkH * 0.74f, 0f)
            t.scale(baseD * 0.42f, trunkH * 0.44f, baseD * 0.42f)
            acc.addCylinder(t, 10, 0.64f, 0.56f, 0.48f, uBark0, uBark1)
            t.pop()

            val tiers = 5
            for (i in 0 until tiers) {
                val frac = i.toFloat() / (tiers - 1)
                val tierW = 3.10f - frac * 1.65f
                val tierH = 2.15f - frac * 0.55f
                val tierY = 1.28f + i * 0.82f
                val tint = 0.82f + frac * 0.14f
                for (ai in SPRUCE_TIER_ANGLES.indices) {
                    val a = SPRUCE_TIER_ANGLES[ai]
                    t.push()
                    t.translate(0f, tierY, 0f)
                    t.rotateY(a + i * 21f)
                    t.rotateX(-12f - frac * 6f)
                    t.scale(tierW, tierH, 1f)
                    acc.addVerticalQuad(t, tint * 0.90f, tint * 0.98f, tint * 0.88f, uFol0, uFol1)
                    t.pop()
                }
            }
        }

        val built = BatchedGlMesh(acc.toArray())
        cache[key] = built
        return built
    }

    fun dispose() {
        for (m in cache.values) m.dispose()
        cache.clear()
    }

    companion object {
        private val OAK_BOUGH_ANGLES = floatArrayOf(12f, 108f, 198f, 286f)
        private val OAK_SHADE_R = floatArrayOf(0.94f, 0.86f, 0.98f, 0.82f)
        private val OAK_SHADE_G = floatArrayOf(0.76f, 0.68f, 0.84f, 0.64f)
        private val OAK_SHADE_B = floatArrayOf(0.58f, 0.50f, 0.64f, 0.48f)
        private val OAK_CLUSTER_X = floatArrayOf(0.45f, -0.48f, 0.06f)
        private val OAK_CLUSTER_Y = floatArrayOf(0.62f, 0.52f, 0.92f)
        private val OAK_CLUSTER_Z = floatArrayOf(0.30f, -0.26f, -0.05f)
        private val OAK_CLUSTER_ANGLES = floatArrayOf(15f, 105f)
        private val SPRUCE_TIER_ANGLES = floatArrayOf(0f, 45f, 90f, 135f)
    }
}
