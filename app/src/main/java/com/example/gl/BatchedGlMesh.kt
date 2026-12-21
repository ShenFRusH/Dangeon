package com.example.gl

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Interleaved batched vertex buffer: pos(3), normal(3), uv(2), color(3) = 11 floats = 44 bytes.
 * Used for merged fences, merged trees, and static world chunk batches on OpenGL ES 2.0.
 */
class BatchedGlMesh(data: FloatArray) {
    val vertexCount: Int = data.size / 11
    val vboId: Int

    init {
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        vboId = ids[0]
        if (vertexCount > 0) {
            val buf = ByteBuffer.allocateDirect(data.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(data)
            buf.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, buf, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }
    }

    fun drawLit(prog: LitProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, 44, 0)
        GLES20.glEnableVertexAttribArray(prog.aNormal)
        GLES20.glVertexAttribPointer(prog.aNormal, 3, GLES20.GL_FLOAT, false, 44, 12)
        GLES20.glEnableVertexAttribArray(prog.aUv)
        GLES20.glVertexAttribPointer(prog.aUv, 2, GLES20.GL_FLOAT, false, 44, 24)
        if (prog.aColor >= 0) {
            GLES20.glEnableVertexAttribArray(prog.aColor)
            GLES20.glVertexAttribPointer(prog.aColor, 3, GLES20.GL_FLOAT, false, 44, 32)
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun drawShadow(prog: ShadowProgram) {
        if (vertexCount == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(prog.aPos)
        GLES20.glVertexAttribPointer(prog.aPos, 3, GLES20.GL_FLOAT, false, 44, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun dispose() {
        if (vboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
        }
    }
}
