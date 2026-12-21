package com.example.gl

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import android.view.Surface
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.game.BrazierLight
import com.example.game.CutawayController
import com.example.game.DungeonSimulation
import com.example.game.EffectiveQualityProfile
import com.example.game.EnemyAiState
import com.example.game.EnemySim
import com.example.game.FenceMode
import com.example.game.FixedTimestepAccumulator
import com.example.game.FogDriftMath
import com.example.game.LEVEL1_CONFIG
import com.example.game.Level1Config
import com.example.game.Level1RuntimeDebugState
import com.example.game.LootKind
import com.example.game.NaturePropData
import com.example.game.NaturePropKind
import com.example.game.ObstacleKind
import com.example.game.ObstacleSim
import com.example.game.ParticleKind
import com.example.game.ParticleSim
import com.example.game.PropKind
import com.example.game.PropSim
import com.example.game.QualityMode
import com.example.game.SectorKind
import com.example.game.ThermalQualityController
import com.example.game.TreeData
import com.example.game.TreeSpecies
import com.example.model.EnemyKind
import com.example.model.HudSnapshot
import com.example.model.ItemRarity
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import com.example.model.WeaponKind
import kotlin.math.tan
import kotlin.random.Random

/** Lock-free bridge passing the inventory showcase stage rectangle & drag yaw into the GL thread. */
class HeroPreviewController {
    @Volatile var active: Boolean = false
    @Volatile var yawDeg: Float = DEFAULT_YAW_DEG
    @Volatile var centerNormX: Float = 0.56f
    @Volatile var centerNormY: Float = 0.34f
    @Volatile var widthNorm: Float = 0.38f
    @Volatile var heightNorm: Float = 0.42f

    fun updateStageRect(left: Float, top: Float, right: Float, bottom: Float) {
        val w = (right - left).coerceIn(0.14f, 1.0f)
        val h = (bottom - top).coerceIn(0.18f, 1.0f)
        centerNormX = ((left + right) * 0.5f).coerceIn(0.10f, 0.90f)
        centerNormY = ((top + bottom) * 0.5f).coerceIn(0.10f, 0.90f)
        widthNorm = w
        heightNorm = h
    }

    fun resetYaw() {
        yawDeg = DEFAULT_YAW_DEG
    }

    companion object {
        const val DEFAULT_YAW_DEG = 16f
    }
}

class IsometricGLRenderer(
    private val context: Context,
    private val simulation: DungeonSimulation,
    private val onHudSnapshot: (HudSnapshot) -> Unit,
    @Volatile var greyboxMode: Boolean = false,
    private val heroPreview: HeroPreviewController = HeroPreviewController(),
    @Volatile var debugLevel1Enabled: Boolean = false,
    @Volatile var level1DebugState: Level1RuntimeDebugState = Level1RuntimeDebugState(),
    @Volatile var qualityMode: QualityMode = QualityMode.MAX,
    private val soakTestLogger: SoakTestLogger = SoakTestLogger()
) : GLSurfaceView.Renderer {

    private lateinit var lit: LitProgram
    private lateinit var unlit: UnlitProgram
    private lateinit var terrainProgram: TerrainProgram
    private lateinit var groundFogProgram: GroundFogProgram
    private lateinit var shadowMap: ShadowMap
    private lateinit var textures: TextureAtlas

    private lateinit var cube: GlMesh
    private lateinit var cylinder: GlMesh
    private lateinit var groundQuad: GlMesh
    private lateinit var verticalQuad: GlMesh
    private lateinit var slashArc: GlMesh
    private lateinit var fullRing: GlMesh
    private lateinit var coneFill105: GlMesh
    private lateinit var coneRim105: GlMesh
    private lateinit var coneFill115: GlMesh
    private lateinit var coneRim115: GlMesh
    private lateinit var coneFill138: GlMesh
    private lateinit var coneRim138: GlMesh
    private lateinit var heroMeshes: HeroMeshSet
    private lateinit var heroTextures: HeroTextures
    private lateinit var heroRenderer: HeroRenderer
    private lateinit var enemyMeshes: EnemyMeshSet
    private lateinit var enemyRenderer: EnemyRenderer
    private lateinit var envRenderer: EnvironmentPropRenderer
    private lateinit var weaponTrailRenderer: WeaponTrailRenderer
    private val heroAnimator = HeroAnimator()

    private var dungeonMeshes: GreyboxMeshSet? = null
    private var cemeteryMeshes: CemeteryMeshSet? = null
    private var builtGenerationId: Long = -1L

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private var activeVp: FloatArray = vpMatrix
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val tmpVecIn = FloatArray(4)
    private val tmpVecOut = FloatArray(4)

    private val lightPos = FloatArray(24)
    private val lightCol = FloatArray(24)
    private val lightRad = FloatArray(8)
    private val envSlotTorchIdx = IntArray(7) { -1 }
    private val envSlotWeight = FloatArray(7)
    private val desiredTorchIdx = IntArray(7)
    private val desiredTorchDist = FloatArray(7)

    private val cutawayController = CutawayController()
    private val perfProfiler = PerfProfiler()
    private val deviceTelemetry = DeviceTelemetry(context)
    private val thermalController = ThermalQualityController()
    private val adpfHelper = AdpfHintHelper(context)
    private val fixedAccumulator = FixedTimestepAccumulator()
    @Volatile var effectiveProfile: EffectiveQualityProfile = EffectiveQualityProfile.MAX
        private set
    @Volatile var currentTargetFps: Int = 60
        private set
    @Volatile var currentRenderScale: Float = 1.0f
        private set
    private var frameCounter: Int = 0
    private var lastChoreoTimestampNs: Long = 0L
    private val projOutXY = FloatArray(2)
    private val chunkBoundsScratch = IntArray(4)
    private val fogOffsetsScratch = FloatArray(3)
    private val fogWeightsScratch = FloatArray(3)
    private var fogDrift1X = 0.0
    private var fogDrift1Z = 0.0
    private var fogDrift2X = 0.0
    private var fogDrift2Z = 0.0

    private var lastShadowHeroX = Float.NaN
    private var lastShadowHeroZ = Float.NaN
    private var lastShadowFlagsHash = 0
    private var shadowDirty = true

    private var viewWidth = 1
    private var viewHeight = 1
    private var lastAppliedFov = -1f
    private var lastAppliedAspect = -1f
    private var camX = 0f
    private var camY = 0f
    private var camZ = 0f
    private var camInitialized = false
    private var torchLightBlend = 0f
    private var lastFrameDrawCalls = 0
    private var lastFrameMs = 0L
    private var nextFrameDeadlineNs = 0L
    private var lastHudEmitMs = 0L
    private var fpsFrameCount = 0
    private var fpsWindowStartMs = 0L
    private var currentFps = 60

    private val previewPose = HeroPose()
    private val previewOrtho = FloatArray(16)
    private var previewTime = 0f
    private var wasHeroPreview = false

    fun onHostPaused() {
        adpfHelper.close()
        fixedAccumulator.reset()
        lastChoreoTimestampNs = 0L
    }

    fun recordWaitNs(waitNs: Long) {
        if (waitNs >= 0L) {
            val ms = waitNs / 1_000_000f
            perfProfiler.waitMs = perfProfiler.waitMs * 0.85f + ms * 0.15f
        }
    }

    fun notifyRenderScheduled(nowNs: Long) {
        if (lastChoreoTimestampNs > 0L) {
            recordWaitNs((nowNs - lastChoreoTimestampNs).coerceAtLeast(0L))
        }
        lastChoreoTimestampNs = nowNs
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glClearColor(0.035f, 0.027f, 0.027f, 1f)

        GlTextureHelper.refreshAnisotropy()
        lit = LitProgram()
        unlit = UnlitProgram()
        terrainProgram = TerrainProgram()
        groundFogProgram = GroundFogProgram()
        shadowMap = ShadowMap(ShadowMap.DEFAULT_SIZE)
        textures = TextureAtlas(context, lit)

        cube = MeshBuilder.buildUnitCube()
        cylinder = MeshBuilder.buildCylinder(20)
        groundQuad = MeshBuilder.buildGroundQuad()
        verticalQuad = MeshBuilder.buildVerticalQuad()
        slashArc = MeshBuilder.buildSlashArc(16, 0.42f, 1.0f, 130f)
        fullRing = MeshBuilder.buildSlashArc(28, 0.72f, 1.0f, 360f)
        coneFill105 = MeshBuilder.buildSectorFan(16, 105f)
        coneRim105 = MeshBuilder.buildSectorOutline(16, 105f, 0.06f)
        coneFill115 = MeshBuilder.buildSectorFan(16, 115f)
        coneRim115 = MeshBuilder.buildSectorOutline(16, 115f, 0.06f)
        coneFill138 = MeshBuilder.buildSectorFan(20, 138f)
        coneRim138 = MeshBuilder.buildSectorOutline(20, 138f, 0.055f)
        heroMeshes = HeroMeshSet.build()
        heroTextures = HeroTextures(lit)
        heroRenderer = HeroRenderer(heroMeshes, heroTextures)
        envRenderer = EnvironmentPropRenderer(cube, cylinder, groundQuad, verticalQuad, textures, heroTextures)
        enemyMeshes = EnemyMeshSet.build()
        enemyRenderer = EnemyRenderer(heroMeshes, enemyMeshes, heroTextures)
        weaponTrailRenderer = WeaponTrailRenderer()

        builtGenerationId = -1L
        dungeonMeshes = null
        cemeteryMeshes = null
        camInitialized = false
        torchLightBlend = 0f
        resetLightAndOcclusionState()
        lastFrameMs = SystemClock.uptimeMillis()
        nextFrameDeadlineNs = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        lastAppliedFov = -1f
    }

    override fun onDrawFrame(gl: GL10?) {
        val frameStartNs = System.nanoTime()
        val now = SystemClock.uptimeMillis()
        val dbgFlags = level1DebugState

        // Sync simulation PERF_* flags each frame (volatile reads)
        simulation.perfStaggeredAi = dbgFlags.perfStaggeredAi
        simulation.perfAllocFreeAstar = dbgFlags.perfAllocFreeAstar
        simulation.perfHudThrottle = dbgFlags.perfHudThrottle

        // Sample thermal / power-save / heap / GC/min telemetry every 1 s
        deviceTelemetry.sampleIfDue(now)
        val effProfile = thermalController.resolve(
            requestedMode = qualityMode,
            thermalStatusCode = deviceTelemetry.thermalStatusCode,
            isPowerSaveMode = deviceTelemetry.isPowerSaveMode,
            nowMs = now,
            gcPerMin = deviceTelemetry.gcPerMin
        )
        effectiveProfile = effProfile
        currentTargetFps = effProfile.targetFps
        currentRenderScale = if (dbgFlags.perfEcoRenderScale) effProfile.renderScale else 1.0f
        val targetFrameNs = 1_000_000_000L / effProfile.targetFps.coerceAtLeast(1)

        if (!dbgFlags.perfChoreographerPacing) {
            if (nextFrameDeadlineNs == 0L || frameStartNs > nextFrameDeadlineNs + targetFrameNs) {
                nextFrameDeadlineNs = frameStartNs + targetFrameNs
            } else {
                nextFrameDeadlineNs += targetFrameNs
            }
        }

        val dt = ((now - lastFrameMs).coerceIn(1L, 40L)) / 1000f
        val rawFrameSec = if (lastFrameMs == 0L) fixedAccumulator.fixedDt else ((now - lastFrameMs).coerceIn(1L, 120L)) / 1000f
        lastFrameMs = now
        fpsFrameCount++
        if (fpsWindowStartMs == 0L) fpsWindowStartMs = now
        val fpsElapsed = now - fpsWindowStartMs
        if (fpsElapsed >= 400L) {
            currentFps = ((fpsFrameCount * 1000L) / fpsElapsed).toInt().coerceIn(0, 240)
            fpsFrameCount = 0
            fpsWindowStartMs = now
        }

        // Simulation step(s): fixed timestep (60 Hz, max 3/frame, drop excess) or legacy variable dt
        val simStartNs = System.nanoTime()
        val simSteps = if (dbgFlags.perfFixedTimestep) {
            val steps = fixedAccumulator.consumeSteps(rawFrameSec)
            for (si in 0 until steps) {
                simulation.step(fixedAccumulator.fixedDt)
            }
            steps
        } else {
            fixedAccumulator.reset()
            simulation.step(dt)
            1
        }
        val simElapsedMs = (System.nanoTime() - simStartNs) / 1_000_000f
        perfProfiler.simMs = perfProfiler.simMs * 0.85f + simElapsedMs * 0.15f
        perfProfiler.simSteps = simSteps
        perfProfiler.simHz = if (dbgFlags.perfFixedTimestep) Level1Config.SIM_HZ else 0
        perfProfiler.targetFps = effProfile.targetFps
        perfProfiler.activeQualityMode = effProfile.activeMode.storageKey
        perfProfiler.thermalStatusCode = deviceTelemetry.thermalStatusCode
        perfProfiler.thermalStatusLabel = deviceTelemetry.thermalStatusLabel
        perfProfiler.usedMemMb = deviceTelemetry.usedMemMb
        perfProfiler.gcPerMin = deviceTelemetry.gcPerMin
        perfProfiler.soakActive = soakTestLogger.active
        perfProfiler.soakElapsedSec = soakTestLogger.elapsedSec

        val hudIntervalMs = if (dbgFlags.perfHudThrottle) Level1Config.HUD_EMIT_INTERVAL_MS else 38L
        var pendingSnapshot: HudSnapshot? = null

        synchronized(simulation.lock) {
            if (heroPreview.active) {
                renderHeroPreviewFrame(dt)
                wasHeroPreview = true
                lastAppliedFov = -1f
                if (now - lastHudEmitMs >= 120L) {
                    lastHudEmitMs = now
                    pendingSnapshot = simulation.buildHudSnapshot(
                        fps = currentFps,
                        includePerfMetrics = false,
                        projectOutXY = projOutXY,
                        projectInto = { _, _, _, _ -> false }
                    )
                }
                return@synchronized
            } else if (wasHeroPreview) {
                wasHeroPreview = false
                lastAppliedFov = -1f
                GLES20.glViewport(0, 0, viewWidth, viewHeight)
            }

            val floor = simulation.floor
            val hero = simulation.hero
            val biome = floor.biome
            val time = simulation.elapsedTime
            val l1 = floor.level1
            val vramMiB = textures.estimatedVramBytes / (1024f * 1024f)

            if (builtGenerationId != floor.generationId) {
                dungeonMeshes?.dispose()
                cemeteryMeshes?.dispose()
                if (l1 != null) {
                    dungeonMeshes = null
                    cemeteryMeshes = MeshBuilder.buildCemeteryMeshes(l1, floor, textures)
                } else {
                    cemeteryMeshes = null
                    dungeonMeshes = MeshBuilder.buildGreyboxArena(floor)
                }
                builtGenerationId = floor.generationId
                camX = hero.x
                camZ = hero.z
                camY = floor.terrainHeightAtSim(hero.x, hero.z)
                camInitialized = true
                shadowDirty = true
                lastShadowHeroX = Float.NaN
                lastShadowHeroZ = Float.NaN
                resetLightAndOcclusionState()
            }

            val dbg = level1DebugState
            val isLevel1 = l1 != null
            if (!greyboxMode) {
                perfProfiler.beginFrame(now)
                perfProfiler.beginStage(PerfProfiler.STAGE_PREP)
            }
            if (isLevel1 && dbg.perfFogLight && dbg.fogGroundEnabled) {
                val driftStep = dt.toDouble() * dbg.fogDriftSpeed.toDouble()
                fogDrift1X = FogDriftMath.wrapMod1(fogDrift1X + driftStep * FogDriftMath.LAYER1_DRIFT_X)
                fogDrift1Z = FogDriftMath.wrapMod1(fogDrift1Z + driftStep * FogDriftMath.LAYER1_DRIFT_Z)
                fogDrift2X = FogDriftMath.wrapMod1(fogDrift2X + driftStep * FogDriftMath.LAYER2_DRIFT_X)
                fogDrift2Z = FogDriftMath.wrapMod1(fogDrift2Z + driftStep * FogDriftMath.LAYER2_DRIFT_Z)
            }

            val heroGroundY = floor.terrainHeightAtSim(hero.x, hero.z)
            val torchTarget = if (hero.torchActive) 1f else 0f
            val torchFadeSec = if (isLevel1) LEVEL1_CONFIG.lightFadeDurationSec else LEVEL1_CONFIG.torchSwapDurationSec
            val torchRate = 1f / torchFadeSec.coerceAtLeast(0.05f)
            if (torchLightBlend < torchTarget) {
                torchLightBlend = (torchLightBlend + dt * torchRate).coerceAtMost(torchTarget)
            } else if (torchLightBlend > torchTarget) {
                torchLightBlend = (torchLightBlend - dt * torchRate).coerceAtLeast(torchTarget)
            }

            val cfg = simulation.tuning
            val aspect = viewWidth.toFloat() / viewHeight.toFloat()
            val fov = if (aspect < 0.9f) cfg.cameraFovPortrait else cfg.cameraFovLandscape
            if (fov != lastAppliedFov || aspect != lastAppliedAspect) {
                Matrix.perspectiveM(projMatrix, 0, fov, aspect, 1.0f, 120f)
                lastAppliedFov = fov
                lastAppliedAspect = aspect
            }

            if (!camInitialized) {
                camX = hero.x
                camZ = hero.z
                camY = heroGroundY
                camInitialized = true
            } else {
                val smooth = (1f - kotlin.math.exp(-cfg.cameraSmoothRate * dt))
                camX += (hero.x - camX) * smooth
                camZ += (hero.z - camZ) * smooth
                camY += (heroGroundY - camY) * smooth
            }

            val shake = if (greyboxMode) 0f else simulation.shakeIntensity * cfg.cameraShakeFactor
            val shakeX = if (shake > 0.01f) (Random.nextFloat() * 2f - 1f) * shake * 0.4f else 0f
            val shakeY = if (shake > 0.01f) (Random.nextFloat() * 2f - 1f) * shake * 0.3f else 0f

            val baseZoom = if (aspect < 0.85f) 1.20f else 1.0f
            val zoom = baseZoom * cfg.cameraZoomFactor
            val camEyeX = camX + cfg.cameraDistOffset * zoom + shakeX
            val camEyeY = camY + cfg.cameraHeight * zoom + shakeY
            val camEyeZ = camZ + cfg.cameraDistOffset * zoom

            val lookX = camX + shakeX * 0.5f
            Matrix.setLookAtM(
                viewMatrix, 0,
                camEyeX, camEyeY, camEyeZ,
                lookX, camY + 0.55f, camZ,
                0f, 1f, 0f
            )
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
            activeVp = vpMatrix

            if (l1 != null && !greyboxMode) {
                cutawayController.update(
                    l1 = l1,
                    camEyeX = camEyeX,
                    camEyeY = camEyeY,
                    camEyeZ = camEyeZ,
                    heroX = hero.x,
                    heroZ = hero.z,
                    dt = dt,
                    rInnerOutside = dbg.cutRadiusInnerM,
                    rOuterOutside = dbg.cutRadiusOuterM,
                    rInnerInside = dbg.cutRadiusInsideInnerM,
                    rOuterInside = dbg.cutRadiusInsideOuterM,
                    roofFadeSec = dbg.roofFadeSec
                )
            } else {
                cutawayController.reset()
            }

            val heroPose = heroAnimator.update(simulation, dt)
            lit.resetDrawCalls()

            if (greyboxMode) {
                renderGreyboxFrame(camEyeX, camEyeY, camEyeZ, heroPose, dt)
                if (now - lastHudEmitMs >= 38L) {
                    lastHudEmitMs = now
                    pendingSnapshot = simulation.buildHudSnapshot(
                        drawCalls = lit.drawCalls,
                        vramMiB = vramMiB,
                        includeLevel1Debug = debugLevel1Enabled,
                        projectOutXY = projOutXY,
                        projectInto = ::projectWorldToNormScreenInto
                    ).copy(fps = currentFps)
                }
                return@synchronized
            }

            // Setup 8 dynamic point lights before Stage Shadow/Opaque so PREP includes light tracking
            val heroFlicker = 1.0f + sin(time * 5.7f) * 0.045f + sin(time * 13.3f) * 0.025f + sin(time * 23.1f) * 0.015f
            val heroSwayX = sin(time * 3.1f) * 0.05f
            val heroSwayZ = cos(time * 2.7f) * 0.05f
            if (isLevel1) {
                val tb = torchLightBlend
                val useTip = hero.torchActive && heroRenderer.hasTorchTip
                lightPos[0] = if (useTip) heroRenderer.torchTipX else hero.x + heroSwayX
                lightPos[1] = if (useTip) heroRenderer.torchTipY else heroGroundY + 1.65f + sin(time * 4.3f) * 0.03f
                lightPos[2] = if (useTip) heroRenderer.torchTipZ else hero.z + heroSwayZ
                val k = 1.52f * tb
                lightCol[0] = biome.torchR * k * heroFlicker
                lightCol[1] = biome.torchG * (k * 0.90f) * heroFlicker
                lightCol[2] = biome.torchB * (k * 0.86f) * heroFlicker
                val playerRadM = dbg.playerTorchRadiusCells * LEVEL1_CONFIG.cellSizeMeters
                lightRad[0] = if (dbg.maxDynamicLights > 0 && tb > 0.005f) playerRadM * (0.55f + 0.45f * tb) else 0f
            } else {
                lightPos[0] = hero.x + heroSwayX
                lightPos[1] = heroGroundY + 1.88f + sin(time * 4.3f) * 0.04f
                lightPos[2] = hero.z + heroSwayZ
                lightCol[0] = biome.torchR * 1.46f * heroFlicker
                lightCol[1] = biome.torchG * 1.40f * (heroFlicker * 0.98f + 0.02f)
                lightCol[2] = biome.torchB * 1.32f * heroFlicker * heroFlicker
                lightRad[0] = 9.8f
            }

            val envSlotsBudget = if (isLevel1) (dbg.maxDynamicLights - 1).coerceIn(0, 7) else 7
            val envRadM = if (isLevel1) dbg.envTorchRadiusCells * LEVEL1_CONFIG.cellSizeMeters else 7.8f
            updateEnvTorchLightSlots(floor.braziers, hero.x, hero.z, time, dt, envSlotsBudget, envRadM)

            var activeLightCount = 0
            var maxActiveLightIdx = -1
            for (li in 0 until LitProgram.MAX_LIGHTS) {
                if (lightRad[li] > 0.01f) {
                    activeLightCount++
                    maxActiveLightIdx = li
                }
            }
            val shaderLightCount = if (isLevel1 && dbg.perfLightShaderOpt) {
                (maxActiveLightIdx + 1).coerceIn(0, dbg.maxDynamicLights.coerceIn(0, LitProgram.MAX_LIGHTS))
            } else {
                LitProgram.MAX_LIGHTS
            }
            val lightShaderOptFlag = if (!isLevel1 || dbg.perfLightShaderOpt) 1f else 0f
            val normalMapsFlag = if (!isLevel1 || dbg.perfNormalMapsEnabled) 1f else 0f
            perfProfiler.activeDynamicLights = activeLightCount

            // Real-time directional shadow pass (Step B: selective radius + move threshold cache + Step C eco skip)
            perfProfiler.beginStage(PerfProfiler.STAGE_SHADOW)
            val shadowsActive = shadowMap.isAvailable && (!isLevel1 || dbg.perfShadowsEnabled)
            val ecoShadowSkip = effProfile.shadowEveryOtherFrame && dbg.perfEcoShadowSkip && !shadowDirty && (frameCounter and 1) == 1
            if (shadowsActive && !ecoShadowSkip) {
                val flagsHash =
                    (if (dbg.perfShadowOpt) 1 else 0) or
                    (if (dbg.perfTreesEnabled) 2 else 0) or
                    (if (dbg.perfFencesEnabled) 4 else 0) or
                    (if (dbg.perfEnemiesEnabled) 8 else 0) or
                    (if (dbg.perfMergedTrees) 16 else 0) or
                    (if (dbg.perfMergedFence) 32 else 0) or
                    (if (dbg.perfStaticBatching) 64 else 0)
                if (flagsHash != lastShadowFlagsHash) {
                    shadowDirty = true
                    lastShadowFlagsHash = flagsHash
                }
                var nearbyMovingCaster = false
                if (!isLevel1 || !dbg.perfShadowOpt) {
                    nearbyMovingCaster = true
                } else {
                    if (hero.attackTimer > 0f || hero.dashTimer > 0f || hero.skillAnimTimer > 0f) {
                        nearbyMovingCaster = true
                    } else if (dbg.perfEnemiesEnabled) {
                        val sRad = LEVEL1_CONFIG.shadowRadiusMeters + 1.5f
                        val sRadSq = sRad * sRad
                        val enemies = floor.enemies
                        for (ei in enemies.indices) {
                            val e = enemies[ei]
                            val dx = e.x - hero.x
                            val dz = e.z - hero.z
                            if (dx * dx + dz * dz <= sRadSq && (e.vx != 0f || e.vz != 0f || e.swingAnim > 0f)) {
                                nearbyMovingCaster = true
                                break
                            }
                        }
                    }
                }
                val rebuildShadow = PerfMath.shouldRebuildShadowMap(
                    dirty = shadowDirty || nearbyMovingCaster,
                    heroX = hero.x,
                    heroZ = hero.z,
                    lastShadowX = lastShadowHeroX,
                    lastShadowZ = lastShadowHeroZ,
                    thresholdMeters = LEVEL1_CONFIG.shadowRebuildMoveThresholdMeters
                )
                if (rebuildShadow) {
                    renderShadowPass(
                        heroX = hero.x,
                        heroY = heroGroundY,
                        heroZ = hero.z,
                        heroPose = heroPose,
                        time = time,
                        includeWorldProps = true,
                        dbg = dbg,
                        isLevel1 = isLevel1
                    )
                    shadowDirty = false
                    lastShadowHeroX = hero.x
                    lastShadowHeroZ = hero.z
                    perfProfiler.recordCurrentStageDraw(lit.shadowDrawCalls, lit.shadowTriangleCount)
                }
            }

            // Stage: Opaque world (Terrain + Buildings + Environment)
            perfProfiler.beginStage(PerfProfiler.STAGE_OPAQUE)
            val clearR = if (isLevel1) 0.09f else biome.fogR
            val clearG = if (isLevel1) 0.11f else biome.fogG
            val clearB = if (isLevel1) 0.15f else biome.fogB
            GLES20.glClearColor(clearR, clearG, clearB, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            val ambR = if (isLevel1) dbg.ambientIntensity * 0.92f else biome.ambientR
            val ambG = if (isLevel1) dbg.ambientIntensity * 1.00f else biome.ambientG
            val ambB = if (isLevel1) dbg.ambientIntensity * 1.18f else biome.ambientB
            val moonIntensity = if (isLevel1) dbg.moonIntensity else 0.16f
            val exposure = if (isLevel1) dbg.exposure else 1.02f
            val minBrightness = if (isLevel1) LEVEL1_CONFIG.minBrightnessFloor else 0.0f
            val fogDistScale = if (isLevel1 && dbg.distFogDensity > 0.01f) (1f / dbg.distFogDensity).coerceIn(0.25f, 8.0f) else 1f
            val fogStart = if (isLevel1) {
                if (dbg.distFogDensity <= 0.01f) 140f
                else (LEVEL1_CONFIG.fogStartDim + (LEVEL1_CONFIG.fogStartTorch - LEVEL1_CONFIG.fogStartDim) * torchLightBlend) * fogDistScale
            } else 8.2f
            val fogEnd = if (isLevel1) {
                if (dbg.distFogDensity <= 0.01f) 220f
                else (LEVEL1_CONFIG.fogEndDim + (LEVEL1_CONFIG.fogEndTorch - LEVEL1_CONFIG.fogEndDim) * torchLightBlend) * fogDistScale
            } else 15.8f
            val shadowStrength = if (shadowsActive) 0.72f else 0f

            // Level 1 multi-texture terrain heightmap pass (16x16 terrain chunks when enabled)
            val cm = cemeteryMeshes
            if (l1 != null && cm != null) {
                drawTerrainPass(
                    cm = cm,
                    useChunks = dbg.perfTerrainChunks,
                    camEyeX = camEyeX, camEyeY = camEyeY, camEyeZ = camEyeZ,
                    heroX = hero.x, heroY = heroGroundY, heroZ = hero.z,
                    ambR = ambR, ambG = ambG, ambB = ambB,
                    fogR = clearR, fogG = clearG, fogB = clearB,
                    fogStart = fogStart, fogEnd = fogEnd,
                    shadowStrength = shadowStrength,
                    moonIntensity = moonIntensity,
                    exposure = exposure,
                    minBrightness = minBrightness,
                    groundDetail = dbg.groundDetail,
                    fogGroundDensity = dbg.effectiveGroundFogDensity(),
                    groundMistStrength = dbg.groundMistStrength,
                    heroClearRadiusMeters = dbg.heroClearRadiusCells * LEVEL1_CONFIG.cellSizeMeters,
                    fogDriftSpeed = dbg.fogDriftSpeed,
                    time = time,
                    shaderLightCount = shaderLightCount,
                    lightShaderOptFlag = lightShaderOptFlag,
                    normalMapsFlag = normalMapsFlag,
                    perfFogLight = dbg.perfFogLight,
                    fogDrift1X = fogDrift1X.toFloat(),
                    fogDrift1Z = fogDrift1Z.toFloat(),
                    fogDrift2X = fogDrift2X.toFloat(),
                    fogDrift2Z = fogDrift2Z.toFloat(),
                    fogTintR = LEVEL1_CONFIG.fogColorR,
                    fogTintG = LEVEL1_CONFIG.fogColorG,
                    fogTintB = LEVEL1_CONFIG.fogColorB
                )
                // Restore unit 3 (uShadowMap) immediately because TerrainProgram binds uMud2Tex on unit 3
                GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowMap.depthTexId)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            }

            // Begin lit PBR pass
            beginLitPass(
                camEyeX, camEyeY, camEyeZ,
                hero.x, hero.z,
                ambR, ambG, ambB,
                clearR, clearG, clearB,
                fogStart = fogStart, fogEnd = fogEnd,
                shadowStrength = shadowStrength,
                heroY = heroGroundY,
                moonIntensity = moonIntensity,
                exposure = exposure,
                minBrightness = minBrightness,
                shaderLightCount = shaderLightCount,
                lightShaderOptFlag = lightShaderOptFlag,
                normalMapsFlag = normalMapsFlag
            )

            var visibleCount = 0
            val litOpaqueStartDc = lit.drawCalls
            val litOpaqueStartTri = lit.triangleCount

            if (l1 != null && cm != null) {
                lit.setCutParams(
                    targetX = cutawayController.targetX,
                    targetY = cutawayController.targetY,
                    targetZ = cutawayController.targetZ,
                    dirX = cutawayController.dirX,
                    dirY = cutawayController.dirY,
                    dirZ = cutawayController.dirZ,
                    floorY = cutawayController.heroFloorY,
                    floorBandM = dbg.cutFloorBandM,
                    behindMarginM = dbg.cutBehindMarginM,
                    rInnerM = cutawayController.activeRInner,
                    rOuterM = cutawayController.activeROuter,
                    debugZone = dbg.showCutDebug
                )
                val objFogDensity = if (dbg.perfFogLight && effProfile.activeMode == QualityMode.MAX) {
                    dbg.effectiveGroundFogDensity()
                } else 0f
                lit.setObjectFogParams(
                    density = objFogDensity,
                    factor = LEVEL1_CONFIG.objectFogFactor,
                    groundHeight = dbg.fogGroundHeight,
                    heroClearRadius = dbg.heroClearRadiusCells * LEVEL1_CONFIG.cellSizeMeters,
                    tintR = LEVEL1_CONFIG.fogColorR,
                    tintG = LEVEL1_CONFIG.fogColorG,
                    tintB = LEVEL1_CONFIG.fogColorB
                )

                // Floors, stairs and pit walls never cut
                lit.setCutMode(0)
                drawStaticLit(cm.cryptPitWalls, textures.mossyStone, 0.72f, 0.72f, 0.70f, 0.06f)
                drawStaticLit(cm.stepsMesh, textures.cryptSteps, 0.82f, 0.82f, 0.84f, 0.12f)
                drawStaticLit(cm.storeFloorMesh, textures.weatheredWood, 0.70f, 0.64f, 0.56f, 0.05f)

                // Building walls: always-on LOS cylinder discard cutaway
                GLES20.glDisable(GLES20.GL_CULL_FACE)
                lit.setCutMode(1)
                drawStaticLit(cm.cryptWallNorth, textures.mossyStone, 0.84f, 0.84f, 0.80f, 0.08f)
                drawStaticLit(cm.cryptWallSouth, textures.mossyStone, 0.84f, 0.84f, 0.80f, 0.08f)
                drawStaticLit(cm.cryptWallWest, textures.mossyStone, 0.84f, 0.84f, 0.80f, 0.08f)
                drawStaticLit(cm.cryptWallEast, textures.mossyStone, 0.84f, 0.84f, 0.80f, 0.08f)
                drawStaticLit(cm.storeWallNorth, textures.brickPillar, 0.86f, 0.82f, 0.78f, 0.08f)
                drawStaticLit(cm.storeWallSouth, textures.brickPillar, 0.86f, 0.82f, 0.78f, 0.08f)
                drawStaticLit(cm.storeWallWest, textures.brickPillar, 0.86f, 0.82f, 0.78f, 0.08f)
                drawStaticLit(cm.storeWallEast, textures.brickPillar, 0.86f, 0.82f, 0.78f, 0.08f)

                // Building roofs: smooth per-building hide when hero is inside + LOS cutaway from outside
                lit.setCutMode(2, cutawayController.cryptRoofHide)
                drawStaticLit(cm.cryptRoofMesh, textures.mossyStone, 0.62f, 0.64f, 0.66f, 0.06f)
                lit.setCutMode(2, cutawayController.storeRoofHide)
                drawStaticLit(cm.storeRoofMesh, textures.weatheredWood, 0.62f, 0.56f, 0.50f, 0.05f)
                lit.setCutMode(0)

                // Step C: Static world chunk batches (indestructible stones, graves, iron fences, pillars, gate, boulders, stumps, logs, torch poles, bushes)
                val grid = cm.spatialGrid
                if (dbg.perfStaticBatching) {
                    val batchRad = LEVEL1_CONFIG.obstacleCullRadiusMeters
                    val batchRadSq = batchRad * batchRad
                    val batches = cm.staticBatches
                    for (ci in batches.indices) {
                        val ch = batches[ci]
                        val cdx = ch.centerX - hero.x
                        val cdz = ch.centerZ - hero.z
                        val maxR = batchRad + ch.boundingRadius
                        if (cdx * cdx + cdz * cdz > maxR * maxR && cdx * cdx + cdz * cdz > batchRadSq) continue
                        val draws = ch.draws
                        for (di in draws.indices) {
                            val dr = draws[di]
                            if (dr.isFence && !dbg.perfFencesEnabled) continue
                            if (dr.isTree && !dbg.perfTreesEnabled) continue
                            if (dr.isCuttable) {
                                GLES20.glDisable(GLES20.GL_CULL_FACE)
                                lit.setCutMode(1)
                            } else {
                                lit.setCutMode(0)
                            }
                            lit.drawBatched(dr.mesh, identityMatrix, activeVp, dr.texId, 1f, 1f, 1f, dr.spec, 0f, alphaCutoff = dr.alphaCutoff)
                            visibleCount++
                        }
                    }
                    lit.setCutMode(0)
                }

                // Torches (wall sconces always here; free-standing poles here only if static batching is OFF)
                val torchCull = LEVEL1_CONFIG.torchCullRadiusMeters
                val torchCullSq = torchCull * torchCull
                if (dbg.perfChunkCulling) {
                    grid.chunkRangeForRadius(hero.x, hero.z, torchCull, chunkBoundsScratch)
                    val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                    val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                    for (cy in minCy..maxCy) {
                        for (cx in minCx..maxCx) {
                            val bucket = grid.brazierChunks[cy * grid.chunkCols + cx]
                            for (bi in bucket.indices) {
                                val b = floor.braziers[bucket[bi]]
                                if (dbg.perfStaticBatching && b.isFreeStanding) continue
                                val dx = b.x - hero.x
                                val dz = b.z - hero.z
                                if (dx * dx + dz * dz > torchCullSq) continue
                                if (b.isFreeStanding) {
                                    envRenderer.drawStandingTorch(lit, vpMatrix, b, floor.terrainHeightAtSim(b.x, b.z))
                                } else {
                                    envRenderer.drawWallTorch(lit, vpMatrix, b)
                                }
                                visibleCount++
                            }
                        }
                    }
                } else {
                    val braziers = floor.braziers
                    for (bi in braziers.indices) {
                        val b = braziers[bi]
                        if (dbg.perfStaticBatching && b.isFreeStanding) continue
                        val dx = b.x - hero.x
                        val dz = b.z - hero.z
                        if (dx * dx + dz * dz > torchCullSq) continue
                        if (b.isFreeStanding) {
                            envRenderer.drawStandingTorch(lit, vpMatrix, b, floor.terrainHeightAtSim(b.x, b.z))
                        } else {
                            envRenderer.drawWallTorch(lit, vpMatrix, b)
                        }
                        visibleCount++
                    }
                }

                // Trees (opaque bare autumn oaks & spruces) — batched in static chunks when perfStaticBatching is ON
                val treeCull = LEVEL1_CONFIG.treeCullRadiusMeters
                val treeCullSq = treeCull * treeCull
                if (dbg.perfTreesEnabled && !dbg.perfStaticBatching) {
                    GLES20.glDisable(GLES20.GL_CULL_FACE)
                    lit.setCutMode(1)
                    if (dbg.perfChunkCulling) {
                        grid.chunkRangeForRadius(hero.x, hero.z, treeCull, chunkBoundsScratch)
                        val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                        val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                        for (cy in minCy..maxCy) {
                            for (cx in minCx..maxCx) {
                                val bucket = grid.treeChunks[cy * grid.chunkCols + cx]
                                for (ti in bucket.indices) {
                                    val t = l1.trees[bucket[ti]]
                                    val dx = t.x - hero.x
                                    val dz = t.y - hero.z
                                    if (dx * dx + dz * dz > treeCullSq) continue
                                    drawLevel1Tree(cm, t, dbg.perfMergedTrees)
                                    visibleCount++
                                }
                            }
                        }
                    } else {
                        val trees = l1.trees
                        for (ti in trees.indices) {
                            val t = trees[ti]
                            val dx = t.x - hero.x
                            val dz = t.y - hero.z
                            if (dx * dx + dz * dz > treeCullSq) continue
                            drawLevel1Tree(cm, t, dbg.perfMergedTrees)
                            visibleCount++
                        }
                    }
                    lit.setCutMode(0)
                }

                // Dry bushes (only when static batching is OFF)
                if (!dbg.perfStaticBatching) {
                    if (dbg.perfChunkCulling) {
                        grid.chunkRangeForRadius(hero.x, hero.z, treeCull, chunkBoundsScratch)
                        val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                        val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                        for (cy in minCy..maxCy) {
                            for (cx in minCx..maxCx) {
                                val bucket = grid.naturePropChunks[cy * grid.chunkCols + cx]
                                for (ni in bucket.indices) {
                                    val np = l1.natureProps[bucket[ni]]
                                    if (np.kind != NaturePropKind.DRY_BUSH) continue
                                    val dx = np.x - hero.x
                                    val dz = np.y - hero.z
                                    if (dx * dx + dz * dz > treeCullSq) continue
                                    drawLevel1Bush(cm, np)
                                    visibleCount++
                                }
                            }
                        }
                    } else {
                        val nps = l1.natureProps
                        for (ni in nps.indices) {
                            val np = nps[ni]
                            if (np.kind != NaturePropKind.DRY_BUSH) continue
                            val dx = np.x - hero.x
                            val dz = np.y - hero.z
                            if (dx * dx + dz * dz > treeCullSq) continue
                            drawLevel1Bush(cm, np)
                            visibleCount++
                        }
                    }
                }

                // Level 1 Obstacles:
                // When perfStaticBatching is ON, ONLY dynamic/destructible obstacles remain here
                // (WOOD_FENCE with intact merged cache vs per-part break animation, STOREHOUSE_DOOR, CRYPT_GATE).
                val obsCull = LEVEL1_CONFIG.obstacleCullRadiusMeters
                val obsCullSq = obsCull * obsCull
                if (dbg.perfChunkCulling) {
                    grid.chunkRangeForRadius(hero.x, hero.z, obsCull, chunkBoundsScratch)
                    val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                    val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                    for (cy in minCy..maxCy) {
                        for (cx in minCx..maxCx) {
                            val bucket = grid.obstacleChunks[cy * grid.chunkCols + cx]
                            for (oi in bucket.indices) {
                                val o = floor.obstacles[bucket[oi]]
                                if (dbg.perfStaticBatching && isStaticBatchableObstacle(o.kind)) continue
                                if (!dbg.perfFencesEnabled && (o.kind == ObstacleKind.WOOD_FENCE || o.kind == ObstacleKind.IRON_FENCE)) continue
                                val dx = o.x - hero.x
                                val dz = o.z - hero.z
                                if (dx * dx + dz * dz > obsCullSq) continue
                                drawLevel1SingleObstacle(cm, o, floor.terrainHeightAtSim(o.x, o.z), time, dbg.perfMergedFence)
                                visibleCount++
                            }
                        }
                    }
                } else {
                    val obs = floor.obstacles
                    for (oi in obs.indices) {
                        val o = obs[oi]
                        if (dbg.perfStaticBatching && isStaticBatchableObstacle(o.kind)) continue
                        if (!dbg.perfFencesEnabled && (o.kind == ObstacleKind.WOOD_FENCE || o.kind == ObstacleKind.IRON_FENCE)) continue
                        val dx = o.x - hero.x
                        val dz = o.z - hero.z
                        if (dx * dx + dz * dz > obsCullSq) continue
                        drawLevel1SingleObstacle(cm, o, floor.terrainHeightAtSim(o.x, o.z), time, dbg.perfMergedFence)
                        visibleCount++
                    }
                }

                // Reset cutaway before props/chests
                lit.setCutMode(0)

                // Breakable props (crates — always individual destructibles)
                val propCull = LEVEL1_CONFIG.propCullRadiusMeters
                val propCullSq = propCull * propCull
                if (dbg.perfChunkCulling) {
                    grid.chunkRangeForRadius(hero.x, hero.z, propCull, chunkBoundsScratch)
                    val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                    val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                    for (cy in minCy..maxCy) {
                        for (cx in minCx..maxCx) {
                            val bucket = grid.propChunks[cy * grid.chunkCols + cx]
                            for (pi in bucket.indices) {
                                val p = floor.props[bucket[pi]]
                                val dx = p.x - hero.x
                                val dz = p.z - hero.z
                                if (dx * dx + dz * dz > propCullSq) continue
                                drawLevel1CrateOrDebris(p, floor.terrainHeightAtSim(p.x, p.z))
                                visibleCount++
                            }
                        }
                    }
                } else {
                    val props = floor.props
                    for (pi in props.indices) {
                        val p = props[pi]
                        val dx = p.x - hero.x
                        val dz = p.z - hero.z
                        if (dx * dx + dz * dz > propCullSq) continue
                        drawLevel1CrateOrDebris(p, floor.terrainHeightAtSim(p.x, p.z))
                        visibleCount++
                    }
                }

                // Loot chests
                val chestCull = LEVEL1_CONFIG.chestCullRadiusMeters
                val chestCullSq = chestCull * chestCull
                if (dbg.perfChunkCulling) {
                    grid.chunkRangeForRadius(hero.x, hero.z, chestCull, chunkBoundsScratch)
                    val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                    val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                    for (cy in minCy..maxCy) {
                        for (cx in minCx..maxCx) {
                            val bucket = grid.chestChunks[cy * grid.chunkCols + cx]
                            for (ci in bucket.indices) {
                                val c = floor.chests[bucket[ci]]
                                val dx = c.x - hero.x
                                val dz = c.z - hero.z
                                if (dx * dx + dz * dz > chestCullSq) continue
                                envRenderer.drawChest(lit, vpMatrix, c, floor.terrainHeightAtSim(c.x, c.z))
                                visibleCount++
                            }
                        }
                    }
                } else {
                    val chests = floor.chests
                    for (ci in chests.indices) {
                        val c = chests[ci]
                        val dx = c.x - hero.x
                        val dz = c.z - hero.z
                        if (dx * dx + dz * dz > chestCullSq) continue
                        envRenderer.drawChest(lit, vpMatrix, c, floor.terrainHeightAtSim(c.x, c.z))
                        visibleCount++
                    }
                }
            } else {
                dungeonMeshes?.let { dm ->
                    drawStaticLit(dm.floorMesh, textures.stoneFloor, biome.floorTintR, biome.floorTintG, biome.floorTintB, 0.04f)
                    drawStaticLit(dm.wallMesh, textures.stoneWall, biome.wallTintR, biome.wallTintG, biome.wallTintB, 0.03f)
                    drawStaticLit(dm.capMesh, textures.iron, 0.36f, 0.32f, 0.30f, 0.0f)
                }
                var bossAlive = false
                for (ei in floor.enemies.indices) {
                    if (floor.enemies[ei].kind.isBoss) { bossAlive = true; break }
                }
                if (bossAlive) {
                    for (i in -1..1) {
                        drawBox(floor.stairsX + i * 0.25f, 0.08f, floor.stairsZ, 0f, 0.06f, 0.08f, 0.9f, textures.iron, 0.6f, 0.56f, 0.52f, 0.35f)
                    }
                }
                val torchCullSq = 16.5f * 16.5f
                for (bi in floor.braziers.indices) {
                    val b = floor.braziers[bi]
                    val dx = b.x - hero.x; val dz = b.z - hero.z
                    if (dx * dx + dz * dz > torchCullSq) continue
                    if (b.isFreeStanding) envRenderer.drawStandingTorch(lit, vpMatrix, b, floor.terrainHeightAtSim(b.x, b.z))
                    else envRenderer.drawWallTorch(lit, vpMatrix, b)
                    visibleCount++
                }
                val obsCullSq = 17.5f * 17.5f
                for (oi in floor.obstacles.indices) {
                    val o = floor.obstacles[oi]
                    val dx = o.x - hero.x; val dz = o.z - hero.z
                    if (dx * dx + dz * dz > obsCullSq) continue
                    drawObstacle(o, time)
                    visibleCount++
                }
                val propCullSq = 30f * 30f
                for (pi in floor.props.indices) {
                    val p = floor.props[pi]
                    val dx = p.x - hero.x; val dz = p.z - hero.z
                    if (dx * dx + dz * dz > propCullSq) continue
                    val py = floor.terrainHeightAtSim(p.x, p.z)
                    if (!p.alive) {
                        envRenderer.drawBrokenPropDebris(lit, vpMatrix, p)
                        continue
                    }
                    if (p.kind == PropKind.BARREL) {
                        drawCylinder(p.x, py + 0.34f, p.z, 0.54f, 0.68f, textures.wood, 0.92f, 0.78f, 0.62f, 0.08f)
                        drawCylinder(p.x, py + 0.18f, p.z, 0.56f, 0.06f, textures.iron, 0.48f, 0.46f, 0.44f, 0.42f)
                        drawCylinder(p.x, py + 0.50f, p.z, 0.56f, 0.06f, textures.iron, 0.48f, 0.46f, 0.44f, 0.42f)
                    } else {
                        drawBox(p.x, py + 0.32f, p.z, p.rotY * (PI.toFloat() / 180f), 0.58f, 0.64f, 0.58f, textures.wood, 0.92f, 0.84f, 0.74f, 0.06f)
                        drawBox(p.x, py + 0.32f, p.z, p.rotY * (PI.toFloat() / 180f), 0.61f, 0.08f, 0.61f, textures.rustedIron, 0.56f, 0.52f, 0.50f, 0.42f)
                    }
                    visibleCount++
                }
                for (ci in floor.chests.indices) {
                    val c = floor.chests[ci]
                    val dx = c.x - hero.x; val dz = c.z - hero.z
                    if (dx * dx + dz * dz > propCullSq) continue
                    envRenderer.drawChest(lit, vpMatrix, c, floor.terrainHeightAtSim(c.x, c.z))
                    visibleCount++
                }
            }

            // Explicitly reset cutaway and GL state so nothing leaks onto actors
            lit.setCutMode(0)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glDepthMask(true)
            GLES20.glDepthFunc(GLES20.GL_LEQUAL)
            GLES20.glUniform1f(lit.uOpacity, 1.0f)

            perfProfiler.recordCurrentStageDraw(
                lit.drawCalls - litOpaqueStartDc,
                lit.triangleCount - litOpaqueStartTri
            )

            // Stage: Actors (Hero, Enemies, Projectiles, Loot Drops, Solid Debris)
            perfProfiler.beginStage(PerfProfiler.STAGE_ACTORS)
            val litActorsStartDc = lit.drawCalls
            val litActorsStartTri = lit.triangleCount

            // Loot drops (height-matched to ground terrain)
            val lootDrops = simulation.lootDrops
            for (di in lootDrops.indices) {
                val d = lootDrops[di]
                val dy = floor.terrainHeightAtSim(d.x, d.z)
                val bob = dy + d.y + sin(time * 3.4f + d.id) * 0.045f
                when (d.kind) {
                    LootKind.GOLD -> heroRenderer.drawDroppedGold(lit, vpMatrix, d.x, bob, d.z, time * 32f + d.id * 47f, d.amount)
                    LootKind.IRON -> heroRenderer.drawDroppedIron(lit, vpMatrix, textures, d.x, bob, d.z, time * 26f + d.id * 61f)
                    LootKind.BANDAGE -> heroRenderer.drawDroppedBandage(lit, vpMatrix, d.x, bob, d.z, time * 22f + d.id * 29f)
                    LootKind.GEAR -> d.item?.let { item ->
                        heroRenderer.drawDroppedGear(lit, vpMatrix, textures, item, d.x, bob, d.z, time * 56f + d.id * 53f)
                    }
                }
                visibleCount++
            }

            // Projectiles (steel crossbow bolts)
            val projectiles = simulation.projectiles
            for (pi in projectiles.indices) {
                val p = projectiles[pi]
                val py = floor.terrainHeightAtSim(p.x, p.z)
                val yaw = atan2(p.vx, p.vz)
                val pr: Float; val pg: Float; val pb: Float
                if (p.fromHero) { pr = 0.96f; pg = 0.84f; pb = 0.45f }
                else { pr = 0.96f; pg = 0.36f; pb = 0.26f }
                drawBox(p.x, py + 0.78f, p.z, yaw, 0.09f, 0.08f, 0.62f, textures.white, pr, pg, pb, 0.6f)
                visibleCount++
            }

            // Articulated Hero (strictly untouched by cutaway and object fog, always uOpacity = 1.0)
            lit.setObjectFogEnabled(false)
            drawHero(heroPose, dt, heroGroundY)
            lit.setObjectFogEnabled(true)
            visibleCount++

            // Articulated Enemies & Bosses (strictly untouched by cutaway and always uOpacity = 1.0)
            if (!isLevel1 || dbg.perfEnemiesEnabled) {
                val enemyCull = if (isLevel1) LEVEL1_CONFIG.enemyCullRadiusMeters else 16.5f
                val enemyCullSq = enemyCull * enemyCull
                val enemies = floor.enemies
                for (ei in enemies.indices) {
                    val e = enemies[ei]
                    val dx = e.x - hero.x
                    val dz = e.z - hero.z
                    if (dx * dx + dz * dz > enemyCullSq) continue
                    enemyRenderer.draw(lit, vpMatrix, textures, e, time, floor.terrainHeightAtSim(e.x, e.z))
                    visibleCount++
                }
            }

            // Solid physical debris particles (lit pass, NO glow/hitFlash)
            val particles = simulation.particles
            for (pti in particles.indices) {
                val pt = particles[pti]
                val pty = pt.y + (if (isLevel1) floor.terrainHeightAtSim(pt.x, pt.z) else 0f)
                when (pt.kind) {
                    ParticleKind.BLOOD -> {
                        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                        val s = pt.size * (0.45f + frac * 0.55f)
                        val yaw = atan2(pt.vx, pt.vz)
                        val speed = hypot(pt.vx, pt.vz)
                        val stretch = (1.1f + speed * 0.35f).coerceAtMost(2.8f)
                        drawBox(pt.x, pty, pt.z, yaw, s * 0.72f, s * 0.72f, s * stretch, textures.white, pt.r, pt.g, pt.b, 0.25f)
                    }
                    ParticleKind.SPLINTER -> {
                        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                        val s = pt.size * (0.55f + frac * 0.45f)
                        val spin = pt.life * 9f + pt.x * 3f
                        drawBox(pt.x, pty, pt.z, spin, s * 1.9f, s * 0.32f, s * 0.68f, textures.wood, pt.r, pt.g, pt.b, 0.04f)
                    }
                    ParticleKind.STONE -> {
                        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                        val s = pt.size * (0.60f + frac * 0.40f)
                        val spin = pt.life * 11f + pt.z * 5f
                        drawBox(pt.x, pty, pt.z, spin, s * 1.15f, s * 0.85f, s * 0.92f, textures.stoneWall, pt.r, pt.g, pt.b, 0.08f)
                    }
                    else -> Unit
                }
            }
            perfProfiler.recordCurrentStageDraw(
                lit.drawCalls - litActorsStartDc,
                lit.triangleCount - litActorsStartTri
            )

            // Disable color attribute before non-lit shader programs
            if (lit.aColor >= 0) GLES20.glDisableVertexAttribArray(lit.aColor)

            // Stage: Low-lying ground fog pass (Step B: 2 layers + noise texture + culled chunks)
            perfProfiler.beginStage(PerfProfiler.STAGE_FOG)
            val effFogDensity = dbg.effectiveGroundFogDensity()
            if (!dbg.perfFogLight && l1 != null && cm != null && effFogDensity > 0.005f) {
                GLES20.glUseProgram(groundFogProgram.programId)
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                GLES20.glDepthMask(false)
                GLES20.glUniformMatrix4fv(groundFogProgram.uMvp, 1, false, activeVp, 0)
                GLES20.glUniform1f(groundFogProgram.uTime, time)
                GLES20.glUniform3f(groundFogProgram.uHeroPos, hero.x, heroGroundY, hero.z)
                GLES20.glUniform1f(groundFogProgram.uFogStart, fogStart)
                GLES20.glUniform1f(groundFogProgram.uFogEnd, fogEnd)
                GLES20.glUniform1f(groundFogProgram.uHeroClearRadius, dbg.heroClearRadiusCells * LEVEL1_CONFIG.cellSizeMeters)
                GLES20.glUniform1f(groundFogProgram.uDriftSpeed, dbg.fogDriftSpeed)
                GLES20.glUniform3f(groundFogProgram.uFogTint, LEVEL1_CONFIG.fogColorR, LEVEL1_CONFIG.fogColorG, LEVEL1_CONFIG.fogColorB)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.groundNoiseTex)
                GLES20.glUniform1i(groundFogProgram.uNoiseTex, 0)
                GLES20.glUniform1f(groundFogProgram.uUseNoiseTex, if (dbg.perfFogOptimized) 1f else 0f)

                val fh = dbg.fogGroundHeight
                val layerCount: Int
                if (effProfile.fogSingleLayer && dbg.perfEcoFogSingleLayer) {
                    layerCount = 1
                    fogOffsetsScratch[0] = fh * 0.35f; fogWeightsScratch[0] = 1.00f
                } else if (dbg.perfFogOptimized) {
                    layerCount = 2
                    fogOffsetsScratch[0] = fh * 0.18f; fogWeightsScratch[0] = 1.00f
                    fogOffsetsScratch[1] = fh * 0.72f; fogWeightsScratch[1] = 0.50f
                } else {
                    layerCount = 3
                    fogOffsetsScratch[0] = fh * 0.15f; fogWeightsScratch[0] = 1.00f
                    fogOffsetsScratch[1] = fh * 0.50f; fogWeightsScratch[1] = 0.65f
                    fogOffsetsScratch[2] = fh * 0.95f; fogWeightsScratch[2] = 0.30f
                }

                if (dbg.perfTerrainChunks) {
                    val chunks = cm.terrainChunks
                    for (li in 0 until layerCount) {
                        GLES20.glUniform1f(groundFogProgram.uLayerOffsetY, fogOffsetsScratch[li])
                        GLES20.glUniform1f(groundFogProgram.uDensity, effFogDensity * fogWeightsScratch[li])
                        for (ci in chunks.indices) {
                            val ch = chunks[ci]
                            val dx = ch.centerX - hero.x
                            val dz = ch.centerZ - hero.z
                            val maxR = fogEnd + ch.boundingRadius
                            if (dx * dx + dz * dz > maxR * maxR) continue
                            ch.mesh.drawPositionsOnly(groundFogProgram.aPos)
                            perfProfiler.recordCurrentStageDraw(1, ch.triCount)
                        }
                    }
                } else {
                    val fullTris = cm.terrainMesh.vertexCount / 3
                    for (li in 0 until layerCount) {
                        GLES20.glUniform1f(groundFogProgram.uLayerOffsetY, fogOffsetsScratch[li])
                        GLES20.glUniform1f(groundFogProgram.uDensity, effFogDensity * fogWeightsScratch[li])
                        cm.terrainMesh.drawPositionsOnly(groundFogProgram.aPos)
                        perfProfiler.recordCurrentStageDraw(1, fullTris)
                    }
                }
            }

            // Prepare unlit state for Overlays + Transparent passes
            GLES20.glUseProgram(unlit.programId)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)
            GLES20.glUniform1i(unlit.uTex, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

            // Stage: Debug Visual Overlays
            perfProfiler.beginStage(PerfProfiler.STAGE_OVERLAYS)
            if (debugLevel1Enabled && l1 != null) {
                drawLevel1DebugOverlays(l1, floor, hero.x, heroGroundY, hero.z, dbg)
            }

            // Stage: Unlit Transparent Pass (shadows, decals, telegraphs, soft particles, weapon trail, torch flames)
            perfProfiler.beginStage(PerfProfiler.STAGE_TRANSPARENT)

            // Soft boot contact AO complementing the real-time directional shadow map
            drawGroundSprite(hero.x, heroGroundY + 0.02f, hero.z, 0.95f, 0.95f, 0f, textures.radialGlow, 0f, 0f, 0f, if (isLevel1) 0.28f else 0.34f)
            if (!isLevel1) {
                val enemyCullSq = 16f * 16f
                for (ei in floor.enemies.indices) {
                    val e = floor.enemies[ei]
                    val dx = e.x - hero.x; val dz = e.z - hero.z
                    if (dx * dx + dz * dz > enemyCullSq) continue
                    val s = e.kind.scale * 0.95f
                    drawGroundSprite(e.x, 0.02f, e.z, s, s, 0f, textures.radialGlow, 0f, 0f, 0f, 0.32f)
                }
            }

            // Ground decals (blood stains, impact dust scuffs, scorch marks)
            val decals = simulation.groundDecals
            for (di in decals.indices) {
                val dec = decals[di]
                val frac = (dec.life / dec.maxLife).coerceIn(0f, 1f)
                val alpha = dec.maxAlpha * (if (frac > 0.85f) 1f else frac / 0.85f)
                val d = dec.radius * 2f
                val dy = floor.terrainHeightAtSim(dec.x, dec.z)
                drawGroundSprite(dec.x, dy + 0.024f, dec.z, d, d, dec.yaw, textures.smokePuff, dec.r, dec.g, dec.b, alpha)
            }

            // Soft contact shadows beneath dropped items (dungeon mode only)
            if (!isLevel1) {
                for (di in lootDrops.indices) {
                    val d = lootDrops[di]
                    val s = if (d.kind == LootKind.GEAR) 0.78f else 0.48f
                    drawGroundSprite(d.x, 0.025f, d.z, s, s, 0f, textures.radialGlow, 0f, 0f, 0f, 0.46f)
                }
                var bossAlive = false
                for (ei in floor.enemies.indices) {
                    if (floor.enemies[ei].kind.isBoss) { bossAlive = true; break }
                }
                if (!bossAlive) {
                    val pulse = 0.35f + sin(time * 3.2f) * 0.12f
                    drawGroundSprite(floor.stairsX, 0.03f, floor.stairsZ, 1.55f, 1.55f, 0f, textures.radialGlow, 0.92f, 0.66f, 0.28f, pulse)
                }
            }

            // Enemy ground telegraphs (matched exactly to attack hitbox shape)
            if (!isLevel1 || dbg.perfEnemiesEnabled) {
                for (ei in floor.enemies.indices) {
                    val e = floor.enemies[ei]
                    if (!e.telegraphActive) continue
                    val p = e.telegraphProgress.coerceIn(0f, 1f)
                    val yaw = atan2(e.aimDirX, e.aimDirZ)
                    val ey = floor.terrainHeightAtSim(e.x, e.z)
                    when {
                        e.telegraphIsCircle -> {
                            val outer = e.telegraphRadius * 2f
                            drawGroundSprite(e.x, ey + 0.035f, e.z, outer, outer, 0f, textures.radialGlow, 0.78f, 0.14f, 0.10f, 0.28f + p * 0.22f)
                            val inner = outer * (0.25f + p * 0.75f)
                            drawGroundSprite(e.x, ey + 0.04f, e.z, inner, inner, 0f, textures.radialGlow, 0.98f, 0.28f, 0.16f, 0.35f + p * 0.35f)
                            drawRing(e.x, ey + 0.045f, e.z, e.telegraphRadius, 0.96f, 0.22f, 0.14f, 0.72f)
                        }
                        e.telegraphIsCone -> {
                            val r = e.telegraphRadius
                            val fillMesh: GlMesh
                            val rimMesh: GlMesh
                            when {
                                e.telegraphArcDeg >= 126f -> { fillMesh = coneFill138; rimMesh = coneRim138 }
                                e.telegraphArcDeg >= 110f -> { fillMesh = coneFill115; rimMesh = coneRim115 }
                                else -> { fillMesh = coneFill105; rimMesh = coneRim105 }
                            }
                            drawSector(fillMesh, e.x, ey + 0.035f, e.z, r, yaw, 0.78f, 0.14f, 0.10f, 0.20f + p * 0.16f)
                            val innerR = r * (0.22f + p * 0.78f)
                            drawSector(fillMesh, e.x, ey + 0.040f, e.z, innerR, yaw, 0.98f, 0.28f, 0.16f, 0.24f + p * 0.36f)
                            drawSector(rimMesh, e.x, ey + 0.045f, e.z, r, yaw, 0.98f, 0.24f, 0.14f, 0.74f)
                        }
                        e.telegraphIsLine -> {
                            val len = e.telegraphLength
                            val w = (e.telegraphRadius * 2f).coerceAtLeast(0.28f)
                            val cx = e.x + e.aimDirX * (len * 0.5f)
                            val cz = e.z + e.aimDirZ * (len * 0.5f)
                            drawGroundSprite(cx, ey + 0.035f, cz, w, len, yaw, textures.white, 0.78f, 0.14f, 0.10f, 0.18f + p * 0.14f)
                            val fillLen = len * (0.18f + p * 0.82f)
                            val fx = e.x + e.aimDirX * (fillLen * 0.5f)
                            val fz = e.z + e.aimDirZ * (fillLen * 0.5f)
                            drawGroundSprite(fx, ey + 0.040f, fz, w * 0.94f, fillLen, yaw, textures.white, 0.98f, 0.26f, 0.15f, 0.26f + p * 0.40f)
                            val tx = e.x + e.aimDirX * (len - 0.05f)
                            val tz = e.z + e.aimDirZ * (len - 0.05f)
                            drawGroundSprite(tx, ey + 0.045f, tz, w, 0.09f, yaw, textures.white, 0.98f, 0.22f, 0.14f, 0.76f)
                        }
                    }
                }
            }

            // War cry active aura ring
            if (hero.cryActiveTimer > 0f) {
                drawRing(hero.x, heroGroundY + 0.045f, hero.z, 0.74f + sin(time * 6f) * 0.03f, 0.80f, 0.66f, 0.42f, 0.30f)
            }

            // Soft camera-facing billboards for dust, smoke, and bandage mist
            val camBillboardYaw = (PI / 4.0).toFloat()
            drawSoftParticles(camBillboardYaw, isLevel1)

            // Real 3D weapon blade trail ribbon & piercing thrust wake
            weaponTrailRenderer.draw(unlit, vpMatrix, textures)
            perfProfiler.recordCurrentStageDraw(weaponTrailRenderer.lastDrawCalls, weaponTrailRenderer.lastTriangles)

            // Restrained feathered steel/air slash smears
            val slashes = simulation.slashEffects
            for (si in slashes.indices) {
                val s = slashes[si]
                if (s.additive || s.delay > 0f) continue
                drawSlashEffect(s, if (isLevel1) floor.terrainHeightAtSim(s.x, s.z) else 0f)
            }

            // Additive pass for fire flames, loot sheen pillars, metallic sparks
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)

            val torchFlameCull = if (isLevel1) LEVEL1_CONFIG.torchCullRadiusMeters else 16.5f
            val torchFlameCullSq = torchFlameCull * torchFlameCull
            if (l1 != null && cm != null && dbg.perfChunkCulling) {
                val grid = cm.spatialGrid
                grid.chunkRangeForRadius(hero.x, hero.z, torchFlameCull, chunkBoundsScratch)
                val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                for (cy in minCy..maxCy) {
                    for (cx in minCx..maxCx) {
                        val bucket = grid.brazierChunks[cy * grid.chunkCols + cx]
                        for (bi in bucket.indices) {
                            drawTorchFlameSprites(floor.braziers[bucket[bi]], floor, hero.x, hero.z, torchFlameCullSq, time, camBillboardYaw)
                        }
                    }
                }
            } else {
                for (bi in floor.braziers.indices) {
                    drawTorchFlameSprites(floor.braziers[bi], floor, hero.x, hero.z, torchFlameCullSq, time, camBillboardYaw)
                }
            }

            // Hero held offhand Torch flame
            if (hero.torchActive && heroRenderer.hasTorchTip && torchLightBlend > 0.15f) {
                val fl = (0.85f + sin(time * 11.3f) * 0.12f + sin(time * 19.7f) * 0.06f) * torchLightBlend
                val tx = heroRenderer.torchTipX
                val ty = heroRenderer.torchTipY
                val tz = heroRenderer.torchTipZ
                drawVerticalSprite(tx, ty - 0.04f, tz, 0.40f * fl, 0.56f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.46f, 0.10f, 0.88f)
                drawVerticalSprite(tx, ty + 0.01f, tz, 0.22f * fl, 0.36f * fl, camBillboardYaw + 0.18f, textures.radialGlow, 1.0f, 0.86f, 0.42f, 0.98f)
                drawVerticalSprite(tx, ty - 0.08f, tz, 0.95f * fl, 0.95f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.52f, 0.16f, 0.16f * fl)
            }

            // Rising glowing embers from lit torches
            for (pti in particles.indices) {
                val pt = particles[pti]
                if (pt.kind != ParticleKind.EMBER) continue
                val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                val alpha = (pt.alpha * frac * (if (frac > 0.85f) (1f - frac) / 0.15f else 1f)).coerceIn(0f, 0.95f)
                val s = pt.size * (0.55f + frac * 0.75f) * 2.8f
                val py = pt.y + (if (isLevel1) floor.terrainHeightAtSim(pt.x, pt.z) else 0f)
                drawVerticalSprite(pt.x, py, pt.z, s, s * 1.15f, camBillboardYaw, textures.radialGlow, pt.r, pt.g, pt.b, alpha)
            }

            // Loot sheen rings (dungeon mode only)
            if (!isLevel1) {
                for (di in lootDrops.indices) {
                    val d = lootDrops[di]
                    when (d.kind) {
                        LootKind.GEAR -> {
                            val rar = d.item?.rarity ?: ItemRarity.WORN
                            val r = rarityR(rar); val g = rarityG(rar); val b = rarityB(rar)
                            val pulse = 0.45f + sin(time * 4.5f + d.id) * 0.18f
                            drawRing(d.x, 0.04f, d.z, 0.48f, r, g, b, pulse)
                            drawGroundSprite(d.x, 0.034f, d.z, 0.92f, 0.92f, 0f, textures.radialGlow, r, g, b, 0.16f * pulse)
                            if ((d.item?.rarity?.ordinal ?: 0) >= 2) {
                                drawVerticalSprite(d.x, 0.15f, d.z, 0.22f, 1.35f, camBillboardYaw, textures.radialGlow, r, g, b, 0.38f * pulse)
                            }
                        }
                        LootKind.BANDAGE -> {
                            val pulse = 0.32f + sin(time * 3.6f + d.id) * 0.10f
                            drawGroundSprite(d.x, 0.034f, d.z, 0.68f, 0.68f, 0f, textures.radialGlow, 0.88f, 0.28f, 0.24f, pulse)
                        }
                        LootKind.GOLD -> {
                            val pulse = 0.26f + sin(time * 5.1f + d.id) * 0.10f
                            drawGroundSprite(d.x, 0.034f, d.z, 0.54f, 0.54f, 0f, textures.radialGlow, 0.98f, 0.78f, 0.24f, pulse)
                        }
                        LootKind.IRON -> {
                            val pulse = 0.22f + sin(time * 3.8f + d.id) * 0.08f
                            drawGroundSprite(d.x, 0.034f, d.z, 0.54f, 0.54f, 0f, textures.radialGlow, 0.62f, 0.72f, 0.88f, pulse)
                        }
                    }
                }
            }

            // Crisp velocity-aligned metallic sparks
            for (pti in particles.indices) {
                val pt = particles[pti]
                if (pt.kind != ParticleKind.SPARK) continue
                drawSparkStreak(pt, if (isLevel1) floor.terrainHeightAtSim(pt.x, pt.z) else 0f)
            }

            // Subtle leading-edge glint for bladed hero weapons
            weaponTrailRenderer.drawGlint(unlit, vpMatrix, textures)
            perfProfiler.recordCurrentStageDraw(weaponTrailRenderer.lastDrawCalls, weaponTrailRenderer.lastTriangles)

            // Any additive slash overlays
            for (si in slashes.indices) {
                val s = slashes[si]
                if (!s.additive || s.delay > 0f) continue
                drawSlashEffect(s, if (isLevel1) floor.terrainHeightAtSim(s.x, s.z) else 0f)
            }

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            frameCounter++
            perfProfiler.visibleObjects = visibleCount
            val wantPerf = dbg.perfDebugHudEnabled || debugLevel1Enabled || soakTestLogger.active
            perfProfiler.endFrame(now, logcatEnabled = dbg.perfDebugHudEnabled || debugLevel1Enabled)
            lastFrameDrawCalls = perfProfiler.totalDrawCalls()

            // Throttled HUD snapshot (15 Hz & dirty-checked when PERF_HUD_THROTTLE is ON)
            if (now - lastHudEmitMs >= hudIntervalMs) {
                lastHudEmitMs = now
                val hudStartNs = System.nanoTime()
                val perfSnap = if (wantPerf) perfProfiler.buildSnapshot() else null
                pendingSnapshot = if (dbg.perfHudThrottle) {
                    simulation.buildHudSnapshotIfChanged(
                        fps = currentFps,
                        drawCalls = lastFrameDrawCalls,
                        vramMiB = vramMiB,
                        includeLevel1Debug = debugLevel1Enabled,
                        includePerfMetrics = wantPerf,
                        insideBuilding = cutawayController.insideBuilding,
                        cryptRoofHide = cutawayController.cryptRoofHide,
                        storeRoofHide = cutawayController.storeRoofHide,
                        activeCutRInner = cutawayController.activeRInner,
                        activeCutROuter = cutawayController.activeROuter,
                        perfMetrics = perfSnap,
                        projectOutXY = projOutXY,
                        projectInto = ::projectWorldToNormScreenInto
                    )
                } else {
                    simulation.buildHudSnapshot(
                        fps = currentFps,
                        drawCalls = lastFrameDrawCalls,
                        vramMiB = vramMiB,
                        includeLevel1Debug = debugLevel1Enabled,
                        includePerfMetrics = wantPerf,
                        insideBuilding = cutawayController.insideBuilding,
                        cryptRoofHide = cutawayController.cryptRoofHide,
                        storeRoofHide = cutawayController.storeRoofHide,
                        activeCutRInner = cutawayController.activeRInner,
                        activeCutROuter = cutawayController.activeROuter,
                        perfMetrics = perfSnap,
                        projectOutXY = projOutXY,
                        projectInto = ::projectWorldToNormScreenInto
                    )
                }
                val hudMs = (System.nanoTime() - hudStartNs) / 1_000_000f
                perfProfiler.hudBuildMs = perfProfiler.hudBuildMs * 0.85f + hudMs * 0.15f
            }

            if (soakTestLogger.active) {
                soakTestLogger.tick(now) { perfProfiler.buildSnapshot() }
            }
        }

        val actualWorkNs = (System.nanoTime() - frameStartNs).coerceAtLeast(1L)
        adpfHelper.update(dbgFlags.perfAdpf, targetFrameNs, actualWorkNs)

        pendingSnapshot?.let(onHudSnapshot)
        if (!dbgFlags.perfChoreographerPacing) {
            paceToLegacyTargetFps()
        }
    }

    private fun paceToLegacyTargetFps() {
        val remainNs = nextFrameDeadlineNs - System.nanoTime()
        if (remainNs > 1_000_000L) {
            val sleepMs = remainNs / 1_000_000L
            val sleepNs = (remainNs % 1_000_000L).toInt()
            val sleepStartNs = System.nanoTime()
            try {
                Thread.sleep(sleepMs, sleepNs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            recordWaitNs(System.nanoTime() - sleepStartNs)
        } else {
            recordWaitNs(0L)
        }
    }

    private fun drawLevel1Tree(cm: CemeteryMeshSet, t: TreeData, useMerged: Boolean) {
        if (!useMerged) {
            envRenderer.drawTree(lit, vpMatrix, t)
            return
        }
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, t.x, t.z, t.y)
        if (t.yawDeg != 0f) Matrix.rotateM(modelMatrix, 0, t.yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, t.scale, t.scale, t.scale)
        lit.drawBatched(cm.treeCache.getOrBuild(t), modelMatrix, activeVp, textures.oakBark, 1f, 1f, 1f, 0.04f, 0f, alphaCutoff = 0f)
    }

    private fun drawLevel1Bush(cm: CemeteryMeshSet, np: NaturePropData) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, np.x, np.z, np.y)
        if (np.yawDeg != 0f) Matrix.rotateM(modelMatrix, 0, np.yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, np.scale, np.scale, np.scale)
        lit.drawBatched(cm.treeCache.getOrBuildBush(np.variant), modelMatrix, activeVp, textures.oakBark, 1f, 1f, 1f, 0.04f, 0f, alphaCutoff = 0f)
    }

    private fun drawLevel1SingleObstacle(
        cm: CemeteryMeshSet,
        o: ObstacleSim,
        groundY: Float,
        time: Float,
        useMergedFence: Boolean
    ) {
        val isFence = o.kind == ObstacleKind.WOOD_FENCE || o.kind == ObstacleKind.IRON_FENCE
        val cuttable = CutawayController.isCuttableObstacle(o)
        if (cuttable) {
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            lit.setCutMode(1)
        } else {
            lit.setCutMode(0)
        }
        if (isFence && useMergedFence && o.alive && o.hitShake <= 0f) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, o.x, groundY, o.z)
            if (o.rotY != 0f) Matrix.rotateM(modelMatrix, 0, o.rotY * (180f / PI.toFloat()), 0f, 1f, 0f)
            val texId = if (o.kind == ObstacleKind.WOOD_FENCE) textures.woodFenceAtlasTex else textures.ironFenceAtlasTex
            val spec = if (o.kind == ObstacleKind.WOOD_FENCE) 0.08f else 0.56f
            lit.drawBatched(cm.fenceCache.getOrBuild(o, textures), modelMatrix, activeVp, texId, 1f, 1f, 1f, spec, 0f)
            return
        }
        envRenderer.drawLevel1Obstacle(lit, vpMatrix, o, groundY, time)
    }

    private fun drawLevel1CrateOrDebris(p: PropSim, py: Float) {
        if (!p.alive) {
            envRenderer.drawLevel1CrateDebris(lit, vpMatrix, p, py)
        } else {
            val yawRad = p.rotY * (PI.toFloat() / 180f)
            drawBox(p.x, py + 0.32f, p.z, yawRad, 0.58f, 0.64f, 0.58f, textures.crate, 0.92f, 0.84f, 0.74f, 0.06f)
            drawBox(p.x, py + 0.32f, p.z, yawRad, 0.61f, 0.08f, 0.61f, textures.rustedIron, 0.56f, 0.52f, 0.50f, 0.42f)
        }
    }

    private fun drawTorchFlameSprites(
        b: BrazierLight,
        floor: com.example.game.DungeonFloor,
        heroX: Float,
        heroZ: Float,
        cullSq: Float,
        time: Float,
        camBillboardYaw: Float
    ) {
        if (!b.lit) return
        val dx = b.x - heroX
        val dz = b.z - heroZ
        if (dx * dx + dz * dz > cullSq) return
        val fl = 0.84f + sin(time * 8.9f + b.phase) * 0.14f + sin(time * 16.7f + b.phase * 2.1f) * 0.08f
        val swayX = sin(time * 5.2f + b.phase) * 0.025f
        val swayZ = cos(time * 4.4f + b.phase) * 0.025f
        val fx = b.x + (if (b.isFreeStanding) 0f else b.wallNormalX * 0.145f)
        val fz = b.z + (if (b.isFreeStanding) 0f else b.wallNormalZ * 0.145f)
        val fy = b.mountY + 0.19f
        drawVerticalSprite(fx + swayX, fy, fz + swayZ, 0.48f * fl, 0.68f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.44f, 0.10f, 0.90f)
        drawVerticalSprite(fx - swayX * 0.5f, fy + 0.04f, fz - swayZ * 0.5f, 0.26f * fl, 0.42f * fl, camBillboardYaw + 0.15f, textures.radialGlow, 1.0f, 0.86f, 0.40f, 0.98f)
        drawVerticalSprite(fx, fy - 0.30f, fz, 1.45f * fl, 1.45f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.48f, 0.14f, 0.22f * fl)
        val gy = floor.terrainHeightAtSim(b.x, b.z)
        drawGroundSprite(b.x + (if (b.isFreeStanding) 0f else b.wallNormalX * 0.55f), gy + 0.042f, b.z + (if (b.isFreeStanding) 0f else b.wallNormalZ * 0.55f), 4.2f * (0.92f + fl * 0.08f), 4.2f * (0.92f + fl * 0.08f), 0f, textures.radialGlow, 1.0f, 0.46f, 0.12f, 0.18f * fl)
    }

    /**
     * Renders the live articulated hero on a carved stone pedestal over the dimmed fortress backdrop,
     * positioned inside the inventory overlay's transparent center stage using an asymmetric frustum
     * shift (so wide weapons and shields are never clipped at a sub-viewport edge).
     * Must be called while holding [simulation.lock].
     */
    private fun renderHeroPreviewFrame(dt: Float) {
        previewTime += dt.coerceIn(0f, 0.05f)
        val t = previewTime
        val hero = simulation.hero
        val wpn = simulation.equippedWeapon.weaponKind ?: WeaponKind.SWORD
        val hasShield = simulation.equippedOffhand != null

        // Subtle regal idle breathing pose angled slightly so chest armor, weapon, and shield all read clearly
        previewPose.resetToIdle()
        val breath = sin(t * 1.85f)
        val sway = sin(t * 0.72f)
        previewPose.breathScale = 1f + breath * 0.022f
        previewPose.rootY = -0.015f + breath * 0.008f
        previewPose.pelvisYaw = 10f + sway * 1.5f
        previewPose.spineYaw = -8f - sway * 1.3f
        previewPose.spinePitch = 2.0f - breath * 1.1f
        previewPose.headYaw = -2f + sway * 1.4f
        previewPose.headPitch = -1.5f + breath * 0.8f
        previewPose.cloakUpperPitch = 11f + sin(t * 1.4f) * 2.1f
        previewPose.cloakLowerPitch = 8f + sin(t * 1.7f - 0.65f) * 2.3f

        when (wpn) {
            WeaponKind.HALBERD -> {
                previewPose.leftArmPitch = -22f; previewPose.leftArmRoll = -20f; previewPose.leftElbowPitch = -48f
                previewPose.weaponPitch = -18f
            }
            WeaponKind.AXE -> {
                previewPose.leftArmPitch = -12f; previewPose.leftArmRoll = -22f; previewPose.leftElbowPitch = -40f
                previewPose.weaponPitch = -6f
            }
            WeaponKind.MACE -> {
                previewPose.leftArmPitch = -14f; previewPose.leftArmRoll = -20f; previewPose.leftElbowPitch = -42f
            }
            WeaponKind.SABER -> {
                previewPose.leftArmPitch = -10f; previewPose.leftArmRoll = -20f; previewPose.leftElbowPitch = -32f
                previewPose.weaponPitch = 12f
            }
            WeaponKind.SWORD -> {
                previewPose.leftArmPitch = -10f; previewPose.leftArmRoll = -20f; previewPose.leftElbowPitch = -34f
                previewPose.weaponPitch = 8f
            }
        }
        if (hasShield) {
            previewPose.rightArmPitch = -18f + breath * 1.1f
            previewPose.rightArmRoll = 22f
            previewPose.rightArmYaw = -26f
            previewPose.rightElbowPitch = -46f
        } else {
            previewPose.rightArmPitch = -6f + breath * 1.4f
            previewPose.rightArmRoll = 14f
            previewPose.rightArmYaw = -4f
            previewPose.rightElbowPitch = -22f
        }

        val origX = hero.x
        val origZ = hero.z
        val origYaw = hero.yaw
        val origFlash = hero.hitFlash
        try {
            hero.x = 0f
            hero.z = 0f
            hero.yaw = heroPreview.yawDeg * (PI.toFloat() / 180f)
            hero.hitFlash = 0f

            // Tight orthographic shadow map centered on the hero for crisp armor/pedestal shadows
            if (shadowMap.isAvailable) {
                shadowMap.updateLightMatrix(0f, 0.72f, 0f, halfExtent = 1.65f)
                shadowMap.begin()
                lit.activeShadowProgram = shadowMap.program
                activeVp = shadowMap.lightSpaceMatrix
                try {
                    drawCylinder(0f, -0.045f, 0f, 0.94f, 0.09f, textures.stoneFloor, 1f, 1f, 1f, 0f)
                    drawCylinder(0f, -0.125f, 0f, 1.14f, 0.07f, textures.stoneWall, 1f, 1f, 1f, 0f)
                    heroRenderer.draw(lit, activeVp, textures, simulation, previewPose)
                } finally {
                    lit.activeShadowProgram = null
                    activeVp = vpMatrix
                    shadowMap.end(viewWidth, viewHeight)
                }
            } else {
                GLES20.glViewport(0, 0, viewWidth, viewHeight)
            }

            GLES20.glClearColor(0.055f, 0.048f, 0.044f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            val screenAspect = viewWidth.toFloat() / viewHeight.toFloat()
            val targetNdcX = heroPreview.centerNormX * 2f - 1f
            val targetNdcY = 1f - heroPreview.centerNormY * 2f

            // 1. Full-screen atmospheric medieval fortress backdrop + warm silhouette halo behind hero
            GLES20.glUseProgram(unlit.programId)
            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthMask(false)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glUniform1i(unlit.uTex, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

            Matrix.orthoM(previewOrtho, 0, -1f, 1f, -1f, 1f, -1f, 1f)
            val texAspect = textures.campBackdropAspect
            val quadW: Float
            val quadH: Float
            if (screenAspect > texAspect) {
                quadW = 2f
                quadH = 2f * (screenAspect / texAspect)
            } else {
                quadH = 2f
                quadW = 2f * (texAspect / screenAspect)
            }
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 0f, -quadH * 0.5f, 0f)
            Matrix.scaleM(modelMatrix, 0, quadW, quadH, 1f)
            Matrix.multiplyMM(mvpMatrix, 0, previewOrtho, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(unlit.uColor, 0.62f, 0.60f, 0.65f, 1.0f)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.campBackdrop)
            verticalQuad.drawUnlit(unlit)

            // Warm subtle torchlight rim behind the hero stage so dark steel pops cleanly
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            val haloH = (heroPreview.heightNorm * 2.15f).coerceIn(0.6f, 1.8f)
            val haloW = (haloH / screenAspect).coerceIn(0.55f, 1.7f)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, targetNdcX, targetNdcY - haloH * 0.48f, 0f)
            Matrix.scaleM(modelMatrix, 0, haloW, haloH, 1f)
            Matrix.multiplyMM(mvpMatrix, 0, previewOrtho, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
            val pulse = 0.24f + sin(t * 2.8f) * 0.025f
            GLES20.glUniform4f(unlit.uColor, 0.96f, 0.72f, 0.40f, pulse)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.radialGlow)
            verticalQuad.drawUnlit(unlit)

            // 2. 3D Portrait Camera shifted to center on the transparent stage rect without edge clipping
            val fovy = 30f
            val tanHalfFov = tan(fovy * 0.5 * (PI / 180.0)).toFloat()
            val dHeight = 2.04f / (2f * tanHalfFov * (heroPreview.heightNorm * 0.90f))
            val dWidth = 1.24f / (2f * tanHalfFov * screenAspect * (heroPreview.widthNorm * 1.18f))
            val camDist = maxOf(dHeight, dWidth).coerceIn(2.6f, 16.5f)
            val camEyeY = 1.00f
            val lookY = 0.78f

            Matrix.perspectiveM(projMatrix, 0, fovy, screenAspect, 0.4f, 40f)
            projMatrix[8] = -targetNdcX
            projMatrix[9] = -targetNdcY
            Matrix.setLookAtM(viewMatrix, 0, 0f, camEyeY, camDist, 0f, lookY, 0f, 0f, 1f, 0f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
            activeVp = vpMatrix

            // 3. Three-point medieval studio PBR lighting (warm torch key + cool moonlight rim + soft fill)
            val flicker = 0.98f + sin(t * 4.7f) * 0.02f + sin(t * 11.1f) * 0.01f
            lightPos[0] = -2.0f; lightPos[1] = 2.35f; lightPos[2] = 2.6f
            lightCol[0] = 1.88f * flicker; lightCol[1] = 1.40f * flicker; lightCol[2] = 0.94f * flicker
            lightRad[0] = 10.5f

            lightPos[3] = 2.2f; lightPos[4] = 2.25f; lightPos[5] = -2.1f
            lightCol[3] = 0.74f; lightCol[4] = 0.98f; lightCol[5] = 1.52f
            lightRad[1] = 10.5f

            lightPos[6] = 2.1f; lightPos[7] = 1.15f; lightPos[8] = 2.2f
            lightCol[6] = 0.66f; lightCol[7] = 0.56f; lightCol[8] = 0.48f
            lightRad[2] = 9.5f

            lightPos[9] = -0.35f; lightPos[10] = 0.35f; lightPos[11] = 1.85f
            lightCol[9] = 0.52f; lightCol[10] = 0.31f; lightCol[11] = 0.16f
            lightRad[3] = 6.2f

            lightRad[4] = 0f
            lightRad[5] = 0f
            lightRad[6] = 0f
            lightRad[7] = 0f

            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            beginLitPass(
                camEyeX = 0f, camEyeY = camEyeY, camEyeZ = camDist,
                heroX = 0f, heroZ = 0f,
                ambR = 0.46f, ambG = 0.44f, ambB = 0.45f,
                fogR = 0.055f, fogG = 0.048f, fogB = 0.044f,
                fogStart = 45f, fogEnd = 90f,
                shadowStrength = if (shadowMap.isAvailable) 0.58f else 0f
            )

            // Two-tier carved stone pedestal with tarnished brass rim
            drawCylinder(0f, -0.045f, 0f, 0.94f, 0.09f, textures.stoneFloor, 0.76f, 0.72f, 0.68f, 0.12f)
            drawCylinder(0f, -0.088f, 0f, 0.98f, 0.018f, textures.iron, 0.68f, 0.52f, 0.26f, 0.58f)
            drawCylinder(0f, -0.125f, 0f, 1.16f, 0.07f, textures.stoneWall, 0.50f, 0.47f, 0.44f, 0.06f)

            // Live articulated warrior in currently equipped armor, helm, weapon, and shield
            heroRenderer.draw(lit, vpMatrix, textures, simulation, previewPose)

            // Soft boot contact shadow on the pedestal top
            GLES20.glUseProgram(unlit.programId)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)
            GLES20.glUniform1i(unlit.uTex, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            drawGroundSprite(0f, 0.008f, 0f, 0.88f, 0.88f, 0f, textures.radialGlow, 0f, 0f, 0f, 0.46f)

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        } finally {
            hero.x = origX
            hero.z = origZ
            hero.yaw = origYaw
            hero.hitFlash = origFlash
        }
    }

    private fun renderGreyboxFrame(camEyeX: Float, camEyeY: Float, camEyeZ: Float, heroPose: HeroPose, dt: Float) {
        val hero = simulation.hero
        val time = simulation.elapsedTime
        if (shadowMap.isAvailable) {
            renderShadowPass(hero.x, 0f, hero.z, heroPose, time, includeWorldProps = false)
        }
        val bgR = 0.078f; val bgG = 0.086f; val bgB = 0.098f
        GLES20.glClearColor(bgR, bgG, bgB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // Even neutral technical lighting: zero flicker, zero fog-of-war
        lightPos[0] = hero.x + 3.0f; lightPos[1] = 14.0f; lightPos[2] = hero.z - 2.0f
        lightCol[0] = 0.44f; lightCol[1] = 0.45f; lightCol[2] = 0.48f
        lightRad[0] = 42.0f
        for (i in 1..7) lightRad[i] = 0f

        beginLitPass(
            camEyeX, camEyeY, camEyeZ,
            hero.x, hero.z,
            0.78f, 0.80f, 0.84f,
            bgR, bgG, bgB,
            fogStart = 60f, fogEnd = 110f,
            shadowStrength = if (shadowMap.isAvailable) 0.48f else 0f
        )

        dungeonMeshes?.let { dm ->
            drawStaticLit(dm.floorMesh, textures.checkerGrid, 1.0f, 1.0f, 1.0f, 0.0f)
            drawStaticLit(dm.wallMesh, textures.white, 0.345f, 0.369f, 0.416f, 0.02f)
            drawStaticLit(dm.capMesh, textures.white, 0.141f, 0.153f, 0.176f, 0.0f)
        }

        // Articulated hero model inside greybox sandbox for clear proportion & motion inspection
        drawHero(heroPose, dt)

        // Unlit pass: contact shadow + exact collision radius ring + soft footstep/dash dust
        GLES20.glUseProgram(unlit.programId)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUniform1i(unlit.uTex, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

        drawGroundSprite(hero.x, 0.015f, hero.z, 0.86f, 0.86f, 0f, textures.radialGlow, 0f, 0f, 0f, 0.26f)
        if (hero.touchingWall) {
            drawRing(hero.x, 0.03f, hero.z, hero.radius, 0.95f, 0.32f, 0.28f, 0.98f)
        } else {
            drawRing(hero.x, 0.03f, hero.z, hero.radius, 0.88f, 0.62f, 0.24f, 0.85f)
        }
        drawSoftParticles((PI / 4.0).toFloat())
        weaponTrailRenderer.draw(unlit, vpMatrix, textures)
        for (s in simulation.slashEffects) {
            if (s.additive || s.delay > 0f) continue
            drawSlashEffect(s)
        }
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        weaponTrailRenderer.drawGlint(unlit, vpMatrix, textures)

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun drawTerrainPass(
        cm: CemeteryMeshSet,
        useChunks: Boolean,
        camEyeX: Float, camEyeY: Float, camEyeZ: Float,
        heroX: Float, heroY: Float, heroZ: Float,
        ambR: Float, ambG: Float, ambB: Float,
        fogR: Float, fogG: Float, fogB: Float,
        fogStart: Float, fogEnd: Float,
        shadowStrength: Float,
        moonIntensity: Float,
        exposure: Float,
        minBrightness: Float,
        groundDetail: Boolean,
        fogGroundDensity: Float,
        groundMistStrength: Float,
        heroClearRadiusMeters: Float,
        fogDriftSpeed: Float,
        time: Float,
        shaderLightCount: Int,
        lightShaderOptFlag: Float,
        normalMapsFlag: Float,
        perfFogLight: Boolean,
        fogDrift1X: Float,
        fogDrift1Z: Float,
        fogDrift2X: Float,
        fogDrift2Z: Float,
        fogTintR: Float,
        fogTintG: Float,
        fogTintB: Float
    ) {
        GLES20.glUseProgram(terrainProgram.programId)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
        GLES20.glUniformMatrix4fv(terrainProgram.uModel, 1, false, identityMatrix, 0)
        GLES20.glUniformMatrix4fv(terrainProgram.uMvp, 1, false, activeVp, 0)
        GLES20.glUniformMatrix4fv(terrainProgram.uLightSpace, 1, false, shadowMap.lightSpaceMatrix, 0)
        GLES20.glUniform3f(terrainProgram.uKeyLightDir, ShadowMap.KEY_LIGHT_DIR[0], ShadowMap.KEY_LIGHT_DIR[1], ShadowMap.KEY_LIGHT_DIR[2])
        GLES20.glUniform3f(terrainProgram.uAmbient, ambR, ambG, ambB)
        GLES20.glUniform3f(terrainProgram.uFogColor, fogR, fogG, fogB)
        GLES20.glUniform3f(terrainProgram.uCameraPos, camEyeX, camEyeY, camEyeZ)
        GLES20.glUniform3f(terrainProgram.uHeroPos, heroX, heroY, heroZ)
        GLES20.glUniform3fv(terrainProgram.uLightPos, LitProgram.MAX_LIGHTS, lightPos, 0)
        GLES20.glUniform3fv(terrainProgram.uLightColor, LitProgram.MAX_LIGHTS, lightCol, 0)
        GLES20.glUniform1fv(terrainProgram.uLightRadius, LitProgram.MAX_LIGHTS, lightRad, 0)
        GLES20.glUniform1i(terrainProgram.uLightCount, shaderLightCount)
        GLES20.glUniform1f(terrainProgram.uLightShaderOpt, lightShaderOptFlag)
        GLES20.glUniform1f(terrainProgram.uNormalMapsEnabled, normalMapsFlag)
        GLES20.glUniform1f(terrainProgram.uFogStart, fogStart)
        GLES20.glUniform1f(terrainProgram.uFogEnd, fogEnd)
        GLES20.glUniform1f(terrainProgram.uShadowStrength, shadowStrength)
        GLES20.glUniform1f(terrainProgram.uShadowTexelSize, 1f / shadowMap.size)
        GLES20.glUniform1f(terrainProgram.uMoonIntensity, moonIntensity)
        GLES20.glUniform1f(terrainProgram.uExposure, exposure)
        GLES20.glUniform1f(terrainProgram.uMinBrightness, minBrightness)
        GLES20.glUniform1f(terrainProgram.uGroundDetail, if (groundDetail) 1f else 0f)
        GLES20.glUniform1f(terrainProgram.uFogGroundDensity, fogGroundDensity)
        GLES20.glUniform1f(terrainProgram.uGroundMistStrength, groundMistStrength)
        GLES20.glUniform1f(terrainProgram.uHeroClearRadius, heroClearRadiusMeters)
        GLES20.glUniform1f(terrainProgram.uFogDriftSpeed, fogDriftSpeed)
        GLES20.glUniform1f(terrainProgram.uTime, time)
        GLES20.glUniform1f(terrainProgram.uPerfFogLight, if (perfFogLight) 1f else 0f)
        GLES20.glUniform3f(terrainProgram.uFogTint, fogTintR, fogTintG, fogTintB)
        GLES20.glUniform2f(terrainProgram.uFogDrift1, fogDrift1X, fogDrift1Z)
        GLES20.glUniform2f(terrainProgram.uFogDrift2, fogDrift2X, fogDrift2Z)

        GLES20.glUniform1i(terrainProgram.uMudTex, 0)
        GLES20.glUniform1i(terrainProgram.uGrassTex, 1)
        GLES20.glUniform1i(terrainProgram.uLeavesTex, 2)
        GLES20.glUniform1i(terrainProgram.uMud2Tex, 3)
        GLES20.glUniform1i(terrainProgram.uMudNorm, 4)
        GLES20.glUniform1i(terrainProgram.uGrassNorm, 5)
        GLES20.glUniform1i(terrainProgram.uLeavesNorm, 6)
        GLES20.glUniform1i(terrainProgram.uShadowMap, 7)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.dirtMud01)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.autumnGrass01)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.fallenLeaves01)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.dirtMud02)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE4)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.dirtMud01Normal)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.autumnGrass01Normal)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE6)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.fallenLeaves01Normal)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE7)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowMap.depthTexId)
        if (terrainProgram.supportsNoiseTex && perfFogLight) {
            GLES20.glUniform1i(terrainProgram.uNoiseTex, 8)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE8)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.groundNoiseTex)
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

        if (useChunks) {
            val chunks = cm.terrainChunks
            for (ci in chunks.indices) {
                val ch = chunks[ci]
                val dx = ch.centerX - heroX
                val dz = ch.centerZ - heroZ
                val maxR = fogEnd + ch.boundingRadius
                if (dx * dx + dz * dz > maxR * maxR) continue
                ch.mesh.drawTerrain(terrainProgram)
                perfProfiler.recordCurrentStageDraw(1, ch.triCount)
            }
        } else {
            cm.terrainMesh.drawTerrain(terrainProgram)
            perfProfiler.recordCurrentStageDraw(1, cm.terrainMesh.vertexCount / 3)
        }
    }

    private fun renderShadowPass(
        heroX: Float,
        heroY: Float,
        heroZ: Float,
        heroPose: HeroPose,
        time: Float,
        includeWorldProps: Boolean,
        dbg: Level1RuntimeDebugState = level1DebugState,
        isLevel1: Boolean = simulation.floor.level1 != null
    ) {
        shadowMap.updateLightMatrix(heroX, heroY, heroZ)
        shadowMap.begin()
        lit.activeShadowProgram = shadowMap.program
        activeVp = shadowMap.lightSpaceMatrix
        try {
            val floor = simulation.floor
            val l1 = floor.level1
            val cm = cemeteryMeshes
            if (l1 != null && cm != null) {
                drawStaticLit(cm.cryptWallNorth, textures.mossyStone, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.cryptWallSouth, textures.mossyStone, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.cryptWallWest, textures.mossyStone, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.cryptWallEast, textures.mossyStone, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.storeWallNorth, textures.brickPillar, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.storeWallSouth, textures.brickPillar, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.storeWallWest, textures.brickPillar, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.storeWallEast, textures.brickPillar, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.cryptRoofMesh, textures.mossyStone, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.storeRoofMesh, textures.weatheredWood, 1f, 1f, 1f, 0f)
            } else {
                dungeonMeshes?.let { dm ->
                    drawStaticLit(dm.wallMesh, textures.white, 1f, 1f, 1f, 0f)
                    drawStaticLit(dm.capMesh, textures.white, 1f, 1f, 1f, 0f)
                }
            }
            if (includeWorldProps) {
                if (isLevel1 && l1 != null && cm != null && dbg.perfShadowOpt) {
                    // Selective shadow pass (<= 8m): trees + GRAVE_STONE + enemies + hero only (skip fences, props, chests, torches)
                    val sRad = LEVEL1_CONFIG.shadowRadiusMeters
                    val sRadSq = sRad * sRad
                    val grid = cm.spatialGrid
                    grid.chunkRangeForRadius(heroX, heroZ, sRad, chunkBoundsScratch)
                    val minCx = chunkBoundsScratch[0]; val maxCx = chunkBoundsScratch[1]
                    val minCy = chunkBoundsScratch[2]; val maxCy = chunkBoundsScratch[3]
                    if (dbg.perfTreesEnabled) {
                        for (cy in minCy..maxCy) {
                            for (cx in minCx..maxCx) {
                                val bucket = grid.treeChunks[cy * grid.chunkCols + cx]
                                for (ti in bucket.indices) {
                                    val t = l1.trees[bucket[ti]]
                                    val dx = t.x - heroX; val dz = t.y - heroZ
                                    if (dx * dx + dz * dz > sRadSq) continue
                                    drawLevel1Tree(cm, t, dbg.perfMergedTrees)
                                }
                            }
                        }
                    }
                    for (cy in minCy..maxCy) {
                        for (cx in minCx..maxCx) {
                            val bucket = grid.obstacleChunks[cy * grid.chunkCols + cx]
                            for (oi in bucket.indices) {
                                val o = floor.obstacles[bucket[oi]]
                                if (!o.alive || o.kind != ObstacleKind.GRAVE_STONE) continue
                                val dx = o.x - heroX; val dz = o.z - heroZ
                                if (dx * dx + dz * dz > sRadSq) continue
                                envRenderer.drawLevel1Obstacle(lit, activeVp, o, floor.terrainHeightAtSim(o.x, o.z), time)
                            }
                        }
                    }
                    if (dbg.perfEnemiesEnabled) {
                        val enemies = floor.enemies
                        for (ei in enemies.indices) {
                            val e = enemies[ei]
                            val dx = e.x - heroX; val dz = e.z - heroZ
                            if (dx * dx + dz * dz > sRadSq) continue
                            enemyRenderer.draw(lit, activeVp, textures, e, time, floor.terrainHeightAtSim(e.x, e.z))
                        }
                    }
                } else {
                    val torchSq = 10.5f * 10.5f
                    for (bi in floor.braziers.indices) {
                        val b = floor.braziers[bi]
                        val dx = b.x - heroX; val dz = b.z - heroZ
                        if (dx * dx + dz * dz > torchSq) continue
                        if (b.isFreeStanding) envRenderer.drawStandingTorch(lit, activeVp, b, floor.terrainHeightAtSim(b.x, b.z))
                        else envRenderer.drawWallTorch(lit, activeVp, b)
                    }
                    if (l1 != null && (!isLevel1 || dbg.perfTreesEnabled)) {
                        val treeSq = 12f * 12f
                        for (ti in l1.trees.indices) {
                            val t = l1.trees[ti]
                            val dx = t.x - heroX; val dz = t.y - heroZ
                            if (dx * dx + dz * dz > treeSq) continue
                            if (cm != null && dbg.perfMergedTrees) drawLevel1Tree(cm, t, true)
                            else envRenderer.drawTree(lit, activeVp, t)
                        }
                    }
                    val obsSq = 11.0f * 11.0f
                    for (oi in floor.obstacles.indices) {
                        val o = floor.obstacles[oi]
                        if (!o.alive) continue
                        if (isLevel1 && !dbg.perfFencesEnabled && (o.kind == ObstacleKind.WOOD_FENCE || o.kind == ObstacleKind.IRON_FENCE)) continue
                        val dx = o.x - heroX; val dz = o.z - heroZ
                        if (dx * dx + dz * dz > obsSq) continue
                        if (l1 != null) envRenderer.drawLevel1Obstacle(lit, activeVp, o, floor.terrainHeightAtSim(o.x, o.z), time)
                        else drawObstacle(o, time)
                    }
                    val propSq = 10.5f * 10.5f
                    for (pi in floor.props.indices) {
                        val p = floor.props[pi]
                        if (!p.alive) continue
                        val dx = p.x - heroX; val dz = p.z - heroZ
                        if (dx * dx + dz * dz > propSq) continue
                        val py = floor.terrainHeightAtSim(p.x, p.z)
                        if (p.kind == PropKind.BARREL && l1 == null) {
                            drawCylinder(p.x, py + 0.34f, p.z, 0.54f, 0.68f, textures.wood, 1f, 1f, 1f, 0f)
                        } else {
                            drawBox(p.x, py + 0.32f, p.z, p.rotY * (PI.toFloat() / 180f), 0.58f, 0.64f, 0.58f, textures.crate, 1f, 1f, 1f, 0f)
                        }
                    }
                    for (ci in floor.chests.indices) {
                        val c = floor.chests[ci]
                        val dx = c.x - heroX; val dz = c.z - heroZ
                        if (dx * dx + dz * dz > propSq) continue
                        envRenderer.drawChest(lit, activeVp, c, floor.terrainHeightAtSim(c.x, c.z))
                    }
                    if (!isLevel1 || dbg.perfEnemiesEnabled) {
                        val enSq = 10.0f * 10.0f
                        for (ei in floor.enemies.indices) {
                            val e = floor.enemies[ei]
                            val dx = e.x - heroX; val dz = e.z - heroZ
                            if (dx * dx + dz * dz > enSq) continue
                            enemyRenderer.draw(lit, activeVp, textures, e, time, floor.terrainHeightAtSim(e.x, e.z))
                        }
                    }
                }
            }
            heroRenderer.draw(lit, activeVp, textures, simulation, heroPose, heroY)
        } finally {
            lit.activeShadowProgram = null
            activeVp = vpMatrix
            shadowMap.end(viewWidth, viewHeight)
        }
    }

    private fun beginLitPass(
        camEyeX: Float, camEyeY: Float, camEyeZ: Float,
        heroX: Float, heroZ: Float,
        ambR: Float, ambG: Float, ambB: Float,
        fogR: Float, fogG: Float, fogB: Float,
        fogStart: Float, fogEnd: Float,
        shadowStrength: Float,
        heroY: Float = 0f,
        moonIntensity: Float = 0.22f,
        exposure: Float = 1.05f,
        minBrightness: Float = 0.0f,
        shaderLightCount: Int = LitProgram.MAX_LIGHTS,
        lightShaderOptFlag: Float = 1f,
        normalMapsFlag: Float = 1f
    ) {
        GLES20.glUseProgram(lit.programId)
        lit.resetFrameState()
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
        GLES20.glUniformMatrix4fv(lit.uLightSpace, 1, false, shadowMap.lightSpaceMatrix, 0)
        GLES20.glUniform3f(lit.uKeyLightDir, ShadowMap.KEY_LIGHT_DIR[0], ShadowMap.KEY_LIGHT_DIR[1], ShadowMap.KEY_LIGHT_DIR[2])
        GLES20.glUniform3f(lit.uAmbient, ambR, ambG, ambB)
        GLES20.glUniform3f(lit.uFogColor, fogR, fogG, fogB)
        GLES20.glUniform3f(lit.uCameraPos, camEyeX, camEyeY, camEyeZ)
        GLES20.glUniform3f(lit.uHeroPos, heroX, heroY, heroZ)
        GLES20.glUniform3fv(lit.uLightPos, LitProgram.MAX_LIGHTS, lightPos, 0)
        GLES20.glUniform3fv(lit.uLightColor, LitProgram.MAX_LIGHTS, lightCol, 0)
        GLES20.glUniform1fv(lit.uLightRadius, LitProgram.MAX_LIGHTS, lightRad, 0)
        GLES20.glUniform1i(lit.uLightCount, shaderLightCount)
        GLES20.glUniform1f(lit.uLightShaderOpt, lightShaderOptFlag)
        GLES20.glUniform1f(lit.uNormalMapsEnabled, normalMapsFlag)
        GLES20.glUniform1f(lit.uFogStart, fogStart)
        GLES20.glUniform1f(lit.uFogEnd, fogEnd)
        GLES20.glUniform1f(lit.uShadowStrength, shadowStrength)
        GLES20.glUniform1f(lit.uShadowTexelSize, 1f / shadowMap.size)
        GLES20.glUniform1f(lit.uMoonIntensity, moonIntensity)
        GLES20.glUniform1f(lit.uExposure, exposure)
        GLES20.glUniform1f(lit.uMinBrightness, minBrightness)
        GLES20.glUniform1f(lit.uOpacity, 1.0f)
        GLES20.glUniform1i(lit.uTex, 0)
        GLES20.glUniform1i(lit.uNormalMap, 1)
        GLES20.glUniform1i(lit.uOrmMap, 2)
        GLES20.glUniform1i(lit.uShadowMap, 3)
        GLES20.glUniform1i(lit.uBayer, 4)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowMap.depthTexId)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE4)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.bayerTex)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun resetLightAndOcclusionState() {
        for (i in 0 until 7) {
            envSlotTorchIdx[i] = -1
            envSlotWeight[i] = 0f
        }
        cutawayController.reset()
    }

    private fun updateEnvTorchLightSlots(
        braziers: List<BrazierLight>,
        heroX: Float,
        heroZ: Float,
        time: Float,
        dt: Float,
        budget: Int,
        envRadM: Float
    ) {
        val fadeRate = dt / LEVEL1_CONFIG.lightFadeDurationSec.coerceAtLeast(0.05f)
        for (k in 0 until 7) {
            desiredTorchIdx[k] = -1
            desiredTorchDist[k] = Float.MAX_VALUE
        }
        if (budget > 0) {
            for (bi in braziers.indices) {
                val b = braziers[bi]
                if (!b.lit) continue
                val dx = b.x - heroX
                val dz = b.z - heroZ
                val dSq = dx * dx + dz * dz
                var insertAt = -1
                for (k in 0 until budget) {
                    if (dSq < desiredTorchDist[k]) {
                        insertAt = k
                        break
                    }
                }
                if (insertAt >= 0) {
                    for (k in budget - 1 downTo insertAt + 1) {
                        desiredTorchDist[k] = desiredTorchDist[k - 1]
                        desiredTorchIdx[k] = desiredTorchIdx[k - 1]
                    }
                    desiredTorchDist[insertAt] = dSq
                    desiredTorchIdx[insertAt] = bi
                }
            }
        }

        // Smoothly ramp existing slots toward 1 if still desired, else down to 0
        for (s in 0 until 7) {
            val idx = envSlotTorchIdx[s]
            if (idx < 0 || idx >= braziers.size || !braziers[idx].lit) {
                envSlotTorchIdx[s] = -1
                envSlotWeight[s] = 0f
                continue
            }
            var stillWanted = false
            for (k in 0 until budget) {
                if (desiredTorchIdx[k] == idx) {
                    stillWanted = true
                    break
                }
            }
            if (stillWanted) {
                envSlotWeight[s] = (envSlotWeight[s] + fadeRate).coerceAtMost(1f)
            } else {
                envSlotWeight[s] = (envSlotWeight[s] - fadeRate).coerceAtLeast(0f)
                if (envSlotWeight[s] <= 0.001f) envSlotTorchIdx[s] = -1
            }
        }

        // Fill empty slots with newly desired torches
        for (k in 0 until budget) {
            val want = desiredTorchIdx[k]
            if (want < 0) continue
            var alreadyAssigned = false
            for (s in 0 until 7) {
                if (envSlotTorchIdx[s] == want) {
                    alreadyAssigned = true
                    break
                }
            }
            if (alreadyAssigned) continue
            var freeSlot = -1
            for (s in 0 until 7) {
                if (envSlotTorchIdx[s] < 0) {
                    freeSlot = s
                    break
                }
            }
            if (freeSlot >= 0) {
                envSlotTorchIdx[freeSlot] = want
                envSlotWeight[freeSlot] = fadeRate.coerceAtMost(1f)
            }
        }

        // Upload slots 1..7 into uniform arrays
        for (s in 0 until 7) {
            val uIdx = (s + 1) * 3
            val ti = envSlotTorchIdx[s]
            val w = envSlotWeight[s]
            if (ti >= 0 && w > 0.005f) {
                val b = braziers[ti]
                val t1 = time * 5.7f + b.phase
                val t2 = time * 13.3f + b.phase * 1.9f
                val t3 = time * 23.1f + b.phase * 3.1f
                val fl = (0.93f + sin(t1) * 0.09f + sin(t2) * 0.05f + sin(t3) * 0.03f).coerceIn(0.74f, 1.18f)
                val swayX = sin(time * 4.2f + b.phase) * 0.06f
                val swayZ = cos(time * 3.6f + b.phase * 1.4f) * 0.06f
                val swayY = sin(time * 6.8f + b.phase * 2.1f) * 0.04f
                val warmth = ((fl - 0.74f) / 0.44f).coerceIn(0f, 1f)
                lightPos[uIdx] = b.x + (if (b.isFreeStanding) 0f else b.wallNormalX * 0.36f) + swayX
                lightPos[uIdx + 1] = b.mountY + 0.22f + swayY
                lightPos[uIdx + 2] = b.z + (if (b.isFreeStanding) 0f else b.wallNormalZ * 0.36f) + swayZ
                lightCol[uIdx] = 1.48f * fl * w
                lightCol[uIdx + 1] = (0.58f + warmth * 0.18f) * fl * w
                lightCol[uIdx + 2] = (0.16f + warmth * 0.14f) * fl * w
                lightRad[s + 1] = envRadM
            } else {
                lightRad[s + 1] = 0f
            }
        }
    }

    private fun drawLevel1DebugOverlays(
        l1: com.example.game.Level1Data,
        floor: com.example.game.DungeonFloor,
        heroX: Float,
        heroY: Float,
        heroZ: Float,
        dbg: Level1RuntimeDebugState
    ) {
        val cs = LEVEL1_CONFIG.cellSizeMeters
        if (dbg.showSectorGrid) {
            val secSizeM = l1.sectorSize * cs
            val gapM = l1.sectorGapCells * cs
            val stride = secSizeM + gapM
            val sectorOriginX = l1.sectorOriginXCells * cs
            val sectorOriginY = l1.sectorOriginYCells * cs
            val sectorsEndX = sectorOriginX + l1.sectorCols * secSizeM + (l1.sectorCols - 1).coerceAtLeast(0) * gapM
            val sectorsEndZ = sectorOriginY + l1.sectorRows * secSizeM + (l1.sectorRows - 1).coerceAtLeast(0) * gapM
            val worldW = l1.gridWidth * cs
            val worldH = l1.gridHeight * cs
            val baseOverlayY = floor.terrainHeightAtSim(heroX.coerceIn(0f, worldW), heroZ.coerceIn(0f, worldH)) + 0.07f

            // 1. Outer 2-cell margins (Left, Right, Top) in muted violet
            drawDebugRect(0f, 0f, sectorOriginX, sectorsEndZ, baseOverlayY, 0.12f, 0.70f, 0.42f, 0.94f, 0.65f)
            drawDebugRect(sectorsEndX, 0f, worldW, sectorsEndZ, baseOverlayY, 0.12f, 0.70f, 0.42f, 0.94f, 0.65f)
            drawDebugRect(0f, 0f, worldW, sectorOriginY, baseOverlayY, 0.12f, 0.70f, 0.42f, 0.94f, 0.65f)

            // 2. Bottom 8-cell damper zone in emerald/teal
            drawDebugRect(0f, sectorsEndZ, worldW, worldH, baseOverlayY + 0.01f, 0.16f, 0.24f, 0.90f, 0.62f, 0.78f)
            drawDebugLine(0f, baseOverlayY + 0.01f, sectorsEndZ, worldW, baseOverlayY + 0.01f, worldH, 0.09f, 0.24f, 0.90f, 0.62f, 0.45f)

            // 3. Inter-sector 2-cell road gaps in warm amber
            for (sc in 0 until l1.sectorCols - 1) {
                val gx0 = sectorOriginX + sc * stride + secSizeM
                val gx1 = gx0 + gapM
                drawDebugRect(gx0, sectorOriginY, gx1, sectorsEndZ, baseOverlayY + 0.01f, 0.10f, 0.98f, 0.72f, 0.22f, 0.62f)
            }
            for (sr in 0 until l1.sectorRows - 1) {
                val gz0 = sectorOriginY + sr * stride + secSizeM
                val gz1 = gz0 + gapM
                drawDebugRect(sectorOriginX, gz0, sectorsEndX, gz1, baseOverlayY + 0.01f, 0.10f, 0.98f, 0.72f, 0.22f, 0.62f)
            }

            // 4. Individual 14x14 sector bounds (cyan) + type letters (G, T, E, C, H, M)
            for (sr in 0 until l1.sectorRows) {
                val z0 = sectorOriginY + sr * stride
                val z1 = z0 + secSizeM
                for (sc in 0 until l1.sectorCols) {
                    val x0 = sectorOriginX + sc * stride
                    val x1 = x0 + secSizeM
                    val cx = (x0 + x1) * 0.5f
                    val cz = (z0 + z1) * 0.5f
                    val y = floor.terrainHeightAtSim(cx, cz) + 0.09f
                    drawDebugRect(x0, z0, x1, z1, y, 0.11f, 0.24f, 0.88f, 0.96f, 0.68f)

                    val sIdx = sr * l1.sectorCols + sc
                    val isMerged = sIdx in l1.mergedGraveSectorIndices
                    val kind = l1.sectorKinds.getOrNull(sIdx)
                    val letter = when {
                        isMerged -> 'M'
                        kind == SectorKind.GRAVES -> 'G'
                        kind == SectorKind.TREES -> 'T'
                        kind == SectorKind.CRYPT -> 'C'
                        kind == SectorKind.STOREHOUSE -> 'H'
                        else -> 'E'
                    }
                    val lr: Float; val lg: Float; val lb: Float
                    when (letter) {
                        'M' -> { lr = 1.00f; lg = 0.78f; lb = 0.22f }
                        'G' -> { lr = 0.92f; lg = 0.92f; lb = 0.96f }
                        'T' -> { lr = 0.36f; lg = 0.94f; lb = 0.44f }
                        'C' -> { lr = 0.98f; lg = 0.34f; lb = 0.28f }
                        'H' -> { lr = 0.98f; lg = 0.62f; lb = 0.22f }
                        else -> { lr = 0.62f; lg = 0.68f; lb = 0.74f }
                    }
                    drawDebugGlyph(letter, cx, y + 0.02f, cz, size = 2.0f, lineW = 0.24f, lr, lg, lb, 0.90f)
                }
            }

            // Highlight merged grave blocks (30x14 / 14x30) in bright gold
            for (gb in l1.graveBlocks) {
                if (gb.fenceMode == FenceMode.IRON) {
                    val gx0 = gb.cellX * cs
                    val gz0 = gb.cellY * cs
                    val gx1 = (gb.cellX + gb.widthCells) * cs
                    val gz1 = (gb.cellY + gb.heightCells) * cs
                    val gy = floor.terrainHeightAtSim((gx0 + gx1) * 0.5f, (gz0 + gz1) * 0.5f) + 0.11f
                    drawDebugRect(gx0, gz0, gx1, gz1, gy, 0.16f, 1.00f, 0.80f, 0.20f, 0.85f)
                }
            }
        }
        if (dbg.showCollisions) {
            val cull = 28f
            val degToRad = PI.toFloat() / 180f
            for (o in floor.obstacles) {
                if (!o.alive || hypot(o.x - heroX, o.z - heroZ) > cull) continue
                val y = floor.terrainHeightAtSim(o.x, o.z) + 0.09f
                val isFence = (o.kind == ObstacleKind.WOOD_FENCE || o.kind == ObstacleKind.IRON_FENCE) && o.gridX >= 0
                if (isFence) {
                    val postSize = o.fencePostHalf() * 2f
                    val railThick = o.fenceCollisionHalfThickness() * 2f
                    drawDebugBox(o.x, y, o.z, 0f, postSize, postSize, 0.98f, 0.28f, 0.24f, 0.85f)
                    if ((o.fenceMask and ObstacleSim.FENCE_N) != 0) drawDebugLine(o.x, y, o.z, o.x, y, o.z - o.cellHalfLen, railThick, 0.98f, 0.28f, 0.24f, 0.82f)
                    if ((o.fenceMask and ObstacleSim.FENCE_S) != 0) drawDebugLine(o.x, y, o.z, o.x, y, o.z + o.cellHalfLen, railThick, 0.98f, 0.28f, 0.24f, 0.82f)
                    if ((o.fenceMask and ObstacleSim.FENCE_W) != 0) drawDebugLine(o.x, y, o.z, o.x - o.cellHalfLen, y, o.z, railThick, 0.98f, 0.28f, 0.24f, 0.82f)
                    if ((o.fenceMask and ObstacleSim.FENCE_E) != 0) drawDebugLine(o.x, y, o.z, o.x + o.cellHalfLen, y, o.z, railThick, 0.98f, 0.28f, 0.24f, 0.82f)
                } else if (o.kind == ObstacleKind.TREE_TRUNK) {
                    drawRing(o.x, y, o.z, o.halfW, 0.96f, 0.82f, 0.24f, 0.85f)
                } else if (o.subBoxes.isNotEmpty()) {
                    val isGrave = o.kind == ObstacleKind.GRAVE_STONE
                    val r = if (isGrave) 0.30f else 0.96f
                    val g = if (isGrave) 0.96f else 0.42f
                    val b = if (isGrave) 0.44f else 0.28f
                    val cy = cos(o.rotY)
                    val sy = sin(o.rotY)
                    for (sb in o.subBoxes) {
                        val wx = o.x + sb.offsetX * cy + sb.offsetY * sy
                        val wz = o.z - sb.offsetX * sy + sb.offsetY * cy
                        drawDebugBoxOutline(wx, y, wz, o.rotY, sb.halfW, sb.halfL, 0.045f, r, g, b, 0.88f)
                    }
                } else {
                    val isGrave = o.kind == ObstacleKind.GRAVE_STONE
                    val r = if (isGrave) 0.30f else 0.96f
                    val g = if (isGrave) 0.96f else 0.42f
                    val b = if (isGrave) 0.44f else 0.28f
                    drawDebugBoxOutline(o.x, y, o.z, o.rotY, o.halfW, o.halfD, 0.045f, r, g, b, 0.85f)
                }
            }
            for (b in floor.braziers) {
                if (!b.isFreeStanding || hypot(b.x - heroX, b.z - heroZ) > cull) continue
                val y = floor.terrainHeightAtSim(b.x, b.z) + 0.09f
                drawRing(b.x, y, b.z, LEVEL1_CONFIG.standingTorchRadius, 1.0f, 0.68f, 0.18f, 0.88f)
            }
            for (p in floor.props) {
                if (!p.alive || hypot(p.x - heroX, p.z - heroZ) > cull) continue
                val y = floor.terrainHeightAtSim(p.x, p.z) + 0.09f
                drawDebugBoxOutline(
                    p.x, y, p.z, p.rotY * degToRad,
                    LEVEL1_CONFIG.crateHalfSize, LEVEL1_CONFIG.crateHalfSize,
                    0.045f, 0.96f, 0.56f, 0.18f, 0.85f
                )
            }
            for (c in floor.chests) {
                if (hypot(c.x - heroX, c.z - heroZ) > cull) continue
                val y = floor.terrainHeightAtSim(c.x, c.z) + 0.09f
                drawDebugBoxOutline(
                    c.x, y, c.z, c.yaw,
                    LEVEL1_CONFIG.chestHalfWidth, LEVEL1_CONFIG.chestHalfDepth,
                    0.045f, 0.98f, 0.82f, 0.22f, 0.88f
                )
            }
        }
        if (dbg.showAutoAimRadius) {
            val aimR = simulation.currentAutoAimRadiusMeters()
            drawRing(heroX, heroY + 0.08f, heroZ, aimR, 0.34f, 0.96f, 0.58f, 0.78f)
        }
    }

    private fun drawDebugLine(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, width: Float, r: Float, g: Float, b: Float, a: Float) {
        val dx = x1 - x0
        val dz = z1 - z0
        val len = hypot(dx, dz)
        if (len < 0.01f) return
        val yaw = atan2(dx, dz)
        drawGroundSprite((x0 + x1) * 0.5f, (y0 + y1) * 0.5f, (z0 + z1) * 0.5f, width, len, yaw, textures.white, r, g, b, a)
    }

    private fun drawDebugRect(minX: Float, minZ: Float, maxX: Float, maxZ: Float, y: Float, w: Float, r: Float, g: Float, b: Float, a: Float) {
        drawDebugLine(minX, y, minZ, maxX, y, minZ, w, r, g, b, a)
        drawDebugLine(maxX, y, minZ, maxX, y, maxZ, w, r, g, b, a)
        drawDebugLine(maxX, y, maxZ, minX, y, maxZ, w, r, g, b, a)
        drawDebugLine(minX, y, maxZ, minX, y, minZ, w, r, g, b, a)
    }

    private fun drawDebugGlyphSeg(
        cx: Float, y: Float, cz: Float,
        rx: Float, rz: Float, ux: Float, uz: Float,
        size: Float, lineW: Float, r: Float, g: Float, b: Float, a: Float,
        nx0: Float, ny0: Float, nx1: Float, ny1: Float
    ) {
        val wx0 = cx + (nx0 * rx + ny0 * ux) * size
        val wz0 = cz + (nx0 * rz + ny0 * uz) * size
        val wx1 = cx + (nx1 * rx + ny1 * ux) * size
        val wz1 = cz + (nx1 * rz + ny1 * uz) * size
        drawDebugLine(wx0, y, wz0, wx1, y, wz1, lineW, r, g, b, a)
    }

    private fun drawDebugGlyph(ch: Char, cx: Float, y: Float, cz: Float, size: Float, lineW: Float, r: Float, g: Float, b: Float, a: Float) {
        // Screen-aligned basis on ground plane matching isometric camera eye (+1, +1)
        val rx = 0.70710677f
        val rz = -0.70710677f
        val ux = -0.70710677f
        val uz = -0.70710677f
        when (ch) {
            'G' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.65f, 1f, -0.65f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.65f, 1f, -0.65f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.65f, -1f, 0.65f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.65f, -1f, 0.65f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.65f, 0f, 0.05f, 0f)
            }
            'T' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.80f, 1f, 0.80f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0f, 1f, 0f, -1f)
            }
            'E' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.60f, 1f, -0.60f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.60f, 1f, 0.65f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.60f, 0f, 0.45f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.60f, -1f, 0.65f, -1f)
            }
            'C' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.65f, 1f, -0.60f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.60f, 1f, -0.60f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.60f, -1f, 0.65f, -1f)
            }
            'H' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.65f, 1f, -0.65f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.65f, 1f, 0.65f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.65f, 0f, 0.65f, 0f)
            }
            'M' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.80f, -1f, -0.80f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.80f, 1f, 0f, -0.15f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0f, -0.15f, 0.80f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.80f, 1f, 0.80f, -1f)
            }
            '.' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.15f, -0.95f, 0.15f, -0.95f)
            }
            '0' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, 0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, 0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, -1f, -0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, -1f, -0.55f, 1f)
            }
            '1' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0f, 1f, 0f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.30f, 0.55f, 0f, 1f)
            }
            '2' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, 0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, 0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 0f, -0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 0f, -0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, -1f, 0.55f, -1f)
            }
            '3' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, 0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, 0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.35f, 0f, 0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, -1f, 0.55f, -1f)
            }
            '4' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, -0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 0f, 0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, 0.55f, -1f)
            }
            '5' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, -0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, -0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 0f, 0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 0f, 0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, -1f, 0.55f, -1f)
            }
            '6' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, -0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, -0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 0f, 0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 0f, 0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, -1f, 0.55f, -1f)
            }
            '7' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, 0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, 0.55f, -1f)
            }
            '8' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, 0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, 0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, -1f, -0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, -1f, -0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 0f, 0.55f, 0f)
            }
            '9' -> {
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, 0.55f, 1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, 0.55f, 1f, 0.55f, -1f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 1f, -0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, 0f, 0.55f, 0f)
                drawDebugGlyphSeg(cx, y, cz, rx, rz, ux, uz, size, lineW, r, g, b, a, -0.55f, -1f, 0.55f, -1f)
            }
        }
    }

    private fun drawDebugBox(cx: Float, y: Float, cz: Float, yaw: Float, sx: Float, sz: Float, r: Float, g: Float, b: Float, a: Float) {
        drawGroundSprite(cx, y, cz, sx, sz, yaw, textures.white, r, g, b, a)
    }

    private fun drawDebugBoxOutline(cx: Float, y: Float, cz: Float, yaw: Float, halfW: Float, halfD: Float, w: Float, r: Float, g: Float, b: Float, a: Float) {
        val cy = cos(yaw)
        val sy = sin(yaw)
        val p0x = cx + (-halfW) * cy + (-halfD) * sy
        val p0z = cz - (-halfW) * sy + (-halfD) * cy
        val p1x = cx + halfW * cy + (-halfD) * sy
        val p1z = cz - halfW * sy + (-halfD) * cy
        val p2x = cx + halfW * cy + halfD * sy
        val p2z = cz - halfW * sy + halfD * cy
        val p3x = cx + (-halfW) * cy + halfD * sy
        val p3z = cz - (-halfW) * sy + halfD * cy
        drawDebugLine(p0x, y, p0z, p1x, y, p1z, w, r, g, b, a)
        drawDebugLine(p1x, y, p1z, p2x, y, p2z, w, r, g, b, a)
        drawDebugLine(p2x, y, p2z, p3x, y, p3z, w, r, g, b, a)
        drawDebugLine(p3x, y, p3z, p0x, y, p0z, w, r, g, b, a)
    }

    private fun drawHero(pose: HeroPose, dt: Float, groundY: Float = 0f) {
        heroRenderer.draw(lit, vpMatrix, textures, simulation, pose, groundY)
        weaponTrailRenderer.update(
            pose = pose,
            heroRenderer = heroRenderer,
            heroX = simulation.hero.x,
            heroZ = simulation.hero.z,
            dtRaw = dt,
            generationId = simulation.floor.generationId
        )
    }

    private fun drawObstaclePartBox(
        o: ObstacleSim, cy: Float, sy: Float,
        breaking: Boolean, bt: Float, shakeX: Float, shakeZ: Float,
        scaleFade: Float, dropY: Float, spreadMul: Float,
        ox: Float, oy: Float, oz: Float, sx: Float, syDim: Float, sz: Float,
        texId: Int, r: Float, g: Float, b: Float, spec: Float,
        extraYaw: Float = 0f, pitchDeg: Float = 0f, rollDeg: Float = 0f
    ) {
        val lox = ox * spreadMul
        val loz = oz * spreadMul
        val wx = o.x + shakeX + lox * cy + loz * sy
        val wz = o.z + shakeZ - lox * sy + loz * cy
        val wy = (oy * scaleFade - dropY).coerceAtLeast(0.03f)
        val bPitch = if (breaking) pitchDeg + (if (oz >= 0f) 1f else -1f) * bt * 58f else pitchDeg
        val bRoll = if (breaking) rollDeg + (if (ox >= 0f) -1f else 1f) * bt * 48f else rollDeg
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wx, wy, wz)
        val yDeg = (o.rotY + extraYaw) * (180f / PI.toFloat())
        if (yDeg != 0f) Matrix.rotateM(modelMatrix, 0, yDeg, 0f, 1f, 0f)
        if (bPitch != 0f) Matrix.rotateM(modelMatrix, 0, bPitch, 1f, 0f, 0f)
        if (bRoll != 0f) Matrix.rotateM(modelMatrix, 0, bRoll, 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, sx * scaleFade, syDim * scaleFade, sz * scaleFade)
        lit.draw(cube, modelMatrix, activeVp, texId, r, g, b, spec, if (o.hitShake > 0.08f && !breaking) 0.18f else 0f)
    }

    private fun drawObstacle(o: ObstacleSim, time: Float) {
        if (!o.alive && o.breakAnim >= 1f) {
            if (o.isDestructible) envRenderer.drawObstacleDebris(lit, activeVp, o)
            return
        }
        val breaking = !o.alive
        val bt = if (breaking) o.breakAnim.coerceIn(0f, 1f) else 0f
        val shakeX = if (o.hitShake > 0f && !breaking) sin(time * 68f + o.id) * 0.045f * (o.hitShake / 0.16f) else 0f
        val shakeZ = if (o.hitShake > 0f && !breaking) cos(time * 54f + o.id) * 0.032f * (o.hitShake / 0.16f) else 0f
        val scaleFade = if (breaking) (1f - bt * 0.72f).coerceAtLeast(0.18f) else 1f
        val dropY = if (breaking) bt * bt * 0.42f else 0f
        val spreadMul = if (breaking) 1f + bt * 0.95f else 1f
        val cy = cos(o.rotY)
        val sy = sin(o.rotY)

        val w = o.halfW * 2f
        val d = o.halfD * 2f
        when (o.kind) {
            ObstacleKind.RUBBLE -> {
                drawObstaclePartBox(o, cy, sy, breaking, bt, shakeX, shakeZ, scaleFade, dropY, spreadMul, 0f, 0.11f, 0f, w * 0.96f, 0.22f, d * 0.96f, textures.stoneFloor, 0.46f, 0.43f, 0.40f, 0.04f)
                drawObstaclePartBox(o, cy, sy, breaking, bt, shakeX, shakeZ, scaleFade, dropY, spreadMul, -w * 0.22f, 0.24f, -d * 0.10f, w * 0.46f, 0.30f, d * 0.54f, textures.stoneWall, 0.62f, 0.58f, 0.54f, 0.06f, 0.25f, 8f, -11f)
                drawObstaclePartBox(o, cy, sy, breaking, bt, shakeX, shakeZ, scaleFade, dropY, spreadMul, w * 0.20f, 0.22f, d * 0.12f, w * 0.42f, 0.26f, d * 0.48f, textures.stoneWall, 0.54f, 0.50f, 0.46f, 0.05f, -0.35f, -10f, 12f)
                drawObstaclePartBox(o, cy, sy, breaking, bt, shakeX, shakeZ, scaleFade, dropY, spreadMul, 0.02f, 0.38f, -0.02f, w * 0.34f, 0.22f, d * 0.38f, textures.stoneWall, 0.70f, 0.66f, 0.60f, 0.08f, 0.52f, 14f, 9f)
                drawObstaclePartBox(o, cy, sy, breaking, bt, shakeX, shakeZ, scaleFade, dropY, spreadMul, -w * 0.14f, 0.14f, d * 0.30f, w * 0.24f, 0.16f, d * 0.26f, textures.stoneFloor, 0.50f, 0.46f, 0.44f, 0.04f, 0.9f, -6f, 5f)
            }
            else -> envRenderer.drawLevel1Obstacle(lit, activeVp, o, simulation.floor.terrainHeightAtSim(o.x, o.z), time)
        }
    }

    private fun drawStaticLit(mesh: GlMesh, texId: Int, r: Float, g: Float, b: Float, spec: Float) {
        lit.draw(mesh, identityMatrix, activeVp, texId, r, g, b, spec, 0f)
    }

    private fun drawBox(
        x: Float, y: Float, z: Float, yawRad: Float,
        sx: Float, sy: Float, sz: Float,
        texId: Int, r: Float, g: Float, b: Float,
        spec: Float, hitFlash: Float = 0f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (yawRad != 0f) Matrix.rotateM(modelMatrix, 0, yawRad * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        lit.draw(cube, modelMatrix, activeVp, texId, r, g, b, spec, hitFlash)
    }

    private fun drawCylinder(
        x: Float, y: Float, z: Float, diam: Float, height: Float,
        texId: Int, r: Float, g: Float, b: Float, spec: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, diam, height, diam)
        lit.draw(cylinder, modelMatrix, activeVp, texId, r, g, b, spec, 0f)
    }

    private fun drawUnlitMesh(mesh: GlMesh) {
        if (mesh.vertexCount == 0) return
        mesh.drawUnlit(unlit)
        perfProfiler.recordCurrentStageDraw(1, mesh.vertexCount / 3)
    }

    private fun drawGroundSprite(
        x: Float, y: Float, z: Float, sx: Float, sz: Float, yawRad: Float,
        texId: Int, r: Float, g: Float, b: Float, a: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (yawRad != 0f) Matrix.rotateM(modelMatrix, 0, yawRad * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, 1f, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, r, g, b, a)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        drawUnlitMesh(groundQuad)
    }

    private fun drawVerticalSprite(
        x: Float, y: Float, z: Float, sx: Float, sy: Float, yawRad: Float,
        texId: Int, r: Float, g: Float, b: Float, a: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, yawRad * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, r, g, b, a)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        drawUnlitMesh(verticalQuad)
    }

    private fun drawRing(x: Float, y: Float, z: Float, radius: Float, r: Float, g: Float, b: Float, a: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, r, g, b, a)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.white)
        drawUnlitMesh(fullRing)
    }

    private fun drawSector(
        mesh: GlMesh,
        x: Float, y: Float, z: Float,
        radius: Float, yawRad: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, yawRad * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, r, g, b, a)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.white)
        drawUnlitMesh(mesh)
    }

    private fun drawSoftParticles(camBillboardYaw: Float, isLevel1: Boolean = false) {
        val floor = simulation.floor
        val particles = simulation.particles
        for (pti in particles.indices) {
            val pt = particles[pti]
            if (pt.kind != ParticleKind.DUST && pt.kind != ParticleKind.SMOKE && pt.kind != ParticleKind.MIST) continue
            val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
            val env = if (frac > 0.80f) (1f - frac) / 0.20f else frac / 0.80f
            val alpha = (pt.alpha * env).coerceIn(0f, 0.72f)
            if (alpha <= 0.01f) continue
            val s = pt.size * (1f + (1f - frac) * pt.growRate)
            val groundOffset = if (isLevel1) floor.terrainHeightAtSim(pt.x, pt.z) else 0f
            drawVerticalSprite(pt.x, (pt.y + groundOffset - s * 0.42f).coerceAtLeast(groundOffset + 0.01f), pt.z, s, s * 0.88f, camBillboardYaw, textures.smokePuff, pt.r, pt.g, pt.b, alpha)
        }
    }

    private fun drawSparkStreak(pt: ParticleSim, groundOffset: Float = 0f) {
        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
        val horiz = hypot(pt.vx, pt.vz)
        val speed = hypot(horiz, pt.vy)
        val yawDeg = atan2(pt.vx, pt.vz) * (180f / PI.toFloat())
        val pitchDeg = if (speed > 0.1f) -atan2(pt.vy, horiz) * (180f / PI.toFloat()) else 0f
        val len = pt.size * (2.6f + speed * 0.55f).coerceAtMost(8.5f) * (0.4f + frac * 0.6f)
        val thick = pt.size * (0.55f + frac * 0.45f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, pt.x, pt.y + groundOffset, pt.z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, thick, thick, len)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, pt.r, pt.g, pt.b, (pt.alpha * frac).coerceIn(0f, 1f))
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.white)
        drawUnlitMesh(cube)
    }

    private fun drawSlashEffect(s: com.example.game.SlashEffectSim, groundOffset: Float = 0f) {
        val frac = (s.life / s.maxLife).coerceIn(0f, 1f)
        val env = sin(frac * PI).toFloat().coerceIn(0f, 1f)
        val alpha = (s.alpha * env).coerceIn(0f, 0.85f)
        if (alpha <= 0.01f) return
        if (s.isThrust) {
            val yawDeg = s.yaw * (180f / PI.toFloat())
            val len = s.radius * (0.68f + (1f - frac) * 0.42f)
            val width = 0.28f
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.thrustStreak)
            GLES20.glUniform4f(unlit.uColor, s.r, s.g, s.b, alpha)
            for (pass in 0..1) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, s.x, s.height + groundOffset, s.z)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.translateM(modelMatrix, 0, 0f, 0f, len * 0.50f)
                if (pass == 1) Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
                Matrix.scaleM(modelMatrix, 0, width, 1f, len)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
                drawUnlitMesh(groundQuad)
            }
            return
        }
        val mesh = if (s.fullCircle) fullRing else slashArc
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, s.x, s.height + groundOffset, s.z)
        Matrix.rotateM(modelMatrix, 0, s.yaw * (180f / PI.toFloat()), 0f, 1f, 0f)
        if (!s.fullCircle && s.tiltDeg != 0f) {
            Matrix.rotateM(modelMatrix, 0, s.tiltDeg, 0f, 0f, 1f)
        }
        val spin = if (s.fullCircle) {
            (if (s.reverse) 1f else -1f) * (1f - frac) * 260f
        } else {
            (1f - frac) * (if (s.reverse) -38f else 38f)
        }
        Matrix.rotateM(modelMatrix, 0, spin, 0f, 1f, 0f)
        val sc = s.radius * (0.90f + (1f - frac) * 0.14f)
        Matrix.scaleM(modelMatrix, 0, if (s.reverse) -sc else sc, 1f, sc)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.slashStreak)
        GLES20.glUniform4f(unlit.uColor, s.r, s.g, s.b, alpha)
        drawUnlitMesh(mesh)
    }

    private fun rarityR(rarity: ItemRarity): Float = when (rarity) {
        ItemRarity.WORN -> 0.68f
        ItemRarity.FORGED -> 0.82f
        ItemRarity.MASTERWORK -> 0.92f
        ItemRarity.RELIC -> 0.92f
    }

    private fun rarityG(rarity: ItemRarity): Float = when (rarity) {
        ItemRarity.WORN -> 0.64f
        ItemRarity.FORGED -> 0.86f
        ItemRarity.MASTERWORK -> 0.70f
        ItemRarity.RELIC -> 0.30f
    }

    private fun rarityB(rarity: ItemRarity): Float = when (rarity) {
        ItemRarity.WORN -> 0.60f
        ItemRarity.FORGED -> 0.92f
        ItemRarity.MASTERWORK -> 0.26f
        ItemRarity.RELIC -> 0.22f
    }

    private fun projectWorldToNormScreenInto(wx: Float, wy: Float, wz: Float, outXY: FloatArray): Boolean {
        tmpVecIn[0] = wx; tmpVecIn[1] = wy; tmpVecIn[2] = wz; tmpVecIn[3] = 1f
        Matrix.multiplyMV(tmpVecOut, 0, vpMatrix, 0, tmpVecIn, 0)
        val w = tmpVecOut[3]
        if (w <= 0.05f) return false
        val nx = (tmpVecOut[0] / w) * 0.5f + 0.5f
        val ny = 0.5f - (tmpVecOut[1] / w) * 0.5f
        if (nx < -0.1f || nx > 1.1f || ny < -0.1f || ny > 1.1f) return false
        outXY[0] = nx
        outXY[1] = ny
        return true
    }

    private companion object {
        const val TARGET_FRAME_NS = 16_666_667L
    }
}

@Composable
fun IsometricGameView(
    simulation: DungeonSimulation,
    onHudSnapshot: (HudSnapshot) -> Unit,
    modifier: Modifier = Modifier,
    greyboxMode: Boolean = false,
    heroPreview: HeroPreviewController = remember { HeroPreviewController() },
    debugLevel1Enabled: Boolean = false,
    level1DebugState: Level1RuntimeDebugState = Level1RuntimeDebugState(),
    qualityMode: QualityMode = QualityMode.MAX,
    soakTestLogger: SoakTestLogger = remember { SoakTestLogger() }
) {
    // Recreate EGL surface only when initial MSAA sample preset changes (MAX/AUTO = 4x, ECO = off)
    val initialMsaaSamples = if (qualityMode == QualityMode.ECO) 0 else 4
    key(initialMsaaSamples) {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val renderer = remember {
            IsometricGLRenderer(
                context = context.applicationContext,
                simulation = simulation,
                onHudSnapshot = onHudSnapshot,
                greyboxMode = greyboxMode,
                heroPreview = heroPreview,
                debugLevel1Enabled = debugLevel1Enabled,
                level1DebugState = level1DebugState,
                qualityMode = qualityMode,
                soakTestLogger = soakTestLogger
            )
        }
        val glView = remember {
            GLSurfaceView(context).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(MsaaEglConfigChooser(preferredSamples = initialMsaaSamples))
                preserveEGLContextOnPause = true
                setRenderer(renderer)
                renderMode = if (level1DebugState.perfChoreographerPacing) {
                    GLSurfaceView.RENDERMODE_WHEN_DIRTY
                } else {
                    GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            }
        }

        // Track full layout size so renderScale can switch between 1.0f and 0.75f safely
        DisposableEffect(glView, renderer) {
            var displayW = 0
            var displayH = 0
            var lastAppliedScale = 1.0f
            var lastAppliedRate = -1
            var lastChoreoMode = level1DebugState.perfChoreographerPacing
            var lastRenderNs = 0L
            var active = true

            fun applySurfaceScalingAndRate() {
                val scale = renderer.currentRenderScale
                if (displayW > 0 && displayH > 0 && kotlin.math.abs(scale - lastAppliedScale) > 0.01f) {
                    lastAppliedScale = scale
                    try {
                        if (scale >= 0.99f) {
                            glView.holder.setSizeFromLayout()
                        } else {
                            val rw = (displayW * scale).toInt().coerceAtLeast(1)
                            val rh = (displayH * scale).toInt().coerceAtLeast(1)
                            glView.holder.setFixedSize(rw, rh)
                        }
                    } catch (_: Throwable) {
                        // Ignore surface resize failures during teardown
                    }
                }
                val dbg = renderer.level1DebugState
                val desiredRate = renderer.currentTargetFps
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && dbg.perfSurfaceFrameRate) {
                    if (desiredRate != lastAppliedRate && glView.holder.surface?.isValid == true) {
                        lastAppliedRate = desiredRate
                        try {
                            glView.holder.surface.setFrameRate(
                                desiredRate.toFloat(),
                                Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                            )
                        } catch (_: Throwable) {
                            // Ignore on emulators/devices lacking frame-rate control
                        }
                    }
                } else if (!dbg.perfSurfaceFrameRate && lastAppliedRate != 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    lastAppliedRate = 0
                    try {
                        if (glView.holder.surface?.isValid == true) {
                            glView.holder.surface.setFrameRate(0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                        }
                    } catch (_: Throwable) {
                        // Ignore
                    }
                }
            }

            val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (v.width > 0 && v.height > 0) {
                    displayW = v.width
                    displayH = v.height
                    applySurfaceScalingAndRate()
                }
            }
            glView.addOnLayoutChangeListener(layoutListener)

            val choreographer = Choreographer.getInstance()
            val frameCallback = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (!active) return
                    val useChoreo = renderer.level1DebugState.perfChoreographerPacing
                    if (useChoreo != lastChoreoMode) {
                        lastChoreoMode = useChoreo
                        glView.renderMode = if (useChoreo) {
                            GLSurfaceView.RENDERMODE_WHEN_DIRTY
                        } else {
                            GLSurfaceView.RENDERMODE_CONTINUOUSLY
                        }
                    }
                    applySurfaceScalingAndRate()
                    if (useChoreo) {
                        val targetFps = renderer.currentTargetFps.coerceAtLeast(1)
                        val minIntervalNs = (1_000_000_000L / targetFps) - 2_000_000L
                        if (lastRenderNs == 0L || frameTimeNanos - lastRenderNs >= minIntervalNs) {
                            lastRenderNs = frameTimeNanos
                            renderer.notifyRenderScheduled(frameTimeNanos)
                            glView.requestRender()
                        }
                    }
                    choreographer.postFrameCallback(this)
                }
            }

            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        active = true
                        glView.onResume()
                        lastRenderNs = 0L
                        choreographer.removeFrameCallback(frameCallback)
                        choreographer.postFrameCallback(frameCallback)
                    }
                    Lifecycle.Event.ON_PAUSE -> {
                        active = false
                        choreographer.removeFrameCallback(frameCallback)
                        renderer.onHostPaused()
                        glView.onPause()
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                choreographer.postFrameCallback(frameCallback)
            }

            onDispose {
                active = false
                choreographer.removeFrameCallback(frameCallback)
                glView.removeOnLayoutChangeListener(layoutListener)
                lifecycleOwner.lifecycle.removeObserver(observer)
                renderer.onHostPaused()
                glView.onPause()
            }
        }

        AndroidView(
            factory = { glView },
            update = {
                renderer.greyboxMode = greyboxMode
                renderer.debugLevel1Enabled = debugLevel1Enabled
                renderer.level1DebugState = level1DebugState
                renderer.qualityMode = qualityMode
            },
            modifier = modifier
        )
    }
}
