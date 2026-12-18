package com.example.gl

import android.opengl.GLES20
import android.opengl.Matrix
import com.example.game.DungeonSimulation
import com.example.model.HeroOrigin
import com.example.model.ItemRarity
import com.example.model.WeaponKind
import kotlin.math.PI

/**
 * Allocation-free hierarchical skeletal renderer for the anatomically proportioned
 * heavy warrior hero. Supports class silhouettes, rarity-driven steel/trim polish,
 * bare sculpted head with short hair (matching reference) when unhelmed,
 * armored cuirass/pauldrons, dynamic hinged cloak, shields, and 5 detailed weapons.
 */
class HeroRenderer(private val meshes: HeroMeshSet) {

    private val stack = Array(14) { FloatArray(16) }
    private var top = 0
    private val mvp = FloatArray(16)
    private val temp = FloatArray(16)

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

        // Origin cloth/cloak palette (strictly grim dark medieval)
        val (cloakR, cloakG, cloakB) = when (origin) {
            HeroOrigin.MAN_AT_ARMS -> Triple(0.54f, 0.14f, 0.12f)
            HeroOrigin.EXECUTIONER -> Triple(0.28f, 0.13f, 0.12f)
            HeroOrigin.RANGER -> Triple(0.20f, 0.31f, 0.19f)
        }
        val (gambR, gambG, gambB) = when (origin) {
            HeroOrigin.MAN_AT_ARMS -> Triple(0.36f, 0.24f, 0.18f)
            HeroOrigin.EXECUTIONER -> Triple(0.22f, 0.19f, 0.18f)
            HeroOrigin.RANGER -> Triple(0.27f, 0.22f, 0.16f)
        }
        val (metalR, metalG, metalB, metalSpec) = armorPalette(armorItem != null, armorRarity)
        val (trimR, trimG, trimB) = trimPalette(armorRarity)
        val (helmR, helmG, helmB, helmSpec) = armorPalette(helmItem != null, helmRarity)
        val (wpnTrimR, wpnTrimG, wpnTrimB) = trimPalette(wpnRarity)

        // Warm skin & short brown hair matching reference photo
        val skinR = 0.78f; val skinG = 0.60f; val skinB = 0.48f
        val hairR = 0.26f; val hairG = 0.18f; val hairB = 0.12f
        val leatherR = 0.27f; val leatherG = 0.19f; val leatherB = 0.14f
        val trouserR = 0.24f; val trouserG = 0.20f; val trouserB = 0.18f

        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(h.x, 0f, h.z)
        rotY(h.yaw * (180f / PI.toFloat()) + pose.extraSpinYaw)
        // Scale down slightly to fit comfortably under 2.25-unit dungeon arches while remaining imposing & broad
        scale(0.90f, 0.90f, 0.90f)

        // Root / Pelvis at y = 0.94 so boots sit firmly on stone floor
        push()
        translate(0f, 0.94f + pose.rootY, pose.rootZ)
        rotY(pose.pelvisYaw)
        rotX(pose.pelvisPitch)
        rotZ(pose.pelvisRoll)

        // Solid pelvis + armored tasset/gambeson skirt + heavy leather belt
        emit(lit, vpMatrix, meshes.pelvis, textures.white, trouserR, trouserG, trouserB, 0.10f, flash)
        emit(lit, vpMatrix, meshes.skirt, textures.white, gambR, gambG, gambB, 0.12f, flash)
        emitScaled(lit, vpMatrix, meshes.belt, textures.white, 0f, 0.11f, 0f, 1.0f, 1.0f, 1.0f, leatherR, leatherG, leatherB, 0.20f, flash)
        // Front belt buckle
        emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, 0.11f, 0.185f, 0.08f, 0.075f, 0.03f, trimR, trimG, trimB, 0.72f, flash)

        // === LEFT LEG (-X shield side) ===
        drawLeg(
            lit, vpMatrix, textures,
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
            lit, vpMatrix, textures,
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

        // Thick barrel-chested torso (gambeson/mail base) with subtle breathing expansion
        push()
        scale(pose.breathScale, 1f + (pose.breathScale - 1f) * 0.4f, pose.breathScale)
        emit(lit, vpMatrix, meshes.torso, textures.iron, gambR * 1.15f, gambG * 1.15f, gambB * 1.15f, 0.18f, flash)
        // Plate breastplate shell (heavier sheen when armor equipped, still armored base when starting)
        emit(lit, vpMatrix, meshes.cuirassPlate, textures.iron, metalR, metalG, metalB, metalSpec, flash)
        // Subtle surcoat chest stripe / baldric
        emitScaled(lit, vpMatrix, meshes.cube, textures.white, 0f, 0.28f, 0.228f, 0.14f, 0.34f, 0.025f, cloakR, cloakG, cloakB, 0.08f, flash)
        // Metal collar gorget trim
        emitScaled(lit, vpMatrix, meshes.belt, textures.iron, 0f, 0.51f, 0f, 0.72f, 0.85f, 0.72f, trimR, trimG, trimB, 0.65f, flash)
        pop()

        // === DYNAMIC HINGED CLOAK ===
        push()
        translate(0f, 0.49f, -0.205f)
        rotX(pose.cloakUpperPitch)
        rotZ(pose.cloakRoll)
        emit(lit, vpMatrix, meshes.capeTop, textures.white, cloakR, cloakG, cloakB, 0.06f, flash)
        translate(0f, -0.43f, -0.055f)
        rotX(pose.cloakLowerPitch)
        emit(lit, vpMatrix, meshes.capeLower, textures.white, cloakR * 0.90f, cloakG * 0.90f, cloakB * 0.90f, 0.05f, flash)
        pop()

        // === NECK & HEAD ===
        push()
        translate(0f, 0.52f, 0.01f)
        rotY(pose.headYaw)
        rotX(pose.headPitch)
        // Thick muscular warrior neck (matching reference build)
        emit(lit, vpMatrix, meshes.neck, textures.white, skinR, skinG, skinB, 0.08f, flash)

        translate(0f, 0.085f, 0.01f)
        if (helmItem == null) {
            // Bare sculpted strongman head matching the reference lineup
            emit(lit, vpMatrix, meshes.head, textures.white, skinR, skinG, skinB, 0.09f, flash)
            emit(lit, vpMatrix, meshes.hairCap, textures.white, hairR, hairG, hairB, 0.05f, flash)
            emitScaled(lit, vpMatrix, meshes.browRidge, textures.white, 0f, 0.195f, 0.112f, 0.85f, 0.85f, 0.85f, skinR * 0.86f, skinG * 0.82f, skinB * 0.78f, 0.08f, flash)
            emitScaled(lit, vpMatrix, meshes.nose, textures.white, 0f, 0.140f, 0.122f, 0.95f, 1.0f, 1.0f, skinR * 0.95f, skinG * 0.90f, skinB * 0.86f, 0.08f, flash)
            // Deep-set shaded eyes
            emitScaled(lit, vpMatrix, meshes.cube, textures.white, -0.042f, 0.175f, 0.118f, 0.032f, 0.018f, 0.015f, 0.18f, 0.13f, 0.10f, 0.05f, flash)
            emitScaled(lit, vpMatrix, meshes.cube, textures.white, 0.042f, 0.175f, 0.118f, 0.032f, 0.018f, 0.015f, 0.18f, 0.13f, 0.10f, 0.05f, flash)
        } else {
            // Show lower jaw/face peek under helm + sculpted class-distinct steel helm
            emit(lit, vpMatrix, meshes.head, textures.white, skinR * 0.88f, skinG * 0.84f, skinB * 0.80f, 0.08f, flash)
            when (origin) {
                HeroOrigin.MAN_AT_ARMS -> {
                    emit(lit, vpMatrix, meshes.helmBarbute, textures.iron, helmR, helmG, helmB, helmSpec, flash)
                    // Bronze visor band & nasal guard
                    emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, 0.17f, 0.155f, 0.22f, 0.042f, 0.03f, trimR, trimG, trimB, 0.72f, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, 0.11f, 0.160f, 0.04f, 0.12f, 0.03f, trimR, trimG, trimB, 0.72f, flash)
                }
                HeroOrigin.EXECUTIONER -> {
                    emit(lit, vpMatrix, meshes.helmExecutioner, textures.iron, helmR * 0.78f, helmG * 0.76f, helmB * 0.78f, helmSpec, flash)
                    // Dark eye slit band
                    emitScaled(lit, vpMatrix, meshes.cube, textures.white, 0f, 0.155f, 0.156f, 0.21f, 0.035f, 0.025f, 0.08f, 0.07f, 0.07f, 0.05f, flash)
                }
                HeroOrigin.RANGER -> {
                    emit(lit, vpMatrix, meshes.helmKettle, textures.iron, helmR * 0.90f, helmG * 0.88f, helmB * 0.84f, helmSpec, flash)
                    emitScaled(lit, vpMatrix, meshes.browRidge, textures.white, 0f, 0.165f, 0.115f, 0.85f, 0.75f, 0.85f, skinR * 0.85f, skinG * 0.80f, skinB * 0.75f, 0.08f, flash)
                }
            }
        }
        pop() // end head

        // === LEFT ARM (-X shield side) ===
        push()
        translate(-0.335f, 0.435f, 0f)
        // Curved layered pauldron (wider on Man-at-Arms/Executioner, sleeker on Ranger)
        val pScale = if (origin == HeroOrigin.RANGER) 0.90f else 1.12f
        emitScaled(lit, vpMatrix, meshes.pauldron, textures.iron, -0.02f, 0.03f, 0f, pScale, pScale, pScale, metalR, metalG, metalB, metalSpec, flash)
        rotX(pose.leftArmPitch)
        rotZ(pose.leftArmRoll)
        rotY(pose.leftArmYaw)
        emit(lit, vpMatrix, meshes.upperArm, textures.white, gambR * 1.1f, gambG * 1.1f, gambB * 1.1f, 0.16f, flash)

        translate(0f, -0.32f, 0f)
        rotX(pose.leftElbowPitch)
        emit(lit, vpMatrix, meshes.forearm, textures.iron, metalR * 0.92f, metalG * 0.92f, metalB * 0.92f, metalSpec * 0.9f, flash)
        emitScaled(lit, vpMatrix, meshes.gauntlet, textures.iron, 0f, -0.31f, 0f, 1.0f, 1.0f, 1.0f, leatherR * 1.2f, leatherG * 1.2f, leatherB * 1.2f, 0.35f, flash)

        if (hasShield) {
            push()
            translate(-0.085f, -0.22f, 0.06f + pose.shieldPushZ)
            rotY(pose.shieldYaw)
            if (origin == HeroOrigin.RANGER) {
                rotZ(90f)
                emit(lit, vpMatrix, meshes.shieldBuckler, textures.iron, metalR * 0.88f, metalG * 0.86f, metalB * 0.82f, 0.65f, flash)
                emitScaled(lit, vpMatrix, meshes.cylinder, textures.iron, 0f, 0.04f, 0f, 0.13f, 0.04f, 0.13f, trimR, trimG, trimB, 0.75f, flash)
            } else {
                // Rotate so shield top (+Y) aligns with forearm +Z (world up when arm is bent in guard)
                rotX(90f)
                emit(lit, vpMatrix, meshes.shieldHeater, textures.wood, 0.44f, 0.27f, 0.18f, 0.25f, flash)
                // Shield boss & heraldic iron cross band
                emitScaled(lit, vpMatrix, meshes.cube, textures.iron, -0.088f, 0.02f, 0f, 0.03f, 0.44f, 0.06f, trimR, trimG, trimB, 0.72f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, textures.iron, -0.088f, 0.08f, 0f, 0.03f, 0.06f, 0.34f, trimR, trimG, trimB, 0.72f, flash)
            }
            pop()
        }
        pop() // end left arm

        // === RIGHT ARM (+X weapon side) ===
        push()
        translate(0.335f, 0.435f, 0f)
        emitScaled(lit, vpMatrix, meshes.pauldron, textures.iron, 0.02f, 0.03f, 0f, pScale, pScale, pScale, metalR, metalG, metalB, metalSpec, flash)
        rotX(pose.rightArmPitch)
        rotZ(pose.rightArmRoll)
        rotY(pose.rightArmYaw)
        emit(lit, vpMatrix, meshes.upperArm, textures.white, gambR * 1.1f, gambG * 1.1f, gambB * 1.1f, 0.16f, flash)

        translate(0f, -0.32f, 0f)
        rotX(pose.rightElbowPitch)
        emit(lit, vpMatrix, meshes.forearm, textures.iron, metalR * 0.92f, metalG * 0.92f, metalB * 0.92f, metalSpec * 0.9f, flash)

        // Gauntlet & Weapon mounted at wrist
        translate(0f, -0.31f, 0f)
        emit(lit, vpMatrix, meshes.gauntlet, textures.iron, leatherR * 1.2f, leatherG * 1.2f, leatherB * 1.2f, 0.35f, flash)
        drawWeapon(lit, vpMatrix, textures, wpn, pose, wpnTrimR, wpnTrimG, wpnTrimB, flash)

        pop() // end right arm
        pop() // end spine
        pop() // end pelvis
    }

    private fun drawLeg(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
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
        // Heavy muscular thigh
        emit(lit, vpMatrix, meshes.thigh, textures.white, trouserR, trouserG, trouserB, 0.12f, flash)
        // Subtle steel knee cop (poleyn)
        emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, -0.42f, 0.085f, 0.14f, 0.13f, 0.07f, greaveR, greaveG, greaveB, greaveSpec, flash)

        translate(0f, -0.44f, 0f)
        rotX(kneePitch)
        val shinR = if (hasArmorGreaves) greaveR else leatherR * 1.05f
        val shinG = if (hasArmorGreaves) greaveG else leatherG * 1.05f
        val shinB = if (hasArmorGreaves) greaveB else leatherB * 1.05f
        val shinSpec = if (hasArmorGreaves) greaveSpec else 0.20f
        emit(lit, vpMatrix, meshes.calf, textures.iron, shinR, shinG, shinB, shinSpec, flash)

        translate(0f, -0.42f, 0f)
        rotX(anklePitch)
        // Slight outward natural foot turnout (±8°) matching reference stance
        rotY(if (hipX < 0f) -8f else 8f)
        emit(lit, vpMatrix, meshes.boot, textures.white, leatherR, leatherG, leatherB, 0.22f, flash)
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
                // Pommel & leather grip
                emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, 0f, -0.22f, 0.065f, 0.065f, 0.065f, trimR, trimG, trimB, 0.72f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, -0.10f, 0.045f, 0.05f, 0.22f, 0.34f, 0.22f, 0.14f, 0.12f, flash)
                // Crossguard
                emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, 0f, 0.02f, 0.30f, 0.06f, 0.055f, trimR, trimG, trimB, 0.75f, flash)
                // Tapered fuller blade
                push()
                translate(0f, 0f, 0.03f)
                emit(lit, vpMatrix, meshes.swordBlade, textures.iron, 0.86f, 0.88f, 0.92f, 0.88f, flash)
                pop()
            }
            WeaponKind.AXE -> {
                // Long heavy ash shaft
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.36f, 0.065f, 0.065f, 1.32f, 0.42f, 0.27f, 0.16f, 0.14f, flash)
                // Steel collar ferrule
                emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, 0f, 0.84f, 0.10f, 0.10f, 0.16f, trimR, trimG, trimB, 0.65f, flash)
                // Crescent bearded blade
                push()
                translate(0f, 0f, 0.84f)
                rotZ(90f)
                emit(lit, vpMatrix, meshes.axeBlade, textures.iron, 0.82f, 0.84f, 0.88f, 0.86f, flash)
                pop()
            }
            WeaponKind.MACE -> {
                // Heavy iron-bound shaft
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.28f, 0.06f, 0.06f, 0.98f, 0.38f, 0.25f, 0.15f, 0.18f, flash)
                // Flanged gothic steel head
                push()
                translate(0f, 0f, 0.78f)
                rotX(90f)
                emit(lit, vpMatrix, meshes.maceHead, textures.iron, 0.78f, 0.80f, 0.84f, 0.86f, flash)
                pop()
            }
            WeaponKind.SABER -> {
                // Grip + D-guard knuckle bow
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, -0.09f, 0.042f, 0.048f, 0.20f, 0.32f, 0.20f, 0.14f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0.06f, 0f, 0.00f, 0.14f, 0.045f, 0.16f, trimR, trimG, trimB, 0.72f, flash)
                push()
                translate(0f, 0f, 0.02f)
                emit(lit, vpMatrix, meshes.saberBlade, textures.iron, 0.88f, 0.90f, 0.94f, 0.88f, flash)
                pop()
            }
            WeaponKind.HALBERD -> {
                // Long sturdy polearm shaft
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.56f, 0.062f, 0.062f, 1.76f, 0.42f, 0.27f, 0.16f, 0.15f, flash)
                // Axe + fluke + spear head
                push()
                translate(0f, 0f, 1.38f)
                emit(lit, vpMatrix, meshes.halberdHead, textures.iron, 0.84f, 0.86f, 0.90f, 0.88f, flash)
                pop()
            }
        }
        pop()
    }

    private fun armorPalette(equipped: Boolean, rarity: ItemRarity): Quad {
        if (!equipped) return Quad(0.46f, 0.45f, 0.44f, 0.36f)
        return when (rarity) {
            ItemRarity.WORN -> Quad(0.52f, 0.51f, 0.49f, 0.42f)
            ItemRarity.FORGED -> Quad(0.66f, 0.68f, 0.72f, 0.62f)
            ItemRarity.MASTERWORK -> Quad(0.74f, 0.72f, 0.68f, 0.76f)
            ItemRarity.RELIC -> Quad(0.44f, 0.36f, 0.36f, 0.86f)
        }
    }

    private fun trimPalette(rarity: ItemRarity): Triple<Float, Float, Float> = when (rarity) {
        ItemRarity.WORN -> Triple(0.58f, 0.54f, 0.48f)
        ItemRarity.FORGED -> Triple(0.76f, 0.72f, 0.64f)
        ItemRarity.MASTERWORK -> Triple(0.88f, 0.66f, 0.28f)
        ItemRarity.RELIC -> Triple(0.92f, 0.36f, 0.24f)
    }

    private data class Quad(val r: Float, val g: Float, val b: Float, val spec: Float)
}
