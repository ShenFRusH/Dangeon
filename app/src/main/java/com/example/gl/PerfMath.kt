package com.example.gl

/** Pure-Kotlin performance math helpers (testable on JVM without GL/Android). */
object PerfMath {
    fun computeP95FromSorted(sorted: FloatArray, count: Int): Float {
        if (count <= 0) return 0f
        val idx = ((count - 1) * 95 / 100).coerceIn(0, count - 1)
        return sorted[idx]
    }

    fun shouldRebuildShadowMap(
        dirty: Boolean,
        heroX: Float,
        heroZ: Float,
        lastShadowX: Float,
        lastShadowZ: Float,
        thresholdMeters: Float
    ): Boolean {
        if (dirty) return true
        val dx = heroX - lastShadowX
        val dz = heroZ - lastShadowZ
        return dx * dx + dz * dz > thresholdMeters * thresholdMeters
    }
}
