package com.example.gl

import android.opengl.GLES20
import android.opengl.Matrix
import com.example.game.DungeonSimulation
import com.example.model.HeroOrigin
import com.example.model.ItemRarity
import com.example.model.WeaponKind
import kotlin.math.PI

/**
 * Allocation-free hierarchical skeletal renderer for the high-detail heavy warrior hero.
 * Uses dedicated 512x512 mipmapped material textures (forged plate steel, riveted maille,
 * quilted gambeson, saddle-stitched leather, wool cloak, homespun hose, warm skin, hair,
 * whetstone-ground blade steel, and planked oak shield).
 */
class HeroRenderer(
    private val meshes: HeroMeshSet,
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

    private fun translate(x: Float, y: Float, z: Float) {
        Matrix.translateM(stack[top], 0, x, y, z)
    }

    private fun rotX(deg: Float) {
        if (deg != 0f) Matrix.rotateM(stack[top], 0, deg, 1f, 0f, 0f)
    }

    private fun rotY(deg: Float) {
        if (deg != 0f) Matrix.rotateM(stack[top], 0, deg, 0f, 1f, 0f)
    }

    private fun rotZ(deg: Float) {
        if (deg != 0f) Matrix.rotateM(stack[top], 0, deg, 0f, 0f, 1f)
    }

    private fun scale(sx: Float, sy: Float, sz: Float) {
        Matrix.scaleM(stack[top], 0, sx, sy, sz)
    }

    private fun emit(
        lit: LitProgram,
        vpMatrix: FloatArray,
        mesh: GlMesh,
        texId: Int,
        r: Float, g: Float, b: Float,
        spec: Float,
        flash: Float
    ) {
        Matrix.multiplyMM(mvp, 0, vpMatrix, 0, stack[top], 0)
        GLES20.glUniformMatrix4fv(lit.uModel, 1, false, stack[top], 0)
        GLES20.glUniformMatrix4fv(lit.uMvp, 1, false, mvp, 0)
        GLES20.glUniform3f(lit.uTint, r, g, b)
        GLES20.glUniform1f(lit.uSpecStrength, spec)
        GLES20.glUniform1f(lit.uHitFlash, flash)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        mesh.drawLit(lit)
    }

    private fun emitScaled(
        lit: LitProgram,
        vpMatrix: FloatArray,
        mesh: GlMesh,
        texId: Int,
        tx: Float, ty: Float, tz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float,
        spec: Float,
        flash: Float
    ) {
        push()
        translate(tx, ty, tz)
        scale(sx, sy, sz)
        emit(lit, vpMatrix, mesh, texId, r, g, b, spec, flash)
        pop()
    }

    fun draw(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        sim: DungeonSimulation,
        pose: HeroPose
    ) {
        val h = sim.hero
        val flash = h.hitFlash
        val origin = sim.origin
        val wpn = sim.equippedWeapon.weaponKind ?: WeaponKind.SWORD
        val hasShield = sim.equippedOffhand != null
        val armorItem = sim.equippedArmor
        val helmItem = sim.equippedHelm
        val armorRarity = armorItem?.rarity ?: ItemRarity.WORN
        val helmRarity = helmItem?.rarity ?: ItemRarity.WORN
        val wpnRarity = sim.equippedWeapon.rarity

        // Origin cloth/cloak palette (grim dark medieval)
        val (cloakR, cloakG, cloakB) = when (origin) {
            HeroOrigin.MAN_AT_ARMS -> Triple(0.58f, 0.16f, 0.14f)
            HeroOrigin.EXECUTIONER -> Triple(0.32f, 0.15f, 0.14f)
            HeroOrigin.RANGER -> Triple(0.24f, 0.35f, 0.22f)
        }
        val (gambR, gambG, gambB) = when (origin) {
            HeroOrigin.MAN_AT_ARMS -> Triple(0.42f, 0.29f, 0.21f)
            HeroOrigin.EXECUTIONER -> Triple(0.28f, 0.24f, 0.22f)
            HeroOrigin.RANGER -> Triple(0.32f, 0.27f, 0.19f)
        }
        val (metalR, metalG, metalB, metalSpec) = armorPalette(armorItem != null, armorRarity)
        val (trimR, trimG, trimB) = trimPalette(armorRarity)
        val (helmR, helmG, helmB, helmSpec) = armorPalette(helmItem != null, helmRarity)
        val (wpnTrimR, wpnTrimG, wpnTrimB) = trimPalette(wpnRarity)

        // Warm realistic skin, dark brown hair, oiled leather, homespun wool hose
        val skinR = 0.80f; val skinG = 0.62f; val skinB = 0.50f
        val hairR = 0.30f; val hairG = 0.21f; val hairB = 0.14f
        val leatherR = 0.34f; val leatherG = 0.24f; val leatherB = 0.17f
        val trouserR = 0.30f; val trouserG = 0.25f; val trouserB = 0.22f

        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(h.x, 0f, h.z)
        rotY(h.yaw * (180f / PI.toFloat()) + pose.extraSpinYaw)
        scale(0.90f, 0.90f, 0.90f)

        // Root / Pelvis at y = 0.94 so boot soles sit firmly on stone floor
        push()
        translate(pose.rootX, 0.94f + pose.rootY, pose.rootZ)
        rotY(pose.pelvisYaw)
        rotX(pose.pelvisPitch)
        rotZ(pose.pelvisRoll)

        // Pelvis (heavy hose), quilted gambeson skirt/fauld, saddle-stitched leather belt & medallion buckle
        emit(lit, vpMatrix, meshes.pelvis, heroTex.trousers, trouserR, trouserG, trouserB, 0.08f, flash)
        emit(lit, vpMatrix, meshes.skirt, heroTex.gambeson, gambR, gambG, gambB, 0.10f, flash)
        emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.11f, 0f, 1.0f, 1.0f, 1.0f, leatherR, leatherG, leatherB, 0.24f, flash)
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.11f, 0.184f, 0.11f, 0.095f, 0.048f, trimR, trimG, trimB, 0.78f, flash)

        // === LEFT LEG (-X shield side) ===
        drawLeg(
            lit, vpMatrix,
            hipX = -0.145f,
            thighPitch = pose.leftThighPitch, thighRoll = pose.leftThighRoll,
            kneePitch = pose.leftKneePitch, anklePitch = pose.leftAnklePitch,
            trouserR = trouserR, trouserG = trouserG, trouserB = trouserB,
            greaveR = metalR, greaveG = metalG, greaveB = metalB, greaveSpec = metalSpec,
            leatherR = leatherR, leatherG = leatherG, leatherB = leatherB,
            hasArmorGreaves = armorItem != null,
            flash = flash
        )

        // === RIGHT LEG (+X weapon side) ===
        drawLeg(
            lit, vpMatrix,
            hipX = 0.145f,
            thighPitch = pose.rightThighPitch, thighRoll = pose.rightThighRoll,
            kneePitch = pose.rightKneePitch, anklePitch = pose.rightAnklePitch,
            trouserR = trouserR, trouserG = trouserG, trouserB = trouserB,
            greaveR = metalR, greaveG = metalG, greaveB = metalB, greaveSpec = metalSpec,
            leatherR = leatherR, leatherG = leatherG, leatherB = leatherB,
            hasArmorGreaves = armorItem != null,
            flash = flash
        )

        // === SPINE / TORSO ===
        push()
        translate(0f, 0.11f, 0f)
        rotY(pose.spineYaw)
        rotX(pose.spinePitch)
        rotZ(pose.spineRoll)

        // Barrel-chested hauberk/chainmail underlayer with forged plate cuirass shell
        push()
        scale(pose.breathScale, 1f + (pose.breathScale - 1f) * 0.4f, pose.breathScale)
        emit(lit, vpMatrix, meshes.torso, heroTex.chainmail, 0.68f, 0.70f, 0.74f, 0.42f, flash)
        emit(lit, vpMatrix, meshes.cuirassPlate, heroTex.plateSteel, metalR, metalG, metalB, metalSpec, flash)
        // Origin cloth tabard strip down chest center
        emitScaled(lit, vpMatrix, meshes.cube, heroTex.woolCloak, 0f, 0.28f, 0.228f, 0.135f, 0.34f, 0.024f, cloakR, cloakG, cloakB, 0.06f, flash)
        // Beveled steel gorget collar ring
        emitScaled(lit, vpMatrix, meshes.belt, heroTex.plateSteel, 0f, 0.51f, 0f, 0.72f, 0.85f, 0.72f, trimR, trimG, trimB, 0.72f, flash)
        pop()

        // === DYNAMIC HINGED CLOAK ===
        push()
        translate(0f, 0.49f, -0.205f)
        rotX(pose.cloakUpperPitch)
        rotZ(pose.cloakRoll)
        emit(lit, vpMatrix, meshes.capeTop, heroTex.woolCloak, cloakR, cloakG, cloakB, 0.05f, flash)
        translate(0f, -0.43f, -0.055f)
        rotX(pose.cloakLowerPitch)
        emit(lit, vpMatrix, meshes.capeLower, heroTex.woolCloak, cloakR * 0.90f, cloakG * 0.90f, cloakB * 0.90f, 0.04f, flash)
        pop()

        // === NECK & HEAD ===
        push()
        translate(0f, 0.52f, 0.01f)
        rotY(pose.headYaw)
        rotX(pose.headPitch)
        emit(lit, vpMatrix, meshes.neck, heroTex.skin, skinR, skinG, skinB, 0.08f, flash)

        translate(0f, 0.085f, 0.01f)
        if (helmItem == null) {
            emit(lit, vpMatrix, meshes.head, heroTex.skin, skinR, skinG, skinB, 0.09f, flash)
            emit(lit, vpMatrix, meshes.hairCap, heroTex.hair, hairR, hairG, hairB, 0.07f, flash)
            emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.skin, 0f, 0.195f, 0.112f, 0.85f, 0.85f, 0.85f, skinR * 0.86f, skinG * 0.82f, skinB * 0.78f, 0.08f, flash)
            emitScaled(lit, vpMatrix, meshes.nose, heroTex.skin, 0f, 0.140f, 0.122f, 0.95f, 1.0f, 1.0f, skinR * 0.95f, skinG * 0.90f, skinB * 0.86f, 0.08f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, -0.042f, 0.175f, 0.118f, 0.030f, 0.018f, 0.018f, 0.16f, 0.12f, 0.10f, 0.12f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, 0.042f, 0.175f, 0.118f, 0.030f, 0.018f, 0.018f, 0.16f, 0.12f, 0.10f, 0.12f, flash)
        } else {
            emit(lit, vpMatrix, meshes.head, heroTex.skin, skinR * 0.88f, skinG * 0.84f, skinB * 0.80f, 0.08f, flash)
            when (origin) {
                HeroOrigin.MAN_AT_ARMS -> {
                    emit(lit, vpMatrix, meshes.helmBarbute, heroTex.plateSteel, helmR, helmG, helmB, helmSpec, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.17f, 0.155f, 0.22f, 0.042f, 0.03f, trimR, trimG, trimB, 0.76f, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.11f, 0.160f, 0.04f, 0.12f, 0.03f, trimR, trimG, trimB, 0.76f, flash)
                }
                HeroOrigin.EXECUTIONER -> {
                    emit(lit, vpMatrix, meshes.helmExecutioner, heroTex.plateSteel, helmR * 0.78f, helmG * 0.76f, helmB * 0.78f, helmSpec, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, textures.white, 0f, 0.155f, 0.156f, 0.21f, 0.035f, 0.025f, 0.08f, 0.07f, 0.07f, 0.05f, flash)
                }
                HeroOrigin.RANGER -> {
                    emit(lit, vpMatrix, meshes.helmKettle, heroTex.plateSteel, helmR * 0.90f, helmG * 0.88f, helmB * 0.84f, helmSpec, flash)
                    emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.skin, 0f, 0.165f, 0.115f, 0.85f, 0.75f, 0.85f, skinR * 0.85f, skinG * 0.80f, skinB * 0.75f, 0.08f, flash)
                }
            }
        }
        pop() // end head

        val pScale = if (origin == HeroOrigin.RANGER) 0.90f else 1.12f

        // === LEFT ARM (-X shield side) ===
        push()
        translate(-0.335f, 0.435f, 0f)
        emitScaled(lit, vpMatrix, meshes.pauldron, heroTex.plateSteel, -0.02f, 0.03f, 0f, pScale, pScale, pScale, metalR, metalG, metalB, metalSpec, flash)
        rotX(pose.leftArmPitch)
        rotZ(pose.leftArmRoll)
        rotY(pose.leftArmYaw)
        emit(lit, vpMatrix, meshes.upperArm, heroTex.gambeson, gambR * 1.12f, gambG * 1.12f, gambB * 1.12f, 0.12f, flash)

        translate(0f, -0.32f, 0f)
        // Domed elbow couter armor cap
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, -0.01f, 0f, -0.035f, 0.145f, 0.135f, 0.135f, metalR, metalG, metalB, metalSpec, flash)
        rotX(pose.leftElbowPitch)
        emit(lit, vpMatrix, meshes.forearm, heroTex.plateSteel, metalR * 0.94f, metalG * 0.94f, metalB * 0.94f, metalSpec * 0.95f, flash)
        emitScaled(lit, vpMatrix, meshes.gauntlet, heroTex.leather, 0f, -0.31f, 0f, 1.0f, 1.0f, 1.0f, leatherR * 1.2f, leatherG * 1.2f, leatherB * 1.2f, 0.32f, flash)

        if (hasShield) {
            push()
            translate(-0.085f, -0.22f, 0.06f + pose.shieldPushZ)
            rotY(pose.shieldYaw)
            if (origin == HeroOrigin.RANGER) {
                rotZ(90f)
                emit(lit, vpMatrix, meshes.shieldBuckler, heroTex.plateSteel, metalR * 0.88f, metalG * 0.86f, metalB * 0.82f, 0.68f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.045f, 0f, 0.15f, 0.07f, 0.15f, trimR, trimG, trimB, 0.80f, flash)
            } else {
                rotX(90f)
                emit(lit, vpMatrix, meshes.shieldHeater, heroTex.shieldWood, 0.56f, 0.38f, 0.27f, 0.18f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.10f, 0.02f, 0f, 0.028f, 0.44f, 0.06f, trimR, trimG, trimB, 0.74f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.10f, 0.08f, 0f, 0.028f, 0.06f, 0.34f, trimR, trimG, trimB, 0.74f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, -0.115f, 0.08f, 0f, 0.06f, 0.11f, 0.11f, trimR, trimG, trimB, 0.82f, flash)
            }
            pop()
        }
        pop() // end left arm

        // === RIGHT ARM (+X weapon side) ===
        push()
        translate(0.335f, 0.435f, 0f)
        emitScaled(lit, vpMatrix, meshes.pauldron, heroTex.plateSteel, 0.02f, 0.03f, 0f, pScale, pScale, pScale, metalR, metalG, metalB, metalSpec, flash)
        rotX(pose.rightArmPitch)
        rotZ(pose.rightArmRoll)
        rotY(pose.rightArmYaw)
        emit(lit, vpMatrix, meshes.upperArm, heroTex.gambeson, gambR * 1.12f, gambG * 1.12f, gambB * 1.12f, 0.12f, flash)

        translate(0f, -0.32f, 0f)
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0.01f, 0f, -0.035f, 0.145f, 0.135f, 0.135f, metalR, metalG, metalB, metalSpec, flash)
        rotX(pose.rightElbowPitch)
        emit(lit, vpMatrix, meshes.forearm, heroTex.plateSteel, metalR * 0.94f, metalG * 0.94f, metalB * 0.94f, metalSpec * 0.95f, flash)

        translate(0f, -0.31f, 0f)
        emit(lit, vpMatrix, meshes.gauntlet, heroTex.leather, leatherR * 1.2f, leatherG * 1.2f, leatherB * 1.2f, 0.32f, flash)
        drawWeapon(lit, vpMatrix, textures, wpn, pose, wpnTrimR, wpnTrimG, wpnTrimB, flash)

        pop() // end right arm
        pop() // end spine
        pop() // end pelvis
    }

    private fun drawLeg(
        lit: LitProgram,
        vpMatrix: FloatArray,
        hipX: Float,
        thighPitch: Float,
        thighRoll: Float,
        kneePitch: Float,
        anklePitch: Float,
        trouserR: Float, trouserG: Float, trouserB: Float,
        greaveR: Float, greaveG: Float, greaveB: Float, greaveSpec: Float,
        leatherR: Float, leatherG: Float, leatherB: Float,
        hasArmorGreaves: Boolean,
        flash: Float
    ) {
        push()
        translate(hipX, 0f, 0f)
        rotX(thighPitch)
        rotZ(thighRoll)
        emit(lit, vpMatrix, meshes.thigh, heroTex.trousers, trouserR, trouserG, trouserB, 0.10f, flash)
        // Smooth domed steel knee poleyn
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, -0.43f, 0.088f, 0.165f, 0.155f, 0.11f, greaveR, greaveG, greaveB, greaveSpec, flash)

        translate(0f, -0.44f, 0f)
        rotX(kneePitch)
        val shinTex = if (hasArmorGreaves) heroTex.plateSteel else heroTex.leather
        val shinR = if (hasArmorGreaves) greaveR else leatherR * 1.12f
        val shinG = if (hasArmorGreaves) greaveG else leatherG * 1.12f
        val shinB = if (hasArmorGreaves) greaveB else leatherB * 1.12f
        val shinSpec = if (hasArmorGreaves) greaveSpec else 0.24f
        emit(lit, vpMatrix, meshes.calf, shinTex, shinR, shinG, shinB, shinSpec, flash)

        translate(0f, -0.42f, 0f)
        rotX(anklePitch)
        rotY(if (hipX < 0f) -7f else 7f)
        emit(lit, vpMatrix, meshes.boot, heroTex.leather, leatherR, leatherG, leatherB, 0.24f, flash)
        pop()
    }

    private fun drawWeapon(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        kind: WeaponKind,
        pose: HeroPose,
        trimR: Float, trimG: Float, trimB: Float,
        flash: Float
    ) {
        push()
        translate(0.01f, -0.04f, 0.03f)
        rotX(pose.weaponPitch)
        rotZ(pose.weaponRoll)
        rotY(pose.weaponYaw)

        when (kind) {
            WeaponKind.SWORD -> {
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0f, -0.22f, 0.085f, 0.085f, 0.085f, trimR, trimG, trimB, 0.78f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.10f, 0.045f, 0.05f, 0.22f, 0.36f, 0.24f, 0.16f, 0.16f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.02f, 0.30f, 0.06f, 0.055f, trimR, trimG, trimB, 0.78f, flash)
                push()
                translate(0f, 0f, 0.03f)
                emit(lit, vpMatrix, meshes.swordBlade, heroTex.bladeSteel, 0.90f, 0.92f, 0.95f, 0.92f, flash)
                pop()
            }
            WeaponKind.AXE -> {
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.36f, 0.065f, 0.065f, 1.32f, 0.46f, 0.30f, 0.18f, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.84f, 0.10f, 0.10f, 0.16f, trimR, trimG, trimB, 0.70f, flash)
                push()
                translate(0f, 0f, 0.84f)
                rotZ(90f)
                emit(lit, vpMatrix, meshes.axeBlade, heroTex.bladeSteel, 0.86f, 0.88f, 0.92f, 0.90f, flash)
                pop()
            }
            WeaponKind.MACE -> {
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.28f, 0.06f, 0.06f, 0.98f, 0.40f, 0.27f, 0.17f, 0.18f, flash)
                push()
                translate(0f, 0f, 0.78f)
                rotX(90f)
                emit(lit, vpMatrix, meshes.maceHead, heroTex.plateSteel, 0.82f, 0.84f, 0.88f, 0.88f, flash)
                pop()
            }
            WeaponKind.SABER -> {
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.09f, 0.042f, 0.048f, 0.20f, 0.34f, 0.22f, 0.15f, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0.06f, 0f, 0.00f, 0.14f, 0.045f, 0.16f, trimR, trimG, trimB, 0.76f, flash)
                push()
                translate(0f, 0f, 0.02f)
                emit(lit, vpMatrix, meshes.saberBlade, heroTex.bladeSteel, 0.92f, 0.94f, 0.96f, 0.92f, flash)
                pop()
            }
            WeaponKind.HALBERD -> {
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.56f, 0.062f, 0.062f, 1.76f, 0.46f, 0.30f, 0.18f, 0.15f, flash)
                push()
                translate(0f, 0f, 1.38f)
                emit(lit, vpMatrix, meshes.halberdHead, heroTex.bladeSteel, 0.88f, 0.90f, 0.94f, 0.90f, flash)
                pop()
            }
        }
        pop()
    }

    private fun armorPalette(equipped: Boolean, rarity: ItemRarity): Quad {
        if (!equipped) return Quad(0.54f, 0.53f, 0.52f, 0.38f)
        return when (rarity) {
            ItemRarity.WORN -> Quad(0.60f, 0.58f, 0.56f, 0.44f)
            ItemRarity.FORGED -> Quad(0.72f, 0.74f, 0.78f, 0.64f)
            ItemRarity.MASTERWORK -> Quad(0.80f, 0.78f, 0.74f, 0.78f)
            ItemRarity.RELIC -> Quad(0.50f, 0.41f, 0.40f, 0.88f)
        }
    }

    private fun trimPalette(rarity: ItemRarity): Triple<Float, Float, Float> = when (rarity) {
        ItemRarity.WORN -> Triple(0.62f, 0.58f, 0.52f)
        ItemRarity.FORGED -> Triple(0.80f, 0.76f, 0.68f)
        ItemRarity.MASTERWORK -> Triple(0.90f, 0.68f, 0.30f)
        ItemRarity.RELIC -> Triple(0.92f, 0.38f, 0.26f)
    }

    private data class Quad(val r: Float, val g: Float, val b: Float, val spec: Float)
}
