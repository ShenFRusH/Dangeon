package com.example.gl

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.game.BrazierLight
import com.example.game.DungeonSimulation
import com.example.game.EnemyAiState
import com.example.game.EnemySim
import com.example.game.LEVEL1_CONFIG
import com.example.game.LootKind
import com.example.game.ObstacleKind
import com.example.game.ObstacleSim
import com.example.game.ParticleKind
import com.example.game.ParticleSim
import com.example.game.PropKind
import com.example.game.PropSim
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
    @Volatile var debugLevel1Enabled: Boolean = false
) : GLSurfaceView.Renderer {

    private lateinit var lit: LitProgram
    private lateinit var unlit: UnlitProgram
    private lateinit var terrainProgram: TerrainProgram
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

    private val lightPos = FloatArray(18)
    private val lightCol = FloatArray(18)
    private val lightRad = FloatArray(6)
    private val nearestBrazierIdx = IntArray(5)
    private val nearestBrazierDist = FloatArray(5)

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
    private var lastHudEmitMs = 0L
    private var fpsFrameCount = 0
    private var fpsWindowStartMs = 0L
    private var currentFps = 60

    private val previewPose = HeroPose()
    private val previewOrtho = FloatArray(16)
    private var previewTime = 0f
    private var wasHeroPreview = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glClearColor(0.035f, 0.027f, 0.027f, 1f)

        GlTextureHelper.refreshAnisotropy()
        lit = LitProgram()
        unlit = UnlitProgram()
        terrainProgram = TerrainProgram()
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
        lastFrameMs = SystemClock.uptimeMillis()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        lastAppliedFov = -1f
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 40L)) / 1000f
        lastFrameMs = now
        fpsFrameCount++
        if (fpsWindowStartMs == 0L) fpsWindowStartMs = now
        val fpsElapsed = now - fpsWindowStartMs
        if (fpsElapsed >= 400L) {
            currentFps = ((fpsFrameCount * 1000L) / fpsElapsed).toInt().coerceIn(0, 240)
            fpsFrameCount = 0
            fpsWindowStartMs = now
        }

        simulation.step(dt)

        var pendingSnapshot: HudSnapshot? = null

        synchronized(simulation.lock) {
            if (heroPreview.active) {
                renderHeroPreviewFrame(dt)
                wasHeroPreview = true
                lastAppliedFov = -1f
                if (now - lastHudEmitMs >= 120L) {
                    lastHudEmitMs = now
                    pendingSnapshot = simulation.buildHudSnapshot { _, _, _ -> null }.copy(fps = currentFps)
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
                    cemeteryMeshes = MeshBuilder.buildCemeteryMeshes(l1)
                } else {
                    cemeteryMeshes = null
                    dungeonMeshes = MeshBuilder.buildGreyboxArena(floor)
                }
                builtGenerationId = floor.generationId
                camX = hero.x
                camZ = hero.z
                camY = floor.terrainHeightAtSim(hero.x, hero.z)
                camInitialized = true
            }

            val heroGroundY = floor.terrainHeightAtSim(hero.x, hero.z)
            val torchTarget = if (hero.torchActive) 1f else 0f
            val torchRate = 1f / LEVEL1_CONFIG.torchSwapDurationSec.coerceAtLeast(0.05f)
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

            Matrix.setLookAtM(
                viewMatrix, 0,
                camEyeX, camEyeY, camEyeZ,
                camX + shakeX * 0.5f, camY + 0.55f, camZ,
                0f, 1f, 0f
            )
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
            activeVp = vpMatrix

            val heroPose = heroAnimator.update(simulation, dt)
            lit.resetDrawCalls()
            var extraDrawCalls = 0

            if (greyboxMode) {
                renderGreyboxFrame(camEyeX, camEyeY, camEyeZ, heroPose, dt)
                if (now - lastHudEmitMs >= 38L) {
                    lastHudEmitMs = now
                    pendingSnapshot = simulation.buildHudSnapshot(
                        drawCalls = lit.drawCalls,
                        vramMiB = vramMiB,
                        includeLevel1Debug = debugLevel1Enabled,
                        projectToScreen = ::projectWorldToNormScreen
                    ).copy(fps = currentFps)
                }
                return@synchronized
            }

            // Real-time directional shadow pass before clearing the main framebuffer
            if (shadowMap.isAvailable) {
                renderShadowPass(hero.x, heroGroundY, hero.z, heroPose, time, includeWorldProps = true)
            }

            val isLevel1 = l1 != null
            val clearR = if (isLevel1) 0.06f else biome.fogR
            val clearG = if (isLevel1) 0.07f else biome.fogG
            val clearB = if (isLevel1) 0.09f else biome.fogB
            GLES20.glClearColor(clearR, clearG, clearB, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            // Setup 6 point lights: 0 = hero lantern/torch, 1..5 = nearest lit torches
            val heroFlicker = 1.0f + sin(time * 5.7f) * 0.045f + sin(time * 13.3f) * 0.025f + sin(time * 23.1f) * 0.015f
            val heroSwayX = sin(time * 3.1f) * 0.05f
            val heroSwayZ = cos(time * 2.7f) * 0.05f
            if (isLevel1) {
                val tb = torchLightBlend
                val useTip = hero.torchActive && heroRenderer.hasTorchTip
                lightPos[0] = if (useTip) heroRenderer.torchTipX else hero.x + heroSwayX
                lightPos[1] = if (useTip) heroRenderer.torchTipY else heroGroundY + 1.65f + sin(time * 4.3f) * 0.03f
                lightPos[2] = if (useTip) heroRenderer.torchTipZ else hero.z + heroSwayZ
                val dimK = 0.24f
                val k = dimK + (1.42f - dimK) * tb
                lightCol[0] = biome.torchR * k * heroFlicker
                lightCol[1] = biome.torchG * (k * 0.90f) * heroFlicker
                lightCol[2] = biome.torchB * (dimK * 1.15f + (0.95f - dimK * 1.15f) * tb) * heroFlicker
                lightRad[0] = LEVEL1_CONFIG.torchDimLightRadius +
                    (LEVEL1_CONFIG.torchLitLightRadius - LEVEL1_CONFIG.torchDimLightRadius) * tb
            } else {
                lightPos[0] = hero.x + heroSwayX
                lightPos[1] = heroGroundY + 1.88f + sin(time * 4.3f) * 0.04f
                lightPos[2] = hero.z + heroSwayZ
                lightCol[0] = biome.torchR * 1.46f * heroFlicker
                lightCol[1] = biome.torchG * 1.40f * (heroFlicker * 0.98f + 0.02f)
                lightCol[2] = biome.torchB * 1.32f * heroFlicker * heroFlicker
                lightRad[0] = 9.8f
            }

            for (k in 0 until 5) {
                nearestBrazierIdx[k] = -1
                nearestBrazierDist[k] = Float.MAX_VALUE
            }
            val braziers = floor.braziers
            for (bi in braziers.indices) {
                val b = braziers[bi]
                if (!b.lit) continue
                val dx = b.x - hero.x
                val dz = b.z - hero.z
                val dSq = dx * dx + dz * dz
                var insertAt = -1
                for (k in 0 until 5) {
                    if (dSq < nearestBrazierDist[k]) {
                        insertAt = k
                        break
                    }
                }
                if (insertAt >= 0) {
                    for (k in 4 downTo insertAt + 1) {
                        nearestBrazierDist[k] = nearestBrazierDist[k - 1]
                        nearestBrazierIdx[k] = nearestBrazierIdx[k - 1]
                    }
                    nearestBrazierDist[insertAt] = dSq
                    nearestBrazierIdx[insertAt] = bi
                }
            }
            // Up to 5 nearest lit torches (indices 1..5 in shader alongside player torch at index 0)
            for (i in 0 until 5) {
                val idx = (i + 1) * 3
                val encoded = nearestBrazierIdx[i]
                when {
                    encoded >= 0 -> {
                        val b = braziers[encoded]
                        val t1 = time * 5.7f + b.phase
                        val t2 = time * 13.3f + b.phase * 1.9f
                        val t3 = time * 23.1f + b.phase * 3.1f
                        val fl = (0.93f + sin(t1) * 0.09f + sin(t2) * 0.05f + sin(t3) * 0.03f).coerceIn(0.74f, 1.18f)
                        val swayX = sin(time * 4.2f + b.phase) * 0.06f
                        val swayZ = cos(time * 3.6f + b.phase * 1.4f) * 0.06f
                        val swayY = sin(time * 6.8f + b.phase * 2.1f) * 0.04f
                        val warmth = ((fl - 0.74f) / 0.44f).coerceIn(0f, 1f)
                        lightPos[idx] = b.x + (if (b.isFreeStanding) 0f else b.wallNormalX * 0.36f) + swayX
                        lightPos[idx + 1] = b.mountY + 0.22f + swayY
                        lightPos[idx + 2] = b.z + (if (b.isFreeStanding) 0f else b.wallNormalZ * 0.36f) + swayZ
                        lightCol[idx] = 1.42f * fl
                        lightCol[idx + 1] = (0.56f + warmth * 0.18f) * fl
                        lightCol[idx + 2] = (0.16f + warmth * 0.14f) * fl
                        lightRad[i + 1] = if (isLevel1) LEVEL1_CONFIG.envTorchLightRadius else 7.8f
                    }
                    else -> {
                        lightRad[i + 1] = 0f
                    }
                }
            }

            val ambR = if (isLevel1) 0.15f else biome.ambientR
            val ambG = if (isLevel1) 0.16f else biome.ambientG
            val ambB = if (isLevel1) 0.20f else biome.ambientB
            val fogStart = if (isLevel1) {
                LEVEL1_CONFIG.fogStartDim + (LEVEL1_CONFIG.fogStartTorch - LEVEL1_CONFIG.fogStartDim) * torchLightBlend
            } else 8.2f
            val fogEnd = if (isLevel1) {
                LEVEL1_CONFIG.fogEndDim + (LEVEL1_CONFIG.fogEndTorch - LEVEL1_CONFIG.fogEndDim) * torchLightBlend
            } else 15.8f
            val shadowStrength = if (shadowMap.isAvailable) 0.78f else 0f

            // Level 1 multi-texture terrain heightmap pass
            val cm = cemeteryMeshes
            if (l1 != null && cm != null) {
                drawTerrainPass(
                    cm.terrainMesh,
                    camEyeX, camEyeY, camEyeZ,
                    hero.x, heroGroundY, hero.z,
                    ambR, ambG, ambB,
                    clearR, clearG, clearB,
                    fogStart, fogEnd, shadowStrength
                )
                extraDrawCalls++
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
                heroY = heroGroundY
            )

            if (l1 != null && cm != null) {
                val inCrypt = hero.x in l1.crypt.minX..l1.crypt.maxX && hero.z in l1.crypt.minY..l1.crypt.maxY
                val inStore = hero.x in l1.storehouse.minX..l1.storehouse.maxX && hero.z in l1.storehouse.minY..l1.storehouse.maxY
                drawStaticLit(cm.cryptWallsMesh, textures.mossyStone, 0.84f, 0.84f, 0.80f, 0.08f)
                drawStaticLit(cm.stepsMesh, textures.cryptSteps, 0.82f, 0.82f, 0.84f, 0.12f)
                drawStaticLit(cm.storehouseWallsMesh, textures.brickPillar, 0.86f, 0.82f, 0.78f, 0.08f)
                if (!inCrypt) drawStaticLit(cm.cryptRoofMesh, textures.mossyStone, 0.62f, 0.64f, 0.66f, 0.06f)
                if (!inStore) drawStaticLit(cm.storehouseRoofMesh, textures.weatheredWood, 0.62f, 0.56f, 0.50f, 0.05f)
            } else {
                dungeonMeshes?.let { dm ->
                    drawStaticLit(dm.floorMesh, textures.stoneFloor, biome.floorTintR, biome.floorTintG, biome.floorTintB, 0.04f)
                    drawStaticLit(dm.wallMesh, textures.stoneWall, biome.wallTintR, biome.wallTintG, biome.wallTintB, 0.03f)
                    drawStaticLit(dm.capMesh, textures.iron, 0.36f, 0.32f, 0.30f, 0.0f)
                }
                val bossAlive = floor.enemies.any { it.kind.isBoss }
                if (bossAlive) {
                    for (i in -1..1) {
                        drawBox(floor.stairsX + i * 0.25f, 0.08f, floor.stairsZ, 0f, 0.06f, 0.08f, 0.9f, textures.iron, 0.6f, 0.56f, 0.52f, 0.35f)
                    }
                }
            }

            // Torches (wall sconces or free-standing cemetery corner poles)
            val torchCull = if (isLevel1) 24f else 16.5f
            for (b in floor.braziers) {
                if (hypot(b.x - hero.x, b.z - hero.z) > torchCull) continue
                if (b.isFreeStanding) {
                    envRenderer.drawStandingTorch(lit, vpMatrix, b, floor.terrainHeightAtSim(b.x, b.z))
                } else {
                    envRenderer.drawWallTorch(lit, vpMatrix, b)
                }
            }

            // Trees (autumn oaks & dark spruces)
            if (l1 != null) {
                for (t in l1.trees) {
                    if (hypot(t.x - hero.x, t.y - hero.z) > 25f) continue
                    envRenderer.drawTree(lit, vpMatrix, t)
                }
            }

            // Level obstacles
            val obsCull = if (isLevel1) 24f else 17.5f
            for (o in floor.obstacles) {
                if (hypot(o.x - hero.x, o.z - hero.z) > obsCull) continue
                if (isLevel1) {
                    envRenderer.drawLevel1Obstacle(lit, vpMatrix, o, floor.terrainHeightAtSim(o.x, o.z), time)
                } else {
                    drawObstacle(o, time)
                }
            }

            // Breakable props (crates on Level 1; crates & barrels elsewhere)
            for (p in floor.props) {
                if (hypot(p.x - hero.x, p.z - hero.z) > 22f) continue
                val py = floor.terrainHeightAtSim(p.x, p.z)
                if (!p.alive) {
                    if (isLevel1) {
                        envRenderer.drawLevel1CrateDebris(lit, vpMatrix, p, py)
                    } else {
                        envRenderer.drawBrokenPropDebris(lit, vpMatrix, p)
                    }
                    continue
                }
                if (p.kind == PropKind.BARREL && !isLevel1) {
                    drawCylinder(p.x, py + 0.34f, p.z, 0.54f, 0.68f, textures.wood, 0.92f, 0.78f, 0.62f, 0.08f)
                    drawCylinder(p.x, py + 0.18f, p.z, 0.56f, 0.06f, textures.iron, 0.48f, 0.46f, 0.44f, 0.42f)
                    drawCylinder(p.x, py + 0.50f, p.z, 0.56f, 0.06f, textures.iron, 0.48f, 0.46f, 0.44f, 0.42f)
                } else {
                    val crateTex = if (isLevel1) textures.crate else textures.wood
                    drawBox(p.x, py + 0.32f, p.z, p.rotY * (PI.toFloat() / 180f), 0.58f, 0.64f, 0.58f, crateTex, 0.92f, 0.84f, 0.74f, 0.06f)
                    drawBox(p.x, py + 0.32f, p.z, p.rotY * (PI.toFloat() / 180f), 0.61f, 0.08f, 0.61f, textures.rustedIron, 0.56f, 0.52f, 0.50f, 0.42f)
                }
            }

            // Loot chests
            for (c in floor.chests) {
                if (hypot(c.x - hero.x, c.z - hero.z) > 22f) continue
                envRenderer.drawChest(lit, vpMatrix, c, floor.terrainHeightAtSim(c.x, c.z))
            }

            // Pickable offhand Torch at cemetery entrance
            floor.torchPickup?.let { tp ->
                if (!tp.picked && hypot(tp.x - hero.x, tp.z - hero.z) <= 22f) {
                    envRenderer.drawTorchPickup(lit, vpMatrix, tp, floor.terrainHeightAtSim(tp.x, tp.z), time)
                }
            }

            // Loot drops (height-matched to ground terrain)
            for (d in simulation.lootDrops) {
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
            }

            // Projectiles (steel crossbow bolts)
            for (p in simulation.projectiles) {
                val py = floor.terrainHeightAtSim(p.x, p.z)
                val yaw = atan2(p.vx, p.vz)
                val (r, g, b) = if (p.fromHero) Triple(0.96f, 0.84f, 0.45f) else Triple(0.96f, 0.36f, 0.26f)
                drawBox(p.x, py + 0.78f, p.z, yaw, 0.09f, 0.08f, 0.62f, textures.white, r, g, b, 0.6f)
            }

            // Articulated Hero
            drawHero(heroPose, dt, heroGroundY)

            // Articulated Enemies & Bosses
            val enemyCull = if (isLevel1) 24f else 16.5f
            for (e in floor.enemies) {
                if (hypot(e.x - hero.x, e.z - hero.z) > enemyCull) continue
                enemyRenderer.draw(lit, vpMatrix, textures, e, time, floor.terrainHeightAtSim(e.x, e.z))
            }

            // Solid physical debris particles (lit pass, NO glow/hitFlash)
            for (pt in simulation.particles) {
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

            // Unlit transparent pass (shadows, decals, telegraphs, soft dust/smoke, steel slash smears)
            GLES20.glUseProgram(unlit.programId)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)
            GLES20.glUniform1i(unlit.uTex, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

            // Soft boot contact AO complementing the real-time directional shadow map
            drawGroundSprite(hero.x, heroGroundY + 0.02f, hero.z, 0.95f, 0.95f, 0f, textures.radialGlow, 0f, 0f, 0f, if (isLevel1) 0.28f else 0.34f)
            if (!isLevel1) {
                for (e in floor.enemies) {
                    if (hypot(e.x - hero.x, e.z - hero.z) > 16f) continue
                    val s = e.kind.scale * 0.95f
                    drawGroundSprite(e.x, 0.02f, e.z, s, s, 0f, textures.radialGlow, 0f, 0f, 0f, 0.32f)
                }
            }

            // Ground decals (blood stains, impact dust scuffs, scorch marks)
            for (dec in simulation.groundDecals) {
                val frac = (dec.life / dec.maxLife).coerceIn(0f, 1f)
                val alpha = dec.maxAlpha * (if (frac > 0.85f) 1f else frac / 0.85f)
                val d = dec.radius * 2f
                val dy = floor.terrainHeightAtSim(dec.x, dec.z)
                drawGroundSprite(dec.x, dy + 0.024f, dec.z, d, d, dec.yaw, textures.smokePuff, dec.r, dec.g, dec.b, alpha)
            }

            // Soft contact shadows beneath dropped items (skipped on Level 1 to avoid fake circles)
            if (!isLevel1) {
                for (d in simulation.lootDrops) {
                    val s = if (d.kind == LootKind.GEAR) 0.78f else 0.48f
                    drawGroundSprite(d.x, 0.025f, d.z, s, s, 0f, textures.radialGlow, 0f, 0f, 0f, 0.46f)
                }
                val bossAlive = floor.enemies.any { it.kind.isBoss }
                if (!bossAlive) {
                    val pulse = 0.35f + sin(time * 3.2f) * 0.12f
                    drawGroundSprite(floor.stairsX, 0.03f, floor.stairsZ, 1.55f, 1.55f, 0f, textures.radialGlow, 0.92f, 0.66f, 0.28f, pulse)
                }
            }

            // Enemy ground telegraphs (matched exactly to attack hitbox shape)
            for (e in floor.enemies) {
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

            // War cry active aura ring
            if (hero.cryActiveTimer > 0f) {
                drawRing(hero.x, heroGroundY + 0.045f, hero.z, 0.74f + sin(time * 6f) * 0.03f, 0.80f, 0.66f, 0.42f, 0.30f)
            }

            // Soft camera-facing billboards for dust, smoke, and bandage mist
            val camBillboardYaw = (PI / 4.0).toFloat()
            drawSoftParticles(camBillboardYaw, isLevel1)

            // Real 3D weapon blade trail ribbon & piercing thrust wake
            weaponTrailRenderer.draw(unlit, vpMatrix, textures)

            // Restrained feathered steel/air slash smears
            for (s in simulation.slashEffects) {
                if (s.additive || s.delay > 0f) continue
                drawSlashEffect(s, if (isLevel1) floor.terrainHeightAtSim(s.x, s.z) else 0f)
            }

            // Additive pass for fire flames, loot sheen pillars, metallic sparks
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)

            // Only lit environment torches emit fire flames
            for (b in floor.braziers) {
                if (!b.lit || hypot(b.x - hero.x, b.z - hero.z) > torchCull) continue
                val fl = 0.84f + sin(time * 8.9f + b.phase) * 0.14f + sin(time * 16.7f + b.phase * 2.1f) * 0.08f
                val swayX = sin(time * 5.2f + b.phase) * 0.025f
                val swayZ = cos(time * 4.4f + b.phase) * 0.025f
                val fx = b.x + (if (b.isFreeStanding) 0f else b.wallNormalX * 0.145f)
                val fz = b.z + (if (b.isFreeStanding) 0f else b.wallNormalZ * 0.145f)
                val fy = b.mountY + 0.19f
                drawVerticalSprite(fx + swayX, fy, fz + swayZ, 0.44f * fl, 0.64f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.44f, 0.10f, 0.86f)
                drawVerticalSprite(fx - swayX * 0.5f, fy + 0.04f, fz - swayZ * 0.5f, 0.24f * fl, 0.40f * fl, camBillboardYaw + 0.15f, textures.radialGlow, 1.0f, 0.84f, 0.38f, 0.96f)
                drawVerticalSprite(fx, fy - 0.32f, fz, 1.25f * fl, 1.25f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.48f, 0.14f, 0.18f * fl)
                val gy = floor.terrainHeightAtSim(b.x, b.z)
                drawGroundSprite(b.x + (if (b.isFreeStanding) 0f else b.wallNormalX * 0.55f), gy + 0.036f, b.z + (if (b.isFreeStanding) 0f else b.wallNormalZ * 0.55f), 2.2f * (0.9f + fl * 0.1f), 2.2f * (0.9f + fl * 0.1f), 0f, textures.radialGlow, 1.0f, 0.46f, 0.12f, 0.14f * fl)
            }

            // Pickable torch flame at cemetery entrance
            floor.torchPickup?.let { tp ->
                if (!tp.picked && hypot(tp.x - hero.x, tp.z - hero.z) <= 22f) {
                    val ty = floor.terrainHeightAtSim(tp.x, tp.z) + 0.96f + 0.03f * sin(time * 3.0f)
                    val fl = 0.86f + sin(time * 10.5f) * 0.12f
                    drawVerticalSprite(tp.x - 0.09f, ty, tp.z, 0.34f * fl, 0.50f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.46f, 0.12f, 0.86f)
                    drawVerticalSprite(tp.x - 0.09f, ty + 0.04f, tp.z, 0.18f * fl, 0.30f * fl, camBillboardYaw + 0.1f, textures.radialGlow, 1.0f, 0.86f, 0.40f, 0.96f)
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
            for (pt in simulation.particles) {
                if (pt.kind != ParticleKind.EMBER) continue
                val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                val alpha = (pt.alpha * frac * (if (frac > 0.85f) (1f - frac) / 0.15f else 1f)).coerceIn(0f, 0.95f)
                val s = pt.size * (0.55f + frac * 0.75f) * 2.8f
                val py = pt.y + (if (isLevel1) floor.terrainHeightAtSim(pt.x, pt.z) else 0f)
                drawVerticalSprite(pt.x, py, pt.z, s, s * 1.15f, camBillboardYaw, textures.radialGlow, pt.r, pt.g, pt.b, alpha)
            }

            // Loot sheen rings (dungeon mode only; Level 1 uses clean 3D grounded models)
            if (!isLevel1) {
                for (d in simulation.lootDrops) {
                    when (d.kind) {
                        LootKind.GEAR -> {
                            val (r, g, b) = rarityRgb(d.item?.rarity ?: ItemRarity.WORN)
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
            for (pt in simulation.particles) {
                if (pt.kind != ParticleKind.SPARK) continue
                drawSparkStreak(pt, if (isLevel1) floor.terrainHeightAtSim(pt.x, pt.z) else 0f)
            }

            // Subtle leading-edge glint for bladed hero weapons
            weaponTrailRenderer.drawGlint(unlit, vpMatrix, textures)

            // Any additive slash overlays
            for (s in simulation.slashEffects) {
                if (!s.additive || s.delay > 0f) continue
                drawSlashEffect(s, if (isLevel1) floor.terrainHeightAtSim(s.x, s.z) else 0f)
            }

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            lastFrameDrawCalls = lit.drawCalls + extraDrawCalls

            // Emit throttled HUD snapshot (~25 Hz)
            if (now - lastHudEmitMs >= 38L) {
                lastHudEmitMs = now
                pendingSnapshot = simulation.buildHudSnapshot(
                    drawCalls = lastFrameDrawCalls,
                    vramMiB = vramMiB,
                    includeLevel1Debug = debugLevel1Enabled,
                    projectToScreen = ::projectWorldToNormScreen
                ).copy(fps = currentFps)
            }
        }

        pendingSnapshot?.let(onHudSnapshot)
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
        for (i in 1..5) lightRad[i] = 0f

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
        terrainMesh: TerrainGlMesh,
        camEyeX: Float, camEyeY: Float, camEyeZ: Float,
        heroX: Float, heroY: Float, heroZ: Float,
        ambR: Float, ambG: Float, ambB: Float,
        fogR: Float, fogG: Float, fogB: Float,
        fogStart: Float, fogEnd: Float,
        shadowStrength: Float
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
        GLES20.glUniform1f(terrainProgram.uFogStart, fogStart)
        GLES20.glUniform1f(terrainProgram.uFogEnd, fogEnd)
        GLES20.glUniform1f(terrainProgram.uShadowStrength, shadowStrength)
        GLES20.glUniform1f(terrainProgram.uShadowTexelSize, 1f / shadowMap.size)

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
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

        terrainMesh.drawTerrain(terrainProgram)
    }

    private fun renderShadowPass(
        heroX: Float,
        heroY: Float,
        heroZ: Float,
        heroPose: HeroPose,
        time: Float,
        includeWorldProps: Boolean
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
                val inCrypt = heroX in l1.crypt.minX..l1.crypt.maxX && heroZ in l1.crypt.minY..l1.crypt.maxY
                val inStore = heroX in l1.storehouse.minX..l1.storehouse.maxX && heroZ in l1.storehouse.minY..l1.storehouse.maxY
                drawStaticLit(cm.cryptWallsMesh, textures.mossyStone, 1f, 1f, 1f, 0f)
                drawStaticLit(cm.storehouseWallsMesh, textures.brickPillar, 1f, 1f, 1f, 0f)
                if (!inCrypt) drawStaticLit(cm.cryptRoofMesh, textures.mossyStone, 1f, 1f, 1f, 0f)
                if (!inStore) drawStaticLit(cm.storehouseRoofMesh, textures.weatheredWood, 1f, 1f, 1f, 0f)
            } else {
                dungeonMeshes?.let { dm ->
                    drawStaticLit(dm.wallMesh, textures.white, 1f, 1f, 1f, 0f)
                    drawStaticLit(dm.capMesh, textures.white, 1f, 1f, 1f, 0f)
                }
            }
            if (includeWorldProps) {
                for (b in floor.braziers) {
                    if (hypot(b.x - heroX, b.z - heroZ) > 10.5f) continue
                    if (b.isFreeStanding) {
                        envRenderer.drawStandingTorch(lit, activeVp, b, floor.terrainHeightAtSim(b.x, b.z))
                    } else {
                        envRenderer.drawWallTorch(lit, activeVp, b)
                    }
                }
                if (l1 != null) {
                    for (t in l1.trees) {
                        if (hypot(t.x - heroX, t.y - heroZ) > 12f) continue
                        envRenderer.drawTree(lit, activeVp, t)
                    }
                }
                for (o in floor.obstacles) {
                    if (!o.alive || hypot(o.x - heroX, o.z - heroZ) > 11.0f) continue
                    if (l1 != null) {
                        envRenderer.drawLevel1Obstacle(lit, activeVp, o, floor.terrainHeightAtSim(o.x, o.z), time)
                    } else {
                        drawObstacle(o, time)
                    }
                }
                for (p in floor.props) {
                    if (!p.alive || hypot(p.x - heroX, p.z - heroZ) > 10.5f) continue
                    val py = floor.terrainHeightAtSim(p.x, p.z)
                    if (p.kind == PropKind.BARREL && l1 == null) {
                        drawCylinder(p.x, py + 0.34f, p.z, 0.54f, 0.68f, textures.wood, 1f, 1f, 1f, 0f)
                    } else {
                        drawBox(p.x, py + 0.32f, p.z, p.rotY * (PI.toFloat() / 180f), 0.58f, 0.64f, 0.58f, textures.crate, 1f, 1f, 1f, 0f)
                    }
                }
                for (c in floor.chests) {
                    if (hypot(c.x - heroX, c.z - heroZ) > 10.5f) continue
                    envRenderer.drawChest(lit, activeVp, c, floor.terrainHeightAtSim(c.x, c.z))
                }
                for (e in floor.enemies) {
                    if (hypot(e.x - heroX, e.z - heroZ) > 10.0f) continue
                    enemyRenderer.draw(lit, activeVp, textures, e, time, floor.terrainHeightAtSim(e.x, e.z))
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
        heroY: Float = 0f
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
        GLES20.glUniform1f(lit.uFogStart, fogStart)
        GLES20.glUniform1f(lit.uFogEnd, fogEnd)
        GLES20.glUniform1f(lit.uShadowStrength, shadowStrength)
        GLES20.glUniform1f(lit.uShadowTexelSize, 1f / shadowMap.size)
        GLES20.glUniform1i(lit.uTex, 0)
        GLES20.glUniform1i(lit.uNormalMap, 1)
        GLES20.glUniform1i(lit.uOrmMap, 2)
        GLES20.glUniform1i(lit.uShadowMap, 3)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowMap.depthTexId)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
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
        fun partBox(ox: Float, oy: Float, oz: Float, sx: Float, syDim: Float, sz: Float, texId: Int, r: Float, g: Float, b: Float, spec: Float, extraYaw: Float = 0f, pitchDeg: Float = 0f, rollDeg: Float = 0f) {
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

        val w = o.halfW * 2f
        val d = o.halfD * 2f
        when (o.kind) {
            ObstacleKind.RUBBLE -> {
                // Dark crushed stone base + stacked tilted masonry slabs
                partBox(0f, 0.11f, 0f, w * 0.96f, 0.22f, d * 0.96f, textures.stoneFloor, 0.46f, 0.43f, 0.40f, 0.04f)
                partBox(-w * 0.22f, 0.24f, -d * 0.10f, w * 0.46f, 0.30f, d * 0.54f, textures.stoneWall, 0.62f, 0.58f, 0.54f, 0.06f, 0.25f, 8f, -11f)
                partBox(w * 0.20f, 0.22f, d * 0.12f, w * 0.42f, 0.26f, d * 0.48f, textures.stoneWall, 0.54f, 0.50f, 0.46f, 0.05f, -0.35f, -10f, 12f)
                partBox(0.02f, 0.38f, -0.02f, w * 0.34f, 0.22f, d * 0.38f, textures.stoneWall, 0.70f, 0.66f, 0.60f, 0.08f, 0.52f, 14f, 9f)
                partBox(-w * 0.14f, 0.14f, d * 0.30f, w * 0.24f, 0.16f, d * 0.26f, textures.stoneFloor, 0.50f, 0.46f, 0.44f, 0.04f, 0.9f, -6f, 5f)
            }
            else -> envRenderer.drawLevel1Obstacle(lit, activeVp, o, simulation.floor.terrainHeightAtSim(o.x, o.z), time)
        }
    }

    private fun drawPart(
        baseX: Float, baseY: Float, baseZ: Float, yawRad: Float,
        ox: Float, oy: Float, oz: Float, localYaw: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, spec: Float, hitFlash: Float
    ) {
        val cy = cos(yawRad); val syYaw = sin(yawRad)
        val wx = baseX + ox * cy + oz * syYaw
        val wz = baseZ - ox * syYaw + oz * cy
        drawBox(wx, baseY + oy, wz, yawRad + localYaw, sx, sy, sz, textures.white, r, g, b, spec, hitFlash)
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
        groundQuad.drawUnlit(unlit)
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
        verticalQuad.drawUnlit(unlit)
    }

    private fun drawRing(x: Float, y: Float, z: Float, radius: Float, r: Float, g: Float, b: Float, a: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, r, g, b, a)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.white)
        fullRing.drawUnlit(unlit)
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
        mesh.drawUnlit(unlit)
    }

    private fun drawSoftParticles(camBillboardYaw: Float, isLevel1: Boolean = false) {
        val floor = simulation.floor
        for (pt in simulation.particles) {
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
        cube.drawUnlit(unlit)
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
                groundQuad.drawUnlit(unlit)
            }
            return
        }
        val mesh = if (s.fullCircle) fullRing else slashArc
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, s.x, s.height + groundOffset, s.z)
        // Rotate by hero yaw, tilt slash plane (diagonal or vertical overhead), THEN sweep along that plane
        // so vertical chops travel cleanly top-to-bottom without sideways wobble.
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
        mesh.drawUnlit(unlit)
    }

    private fun rarityRgb(rarity: ItemRarity): Triple<Float, Float, Float> = when (rarity) {
        ItemRarity.WORN -> Triple(0.68f, 0.64f, 0.60f)
        ItemRarity.FORGED -> Triple(0.82f, 0.86f, 0.92f)
        ItemRarity.MASTERWORK -> Triple(0.92f, 0.70f, 0.26f)
        ItemRarity.RELIC -> Triple(0.92f, 0.30f, 0.22f)
    }

    private fun projectWorldToNormScreen(wx: Float, wy: Float, wz: Float): Pair<Float, Float>? {
        tmpVecIn[0] = wx; tmpVecIn[1] = wy; tmpVecIn[2] = wz; tmpVecIn[3] = 1f
        Matrix.multiplyMV(tmpVecOut, 0, vpMatrix, 0, tmpVecIn, 0)
        val w = tmpVecOut[3]
        if (w <= 0.05f) return null
        val nx = (tmpVecOut[0] / w) * 0.5f + 0.5f
        val ny = 0.5f - (tmpVecOut[1] / w) * 0.5f
        if (nx < -0.1f || nx > 1.1f || ny < -0.1f || ny > 1.1f) return null
        return nx to ny
    }
}

@Composable
fun IsometricGameView(
    simulation: DungeonSimulation,
    onHudSnapshot: (HudSnapshot) -> Unit,
    modifier: Modifier = Modifier,
    greyboxMode: Boolean = false,
    heroPreview: HeroPreviewController = remember { HeroPreviewController() },
    debugLevel1Enabled: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val renderer = remember {
        IsometricGLRenderer(context.applicationContext, simulation, onHudSnapshot, greyboxMode, heroPreview, debugLevel1Enabled)
    }
    val glView = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(MsaaEglConfigChooser())
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        update = {
            renderer.greyboxMode = greyboxMode
            renderer.debugLevel1Enabled = debugLevel1Enabled
        },
        modifier = modifier
    )
}
