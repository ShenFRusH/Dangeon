package com.example.gl

import android.opengl.GLES20
import android.opengl.Matrix
import com.example.game.EnemyAiState
import com.example.game.EnemySim
import com.example.model.EnemyKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Articulated dark-medieval NPC & boss skeletal renderer reusing `HeroMeshSet` anatomical limbs
 * plus dedicated `EnemyMeshSet` silhouettes, hoods, robes, armor, hounds, and weapons.
 * All melee weapons align their sharp/striking face forward along the attack path.
 */
class EnemyRenderer(
    private val heroMeshes: HeroMeshSet,
    private val enemyMeshes: EnemyMeshSet,
    private val heroTex: HeroTextures
) {
    private val stack = Array(14) { FloatArray(16) }
    private var top = 0
    private val mvp = FloatArray(16)

    private fun push() {
        val next = top + 1
        System.arraycopy(stack[top], 0, stack[next], 0, 16)
        top = next
    }

    private fun pop() {
        if (top > 0) top--
    }

    private fun translate(x: Float, y: Float, z: Float) = Matrix.translateM(stack[top], 0, x, y, z)
    private fun rotX(deg: Float) { if (deg != 0f) Matrix.rotateM(stack[top], 0, deg, 1f, 0f, 0f) }
    private fun rotY(deg: Float) { if (deg != 0f) Matrix.rotateM(stack[top], 0, deg, 0f, 1f, 0f) }
    private fun rotZ(deg: Float) { if (deg != 0f) Matrix.rotateM(stack[top], 0, deg, 0f, 0f, 1f) }
    private fun scale(sx: Float, sy: Float, sz: Float) = Matrix.scaleM(stack[top], 0, sx, sy, sz)

    private fun emit(
        lit: LitProgram, vpMatrix: FloatArray, mesh: GlMesh, texId: Int,
        r: Float, g: Float, b: Float, spec: Float, flash: Float
    ) {
        lit.draw(mesh, stack[top], vpMatrix, texId, r, g, b, spec, flash)
    }

    private fun emitScaled(
        lit: LitProgram, vpMatrix: FloatArray, mesh: GlMesh, texId: Int,
        tx: Float, ty: Float, tz: Float, sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, spec: Float, flash: Float
    ) {
        push(); translate(tx, ty, tz); scale(sx, sy, sz)
        emit(lit, vpMatrix, mesh, texId, r, g, b, spec, flash)
        pop()
    }

    fun draw(lit: LitProgram, vpMatrix: FloatArray, textures: TextureAtlas, e: EnemySim, time: Float) {
        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(e.x, 0f, e.z)
        rotY(e.yaw * (180f / PI.toFloat()))

        if (e.kind == EnemyKind.HOUND) {
            drawHound(lit, vpMatrix, e, time)
            return
        }

        val sc = e.kind.scale * 0.90f
        scale(sc, sc, sc)

        val flash = e.hitFlash
        val isMoving = e.state == EnemyAiState.CHASE && (e.vx * e.vx + e.vz * e.vz) > 0.08f
        val walkS = if (isMoving) sin(e.walkCycle) else 0f
        val walkC = if (isMoving) cos(e.walkCycle) else 0f
        val breath = sin(time * 2.4f + e.id * 1.7f) * 0.022f

        val wp = if (e.state == EnemyAiState.WINDUP) e.telegraphProgress.coerceIn(0f, 1f) else 0f
        val sw = e.swingAnim.coerceIn(0f, 1f)
        val isOverhead = e.telegraphActive && e.telegraphIsOverhead
        val isCircle = e.telegraphActive && e.telegraphIsCircle
        val isCone = e.telegraphActive && e.telegraphIsCone
        val isRanged = e.kind.isRanged

        val staggerYaw = if (e.state == EnemyAiState.STUNNED) sin(time * 14f + e.id) * 14f else 0f
        val staggerPitch = if (e.state == EnemyAiState.STUNNED) -14f else 0f

        var rootY = if (isMoving) kotlin.math.abs(walkC) * 0.032f else breath * 0.25f
        var spinePitch = if (isMoving) 9f else 3f
        var spineYaw = if (isMoving) walkS * 8f else 0f

        // Right weapon arm (+X)
        var rArmPitch = if (isMoving) -22f + walkS * 16f else -28f + breath * 18f
        var rArmRoll = 12f
        var rArmYaw = 0f
        var rElbow = -42f
        var wpnPitch = 52f
        var wpnRoll = 0f

        // Left offhand arm (-X)
        var lArmPitch = if (isMoving) -22f - walkS * 16f else -24f - breath * 14f
        var lArmRoll = -10f
        var lElbow = -38f

        when {
            e.state == EnemyAiState.STUNNED -> {
                rootY -= 0.05f
                spinePitch = -16f
                spineYaw = staggerYaw
                rArmPitch = 14f; rElbow = -22f; rArmRoll = 26f
                lArmPitch = 18f; lElbow = -24f; lArmRoll = -26f
            }
            isRanged && e.state == EnemyAiState.WINDUP -> {
                spinePitch = 4f
                spineYaw = -8f
                rArmPitch = -84f + wp * 4f; rElbow = -16f; rArmYaw = 10f
                lArmPitch = -78f; lElbow = -24f; lArmRoll = -24f
                wpnPitch = 0f
            }
            isCircle -> {
                rootY -= wp * 0.08f
                spinePitch = -12f * wp
                spineYaw = -26f * wp
                rArmPitch = -132f * wp; rElbow = -18f; rArmRoll = 38f * wp
                lArmPitch = -118f * wp; lElbow = -22f; lArmRoll = -34f * wp
                wpnPitch = 18f
            }
            isOverhead -> {
                rootY += wp * 0.03f
                spinePitch = -18f * wp
                rArmPitch = -148f * wp; rElbow = -24f; rArmRoll = 14f
                lArmPitch = -105f * wp; lElbow = -38f
                wpnPitch = 14f
            }
            isCone -> {
                rootY -= wp * 0.05f
                spinePitch = 8f * wp
                spineYaw = -44f * wp
                rArmPitch = -64f; rArmYaw = -48f * wp; rArmRoll = 36f; rElbow = -26f
                lArmPitch = -48f; lArmRoll = -28f; lElbow = -44f
                wpnPitch = 28f; wpnRoll = 76f * wp
            }
            e.state == EnemyAiState.WINDUP -> {
                // Forward spear thrust coil
                spineYaw = -28f * wp
                rArmPitch = -68f; rArmYaw = -22f * wp; rElbow = -22f
                lArmPitch = -56f; lElbow = -52f
                wpnPitch = 8f
            }
            sw > 0.02f -> {
                val follow = 1f - sw
                if (e.kind == EnemyKind.SPEARMAN) {
                    spinePitch = 14f * sw
                    rArmPitch = -86f; rElbow = -12f + 10f * follow
                    wpnPitch = 4f
                } else {
                    spinePitch = 18f * sw
                    spineYaw = 38f * follow - 26f * sw
                    rArmPitch = -48f + 68f * follow; rArmYaw = 34f * follow; rElbow = -18f
                    wpnPitch = 42f - 28f * follow
                    wpnRoll = if (e.telegraphIsCone) 82f * sw else 0f
                }
            }
        }

        val skinR = 0.72f; val skinG = 0.56f; val skinB = 0.46f
        val (torsoTex, tr, tg, tb, tSpec) = when (e.kind) {
            EnemyKind.LOOTER -> Quint(heroTex.gambeson, 0.36f, 0.27f, 0.20f, 0.12f)
            EnemyKind.CROSSBOWMAN -> Quint(heroTex.leather, 0.26f, 0.34f, 0.24f, 0.20f)
            EnemyKind.ZEALOT -> Quint(heroTex.woolCloak, 0.48f, 0.14f, 0.14f, 0.08f)
            EnemyKind.GRAVEDIGGER -> Quint(heroTex.gambeson, 0.32f, 0.28f, 0.24f, 0.10f)
            EnemyKind.ARMORED_GUARD -> Quint(heroTex.plateSteel, 0.68f, 0.70f, 0.74f, 0.75f)
            EnemyKind.SPEARMAN -> Quint(heroTex.chainmail, 0.62f, 0.64f, 0.68f, 0.48f)
            EnemyKind.EXECUTIONER -> Quint(heroTex.plateSteel, 0.30f, 0.26f, 0.28f, 0.56f)
            EnemyKind.BOSS_WARDEN -> Quint(heroTex.plateSteel, 0.56f, 0.52f, 0.48f, 0.72f)
            EnemyKind.BOSS_INQUISITOR -> Quint(heroTex.plateSteel, 0.46f, 0.14f, 0.14f, 0.78f)
            EnemyKind.HOUND -> Quint(heroTex.leather, 0.30f, 0.22f, 0.18f, 0.10f)
        }
        val legTex = if (e.kind.isBoss || e.kind.isElite) heroTex.plateSteel else heroTex.trousers
        val lr = if (e.kind.isBoss || e.kind == EnemyKind.ARMORED_GUARD) 0.48f else 0.26f
        val lg = if (e.kind.isBoss || e.kind == EnemyKind.ARMORED_GUARD) 0.50f else 0.22f
        val lb = if (e.kind.isBoss || e.kind == EnemyKind.ARMORED_GUARD) 0.52f else 0.20f

        // Root / Pelvis
        push()
        translate(0f, 0.94f + rootY, 0f)
        rotY(spineYaw * 0.3f)
        rotX(staggerPitch * 0.3f)

        emit(lit, vpMatrix, heroMeshes.pelvis, if (e.kind == EnemyKind.ARMORED_GUARD) heroTex.plateSteel else heroTex.trousers, 0.24f, 0.21f, 0.19f, 0.08f, flash)
        if (e.kind == EnemyKind.ZEALOT || e.kind == EnemyKind.BOSS_INQUISITOR) {
            emit(lit, vpMatrix, enemyMeshes.robeSkirt, heroTex.woolCloak, tr * 0.90f, tg * 0.85f, tb * 0.85f, 0.06f, flash)
        } else if (e.kind == EnemyKind.EXECUTIONER) {
            emit(lit, vpMatrix, enemyMeshes.apron, heroTex.leather, 0.26f, 0.14f, 0.12f, 0.18f, flash)
        } else if (e.kind == EnemyKind.SPEARMAN || e.kind == EnemyKind.BOSS_WARDEN || e.kind == EnemyKind.ARMORED_GUARD) {
            emit(lit, vpMatrix, heroMeshes.skirt, heroTex.chainmail, 0.56f, 0.58f, 0.62f, 0.44f, flash)
        }
        emitScaled(lit, vpMatrix, heroMeshes.belt, heroTex.leather, 0f, 0.10f, 0f, 1.0f, 1.0f, 1.0f, 0.28f, 0.19f, 0.13f, 0.20f, flash)

        // Legs (proper opposite phase)
        val lThigh = if (isMoving) -walkS * 28f else 6f
        val rThigh = if (isMoving) walkS * 28f else -6f
        val lKnee = if (isMoving) (-walkC).coerceAtLeast(0f) * 32f else 6f
        val rKnee = if (isMoving) walkC.coerceAtLeast(0f) * 32f else 6f
        drawLeg(lit, vpMatrix, -0.112f, lThigh, lKnee, legTex, lr, lg, lb, e.kind.isBoss || e.kind.isElite, flash)
        drawLeg(lit, vpMatrix, 0.112f, rThigh, rKnee, legTex, lr, lg, lb, e.kind.isBoss || e.kind.isElite, flash)

        // Torso
        push()
        translate(0f, 0.105f, 0f)
        rotY(spineYaw)
        rotX(spinePitch)
        emit(lit, vpMatrix, heroMeshes.torso, torsoTex, tr, tg, tb, tSpec, flash)
        if (e.kind.isBoss || e.kind.isElite) {
            emit(lit, vpMatrix, heroMeshes.cuirassPlate, heroTex.plateSteel, tr * 1.05f, tg * 1.02f, tb * 1.02f, tSpec, flash)
            // Flowing tattered cape on elites & bosses
            push()
            translate(0f, 0.485f, -0.165f)
            rotX(10f + (if (isMoving) 16f else 0f) + kotlin.math.abs(walkS) * 6f)
            val cr = if (e.kind == EnemyKind.BOSS_WARDEN) 0.26f else 0.46f
            val cg = if (e.kind == EnemyKind.BOSS_WARDEN) 0.24f else 0.09f
            val cb = if (e.kind == EnemyKind.BOSS_WARDEN) 0.28f else 0.09f
            emit(lit, vpMatrix, heroMeshes.capeTop, heroTex.woolCloak, cr, cg, cb, 0.05f, flash)
            translate(0f, -0.42f, -0.05f)
            rotX(8f + walkC * 6f)
            emit(lit, vpMatrix, heroMeshes.capeLower, heroTex.woolCloak, cr * 0.88f, cg * 0.88f, cb * 0.88f, 0.05f, flash)
            pop()
        }

        // Neck & Headgear
        push()
        translate(0f, 0.520f, 0.008f)
        rotY(-spineYaw * 0.35f)
        emit(lit, vpMatrix, heroMeshes.neck, heroTex.skin, skinR, skinG, skinB, 0.08f, flash)
        translate(0f, 0.070f, 0.006f)
        drawEnemyHead(lit, vpMatrix, e.kind, skinR, skinG, skinB, flash)
        pop()

        // Right arm (+X, weapon hand for NPCs)
        push()
        translate(0.244f, 0.435f, 0f)
        drawArmCap(lit, vpMatrix, e.kind, torsoTex, tr, tg, tb, tSpec, 1f, flash)
        rotX(rArmPitch); rotZ(rArmRoll); rotY(rArmYaw)
        emit(lit, vpMatrix, heroMeshes.upperArm, torsoTex, tr, tg, tb, tSpec * 0.8f, flash)
        translate(0f, -0.31f, 0f); rotX(rElbow)
        val bracerTex = if (e.kind.isBoss || e.kind.isElite) heroTex.plateSteel else heroTex.leather
        emit(lit, vpMatrix, heroMeshes.forearm, bracerTex, if (e.kind.isBoss || e.kind.isElite) tr else 0.32f, if (e.kind.isBoss || e.kind.isElite) tg else 0.22f, if (e.kind.isBoss || e.kind.isElite) tb else 0.16f, if (e.kind.isBoss || e.kind.isElite) tSpec else 0.22f, flash)
        translate(0f, -0.29f, 0f)
        emit(lit, vpMatrix, heroMeshes.gauntlet, bracerTex, 0.28f, 0.24f, 0.22f, 0.32f, flash)
        drawEnemyWeapon(lit, vpMatrix, textures, e.kind, wpnPitch, wpnRoll, flash)
        pop()

        // Left arm (-X, offhand / buckler / bracing)
        push()
        translate(-0.244f, 0.435f, 0f)
        drawArmCap(lit, vpMatrix, e.kind, torsoTex, tr, tg, tb, tSpec, -1f, flash)
        rotX(lArmPitch); rotZ(lArmRoll)
        emit(lit, vpMatrix, heroMeshes.upperArm, torsoTex, tr, tg, tb, tSpec * 0.8f, flash)
        translate(0f, -0.31f, 0f); rotX(lElbow)
        emit(lit, vpMatrix, heroMeshes.forearm, bracerTex, if (e.kind.isBoss || e.kind.isElite) tr else 0.32f, if (e.kind.isBoss || e.kind.isElite) tg else 0.22f, if (e.kind.isBoss || e.kind.isElite) tb else 0.16f, if (e.kind.isBoss || e.kind.isElite) tSpec else 0.22f, flash)
        translate(0f, -0.29f, 0f)
        emit(lit, vpMatrix, heroMeshes.gauntlet, bracerTex, 0.28f, 0.24f, 0.22f, 0.32f, flash)
        if (e.kind == EnemyKind.SPEARMAN || e.kind == EnemyKind.ARMORED_GUARD) {
            push()
            translate(-0.07f, 0.08f, 0.04f)
            rotX(90f)
            val woodCol = if (e.kind == EnemyKind.ARMORED_GUARD) 0.32f else 0.42f
            emit(lit, vpMatrix, heroMeshes.shieldBuckler.body, heroTex.shieldWood, woodCol, woodCol * 0.8f, woodCol * 0.6f, 0.16f, flash)
            emit(lit, vpMatrix, heroMeshes.shieldBuckler.trim, heroTex.plateSteel, 0.70f, 0.72f, 0.76f, 0.75f, flash)
            pop()
        }
        pop()

        pop() // spine
        pop() // pelvis
    }

    private fun drawArmCap(
        lit: LitProgram, vpMatrix: FloatArray, kind: EnemyKind,
        torsoTex: Int, tr: Float, tg: Float, tb: Float, tSpec: Float, sign: Float, flash: Float
    ) {
        emitScaled(lit, vpMatrix, heroMeshes.deltoidCap, torsoTex, -sign * 0.01f, 0f, 0f, 1.0f, 1.0f, 1.0f, tr, tg, tb, tSpec * 0.7f, flash)
        if (kind.isBoss || kind.isElite) {
            val pr = if (kind == EnemyKind.BOSS_WARDEN) 0.72f else 0.54f
            val pg = if (kind == EnemyKind.BOSS_WARDEN) 0.58f else 0.46f
            val pb = if (kind == EnemyKind.BOSS_WARDEN) 0.32f else 0.42f
            emitScaled(lit, vpMatrix, heroMeshes.pauldron, heroTex.plateSteel, sign * 0.02f, 0.028f, 0f, 1.18f, 1.16f, 1.18f, pr, pg, pb, 0.76f, flash)
        } else if (kind == EnemyKind.SPEARMAN) {
            emitScaled(lit, vpMatrix, heroMeshes.pauldron, heroTex.plateSteel, sign * 0.015f, 0.020f, 0f, 0.85f, 0.84f, 0.85f, 0.58f, 0.60f, 0.64f, 0.62f, flash)
        }
    }

    private fun drawLeg(
        lit: LitProgram, vpMatrix: FloatArray, hipX: Float, thighPitch: Float, kneePitch: Float,
        legTex: Int, lr: Float, lg: Float, lb: Float, armored: Boolean, flash: Float
    ) {
        push()
        translate(hipX, 0f, 0f)
        rotX(thighPitch)
        emit(lit, vpMatrix, heroMeshes.thigh, legTex, lr, lg, lb, if (armored) 0.56f else 0.08f, flash)
        translate(0f, -0.44f, 0f)
        rotX(kneePitch)
        emit(lit, vpMatrix, heroMeshes.calf, if (armored) heroTex.plateSteel else heroTex.leather, if (armored) lr else 0.28f, if (armored) lg else 0.20f, if (armored) lb else 0.14f, if (armored) 0.60f else 0.22f, flash)
        translate(0f, -0.425f, 0f)
        emit(lit, vpMatrix, heroMeshes.boot, heroTex.leather, 0.24f, 0.18f, 0.14f, 0.22f, flash)
        pop()
    }

    private fun drawEnemyHead(
        lit: LitProgram, vpMatrix: FloatArray, kind: EnemyKind,
        skinR: Float, skinG: Float, skinB: Float, flash: Float
    ) {
        emit(lit, vpMatrix, heroMeshes.head, heroTex.skin, skinR, skinG, skinB, 0.08f, flash)
        when (kind) {
            EnemyKind.LOOTER -> {
                emitScaled(lit, vpMatrix, heroMeshes.hairCap, heroTex.leather, 0f, -0.005f, -0.008f, 1.08f, 1.08f, 1.10f, 0.30f, 0.22f, 0.16f, 0.10f, flash)
            }
            EnemyKind.CROSSBOWMAN -> {
                emitScaled(lit, vpMatrix, heroMeshes.hairCap, heroTex.woolCloak, 0f, -0.008f, -0.01f, 1.12f, 1.14f, 1.16f, 0.22f, 0.30f, 0.20f, 0.08f, flash)
                emitScaled(lit, vpMatrix, heroMeshes.browRidge, heroTex.leather, 0f, 0.165f, 0.095f, 1.04f, 1.0f, 1.04f, 0.18f, 0.24f, 0.16f, 0.14f, flash)
            }
            EnemyKind.ZEALOT -> {
                emit(lit, vpMatrix, enemyMeshes.hoodPointed, heroTex.woolCloak, 0.44f, 0.10f, 0.10f, 0.06f, flash)
            }
            EnemyKind.GRAVEDIGGER -> {
                emitScaled(lit, vpMatrix, heroMeshes.hairCap, heroTex.leather, 0f, -0.005f, -0.008f, 1.10f, 1.10f, 1.12f, 0.24f, 0.20f, 0.16f, 0.08f, flash)
            }
            EnemyKind.ARMORED_GUARD -> {
                emit(lit, vpMatrix, heroMeshes.helmKettle, heroTex.plateSteel, 0.72f, 0.74f, 0.78f, 0.78f, flash)
            }
            EnemyKind.SPEARMAN -> {
                emit(lit, vpMatrix, heroMeshes.helmKettle, heroTex.plateSteel, 0.62f, 0.64f, 0.68f, 0.68f, flash)
            }
            EnemyKind.EXECUTIONER -> {
                emit(lit, vpMatrix, enemyMeshes.hoodPointed, heroTex.leather, 0.16f, 0.12f, 0.12f, 0.16f, flash)
                emitScaled(lit, vpMatrix, heroMeshes.cube, heroTex.ironOrSteel(heroTex), 0f, 0.132f, 0.116f, 0.14f, 0.025f, 0.018f, 0.06f, 0.05f, 0.05f, 0.04f, flash)
            }
            EnemyKind.BOSS_WARDEN -> {
                emit(lit, vpMatrix, enemyMeshes.crownGreathelm, heroTex.plateSteel, 0.72f, 0.60f, 0.36f, 0.84f, flash)
                emit(lit, vpMatrix, enemyMeshes.helmCrest, heroTex.woolCloak, 0.62f, 0.14f, 0.14f, 0.08f, flash)
            }
            EnemyKind.BOSS_INQUISITOR -> {
                emit(lit, vpMatrix, enemyMeshes.crownGreathelm, heroTex.plateSteel, 0.48f, 0.14f, 0.14f, 0.84f, flash)
                emit(lit, vpMatrix, enemyMeshes.helmCrest, heroTex.plateSteel, 0.82f, 0.68f, 0.36f, 0.86f, flash)
            }
            EnemyKind.HOUND -> Unit
        }
    }

    private fun drawEnemyWeapon(
        lit: LitProgram, vpMatrix: FloatArray, textures: TextureAtlas,
        kind: EnemyKind, pitch: Float, roll: Float, flash: Float
    ) {
        push()
        translate(0f, -0.04f, 0.03f)
        rotX(pitch)
        rotZ(roll)
        rotZ(-90f) // Edge-forward alignment matching hero weapons
        when (kind) {
            EnemyKind.LOOTER -> {
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.24f, 0.048f, 0.048f, 0.64f, 0.44f, 0.30f, 0.18f, 0.10f, flash)
                push(); translate(0f, 0f, 0.42f); rotX(90f)
                emit(lit, vpMatrix, enemyMeshes.clubHead, textures.wood, 0.40f, 0.27f, 0.16f, 0.12f, flash)
                pop()
            }
            EnemyKind.CROSSBOWMAN -> {
                rotZ(90f)
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.14f, 0.055f, 0.055f, 0.62f, 0.40f, 0.26f, 0.16f, 0.14f, flash)
                push(); translate(0f, 0.02f, 0.38f)
                emit(lit, vpMatrix, enemyMeshes.crossbowProd, heroTex.plateSteel, 0.56f, 0.58f, 0.62f, 0.68f, flash)
                pop()
            }
            EnemyKind.ZEALOT -> {
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.30f, 0.046f, 0.046f, 0.88f, 0.36f, 0.22f, 0.14f, 0.14f, flash)
                push(); translate(0f, 0f, 0.78f)
                emit(lit, vpMatrix, enemyMeshes.morningstar, heroTex.plateSteel, 0.52f, 0.48f, 0.46f, 0.74f, flash)
                pop()
            }
            EnemyKind.GRAVEDIGGER -> {
                // Grave-digger's spade / shovel
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.42f, 0.046f, 0.046f, 1.35f, 0.42f, 0.28f, 0.18f, 0.12f, flash)
                push(); translate(0f, 0f, 1.12f); rotX(90f)
                emitScaled(lit, vpMatrix, heroMeshes.cube, heroTex.plateSteel, 0f, 0.08f, 0f, 0.22f, 0.024f, 0.26f, 0.55f, 0.56f, 0.60f, 0.65f, flash)
                pop()
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, -0.22f, 0.12f, 0.038f, 0.038f, 0.38f, 0.26f, 0.16f, 0.10f, flash)
            }
            EnemyKind.ARMORED_GUARD -> {
                // Castle guard garrison broadsword
                emitScaled(lit, vpMatrix, heroMeshes.cube, heroTex.bladeSteel, 0f, 0f, 0.52f, 0.065f, 0.026f, 0.95f, 0.88f, 0.90f, 0.94f, 0.82f, flash)
                push(); translate(0f, 0f, 0.06f)
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.iron, 0f, 0f, 0f, 0.26f, 0.05f, 0.04f, 0.62f, 0.60f, 0.58f, 0.58f, flash)
                pop()
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.iron, 0f, 0f, -0.16f, 0.06f, 0.06f, 0.06f, 0.65f, 0.62f, 0.60f, 0.60f, flash)
            }
            EnemyKind.SPEARMAN -> {
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.46f, 0.046f, 0.046f, 1.56f, 0.44f, 0.30f, 0.18f, 0.14f, flash)
                push(); translate(0f, 0f, 1.24f)
                emit(lit, vpMatrix, enemyMeshes.spearHead, heroTex.bladeSteel, 0.86f, 0.88f, 0.92f, 0.86f, flash)
                pop()
            }
            EnemyKind.EXECUTIONER -> {
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.42f, 0.058f, 0.058f, 1.44f, 0.32f, 0.21f, 0.14f, 0.12f, flash)
                push(); translate(0f, 0f, 0.96f)
                emit(lit, vpMatrix, enemyMeshes.executionerAxe, heroTex.bladeSteel, 0.76f, 0.74f, 0.74f, 0.84f, flash)
                pop()
            }
            EnemyKind.BOSS_WARDEN -> {
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.44f, 0.064f, 0.064f, 1.52f, 0.34f, 0.22f, 0.14f, 0.16f, flash)
                push(); translate(0f, 0f, 1.06f)
                emit(lit, vpMatrix, enemyMeshes.warhammerHead, heroTex.plateSteel, 0.78f, 0.74f, 0.66f, 0.88f, flash)
                pop()
            }
            EnemyKind.BOSS_INQUISITOR -> {
                emitScaled(lit, vpMatrix, heroMeshes.cube, textures.wood, 0f, 0f, 0.56f, 0.056f, 0.056f, 1.88f, 0.28f, 0.16f, 0.14f, 0.18f, flash)
                push(); translate(0f, 0f, 1.38f)
                emit(lit, vpMatrix, heroMeshes.halberdHead, heroTex.bladeSteel, 0.88f, 0.84f, 0.82f, 0.92f, flash)
                pop()
            }
            EnemyKind.HOUND -> Unit
        }
        pop()
    }

    private fun drawHound(lit: LitProgram, vpMatrix: FloatArray, e: EnemySim, time: Float) {
        val sc = 0.98f
        val flash = e.hitFlash
        val isMoving = e.state == EnemyAiState.CHASE && (e.vx * e.vx + e.vz * e.vz) > 0.08f
        val gallop = if (isMoving) sin(e.walkCycle * 1.4f) else 0f
        val wp = if (e.state == EnemyAiState.WINDUP) e.telegraphProgress.coerceIn(0f, 1f) else 0f
        val lunge = e.swingAnim.coerceIn(0f, 1f)
        val bodyY = 0.34f - wp * 0.09f + lunge * 0.10f + kotlin.math.abs(gallop) * 0.03f
        val bodyPitch = wp * 14f - lunge * 16f

        scale(sc, sc, sc)
        push()
        translate(0f, bodyY, 0f)
        rotX(bodyPitch)

        // Muscular brindled dark coat + iron studded collar
        emit(lit, vpMatrix, enemyMeshes.houndBody, heroTex.hair, 0.28f, 0.20f, 0.15f, 0.08f, flash)
        push(); translate(0f, 0.04f, 0.32f); rotX(78f)
        emit(lit, vpMatrix, enemyMeshes.houndCollar, heroTex.plateSteel, 0.42f, 0.42f, 0.44f, 0.65f, flash)
        pop()

        // Head, snout, pointed ears
        push()
        translate(0f, 0.08f, 0.42f)
        rotX(-bodyPitch * 0.6f + (if (e.state == EnemyAiState.STUNNED) 18f else 0f))
        emit(lit, vpMatrix, enemyMeshes.houndHead, heroTex.hair, 0.26f, 0.18f, 0.14f, 0.08f, flash)
        push(); translate(0f, -0.02f, 0.06f); rotX(90f)
        emit(lit, vpMatrix, enemyMeshes.houndSnout, heroTex.leather, 0.22f, 0.15f, 0.12f, 0.10f, flash)
        pop()
        emitScaled(lit, vpMatrix, enemyMeshes.houndEar, heroTex.hair, -0.068f, 0.09f, -0.02f, 1f, 1f, 1f, 0.20f, 0.14f, 0.11f, 0.06f, flash)
        emitScaled(lit, vpMatrix, enemyMeshes.houndEar, heroTex.hair, 0.068f, 0.09f, -0.02f, 1f, 1f, 1f, 0.20f, 0.14f, 0.11f, 0.06f, flash)
        pop()

        // Tail
        push()
        translate(0f, 0.06f, -0.34f)
        rotX(-42f + sin(time * 9f + e.id) * 14f)
        rotZ(sin(time * 12f + e.id) * 12f)
        emit(lit, vpMatrix, enemyMeshes.houndTail, heroTex.hair, 0.22f, 0.16f, 0.12f, 0.06f, flash)
        pop()

        // 4 galloping legs (opposite diagonal gait)
        val fSwing = gallop * 34f
        fun leg(lx: Float, lz: Float, pitch: Float) {
            push(); translate(lx, -0.02f, lz); rotX(pitch)
            emit(lit, vpMatrix, enemyMeshes.houndLeg, heroTex.hair, 0.22f, 0.15f, 0.12f, 0.07f, flash)
            pop()
        }
        leg(-0.11f, 0.25f, fSwing)
        leg(0.11f, 0.25f, -fSwing)
        leg(-0.11f, -0.24f, -fSwing)
        leg(0.11f, -0.24f, fSwing)
        pop()
    }

    private data class Quint(val tex: Int, val r: Float, val g: Float, val b: Float, val spec: Float)
    private fun HeroTextures.ironOrSteel(tex: HeroTextures): Int = tex.plateSteel
}
