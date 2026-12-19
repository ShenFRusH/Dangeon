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
import com.example.game.DungeonSimulation
import com.example.game.EnemyAiState
import com.example.game.EnemySim
import com.example.game.LootKind
import com.example.game.ParticleKind
import com.example.game.ParticleSim
import com.example.game.PropKind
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
import kotlin.random.Random

class IsometricGLRenderer(
    private val context: Context,
    private val simulation: DungeonSimulation,
    private val onHudSnapshot: (HudSnapshot) -> Unit,
    @Volatile var greyboxMode: Boolean = false
) : GLSurfaceView.Renderer {

    private lateinit var lit: LitProgram
    private lateinit var unlit: UnlitProgram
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
    private val heroAnimator = HeroAnimator()

    private var dungeonMeshes: DungeonMeshSet? = null
    private var builtGenerationId: Long = -1L

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val tmpVecIn = FloatArray(4)
    private val tmpVecOut = FloatArray(4)

    private val lightPos = FloatArray(15)
    private val lightCol = FloatArray(15)
    private val lightRad = FloatArray(5)
    private val nearestBrazierIdx = IntArray(4)
    private val nearestBrazierDist = FloatArray(4)

    private var viewWidth = 1
    private var viewHeight = 1
    private var lastAppliedFov = -1f
    private var lastAppliedAspect = -1f
    private var camX = 0f
    private var camZ = 0f
    private var camInitialized = false
    private var lastFrameMs = 0L
    private var lastHudEmitMs = 0L
    private var fpsFrameCount = 0
    private var fpsWindowStartMs = 0L
    private var currentFps = 60

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glClearColor(0.035f, 0.027f, 0.027f, 1f)

        lit = LitProgram()
        unlit = UnlitProgram()
        textures = TextureAtlas(context)

        cube = MeshBuilder.buildUnitCube()
        cylinder = MeshBuilder.buildCylinder(10)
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
        heroTextures = HeroTextures()
        heroRenderer = HeroRenderer(heroMeshes, heroTextures)

        builtGenerationId = -1L
        dungeonMeshes = null
        camInitialized = false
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
            val floor = simulation.floor
            val hero = simulation.hero
            val biome = floor.biome
            val time = simulation.elapsedTime

            if (builtGenerationId != floor.generationId) {
                dungeonMeshes?.dispose()
                dungeonMeshes = MeshBuilder.buildDungeon(floor)
                builtGenerationId = floor.generationId
                camX = hero.x
                camZ = hero.z
                camInitialized = true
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
                camInitialized = true
            } else {
                val smooth = (1f - kotlin.math.exp(-cfg.cameraSmoothRate * dt))
                camX += (hero.x - camX) * smooth
                camZ += (hero.z - camZ) * smooth
            }

            val shake = if (greyboxMode) 0f else simulation.shakeIntensity * cfg.cameraShakeFactor
            val shakeX = if (shake > 0.01f) (Random.nextFloat() * 2f - 1f) * shake * 0.4f else 0f
            val shakeY = if (shake > 0.01f) (Random.nextFloat() * 2f - 1f) * shake * 0.3f else 0f

            val baseZoom = if (aspect < 0.85f) 1.28f else 1.0f
            val zoom = baseZoom * cfg.cameraZoomFactor
            val camEyeX = camX + cfg.cameraDistOffset * zoom + shakeX
            val camEyeY = cfg.cameraHeight * zoom + shakeY
            val camEyeZ = camZ + cfg.cameraDistOffset * zoom

            Matrix.setLookAtM(
                viewMatrix, 0,
                camEyeX, camEyeY, camEyeZ,
                camX + shakeX * 0.5f, 0.55f, camZ,
                0f, 1f, 0f
            )
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

            if (greyboxMode) {
                renderGreyboxFrame(camEyeX, camEyeY, camEyeZ, dt)
                if (now - lastHudEmitMs >= 38L) {
                    lastHudEmitMs = now
                    pendingSnapshot = simulation.buildHudSnapshot(::projectWorldToNormScreen).copy(fps = currentFps)
                }
                return@synchronized
            }

            GLES20.glClearColor(biome.fogR, biome.fogG, biome.fogB, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            // Setup 5 point lights: 0 = hero warm lantern, 1..4 = nearest flickering braziers
            val heroFlicker = 1.0f + sin(time * 7.3f) * 0.05f + sin(time * 13.1f) * 0.03f
            lightPos[0] = hero.x; lightPos[1] = 1.85f; lightPos[2] = hero.z
            lightCol[0] = biome.torchR * 1.42f * heroFlicker
            lightCol[1] = biome.torchG * 1.42f * heroFlicker
            lightCol[2] = biome.torchB * 1.42f * heroFlicker
            lightRad[0] = 9.2f

            for (k in 0 until 4) {
                nearestBrazierIdx[k] = -1
                nearestBrazierDist[k] = Float.MAX_VALUE
            }
            val braziers = floor.braziers
            for (bi in braziers.indices) {
                val b = braziers[bi]
                val dx = b.x - hero.x
                val dz = b.z - hero.z
                val dSq = dx * dx + dz * dz
                var insertAt = -1
                for (k in 0 until 4) {
                    if (dSq < nearestBrazierDist[k]) {
                        insertAt = k
                        break
                    }
                }
                if (insertAt >= 0) {
                    for (k in 3 downTo insertAt + 1) {
                        nearestBrazierDist[k] = nearestBrazierDist[k - 1]
                        nearestBrazierIdx[k] = nearestBrazierIdx[k - 1]
                    }
                    nearestBrazierDist[insertAt] = dSq
                    nearestBrazierIdx[insertAt] = bi
                }
            }
            for (i in 0 until 4) {
                val idx = (i + 1) * 3
                val bi = nearestBrazierIdx[i]
                if (bi >= 0) {
                    val b = braziers[bi]
                    val fl = 0.94f + sin(time * 6.5f + b.phase) * 0.10f + sin(time * 11.7f + b.phase * 2f) * 0.05f
                    lightPos[idx] = b.x; lightPos[idx + 1] = 1.35f; lightPos[idx + 2] = b.z
                    lightCol[idx] = 1.35f * fl
                    lightCol[idx + 1] = 0.68f * fl
                    lightCol[idx + 2] = 0.24f * fl
                    lightRad[i + 1] = 6.8f
                } else {
                    lightRad[i + 1] = 0f
                }
            }

            // Begin lit pass
            GLES20.glUseProgram(lit.programId)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glDepthMask(true)
            GLES20.glUniform3f(lit.uAmbient, biome.ambientR, biome.ambientG, biome.ambientB)
            GLES20.glUniform3f(lit.uFogColor, biome.fogR, biome.fogG, biome.fogB)
            GLES20.glUniform3f(lit.uCameraPos, camEyeX, camEyeY, camEyeZ)
            GLES20.glUniform3f(lit.uHeroPos, hero.x, 0f, hero.z)
            GLES20.glUniform3fv(lit.uLightPos, 5, lightPos, 0)
            GLES20.glUniform3fv(lit.uLightColor, 5, lightCol, 0)
            GLES20.glUniform1fv(lit.uLightRadius, 5, lightRad, 0)
            GLES20.glUniform1f(lit.uFogStart, 8.2f)
            GLES20.glUniform1f(lit.uFogEnd, 15.8f)
            GLES20.glUniform1i(lit.uTex, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

            // Draw batched static dungeon meshes
            dungeonMeshes?.let { dm ->
                drawStaticLit(dm.floorMesh, textures.stoneFloor, biome.floorTintR, biome.floorTintG, biome.floorTintB, 0.04f)
                drawStaticLit(dm.carpetMesh, textures.carpet, 0.92f, 0.86f, 0.84f, 0.0f)
                drawStaticLit(dm.wallMesh, textures.stoneWall, biome.wallTintR, biome.wallTintG, biome.wallTintB, 0.03f)
                drawStaticLit(dm.capMesh, textures.iron, 0.36f, 0.32f, 0.30f, 0.0f)
                drawStaticLit(dm.stairsMesh, textures.stairs, 1.0f, 0.96f, 0.90f, 0.08f)
            }

            // Locked boss iron bars across stairs
            val bossAlive = floor.enemies.any { it.kind.isBoss }
            if (bossAlive) {
                for (i in -1..1) {
                    drawBox(floor.stairsX + i * 0.25f, 0.08f, floor.stairsZ, 0f, 0.06f, 0.08f, 0.9f, textures.iron, 0.6f, 0.56f, 0.52f, 0.35f)
                }
            }

            // Field Anvil prop
            floor.anvil?.let { anvil ->
                drawCylinder(anvil.x, 0.22f, anvil.z, 0.68f, 0.44f, textures.wood, 0.72f, 0.52f, 0.36f, 0.05f)
                drawBox(anvil.x, 0.52f, anvil.z, 0.3f, 0.58f, 0.22f, 0.28f, textures.iron, 0.78f, 0.76f, 0.74f, 0.55f)
                drawBox(anvil.x, 0.66f, anvil.z, 0.3f, 0.82f, 0.14f, 0.34f, textures.iron, 0.92f, 0.88f, 0.84f, 0.65f)
            }

            // Iron braziers
            for (b in floor.braziers) {
                if (hypot(b.x - hero.x, b.z - hero.z) > 16f) continue
                drawCylinder(b.x, 0.28f, b.z, 0.22f, 0.56f, textures.iron, 0.52f, 0.48f, 0.45f, 0.4f)
                drawCylinder(b.x, 0.62f, b.z, 0.52f, 0.20f, textures.iron, 0.42f, 0.38f, 0.36f, 0.35f)
            }

            // Breakable props
            for (p in floor.props) {
                if (!p.alive) continue
                if (hypot(p.x - hero.x, p.z - hero.z) > 16f) continue
                if (p.kind == PropKind.BARREL) {
                    drawCylinder(p.x, 0.34f, p.z, 0.54f, 0.68f, textures.wood, 0.92f, 0.78f, 0.62f, 0.08f)
                } else {
                    drawBox(p.x, 0.32f, p.z, p.rotY * (PI.toFloat() / 180f), 0.58f, 0.64f, 0.58f, textures.wood, 0.88f, 0.74f, 0.56f, 0.05f)
                }
            }

            // Loot drops (3D meshes)
            for (d in simulation.lootDrops) {
                val bob = d.y + sin(time * 4.0f + d.id) * 0.06f
                when (d.kind) {
                    LootKind.GOLD -> drawCylinder(d.x, bob, d.z, 0.28f, 0.10f, textures.white, 0.92f, 0.72f, 0.24f, 0.65f)
                    LootKind.IRON -> drawBox(d.x, bob, d.z, time * 1.4f, 0.24f, 0.16f, 0.20f, textures.iron, 0.76f, 0.80f, 0.86f, 0.55f)
                    LootKind.BANDAGE -> drawBox(d.x, bob, d.z, time * 1.2f, 0.24f, 0.18f, 0.20f, textures.white, 0.86f, 0.24f, 0.20f, 0.15f)
                    LootKind.GEAR -> {
                        val (r, g, b) = rarityRgb(d.item?.rarity ?: ItemRarity.WORN)
                        drawBox(d.x, bob + 0.08f, d.z, time * 1.8f, 0.36f, 0.26f, 0.30f, textures.white, r, g, b, 0.55f)
                    }
                }
            }

            // Projectiles (steel crossbow bolts)
            for (p in simulation.projectiles) {
                val yaw = atan2(p.vx, p.vz)
                val (r, g, b) = if (p.fromHero) Triple(0.96f, 0.84f, 0.45f) else Triple(0.96f, 0.36f, 0.26f)
                drawBox(p.x, 0.78f, p.z, yaw, 0.09f, 0.08f, 0.62f, textures.white, r, g, b, 0.6f)
            }

            // Articulated Hero
            drawHero(dt)

            // Articulated Enemies & Bosses
            for (e in floor.enemies) {
                if (hypot(e.x - hero.x, e.z - hero.z) > 16.5f) continue
                drawEnemy(e)
            }

            // Solid physical debris particles (lit pass, NO glow/hitFlash)
            for (pt in simulation.particles) {
                when (pt.kind) {
                    ParticleKind.BLOOD -> {
                        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                        val s = pt.size * (0.45f + frac * 0.55f)
                        val yaw = atan2(pt.vx, pt.vz)
                        val speed = hypot(pt.vx, pt.vz)
                        val stretch = (1.1f + speed * 0.35f).coerceAtMost(2.8f)
                        drawBox(pt.x, pt.y, pt.z, yaw, s * 0.72f, s * 0.72f, s * stretch, textures.white, pt.r, pt.g, pt.b, 0.25f)
                    }
                    ParticleKind.SPLINTER -> {
                        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                        val s = pt.size * (0.55f + frac * 0.45f)
                        val spin = pt.life * 9f + pt.x * 3f
                        drawBox(pt.x, pt.y, pt.z, spin, s * 1.9f, s * 0.32f, s * 0.68f, textures.wood, pt.r, pt.g, pt.b, 0.04f)
                    }
                    ParticleKind.STONE -> {
                        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                        val s = pt.size * (0.60f + frac * 0.40f)
                        val spin = pt.life * 11f + pt.z * 5f
                        drawBox(pt.x, pt.y, pt.z, spin, s * 1.15f, s * 0.85f, s * 0.92f, textures.stoneWall, pt.r, pt.g, pt.b, 0.08f)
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

            // Contact shadows
            drawGroundSprite(hero.x, 0.02f, hero.z, 0.95f, 0.95f, 0f, textures.radialGlow, 0f, 0f, 0f, 0.58f)
            for (e in floor.enemies) {
                if (hypot(e.x - hero.x, e.z - hero.z) > 16f) continue
                val s = e.kind.scale * 0.95f
                drawGroundSprite(e.x, 0.02f, e.z, s, s, 0f, textures.radialGlow, 0f, 0f, 0f, 0.55f)
            }

            // Ground decals (blood stains, impact dust scuffs, scorch marks)
            for (dec in simulation.groundDecals) {
                val frac = (dec.life / dec.maxLife).coerceIn(0f, 1f)
                val alpha = dec.maxAlpha * (if (frac > 0.85f) 1f else frac / 0.85f)
                val d = dec.radius * 2f
                drawGroundSprite(dec.x, 0.024f, dec.z, d, d, dec.yaw, textures.smokePuff, dec.r, dec.g, dec.b, alpha)
            }

            // Stairs warm lantern beacon when unlocked
            if (!bossAlive) {
                val pulse = 0.35f + sin(time * 3.2f) * 0.12f
                drawGroundSprite(floor.stairsX, 0.03f, floor.stairsZ, 1.55f, 1.55f, 0f, textures.radialGlow, 0.92f, 0.66f, 0.28f, pulse)
            }

            // Enemy ground telegraphs (matched exactly to attack hitbox shape)
            for (e in floor.enemies) {
                if (!e.telegraphActive) continue
                val p = e.telegraphProgress.coerceIn(0f, 1f)
                val yaw = atan2(e.aimDirX, e.aimDirZ)
                when {
                    e.telegraphIsCircle -> {
                        val outer = e.telegraphRadius * 2f
                        drawGroundSprite(e.x, 0.035f, e.z, outer, outer, 0f, textures.radialGlow, 0.78f, 0.14f, 0.10f, 0.28f + p * 0.22f)
                        val inner = outer * (0.25f + p * 0.75f)
                        drawGroundSprite(e.x, 0.04f, e.z, inner, inner, 0f, textures.radialGlow, 0.98f, 0.28f, 0.16f, 0.35f + p * 0.35f)
                        drawRing(e.x, 0.045f, e.z, e.telegraphRadius, 0.96f, 0.22f, 0.14f, 0.72f)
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
                        drawSector(fillMesh, e.x, 0.035f, e.z, r, yaw, 0.78f, 0.14f, 0.10f, 0.20f + p * 0.16f)
                        val innerR = r * (0.22f + p * 0.78f)
                        drawSector(fillMesh, e.x, 0.040f, e.z, innerR, yaw, 0.98f, 0.28f, 0.16f, 0.24f + p * 0.36f)
                        drawSector(rimMesh, e.x, 0.045f, e.z, r, yaw, 0.98f, 0.24f, 0.14f, 0.74f)
                    }
                    e.telegraphIsLine -> {
                        val len = e.telegraphLength
                        val w = (e.telegraphRadius * 2f).coerceAtLeast(0.28f)
                        val cx = e.x + e.aimDirX * (len * 0.5f)
                        val cz = e.z + e.aimDirZ * (len * 0.5f)
                        drawGroundSprite(cx, 0.035f, cz, w, len, yaw, textures.white, 0.78f, 0.14f, 0.10f, 0.18f + p * 0.14f)
                        val fillLen = len * (0.18f + p * 0.82f)
                        val fx = e.x + e.aimDirX * (fillLen * 0.5f)
                        val fz = e.z + e.aimDirZ * (fillLen * 0.5f)
                        drawGroundSprite(fx, 0.040f, fz, w * 0.94f, fillLen, yaw, textures.white, 0.98f, 0.26f, 0.15f, 0.26f + p * 0.40f)
                        // Bright forward tip bar for crisp timing read
                        val tx = e.x + e.aimDirX * (len - 0.05f)
                        val tz = e.z + e.aimDirZ * (len - 0.05f)
                        drawGroundSprite(tx, 0.045f, tz, w, 0.09f, yaw, textures.white, 0.98f, 0.22f, 0.14f, 0.76f)
                    }
                }
            }

            // War cry active aura ring (restrained muted brass dust ring)
            if (hero.cryActiveTimer > 0f) {
                drawRing(hero.x, 0.045f, hero.z, 0.74f + sin(time * 6f) * 0.03f, 0.80f, 0.66f, 0.42f, 0.30f)
            }

            // Soft camera-facing billboards for dust, smoke, and bandage mist
            val camBillboardYaw = (PI / 4.0).toFloat()
            drawSoftParticles(camBillboardYaw)

            // Restrained feathered steel/air slash smears (non-additive, synced via delay)
            for (s in simulation.slashEffects) {
                if (s.additive || s.delay > 0f) continue
                drawSlashEffect(s)
            }

            // Additive pass for fire flames, loot sheen pillars, metallic sparks
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)

            // Brazier flames (crossed vertical billboards facing isometric camera yaw ~45 deg)
            for (b in floor.braziers) {
                if (hypot(b.x - hero.x, b.z - hero.z) > 16f) continue
                val fl = 0.85f + sin(time * 9.5f + b.phase) * 0.18f
                drawVerticalSprite(b.x, 0.66f, b.z, 0.55f * fl, 0.78f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.52f, 0.14f, 0.90f)
                drawVerticalSprite(b.x, 0.70f, b.z, 0.30f * fl, 0.46f * fl, camBillboardYaw, textures.radialGlow, 1.0f, 0.86f, 0.44f, 0.95f)
            }

            // Loot gear subtle metallic ground ring & vertical sheen
            for (d in simulation.lootDrops) {
                if (d.kind == LootKind.GEAR) {
                    val (r, g, b) = rarityRgb(d.item?.rarity ?: ItemRarity.WORN)
                    val pulse = 0.45f + sin(time * 4.5f + d.id) * 0.18f
                    drawRing(d.x, 0.04f, d.z, 0.48f, r, g, b, pulse)
                    if ((d.item?.rarity?.ordinal ?: 0) >= 2) {
                        drawVerticalSprite(d.x, 0.15f, d.z, 0.22f, 1.35f, camBillboardYaw, textures.radialGlow, r, g, b, 0.38f * pulse)
                    }
                }
            }

            // Crisp velocity-aligned metallic sparks
            for (pt in simulation.particles) {
                if (pt.kind != ParticleKind.SPARK) continue
                drawSparkStreak(pt)
            }

            // Any additive slash overlays (reserved for rare heavy impacts)
            for (s in simulation.slashEffects) {
                if (!s.additive || s.delay > 0f) continue
                drawSlashEffect(s)
            }

            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

            // Emit throttled HUD snapshot (~25 Hz)
            if (now - lastHudEmitMs >= 38L) {
                lastHudEmitMs = now
                pendingSnapshot = simulation.buildHudSnapshot(::projectWorldToNormScreen).copy(fps = currentFps)
            }
        }

        pendingSnapshot?.let(onHudSnapshot)
    }

    private fun renderGreyboxFrame(camEyeX: Float, camEyeY: Float, camEyeZ: Float, dt: Float) {
        val hero = simulation.hero
        val time = simulation.elapsedTime
        val bgR = 0.078f; val bgG = 0.086f; val bgB = 0.098f
        GLES20.glClearColor(bgR, bgG, bgB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // Even neutral technical lighting: zero flicker, zero fog-of-war
        lightPos[0] = hero.x + 3.0f; lightPos[1] = 14.0f; lightPos[2] = hero.z - 2.0f
        lightCol[0] = 0.44f; lightCol[1] = 0.45f; lightCol[2] = 0.48f
        lightRad[0] = 42.0f
        for (i in 1..4) lightRad[i] = 0f

        GLES20.glUseProgram(lit.programId)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
        GLES20.glUniform3f(lit.uAmbient, 0.78f, 0.80f, 0.84f)
        GLES20.glUniform3f(lit.uFogColor, bgR, bgG, bgB)
        GLES20.glUniform3f(lit.uCameraPos, camEyeX, camEyeY, camEyeZ)
        GLES20.glUniform3f(lit.uHeroPos, hero.x, 0f, hero.z)
        GLES20.glUniform3fv(lit.uLightPos, 5, lightPos, 0)
        GLES20.glUniform3fv(lit.uLightColor, 5, lightCol, 0)
        GLES20.glUniform1fv(lit.uLightRadius, 5, lightRad, 0)
        GLES20.glUniform1f(lit.uFogStart, 60f)
        GLES20.glUniform1f(lit.uFogEnd, 110f)
        GLES20.glUniform1i(lit.uTex, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

        dungeonMeshes?.let { dm ->
            drawStaticLit(dm.floorMesh, textures.checkerGrid, 1.0f, 1.0f, 1.0f, 0.0f)
            drawStaticLit(dm.wallMesh, textures.white, 0.345f, 0.369f, 0.416f, 0.02f)
            drawStaticLit(dm.capMesh, textures.white, 0.141f, 0.153f, 0.176f, 0.0f)
        }

        // Articulated hero model inside greybox sandbox for clear proportion & motion inspection
        drawHero(dt)

        // Unlit pass: contact shadow + exact collision radius ring + soft footstep/dash dust
        GLES20.glUseProgram(unlit.programId)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUniform1i(unlit.uTex, 0)

        drawGroundSprite(hero.x, 0.015f, hero.z, 0.86f, 0.86f, 0f, textures.radialGlow, 0f, 0f, 0f, 0.42f)
        if (hero.touchingWall) {
            drawRing(hero.x, 0.03f, hero.z, hero.radius, 0.95f, 0.32f, 0.28f, 0.98f)
        } else {
            drawRing(hero.x, 0.03f, hero.z, hero.radius, 0.88f, 0.62f, 0.24f, 0.85f)
        }
        drawSoftParticles((PI / 4.0).toFloat())

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun drawHero(dt: Float) {
        val pose = heroAnimator.update(simulation, dt)
        heroRenderer.draw(lit, vpMatrix, textures, simulation, pose)
    }

    private fun drawEnemy(e: EnemySim) {
        val sc = e.kind.scale
        val stride = sin(e.walkCycle) * 0.24f * sc
        val flash = e.hitFlash
        val windupLift = if (e.state == EnemyAiState.WINDUP) e.telegraphProgress * 0.35f else 0f
        val swing = e.swingAnim * 1.3f

        if (e.kind == EnemyKind.HOUND) {
            drawPart(e.x, 0f, e.z, e.yaw, 0f, 0.34f, 0f, 0f, 0.34f, 0.28f, 0.68f, 0.30f, 0.22f, 0.18f, 0.1f, flash)
            drawPart(e.x, 0f, e.z, e.yaw, 0f, 0.44f, 0.34f, 0f, 0.24f, 0.22f, 0.28f, 0.26f, 0.18f, 0.14f, 0.15f, flash)
            drawPart(e.x, 0f, e.z, e.yaw, -0.12f, 0.14f, 0.20f + stride, 0f, 0.10f, 0.26f, 0.10f, 0.22f, 0.16f, 0.14f, 0.05f, flash)
            drawPart(e.x, 0f, e.z, e.yaw, 0.12f, 0.14f, -0.20f - stride, 0f, 0.10f, 0.26f, 0.10f, 0.22f, 0.16f, 0.14f, 0.05f, flash)
            return
        }

        val (bodyR, bodyG, bodyB) = when (e.kind) {
            EnemyKind.LOOTER -> Triple(0.42f, 0.30f, 0.22f)
            EnemyKind.CROSSBOWMAN -> Triple(0.28f, 0.36f, 0.28f)
            EnemyKind.ZEALOT -> Triple(0.58f, 0.18f, 0.16f)
            EnemyKind.SPEARMAN -> Triple(0.36f, 0.40f, 0.46f)
            EnemyKind.EXECUTIONER -> Triple(0.22f, 0.18f, 0.20f)
            EnemyKind.BOSS_WARDEN -> Triple(0.38f, 0.34f, 0.32f)
            EnemyKind.BOSS_INQUISITOR -> Triple(0.52f, 0.12f, 0.12f)
            EnemyKind.HOUND -> Triple(0.3f, 0.2f, 0.18f)
        }
        val (headR, headG, headB) = when {
            e.kind == EnemyKind.EXECUTIONER || e.kind == EnemyKind.ZEALOT -> Triple(0.18f, 0.12f, 0.12f)
            e.kind.isBoss -> Triple(0.72f, 0.60f, 0.36f)
            e.kind == EnemyKind.SPEARMAN -> Triple(0.56f, 0.58f, 0.62f)
            else -> Triple(0.66f, 0.50f, 0.38f)
        }
        val spec = if (e.kind.isBoss || e.kind.isElite || e.kind == EnemyKind.SPEARMAN) 0.55f else 0.15f

        // Legs
        drawPart(e.x, 0f, e.z, e.yaw, -0.13f * sc, 0.22f * sc, stride, 0f, 0.16f * sc, 0.42f * sc, 0.17f * sc, 0.20f, 0.17f, 0.16f, 0.1f, flash)
        drawPart(e.x, 0f, e.z, e.yaw, 0.13f * sc, 0.22f * sc, -stride, 0f, 0.16f * sc, 0.42f * sc, 0.17f * sc, 0.20f, 0.17f, 0.16f, 0.1f, flash)
        // Torso
        drawPart(e.x, 0f, e.z, e.yaw, 0f, 0.68f * sc, 0f, 0f, 0.46f * sc, 0.54f * sc, 0.30f * sc, bodyR, bodyG, bodyB, spec, flash)
        // Head / Hood / Helm
        drawPart(e.x, 0f, e.z, e.yaw, 0f, 1.12f * sc, 0f, 0f, 0.28f * sc, 0.30f * sc, 0.28f * sc, headR, headG, headB, spec, flash)

        if (e.kind.isBoss || e.kind.isElite) {
            drawPart(e.x, 0f, e.z, e.yaw, -0.32f * sc, 0.88f * sc, 0f, 0f, 0.24f * sc, 0.24f * sc, 0.28f * sc, 0.64f, 0.52f, 0.30f, 0.65f, flash)
            drawPart(e.x, 0f, e.z, e.yaw, 0.32f * sc, 0.88f * sc, 0f, 0f, 0.24f * sc, 0.24f * sc, 0.28f * sc, 0.64f, 0.52f, 0.30f, 0.65f, flash)
            drawPart(e.x, 0f, e.z, e.yaw, 0f, 0.58f * sc, -0.18f * sc, 0f, 0.48f * sc, 0.68f * sc, 0.10f * sc, 0.48f, 0.10f, 0.10f, 0.05f, flash)
        }

        // Weapon silhouette (overhead chop lifts vertically; cone sweep coils sideways)
        val wLen = when (e.kind) {
            EnemyKind.SPEARMAN -> 1.55f * sc
            EnemyKind.CROSSBOWMAN -> 0.55f * sc
            EnemyKind.EXECUTIONER, EnemyKind.BOSS_INQUISITOR -> 1.35f * sc
            EnemyKind.BOSS_WARDEN -> 1.15f * sc
            else -> 0.78f * sc
        }
        val isOverhead = e.telegraphActive && e.telegraphIsOverhead
        val wYaw = if (isOverhead) e.yaw else (e.yaw - windupLift * 2.2f + swing)
        val wOy = if (isOverhead) (0.98f + e.telegraphProgress * 0.42f) * sc else (0.72f + windupLift) * sc
        val wOz = if (isOverhead) (0.28f - e.telegraphProgress * 0.22f) * sc else 0.42f * sc
        val wSy = if (isOverhead) wLen * 0.85f else 0.12f * sc
        val wSz = if (isOverhead) 0.12f * sc else wLen
        drawPart(
            e.x, 0f, e.z, wYaw,
            0.34f * sc, wOy, wOz, 0f,
            (if (e.kind == EnemyKind.CROSSBOWMAN) 0.46f else 0.10f) * sc,
            wSy,
            wSz,
            0.76f, 0.78f, 0.80f, 0.7f, flash
        )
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
        GLES20.glUniformMatrix4fv(lit.uModel, 1, false, identityMatrix, 0)
        GLES20.glUniformMatrix4fv(lit.uMvp, 1, false, vpMatrix, 0)
        GLES20.glUniform3f(lit.uTint, r, g, b)
        GLES20.glUniform1f(lit.uSpecStrength, spec)
        GLES20.glUniform1f(lit.uHitFlash, 0f)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        mesh.drawLit(lit)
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
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(lit.uModel, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(lit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(lit.uTint, r, g, b)
        GLES20.glUniform1f(lit.uSpecStrength, spec)
        GLES20.glUniform1f(lit.uHitFlash, hitFlash)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        cube.drawLit(lit)
    }

    private fun drawCylinder(
        x: Float, y: Float, z: Float, diam: Float, height: Float,
        texId: Int, r: Float, g: Float, b: Float, spec: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, diam, height, diam)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(lit.uModel, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(lit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(lit.uTint, r, g, b)
        GLES20.glUniform1f(lit.uSpecStrength, spec)
        GLES20.glUniform1f(lit.uHitFlash, 0f)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        cylinder.drawLit(lit)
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

    private fun drawSoftParticles(camBillboardYaw: Float) {
        for (pt in simulation.particles) {
            if (pt.kind != ParticleKind.DUST && pt.kind != ParticleKind.SMOKE && pt.kind != ParticleKind.MIST) continue
            val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
            val env = if (frac > 0.80f) (1f - frac) / 0.20f else frac / 0.80f
            val alpha = (pt.alpha * env).coerceIn(0f, 0.72f)
            if (alpha <= 0.01f) continue
            val s = pt.size * (1f + (1f - frac) * pt.growRate)
            drawVerticalSprite(pt.x, (pt.y - s * 0.42f).coerceAtLeast(0.01f), pt.z, s, s * 0.88f, camBillboardYaw, textures.smokePuff, pt.r, pt.g, pt.b, alpha)
        }
    }

    private fun drawSparkStreak(pt: ParticleSim) {
        val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
        val horiz = hypot(pt.vx, pt.vz)
        val speed = hypot(horiz, pt.vy)
        val yawDeg = atan2(pt.vx, pt.vz) * (180f / PI.toFloat())
        val pitchDeg = if (speed > 0.1f) -atan2(pt.vy, horiz) * (180f / PI.toFloat()) else 0f
        val len = pt.size * (2.6f + speed * 0.55f).coerceAtMost(8.5f) * (0.4f + frac * 0.6f)
        val thick = pt.size * (0.55f + frac * 0.45f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, pt.x, pt.y, pt.z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, thick, thick, len)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(unlit.uColor, pt.r, pt.g, pt.b, (pt.alpha * frac).coerceIn(0f, 1f))
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.white)
        cube.drawUnlit(unlit)
    }

    private fun drawSlashEffect(s: com.example.game.SlashEffectSim) {
        val frac = (s.life / s.maxLife).coerceIn(0f, 1f)
        val env = sin(frac * PI).toFloat().coerceIn(0f, 1f)
        val alpha = (s.alpha * env).coerceIn(0f, 0.85f)
        if (alpha <= 0.01f) return
        if (s.isThrust) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, s.x, s.height, s.z)
            Matrix.rotateM(modelMatrix, 0, s.yaw * (180f / PI.toFloat()), 0f, 1f, 0f)
            val len = s.radius * (0.65f + (1f - frac) * 0.55f)
            Matrix.translateM(modelMatrix, 0, 0f, 0f, len * 0.50f)
            Matrix.scaleM(modelMatrix, 0, 0.28f, 1f, len)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(unlit.uMvp, 1, false, mvpMatrix, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.slashStreak)
            GLES20.glUniform4f(unlit.uColor, s.r, s.g, s.b, alpha)
            groundQuad.drawUnlit(unlit)
            return
        }
        val mesh = if (s.fullCircle) fullRing else slashArc
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, s.x, s.height, s.z)
        // Rotate by hero yaw, tilt slash plane (diagonal or vertical overhead), THEN sweep along that plane
        // so vertical chops travel cleanly top-to-bottom without sideways wobble.
        Matrix.rotateM(modelMatrix, 0, s.yaw * (180f / PI.toFloat()), 0f, 1f, 0f)
        if (!s.fullCircle && s.tiltDeg != 0f) {
            Matrix.rotateM(modelMatrix, 0, s.tiltDeg, 0f, 0f, 1f)
        }
        val spin = if (s.fullCircle) {
            -(1f - frac) * 260f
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
    greyboxMode: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val renderer = remember {
        IsometricGLRenderer(context.applicationContext, simulation, onHudSnapshot, greyboxMode)
    }
    val glView = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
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
        update = { renderer.greyboxMode = greyboxMode },
        modifier = modifier
    )
}
