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
    val cellSizeMeters: Float = 1.0f,

    // 14x14 Sector Grid (6x6) on fixed 98x104 Map (2-cell L/R/T margins, 2-cell gaps, 8-cell damper)
    val sectorSizeCells: Int = SECTOR_SIZE_CELLS,
    val sectorRoadRingCells: Int = 0,
    val sectorPGraves: Float = 0.60f,
    val sectorPTrees: Float = 0.30f,
    val sectorPEmpty: Float = 0.10f,
    val spawnDamperZoneCells: Int = SPAWN_DAMPER_ZONE_CELLS,

    val heightAmplitudeMeters: Float = 0.40f,
    val maxSlopeDeg: Float = 25.0f,
    val outerSkirtCells: Int = 12,

    // Landmarks (in grid cells)
    val cryptWidthCells: Int = 4,
    val cryptDepthCells: Int = 6,
    val cryptGateWidthCells: Int = 2,
    val cryptGateHp: Float = 70f,

    val storehouseWidthCells: Int = 4,
    val storehouseDepthCells: Int = 4,
    val storehouseDoorHp: Float = 50f,
    val storehouseChestCount: Int = 2,

    // Blocks (14x14 single or 30x14 / 14x30 merged sectors including 2-cell gap)
    val graveBlockShortMinCells: Int = 14,
    val graveBlockShortMaxCells: Int = 14,
    val graveBlockLongMinCells: Int = 14,
    val graveBlockLongMaxCells: Int = 30,
    val gravePlotShortCells: Int = 2,
    val gravePlotLongCells: Int = 3,
    val graveFillProb: Float = 0.70f,
    val graveVariantCount: Int = 6,
    val graveMaxColliderWidthCells: Float = 0.6f,
    val graveMaxColliderLengthCells: Float = 1.6f,
    val woodFenceHp: Float = 15f,
    // Uniform fence height for all block fence cells including corners (v1.2.3)
    val fenceHeight: Float = 1.15f,
    val fenceTorchMountOffset: Float = 1.58f,
    val fenceTorchStandSize: Float = 0.06f,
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

    val treeBlockPlotsMin: Int = 7, // 7*2 = 14 cells (full 14x14 sector)
    val treeBlockPlotsMax: Int = 7,
    val treeFillProb: Float = 0.28f,
    val treeSectorBushProb: Float = 0.50f,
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
    val torchLitLightRadiusCells: Float = 5.0f,
    val torchDimLightRadiusCells: Float = 1.8f,
    val envTorchLightRadiusCells: Float = 5.0f,
    val maxDynamicLights: Int = 2,
    val lightFadeDurationSec: Float = 0.30f,

    // Ground fog & terrain micro-detail
    val fogGroundHeight: Float = 1.20f,
    val fogGroundDensity: Float = 1.57f,
    val heroClearRadiusCells: Float = 3.30f,
    val groundMistStrength: Float = 0.07f,
    val fogDriftSpeed: Float = 0.26f,
    val fogColorR: Float = 0.55f,
    val fogColorG: Float = 0.62f,
    val fogColorB: Float = 0.72f,
    val objectFogFactor: Float = OBJECT_FOG_FACTOR,
    val groundDetail: Boolean = true,

    // Moonlight & clear dusk exposure (v1.2.1 — ~50% brighter than 1.2.0)
    val moonIntensity: Float = 0.68f,
    val ambientIntensity: Float = 0.24f,
    val exposure: Float = 1.18f,
    val minBrightnessFloor: Float = 0.045f,

    // Distance fog (silhouettes clearly readable at 15 cells = 30 m without torch)
    val distFogDensity: Float = 2.20f,
    val fogStartTorch: Float = 26.0f,
    val fogEndTorch: Float = 48.0f,
    val fogStartDim: Float = 21.0f,
    val fogEndDim: Float = 40.0f,

    // Line-of-sight cutaway & roof hide parameters (v1.2.9)
    val cutRadiusInnerM: Float = CUT_RADIUS_INNER_M,
    val cutRadiusOuterM: Float = CUT_RADIUS_OUTER_M,
    val cutRadiusInsideInnerM: Float = CUT_RADIUS_INSIDE_INNER_M,
    val cutRadiusInsideOuterM: Float = CUT_RADIUS_INSIDE_OUTER_M,
    val cutFloorBandM: Float = CUT_FLOOR_BAND_M,
    val cutBehindMarginM: Float = CUT_BEHIND_MARGIN_M,
    val roofFadeSec: Float = ROOF_FADE_SEC,

    // Melee Auto-Aim (v1.2.1)
    val autoAimExtraRangeCells: Float = 1.0f,
    val autoAimConeHalfDeg: Float = 45.0f,
    val autoAimTurnSec: Float = 0.10f,

    // Culling, Shadow & Chunking Budgets (v1.2.7)
    val torchCullRadiusMeters: Float = 56.0f,
    val treeCullRadiusMeters: Float = 34.0f,
    val obstacleCullRadiusMeters: Float = 34.0f,
    val propCullRadiusMeters: Float = 30.0f,
    val chestCullRadiusMeters: Float = 30.0f,
    val enemyCullRadiusMeters: Float = 38.0f,
    val shadowRadiusMeters: Float = 8.0f,
    val shadowRebuildMoveThresholdMeters: Float = 0.25f,
    val terrainChunkSizeCells: Int = 16,
    val spatialChunkSizeCells: Int = 14
) {
    // Compatibility convenience accessors in meters
    val torchLitLightRadius: Float get() = torchLitLightRadiusCells * cellSizeMeters
    val torchDimLightRadius: Float get() = torchDimLightRadiusCells * cellSizeMeters
    val envTorchLightRadius: Float get() = envTorchLightRadiusCells * cellSizeMeters
    val torchPickupRadiusMeters: Float get() = torchPickupRadiusCells * cellSizeMeters

    companion object {
        const val MAP_WIDTH_CELLS = 98
        const val MAP_HEIGHT_CELLS = 104
        const val SECTOR_COLS = 6
        const val SECTOR_ROWS = 6
        const val SECTOR_SIZE_CELLS = 14
        const val SECTOR_GAP_CELLS = 2
        const val PERIMETER_MARGIN_CELLS = 2
        const val SPAWN_DAMPER_ZONE_CELLS = 8
        const val CUT_RADIUS_INNER_M = 1.2f
        const val CUT_RADIUS_OUTER_M = 2.4f
        const val CUT_RADIUS_INSIDE_INNER_M = 2.0f
        const val CUT_RADIUS_INSIDE_OUTER_M = 3.2f
        const val CUT_FLOOR_BAND_M = 1.0f
        const val CUT_BEHIND_MARGIN_M = 0.3f
        const val ROOF_FADE_SEC = 0.25f
        const val OBJECT_FOG_FACTOR = 0.35f

        // Simulation, AI, A*, and HUD pacing constants (v1.2.10)
        const val SIM_HZ = 60
        const val MAX_SIM_STEPS_PER_FRAME = 3
        const val AI_UPDATE_INTERVAL_STEPS = 4
        const val MAX_PATH_CALCS_PER_STEP = 2
        const val HUD_EMIT_INTERVAL_MS = 67L
    }
}

/** CPU-side tileable noise drift helpers keeping shader UVs in [0, 1) without time precision loss. */
object FogDriftMath {
    const val LAYER1_UV_SCALE = 0.12f * 0.22f
    const val LAYER2_UV_SCALE = 0.27f * 0.22f
    const val LAYER1_DRIFT_X = 0.038 * 0.22
    const val LAYER1_DRIFT_Z = -0.025 * 0.22
    const val LAYER2_DRIFT_X = -0.022 * 0.22
    const val LAYER2_DRIFT_Z = -0.019 * 0.22

    fun wrapMod1(value: Double): Double {
        val r = value % 1.0
        return if (r < 0.0) r + 1.0 else r
    }
}

/** Mutable thread-safe runtime debug sliders & visual/perf toggles for Location 1 (v1.2.7). */
data class Level1RuntimeDebugState(
    val moonIntensity: Float = LEVEL1_CONFIG.moonIntensity,
    val ambientIntensity: Float = LEVEL1_CONFIG.ambientIntensity,
    val exposure: Float = LEVEL1_CONFIG.exposure,
    val fogGroundEnabled: Boolean = true,
    val fogGroundHeight: Float = LEVEL1_CONFIG.fogGroundHeight,
    val fogGroundDensity: Float = LEVEL1_CONFIG.fogGroundDensity,
    val heroClearRadiusCells: Float = LEVEL1_CONFIG.heroClearRadiusCells,
    val groundMistStrength: Float = LEVEL1_CONFIG.groundMistStrength,
    val fogDriftSpeed: Float = LEVEL1_CONFIG.fogDriftSpeed,
    val distFogDensity: Float = LEVEL1_CONFIG.distFogDensity,
    val playerTorchRadiusCells: Float = LEVEL1_CONFIG.torchLitLightRadiusCells,
    val envTorchRadiusCells: Float = LEVEL1_CONFIG.envTorchLightRadiusCells,
    val maxDynamicLights: Int = LEVEL1_CONFIG.maxDynamicLights,
    val groundDetail: Boolean = LEVEL1_CONFIG.groundDetail,
    val showCollisions: Boolean = false,
    val showSectorGrid: Boolean = false,
    val showAutoAimRadius: Boolean = false,
    val showCutDebug: Boolean = false,

    // LOS Cutaway & Roof Fade sliders (v1.2.9)
    val cutRadiusInnerM: Float = LEVEL1_CONFIG.cutRadiusInnerM,
    val cutRadiusOuterM: Float = LEVEL1_CONFIG.cutRadiusOuterM,
    val cutRadiusInsideInnerM: Float = LEVEL1_CONFIG.cutRadiusInsideInnerM,
    val cutRadiusInsideOuterM: Float = LEVEL1_CONFIG.cutRadiusInsideOuterM,
    val cutFloorBandM: Float = LEVEL1_CONFIG.cutFloorBandM,
    val cutBehindMarginM: Float = LEVEL1_CONFIG.cutBehindMarginM,
    val roofFadeSec: Float = LEVEL1_CONFIG.roofFadeSec,

    // Profiling Debug-HUD (OFF by default) & Scene A/B Toggles
    val perfDebugHudEnabled: Boolean = false,
    val perfShadowsEnabled: Boolean = true,
    val perfNormalMapsEnabled: Boolean = true,
    val perfFencesEnabled: Boolean = true,
    val perfTreesEnabled: Boolean = true,
    val perfEnemiesEnabled: Boolean = true,

    // Optimization Feature Flags (Steps B & C, all ON by default)
    val perfMergedFence: Boolean = true,
    val perfMergedTrees: Boolean = true,
    val perfChunkCulling: Boolean = true,
    val perfTerrainChunks: Boolean = true,
    val perfFogOptimized: Boolean = true,
    val perfShadowOpt: Boolean = true,
    val perfLightShaderOpt: Boolean = true,
    val perfStaticBatching: Boolean = true,

    // Decoupled Sim, AI, A*, HUD, Frame Pacing & Eco Flags (v1.2.10, all ON by default)
    val perfFixedTimestep: Boolean = true,
    val perfStaggeredAi: Boolean = true,
    val perfAllocFreeAstar: Boolean = true,
    val perfHudThrottle: Boolean = true,
    val perfChoreographerPacing: Boolean = true,
    val perfSurfaceFrameRate: Boolean = true,
    val perfEcoRenderScale: Boolean = true,
    val perfEcoShadowSkip: Boolean = true,
    val perfEcoFogSingleLayer: Boolean = true,
    val perfAdpf: Boolean = true,
    val perfFogLight: Boolean = true
) {
    fun effectiveGroundFogDensity(): Float = if (fogGroundEnabled) fogGroundDensity else 0f

    fun toConfigKotlinSnippet(): String = buildString {
        appendLine("moonIntensity = ${"%.2f".format(moonIntensity)}f,")
        appendLine("ambientIntensity = ${"%.2f".format(ambientIntensity)}f,")
        appendLine("exposure = ${"%.2f".format(exposure)}f,")
        appendLine("fogGroundHeight = ${"%.2f".format(fogGroundHeight)}f,")
        appendLine("fogGroundDensity = ${"%.2f".format(fogGroundDensity)}f,")
        appendLine("heroClearRadiusCells = ${"%.2f".format(heroClearRadiusCells)}f,")
        appendLine("groundMistStrength = ${"%.2f".format(groundMistStrength)}f,")
        appendLine("fogDriftSpeed = ${"%.2f".format(fogDriftSpeed)}f,")
        appendLine("distFogDensity = ${"%.2f".format(distFogDensity)}f,")
        appendLine("torchLitLightRadiusCells = ${"%.1f".format(playerTorchRadiusCells)}f,")
        appendLine("envTorchLightRadiusCells = ${"%.1f".format(envTorchRadiusCells)}f,")
        appendLine("maxDynamicLights = $maxDynamicLights,")
        appendLine("groundDetail = $groundDetail,")
        appendLine("cutRadiusInnerM = ${"%.2f".format(cutRadiusInnerM)}f,")
        appendLine("cutRadiusOuterM = ${"%.2f".format(cutRadiusOuterM)}f,")
        appendLine("cutRadiusInsideInnerM = ${"%.2f".format(cutRadiusInsideInnerM)}f,")
        appendLine("cutRadiusInsideOuterM = ${"%.2f".format(cutRadiusInsideOuterM)}f,")
        appendLine("cutFloorBandM = ${"%.2f".format(cutFloorBandM)}f,")
        appendLine("cutBehindMarginM = ${"%.2f".format(cutBehindMarginM)}f,")
        append("roofFadeSec = ${"%.2f".format(roofFadeSec)}f")
    }
}

val LEVEL1_CONFIG = Level1Config()
