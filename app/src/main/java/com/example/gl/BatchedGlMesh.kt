package com.example.gl

import android.opengl.GLES20

/**
 * Pure-Kotlin result of deduplicating an interleaved float vertex array into a compact
 * vertex buffer + 16-bit index buffer (`GL_UNSIGNED_SHORT`, safe for core OpenGL ES 2.0).
 *
 * When unique vertex count exceeds 65,535, [indices] is null so callers fall back cleanly
 * to `glDrawArrays` without requiring the `OES_element_index_uint` extension.
 */
class IndexedMeshData(
    val vertices: FloatArray,
    val indices: ShortArray?,
    val vertexCount: Int,
    val indexCount: Int
)

private const val BATCHED_FLOATS_PER_VERT = 11
private const val BATCHED_STRIDE_BYTES = BATCHED_FLOATS_PER_VERT * 4 // 44 bytes
private const val MAX_USHORT_VERTICES = 65_535

private class BatchedVertexKey(
    private val data: FloatArray,
    private val offset: Int
) {
    private val h: Int = computeHash(data, offset)

    override fun hashCode(): Int = h

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BatchedVertexKey) return false
        val a = data
        val b = other.data
        val oa = offset
        val ob = other.offset
        for (i in 0 until BATCHED_FLOATS_PER_VERT) {
            if (java.lang.Float.floatToRawIntBits(a[oa + i]) != java.lang.Float.floatToRawIntBits(b[ob + i])) {
                return false
            }
        }
        return true
    }

    companion object {
        private fun computeHash(data: FloatArray, offset: Int): Int {
            var res = 17
            for (i in 0 until BATCHED_FLOATS_PER_VERT) {
                res = 31 * res + java.lang.Float.floatToRawIntBits(data[offset + i])
            }
            return res
        }
    }
}

/**
 * Deduplicates interleaved 11-float vertices into an indexed buffer for `glDrawElements`.
 * Runs strictly once during static mesh creation (never per frame).
 */
fun buildIndexedBatchedMesh(data: FloatArray): IndexedMeshData {
    val rawVertCount = data.size / BATCHED_FLOATS_PER_VERT
    if (rawVertCount <= 0) {
        return IndexedMeshData(FloatArray(0), ShortArray(0), 0, 0)
    }

    val map = HashMap<BatchedVertexKey, Int>(rawVertCount)
    val indices = ShortArray(rawVertCount)
    var uniqueVerts = FloatArray(rawVertCount * BATCHED_FLOATS_PER_VERT)
    var uniqueCount = 0

    for (vi in 0 until rawVertCount) {
        val srcOff = vi * BATCHED_FLOATS_PER_VERT
        val key = BatchedVertexKey(data, srcOff)
        val existing = map[key]
        if (existing != null) {
            indices[vi] = existing.toShort()
        } else {
            if (uniqueCount >= MAX_USHORT_VERTICES) {
                // Exceeds 16-bit ES 2.0 index capacity — fall back cleanly to non-indexed upload.
                return IndexedMeshData(data, null, rawVertCount, 0)
            }
            val newIdx = uniqueCount++
            map[key] = newIdx
            indices[vi] = newIdx.toShort()
            System.arraycopy(data, srcOff, uniqueVerts, newIdx * BATCHED_FLOATS_PER_VERT, BATCHED_FLOATS_PER_VERT)
        }
    }

    val trimmed = if (uniqueCount == rawVertCount) {
        uniqueVerts
    } else {
        uniqueVerts.copyOf(uniqueCount * BATCHED_FLOATS_PER_VERT)
    }
    // Only keep an IBO when deduplication saves vertices or is safe; even equal counts work cleanly.
    return if (uniqueCount < rawVertCount) {
        IndexedMeshData(trimmed, indices, uniqueCount, rawVertCount)
    } else {
        IndexedMeshData(data, null, rawVertCount, 0)
    }
}

/**
 * Interleaved batched vertex buffer: pos(3), normal(3), uv(2), color(3) = 11 floats = 44 bytes.
 * Uses a 16-bit `GL_ELEMENT_ARRAY_BUFFER` (`glDrawElements`) whenever deduplication reduces
 * vertex count within ES 2.0 limits, and uploads via [GlByteBufferPool] to prevent native
 * ByteBuffer fragmentation.
 */
class BatchedGlMesh(data: FloatArray) {
    val vertexCount: Int
    val indexCount: Int
    val vboId: Int
    val iboId: Int
    val isIndexed: Boolean

    init {
        val packed = buildIndexedBatchedMesh(data)
        vertexCount = packed.vertexCount
        indexCount = packed.indexCount
        val idxData = packed.indices

        val ids = IntArray(if (idxData != null) 2 else 1)
        GLES20.glGenBuffers(ids.size, ids, 0)
        vboId = ids[0]
        iboId = if (idxData != null) ids[1] else 0
        isIndexed = idxData != null && iboId != 0 && indexCount > 0

        if (vertexCount > 0) {
            val vb = GlByteBufferPool.borrowFloatBuffer(packed.vertices)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, packed.vertices.size * 4, vb, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }
        if (isIndexed && idxData != null) {
            val ib = GlByteBufferPool.borrowShortBuffer(idxData)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboId)
            GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, idxData.size * 2, ib, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        }
    }

    fun drawLit(prog: LitProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, BATCHED_STRIDE_BYTES, 0)
        GLES20.glEnableVertexAttribArray(prog.aNormal)
        GLES20.glVertexAttribPointer(prog.aNormal, 3, GLES20.GL_FLOAT, false, BATCHED_STRIDE_BYTES, 12)
        GLES20.glEnableVertexAttribArray(prog.aUv)
        GLES20.glVertexAttribPointer(prog.aUv, 2, GLES20.GL_FLOAT, false, BATCHED_STRIDE_BYTES, 24)
        if (prog.aColor >= 0) {
            GLES20.glEnableVertexAttribArray(prog.aColor)
            GLES20.glVertexAttribPointer(prog.aColor, 3, GLES20.GL_FLOAT, false, BATCHED_STRIDE_BYTES, 32)
        }
        if (isIndexed) {
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboId)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        } else {
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        }
    }

    fun drawShadow(prog: ShadowProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, BATCHED_STRIDE_BYTES, 0)
        if (isIndexed) {
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboId)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        } else {
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        }
    }

    fun dispose() {
        if (iboId != 0) {
            GLES20.glDeleteBuffers(2, intArrayOf(vboId, iboId), 0)
        } else if (vboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
        }
    }
}
