package com.example.game

/**
 * Pure data & configuration constants for Location 1 «Кладбище» (Release 1.2.2).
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

    // 16x16 Sector Grid (map dimensions always multiples of 16)
    val sectorSizeCells: Int = 16,
    val sectorRoadRingCells: Int = 1,
    val sectorWidthMin: Int = 4, // 64 cells
    val sectorWidthMax: Int = 8, // 128 cells
    val sectorHeightMin: Int = 5, // 80 cells
    val sectorHeightMax: Int = 8, // 128 cells
    val sectorPGraves: Float = 0.50f,
    val sectorPTrees: Float = 0.35f,
    val sectorPEmpty: Float = 0.15f,
    val nearSpawnGraveDistCells: Float = 25.0f,

    val mapMinCells: Int = 64,
    val mapMaxCells: Int = 128,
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

    // Blocks (inside 14x14 sector interior)
    val graveBlockShortMinCells: Int = 6,
    val graveBlockShortMaxCells: Int = 8,
    val graveBlockLongMinCells: Int = 8,
    val graveBlockLongMaxCells: Int = 14,
    val graveFillProb: Float = 0.70f,
    val graveVariantCount: Int = 6,
    val graveMaxColliderWidthCells: Float = 0.6f,
    val graveMaxColliderLengthCells: Float = 1.6f,
    val woodFenceHp: Float = 15f,
    // Exact rendered fence dimensions (half-thickness/half-size in meters, v1.2.2)
    val ironFenceRailHalfThickness: Float = 0.035f, // 0.07m visual rail
    val woodFenceRailHalfThickness: Float = 0.040f, // 0.08m visual rail
    val ironFencePostHalf: Float = 0.060f,          // 0.12m visual post
    val woodFencePostHalf: Float = 0.075f,          // 0.15m visual post
    val cornerTorchPostHalf: Float = 0.100f,        // 0.20m visual corner post
    val fenceStripHalfThickness: Float = 0.035f,
    val standingTorchRadius: Float = 0.090f,        // 0.18m visual base collar

    // Exact rendered crate & chest half-dimensions (meters, v1.2.2)
    val crateHalfSize: Float = 0.290f,              // 0.58m x 0.58m visual crate
    val chestHalfWidth: Float = 0.460f,             // 0.92m visual chest width
    val chestHalfDepth: Float = 0.310f,             // 0.62m visual chest depth

    // Enemy A* navigation grid resolution (4 subdivisions = 0.25 cell = 0.50m)
    val navGridSubdivisions: Int = 4,

    val treeBlockPlotsMin: Int = 3, // 3*2 = 6 cells
    val treeBlockPlotsMax: Int = 7, // 7*2 = 14 cells
    val treeFillProb: Float = 0.60f,
    val treeTrunkRadiusMeters: Float = 0.30f,

    // Crates & yard chests (no barrels on Level 1)
    val crateHp: Float = 20f,
    val crateBandageChance: Float = 0.25f,
    val yardCrateMin: Int = 16,
    val yardCrateMax: Int = 26,
    val yardChestMin: Int = 2,
    val yardChestMax: Int = 4,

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

    // Offhand Torch mechanic (light from any map torch)
    val torchPickupRadiusCells: Float = 1.5f,
    val torchSwapDurationSec: Float = 0.35f,
    val torchLitLightRadiusCells: Float = 8.0f,
    val torchDimLightRadiusCells: Float = 1.8f,
    val envTorchLightRadiusCells: Float = 6.0f,
    val maxDynamicLights: Int = 8,
    val lightFadeDurationSec: Float = 0.30f,

    // Ground fog & terrain micro-detail (v1.2.1)
    val fogGroundHeight: Float = 0.40f,
    val fogGroundDensity: Float = 0.42f,
    val groundDetail: Boolean = true,

    // Moonlight & clear dusk exposure (v1.2.1 — ~50% brighter than 1.2.0)
    val moonIntensity: Float = 0.68f,
    val ambientIntensity: Float = 0.24f,
    val exposure: Float = 1.18f,
    val minBrightnessFloor: Float = 0.045f,

    // Distance fog (silhouettes clearly readable at 15 cells = 30 m without torch)
    val distFogDensity: Float = 1.0f,
    val fogStartTorch: Float = 26.0f,
    val fogEndTorch: Float = 48.0f,
    val fogStartDim: Float = 21.0f,
    val fogEndDim: Float = 40.0f,

    // Building & occluder smooth transparency (v1.2.1)
    val occluderFadeDurationSec: Float = 0.30f,
    val roofFadeRadiusCells: Float = 2.0f,
    val wallRayMarginCells: Float = 1.0f,
    val occluderFallbackAlpha: Float = 0.20f,

    // Melee Auto-Aim (v1.2.1)
    val autoAimExtraRangeCells: Float = 1.0f,
    val autoAimConeHalfDeg: Float = 45.0f,
    val autoAimTurnSec: Float = 0.10f
) {
    // Compatibility convenience accessors in meters
    val torchLitLightRadius: Float get() = torchLitLightRadiusCells * cellSizeMeters
    val torchDimLightRadius: Float get() = torchDimLightRadiusCells * cellSizeMeters
    val envTorchLightRadius: Float get() = envTorchLightRadiusCells * cellSizeMeters
    val torchPickupRadiusMeters: Float get() = torchPickupRadiusCells * cellSizeMeters
}

/** Mutable thread-safe runtime debug sliders & visual toggles for Location 1 (v1.2.1). */
data class Level1RuntimeDebugState(
    val moonIntensity: Float = LEVEL1_CONFIG.moonIntensity,
    val ambientIntensity: Float = LEVEL1_CONFIG.ambientIntensity,
    val exposure: Float = LEVEL1_CONFIG.exposure,
    val fogGroundDensity: Float = LEVEL1_CONFIG.fogGroundDensity,
    val distFogDensity: Float = LEVEL1_CONFIG.distFogDensity,
    val playerTorchRadiusCells: Float = LEVEL1_CONFIG.torchLitLightRadiusCells,
    val envTorchRadiusCells: Float = LEVEL1_CONFIG.envTorchLightRadiusCells,
    val maxDynamicLights: Int = LEVEL1_CONFIG.maxDynamicLights,
    val groundDetail: Boolean = LEVEL1_CONFIG.groundDetail,
    val showCollisions: Boolean = false,
    val showSectorGrid: Boolean = false,
    val showAutoAimRadius: Boolean = false
) {
    fun toConfigKotlinSnippet(): String = buildString {
        appendLine("moonIntensity = ${"%.2f".format(moonIntensity)}f,")
        appendLine("ambientIntensity = ${"%.2f".format(ambientIntensity)}f,")
        appendLine("exposure = ${"%.2f".format(exposure)}f,")
        appendLine("fogGroundHeight = ${"%.2f".format(LEVEL1_CONFIG.fogGroundHeight)}f,")
        appendLine("fogGroundDensity = ${"%.2f".format(fogGroundDensity)}f,")
        appendLine("distFogDensity = ${"%.2f".format(distFogDensity)}f,")
        appendLine("torchLitLightRadiusCells = ${"%.1f".format(playerTorchRadiusCells)}f,")
        appendLine("envTorchLightRadiusCells = ${"%.1f".format(envTorchRadiusCells)}f,")
        appendLine("maxDynamicLights = $maxDynamicLights,")
        append("groundDetail = $groundDetail")
    }
}

val LEVEL1_CONFIG = Level1Config()
