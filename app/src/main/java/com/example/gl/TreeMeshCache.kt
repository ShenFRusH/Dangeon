package com.example.gl

import com.example.game.TreeData
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Caches opaque 1-draw-call bare autumn tree & twig-bush GL meshes (~88–92 tris/tree,
 * ~31 tris/bush, zero foliage cards, zero alpha-cutout discard).
 * Uses the existing opaque bark texture directly.
 */
class TreeMeshCache {
    private val treeCache = HashMap<Int, BatchedGlMesh>(12)
    private val bushCache = HashMap<Int, BatchedGlMesh>(3)

    fun getOrBuild(tree: TreeData): BatchedGlMesh {
        val sc = tree.scale.coerceAtLeast(0.1f)
        val baseDLocal = max(tree.trunkRadius * 2.15f, 0.46f) / sc
        val ratioBucket = ((baseDLocal * 12f).roundToInt()).coerceIn(2, 16)
        val key = (tree.species.ordinal shl 8) or ratioBucket
        treeCache[key]?.let { return it }

        val acc = ColorVertexAcc(2048)
        val t = BatchTransform()
        t.identity()
        appendBareTreeGeometry(acc, t, tree.species, ratioBucket / 12f)

        val built = BatchedGlMesh(acc.toArray())
        treeCache[key] = built
        return built
    }

    fun getOrBuildBush(variant: Int): BatchedGlMesh {
        val key = variant.mod(3)
        bushCache[key]?.let { return it }

        val acc = ColorVertexAcc(1024)
        val t = BatchTransform()
        t.identity()
        appendBareBushGeometry(acc, t, scale = 1f, variant = key)

        val built = BatchedGlMesh(acc.toArray())
        bushCache[key] = built
        return built
    }

    fun dispose() {
        for (m in treeCache.values) m.dispose()
        treeCache.clear()
        for (m in bushCache.values) m.dispose()
        bushCache.clear()
    }
}
