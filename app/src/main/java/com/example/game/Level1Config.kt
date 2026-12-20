package com.example.game

/**
 * Pure data & configuration constants for Location 1 «Кладбище» (v1.2.0).
 *
 * Coordinate convention across config, generator, and pure level data:
 * - Ground plane: X (east) / Y (north-south) in meters
 * - Vertical axis: +Z up in meters
 *
 * Note: Any conversion to OpenGL's +Y-up space `(x, y, z) -> (x, z, y)` happens strictly
 * inside the rendering layer (`gl/`).
 */
data class Level1Config(
    val cellSizeMeters: Float = 2.0f,
    val mapMinCells: Int = 44,
    val mapMaxCells: Int = 48,
    val heightAmplitudeMeters: Float = 0.40f,
    val maxSlopeDeg: Float = 25.0f,
    val outerSkirtCells: Int = 6,

    // Landmarks (in grid cells)
    val cryptWidthCells: Int = 4,
    val cryptDepthCells: Int = 6,
    val cryptGateWidthCells: Int = 2,
    val cryptMinDistDiagFraction: Float = 0.75f,
    val cryptGateHp: Float = 70f,

    val storehouseWidthCells: Int = 4,
    val storehouseDepthCells: Int = 4,
    val storehouseMinDistFromCryptCells: Int = 15,
    val storehouseDoorHp: Float = 50f,
    val storehouseChestCount: Int = 2,

    // Blocks
    val graveBlockMinCells: Int = 4,
    val graveBlockMaxCells: Int = 8,
    val graveBlockTargetMin: Int = 5,
    val graveBlockTargetMax: Int = 8,
    val graveVariantCount: Int = 6,
    val woodFenceHp: Float = 15f,

    val treeBlockMinCells: Int = 5,
    val treeBlockMaxCells: Int = 9,
    val treeBlockTargetMin: Int = 4,
    val treeBlockTargetMax: Int = 6,
    val treeTrunkRadiusMeters: Float = 0.50f,

    // Crates & yard chests (no barrels on Level 1)
    val crateHp: Float = 20f,
    val crateBandageChance: Float = 0.25f,
    val yardCrateMin: Int = 12,
    val yardCrateMax: Int = 18,
    val yardChestMin: Int = 1,
    val yardChestMax: Int = 2,

    // Enemies (minimum guarantees + pack structure)
    val houndPackMin: Int = 3,
    val houndPackMax: Int = 5,
    val houndPackSizeMin: Int = 2,
    val houndPackSizeMax: Int = 3,
    val gravediggerMin: Int = 3,
    val gravediggerMax: Int = 5,
    val armoredGuardCount: Int = 1,
    val enemyMinDistFromSpawnCells: Int = 15,
    val enemyMaxAggroRadiusCells: Float = 12f,
    val enemyDefaultAggroRadiusCells: Float = 8.5f,

    // Offhand Torch mechanic
    val torchSwapDurationSec: Float = 0.35f,
    val torchLitLightRadius: Float = 10.8f,
    val torchDimLightRadius: Float = 3.6f,
    val envTorchLightRadius: Float = 8.4f,

    // Fog & dusk atmosphere
    val fogStartTorch: Float = 9.5f,
    val fogEndTorch: Float = 20.5f,
    val fogStartDim: Float = 4.5f,
    val fogEndDim: Float = 13.5f
)

val LEVEL1_CONFIG = Level1Config()
