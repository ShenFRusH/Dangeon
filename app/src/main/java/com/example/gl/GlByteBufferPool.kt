package com.example.gl

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * Thread-local pool of reusable direct native [ByteBuffer]s used when uploading VBO/IBO data
 * to OpenGL ES 2.0.
 *
 * Eliminates repeated `ByteBuffer.allocateDirect(...)` calls per mesh, preventing native heap
 * fragmentation and avoiding GC/DirectByteBuffer cleaner spikes during level generation and
 * mesh cache warm-up.
 */
object GlByteBufferPool {
    private const val MIN_BYTES = 4096

    private class Buffers {
        var vertexBytes: ByteBuffer = allocate(MIN_BYTES)
        var vertexFloats: FloatBuffer = vertexBytes.asFloatBuffer()
        var indexBytes: ByteBuffer = allocate(MIN_BYTES)
        var indexShorts: ShortBuffer = indexBytes.asShortBuffer()
    }

    private val local = object : ThreadLocal<Buffers>() {
        override fun initialValue(): Buffers = Buffers()
    }

    private fun allocate(bytes: Int): ByteBuffer =
        ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())

    private fun growSize(neededBytes: Int, currentBytes: Int): Int {
        var cap = currentBytes.coerceAtLeast(MIN_BYTES)
        while (cap < neededBytes) {
            cap = if (cap < 1_048_576) cap shl 1 else cap + (cap ushr 1)
        }
        return cap
    }

    /**
     * Copies [data] into the thread-local direct [FloatBuffer] and returns it rewound to 0
     * with limit set to `data.size`. Valid until the next call on the same thread.
     */
    fun borrowFloatBuffer(data: FloatArray, count: Int = data.size): FloatBuffer {
        val b = local.get()!!
        val neededBytes = count * 4
        if (b.vertexBytes.capacity() < neededBytes) {
            b.vertexBytes = allocate(growSize(neededBytes, b.vertexBytes.capacity()))
            b.vertexFloats = b.vertexBytes.asFloatBuffer()
        }
        val fb = b.vertexFloats
        fb.clear()
        fb.put(data, 0, count)
        fb.flip()
        return fb
    }

    /**
     * Copies [data] into the thread-local direct [ShortBuffer] and returns it rewound to 0
     * with limit set to `data.size`. Valid until the next call on the same thread.
     */
    fun borrowShortBuffer(data: ShortArray, count: Int = data.size): ShortBuffer {
        val b = local.get()!!
        val neededBytes = count * 2
        if (b.indexBytes.capacity() < neededBytes) {
            b.indexBytes = allocate(growSize(neededBytes, b.indexBytes.capacity()))
            b.indexShorts = b.indexBytes.asShortBuffer()
        }
        val sb = b.indexShorts
        sb.clear()
        sb.put(data, 0, count)
        sb.flip()
        return sb
    }

    /**
     * Current native bytes reserved on the calling thread (useful for diagnostics/tests).
     */
    fun currentThreadCapacityBytes(): Int {
        val b = local.get()!!
        return b.vertexBytes.capacity() + b.indexBytes.capacity()
    }
}
