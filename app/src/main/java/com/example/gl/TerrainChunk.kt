package com.example.gl

/** Single cullable terrain chunk mesh with bounding sphere in world XZ coordinates. */
class TerrainChunk(
    val mesh: TerrainGlMesh,
    val centerX: Float,
    val centerZ: Float,
    val boundingRadius: Float,
    val triCount: Int
) {
    fun dispose() {
        mesh.dispose()
    }
}
