package com.example.gl

import android.opengl.GLES20
import android.opengl.Matrix
import com.example.game.DungeonSimulation
import com.example.model.ArmorClass
import com.example.model.ArmorSetId
import com.example.model.GearItem
import com.example.model.HeroOrigin
import com.example.model.ItemRarity
import com.example.model.WeaponKind
import kotlin.math.PI

/**
 * Allocation-free modular skeletal renderer for the warrior hero.
 * Visually adapts every equipped slot:
 *  - No armor equipped: bare athletic strongman in homespun medieval linen underwear
 *  - LIGHT armor: quilted gambeson / leather jerkin & leather cowl
 *  - MEDIUM armor: riveted chainmail hauberk, rounded shoulders & kettle helm
 *  - HEAVY armor: forged steel cuirass, wide pauldrons, greaves, cloak & barbute/greathelm
 *  - OFFHAND: buckler (Light), curved heater shield (Medium), reinforced heavy shield (Heavy)
 *  - WEAPON: exact mesh + rarity trim + subtle tarnish when durability drops low
 */
class HeroRenderer(
    private val meshes: HeroMeshSet,
    private val heroTex: HeroTextures
) {
    private val stack = Array(14) { FloatArray(16) }
    private var top = 0
    private val mvp = FloatArray(16)

    // Reusable color scratch fields to avoid per-frame Quad/Triple allocations
    private var mr = 0f; private var mg = 0f; private var mb = 0f; private var ms = 0f
    private var tr = 0f; private var tg = 0f; private var tb = 0f
    private var cr = 0f; private var cg = 0f; private var cb = 0f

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
        val wpnItem = sim.equippedWeapon
        val wpn = wpnItem.weaponKind ?: WeaponKind.SWORD
        val offhandItem = sim.equippedOffhand
        val armorItem = sim.equippedArmor
        val helmItem = sim.equippedHelm
        val armorClass = armorItem?.armorClass
        val armorSet = armorItem?.armorSet

        val armorWear = wearTint(armorItem)
        val helmWear = wearTint(helmItem)
        val wpnWear = wearTint(wpnItem)

        // Base skin, hair, leather, linen underwear, and trousers
        val skinR = 0.82f; val skinG = 0.64f; val skinB = 0.51f
        val hairR = 0.30f; val hairG = 0.21f; val hairB = 0.14f
        val leatherR = 0.36f; val leatherG = 0.25f; val leatherB = 0.17f
        val linenR = 0.84f; val linenG = 0.80f; val linenB = 0.72f
        val trouserR = 0.29f; val trouserG = 0.25f; val trouserB = 0.22f

        // Compute cloth/cloak palette from worn set (fallback to origin)
        loadClothPalette(armorSet, origin)
        val clothR = cr; val clothG = cg; val clothB = cb

        // Compute metal/primary armor palette
        loadArmorPalette(armorItem, armorWear)
        val metalR = mr; val metalG = mg; val metalB = mb; val metalSpec = ms
        loadTrimPalette(armorItem?.rarity ?: ItemRarity.WORN)
        val trimR = tr; val trimG = tg; val trimB = tb

        // Gambeson/leather tone for light/medium underlayers
        val gambR: Float; val gambG: Float; val gambB: Float
        when (armorSet) {
            ArmorSetId.SCOUT_LEATHER -> { gambR = 0.34f * armorWear; gambG = 0.26f * armorWear; gambB = 0.18f * armorWear }
            ArmorSetId.REAVER_GAMBESON -> { gambR = 0.44f * armorWear; gambG = 0.30f * armorWear; gambB = 0.20f * armorWear }
            ArmorSetId.GARRISON_MAIL -> { gambR = 0.42f * armorWear; gambG = 0.28f * armorWear; gambB = 0.21f * armorWear }
            ArmorSetId.MERCENARY_SCALE -> { gambR = 0.38f * armorWear; gambG = 0.32f * armorWear; gambB = 0.24f * armorWear }
            else -> { gambR = 0.32f * armorWear; gambG = 0.25f * armorWear; gambB = 0.20f * armorWear }
        }

        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(h.x, 0f, h.z)
        rotY(h.yaw * (180f / PI.toFloat()) + pose.extraSpinYaw)
        scale(0.90f, 0.90f, 0.90f)

        // Root / Pelvis at y = 0.94 so soles rest solidly on stone floor
        push()
        translate(pose.rootX, 0.94f + pose.rootY, pose.rootZ)
        rotY(pose.pelvisYaw)
        rotX(pose.pelvisPitch)
        rotZ(pose.pelvisRoll)

        if (armorClass == null) {
            // === UNARMORED: medieval homespun linen underwear & thin cord ===
            emit(lit, vpMatrix, meshes.pelvis, heroTex.trousers, linenR, linenG, linenB, 0.05f, flash)
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.11f, 0f, 0.96f, 0.38f, 0.96f, 0.40f, 0.30f, 0.20f, 0.08f, flash)
        } else {
            // Equipped pelvis hose, fauld/skirt, wide belt & buckle
            emit(lit, vpMatrix, meshes.pelvis, heroTex.trousers, trouserR, trouserG, trouserB, 0.08f, flash)
            val skirtTex = when (armorClass) {
                ArmorClass.LIGHT -> heroTex.gambeson
                ArmorClass.MEDIUM -> heroTex.chainmail
                ArmorClass.HEAVY -> heroTex.plateSteel
            }
            val skirtR = when (armorClass) {
                ArmorClass.LIGHT -> gambR
                ArmorClass.MEDIUM -> metalR * 0.85f
                ArmorClass.HEAVY -> metalR * 0.92f
            }
            val skirtG = when (armorClass) {
                ArmorClass.LIGHT -> gambG
                ArmorClass.MEDIUM -> metalG * 0.86f
                ArmorClass.HEAVY -> metalG * 0.92f
            }
            val skirtB = when (armorClass) {
                ArmorClass.LIGHT -> gambB
                ArmorClass.MEDIUM -> metalB * 0.88f
                ArmorClass.HEAVY -> metalB * 0.92f
            }
            val skirtSy = if (armorClass == ArmorClass.LIGHT) 0.78f else 1.0f
            emitScaled(lit, vpMatrix, meshes.skirt, skirtTex, 0f, 0.01f, 0f, 1.0f, skirtSy, 1.0f, skirtR, skirtG, skirtB, if (armorClass == ArmorClass.LIGHT) 0.10f else metalSpec * 0.7f, flash)
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.11f, 0f, 1.0f, 1.0f, 1.0f, leatherR, leatherG, leatherB, 0.24f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.11f, 0.184f, 0.11f, 0.095f, 0.048f, trimR, trimG, trimB, 0.78f, flash)
        }

        // === LEGS ===
        drawLeg(
            lit, vpMatrix, hipX = -0.145f,
            thighPitch = pose.leftThighPitch, thighRoll = pose.leftThighRoll,
            kneePitch = pose.leftKneePitch, anklePitch = pose.leftAnklePitch,
            armorClass = armorClass,
            skinR = skinR, skinG = skinG, skinB = skinB,
            linenR = linenR, linenG = linenG, linenB = linenB,
            trouserR = trouserR, trouserG = trouserG, trouserB = trouserB,
            metalR = metalR, metalG = metalG, metalB = metalB, metalSpec = metalSpec,
            leatherR = leatherR, leatherG = leatherG, leatherB = leatherB,
            flash = flash
        )
        drawLeg(
            lit, vpMatrix, hipX = 0.145f,
            thighPitch = pose.rightThighPitch, thighRoll = pose.rightThighRoll,
            kneePitch = pose.rightKneePitch, anklePitch = pose.rightAnklePitch,
            armorClass = armorClass,
            skinR = skinR, skinG = skinG, skinB = skinB,
            linenR = linenR, linenG = linenG, linenB = linenB,
            trouserR = trouserR, trouserG = trouserG, trouserB = trouserB,
            metalR = metalR, metalG = metalG, metalB = metalB, metalSpec = metalSpec,
            leatherR = leatherR, leatherG = leatherG, leatherB = leatherB,
            flash = flash
        )

        // === SPINE / TORSO ===
        push()
        translate(0f, 0.11f, 0f)
        rotY(pose.spineYaw)
        rotX(pose.spinePitch)
        rotZ(pose.spineRoll)

        push()
        scale(pose.breathScale, 1f + (pose.breathScale - 1f) * 0.4f, pose.breathScale)
        when (armorClass) {
            null -> {
                // Bare athletic muscular chest (matches reference strongman silhouette)
                emit(lit, vpMatrix, meshes.torso, heroTex.skin, skinR, skinG, skinB, 0.10f, flash)
            }
            ArmorClass.LIGHT -> {
                val tex = if (armorSet == ArmorSetId.SCOUT_LEATHER) heroTex.leather else heroTex.gambeson
                emit(lit, vpMatrix, meshes.torso, tex, gambR, gambG, gambB, 0.16f, flash)
                // Cross-chest leather baldric strap
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0.29f, 0.20f, 0.08f, 0.36f, 0.025f, leatherR * 0.85f, leatherG * 0.85f, leatherB * 0.85f, 0.22f, flash)
            }
            ArmorClass.MEDIUM -> {
                // Riveted chainmail hauberk + slim cloth surcoat strip
                val mailSpec = if (armorSet == ArmorSetId.MERCENARY_SCALE) 0.56f else 0.44f
                emit(lit, vpMatrix, meshes.torso, heroTex.chainmail, metalR * 0.90f, metalG * 0.91f, metalB * 0.94f, mailSpec, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.woolCloak, 0f, 0.26f, 0.214f, 0.115f, 0.30f, 0.022f, clothR, clothG, clothB, 0.06f, flash)
                emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.50f, 0f, 0.70f, 0.72f, 0.70f, leatherR, leatherG, leatherB, 0.24f, flash)
            }
            ArmorClass.HEAVY -> {
                // Full chainmail underlayer + beveled plate cuirass + tabard + steel gorget
                emit(lit, vpMatrix, meshes.torso, heroTex.chainmail, 0.66f * armorWear, 0.68f * armorWear, 0.72f * armorWear, 0.42f, flash)
                emit(lit, vpMatrix, meshes.cuirassPlate, heroTex.plateSteel, metalR, metalG, metalB, metalSpec, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.woolCloak, 0f, 0.28f, 0.228f, 0.135f, 0.34f, 0.024f, clothR, clothG, clothB, 0.06f, flash)
                emitScaled(lit, vpMatrix, meshes.belt, heroTex.plateSteel, 0f, 0.51f, 0f, 0.72f, 0.85f, 0.72f, trimR, trimG, trimB, 0.72f, flash)
            }
        }
        pop()

        // === DYNAMIC CLOAK (Heavy armor gets full draped cloak; Medium gets shorter half-cape) ===
        if (armorClass == ArmorClass.HEAVY) {
            push()
            translate(0f, 0.49f, -0.205f)
            rotX(pose.cloakUpperPitch)
            rotZ(pose.cloakRoll)
            emit(lit, vpMatrix, meshes.capeTop, heroTex.woolCloak, clothR, clothG, clothB, 0.05f, flash)
            translate(0f, -0.43f, -0.055f)
            rotX(pose.cloakLowerPitch)
            emit(lit, vpMatrix, meshes.capeLower, heroTex.woolCloak, clothR * 0.90f, clothG * 0.90f, clothB * 0.90f, 0.04f, flash)
            pop()
        } else if (armorClass == ArmorClass.MEDIUM) {
            push()
            translate(0f, 0.49f, -0.195f)
            rotX(pose.cloakUpperPitch)
            rotZ(pose.cloakRoll)
            emitScaled(lit, vpMatrix, meshes.capeTop, heroTex.woolCloak, 0f, 0f, 0f, 0.86f, 0.82f, 0.86f, clothR, clothG, clothB, 0.05f, flash)
            pop()
        }

        // === NECK & HEAD / MODULAR HELMET ===
        push()
        translate(0f, 0.52f, 0.01f)
        rotY(pose.headYaw)
        rotX(pose.headPitch)
        emit(lit, vpMatrix, meshes.neck, heroTex.skin, skinR, skinG, skinB, 0.08f, flash)

        translate(0f, 0.085f, 0.01f)
        drawHeadAndHelm(
            lit, vpMatrix, textures, helmItem, helmWear,
            skinR, skinG, skinB, hairR, hairG, hairB,
            clothR, clothG, clothB, flash
        )
        pop() // end head

        // === LEFT ARM (-X shield side) ===
        drawArm(
            lit, vpMatrix, textures,
            isLeft = true,
            shoulderX = -0.335f,
            armPitch = pose.leftArmPitch, armRoll = pose.leftArmRoll, armYaw = pose.leftArmYaw,
            elbowPitch = pose.leftElbowPitch,
            armorClass = armorClass,
            skinR = skinR, skinG = skinG, skinB = skinB,
            gambR = gambR, gambG = gambG, gambB = gambB,
            metalR = metalR, metalG = metalG, metalB = metalB, metalSpec = metalSpec,
            leatherR = leatherR, leatherG = leatherG, leatherB = leatherB,
            wpnItem = null, offhandItem = offhandItem, pose = pose,
            wpnWear = 1f, flash = flash
        )

        // === RIGHT ARM (+X weapon side) ===
        drawArm(
            lit, vpMatrix, textures,
            isLeft = false,
            shoulderX = 0.335f,
            armPitch = pose.rightArmPitch, armRoll = pose.rightArmRoll, armYaw = pose.rightArmYaw,
            elbowPitch = pose.rightElbowPitch,
            armorClass = armorClass,
            skinR = skinR, skinG = skinG, skinB = skinB,
            gambR = gambR, gambG = gambG, gambB = gambB,
            metalR = metalR, metalG = metalG, metalB = metalB, metalSpec = metalSpec,
            leatherR = leatherR, leatherG = leatherG, leatherB = leatherB,
            wpnItem = wpnItem, offhandItem = null, pose = pose,
            wpnWear = wpnWear, flash = flash
        )

        pop() // end spine
        pop() // end pelvis
    }

    private fun drawHeadAndHelm(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        helmItem: GearItem?,
        helmWear: Float,
        skinR: Float, skinG: Float, skinB: Float,
        hairR: Float, hairG: Float, hairB: Float,
        clothR: Float, clothG: Float, clothB: Float,
        flash: Float
    ) {
        if (helmItem == null) {
            emit(lit, vpMatrix, meshes.head, heroTex.skin, skinR, skinG, skinB, 0.09f, flash)
            emit(lit, vpMatrix, meshes.hairCap, heroTex.hair, hairR, hairG, hairB, 0.07f, flash)
            emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.skin, 0f, 0.195f, 0.112f, 0.85f, 0.85f, 0.85f, skinR * 0.86f, skinG * 0.82f, skinB * 0.78f, 0.08f, flash)
            emitScaled(lit, vpMatrix, meshes.nose, heroTex.skin, 0f, 0.140f, 0.122f, 0.95f, 1.0f, 1.0f, skinR * 0.95f, skinG * 0.90f, skinB * 0.86f, 0.08f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, -0.042f, 0.175f, 0.118f, 0.030f, 0.018f, 0.018f, 0.16f, 0.12f, 0.10f, 0.12f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, 0.042f, 0.175f, 0.118f, 0.030f, 0.018f, 0.018f, 0.16f, 0.12f, 0.10f, 0.12f, flash)
            return
        }

        loadArmorPalette(helmItem, helmWear)
        val hr = mr; val hg = mg; val hb = mb; val hs = ms
        loadTrimPalette(helmItem.rarity)
        val htr = tr; val htg = tg; val htb = tb

        emit(lit, vpMatrix, meshes.head, heroTex.skin, skinR * 0.88f, skinG * 0.84f, skinB * 0.80f, 0.08f, flash)
        when (helmItem.armorClass ?: ArmorClass.MEDIUM) {
            ArmorClass.LIGHT -> {
                // Sculpted leather/cloth scout cowl or coif
                val cowlR = if (helmItem.armorSet == ArmorSetId.SCOUT_LEATHER) 0.25f * helmWear else clothR * 0.85f
                val cowlG = if (helmItem.armorSet == ArmorSetId.SCOUT_LEATHER) 0.34f * helmWear else clothG * 0.85f
                val cowlB = if (helmItem.armorSet == ArmorSetId.SCOUT_LEATHER) 0.22f * helmWear else clothB * 0.85f
                emitScaled(lit, vpMatrix, meshes.hairCap, heroTex.leather, 0f, -0.01f, -0.01f, 1.12f, 1.14f, 1.14f, cowlR, cowlG, cowlB, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.leather, 0f, 0.205f, 0.118f, 1.05f, 1.0f, 1.05f, cowlR * 0.82f, cowlG * 0.82f, cowlB * 0.82f, 0.18f, flash)
                emitScaled(lit, vpMatrix, meshes.nose, heroTex.skin, 0f, 0.140f, 0.122f, 0.95f, 1.0f, 1.0f, skinR * 0.92f, skinG * 0.88f, skinB * 0.84f, 0.08f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, -0.042f, 0.172f, 0.118f, 0.028f, 0.016f, 0.016f, 0.14f, 0.11f, 0.10f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, 0.042f, 0.172f, 0.118f, 0.028f, 0.016f, 0.016f, 0.14f, 0.11f, 0.10f, 0.12f, flash)
            }
            ArmorClass.MEDIUM -> {
                // Steel kettle helm with broad brim
                emit(lit, vpMatrix, meshes.helmKettle, heroTex.plateSteel, hr, hg, hb, hs, flash)
                emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.skin, 0f, 0.165f, 0.115f, 0.85f, 0.75f, 0.85f, skinR * 0.85f, skinG * 0.80f, skinB * 0.75f, 0.08f, flash)
                emitScaled(lit, vpMatrix, meshes.nose, heroTex.skin, 0f, 0.132f, 0.122f, 0.95f, 0.95f, 0.95f, skinR * 0.92f, skinG * 0.88f, skinB * 0.84f, 0.08f, flash)
            }
            ArmorClass.HEAVY -> {
                if (helmItem.armorSet == ArmorSetId.EXECUTIONER_PLATE) {
                    emit(lit, vpMatrix, meshes.helmExecutioner, heroTex.plateSteel, hr * 0.78f, hg * 0.76f, hb * 0.78f, hs, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, textures.white, 0f, 0.155f, 0.156f, 0.21f, 0.035f, 0.025f, 0.08f, 0.07f, 0.07f, 0.05f, flash)
                } else {
                    emit(lit, vpMatrix, meshes.helmBarbute, heroTex.plateSteel, hr, hg, hb, hs, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.17f, 0.155f, 0.22f, 0.042f, 0.03f, htr, htg, htb, 0.76f, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.11f, 0.160f, 0.04f, 0.12f, 0.03f, htr, htg, htb, 0.76f, flash)
                }
            }
        }
    }

    private fun drawArm(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        isLeft: Boolean,
        shoulderX: Float,
        armPitch: Float, armRoll: Float, armYaw: Float,
        elbowPitch: Float,
        armorClass: ArmorClass?,
        skinR: Float, skinG: Float, skinB: Float,
        gambR: Float, gambG: Float, gambB: Float,
        metalR: Float, metalG: Float, metalB: Float, metalSpec: Float,
        leatherR: Float, leatherG: Float, leatherB: Float,
        wpnItem: GearItem?,
        offhandItem: GearItem?,
        pose: HeroPose,
        wpnWear: Float,
        flash: Float
    ) {
        val sideSign = if (isLeft) -1f else 1f
        push()
        translate(shoulderX, 0.435f, 0f)

        // Pauldrons only on Medium (compact) and Heavy (wide layered)
        if (armorClass == ArmorClass.MEDIUM) {
            emitScaled(lit, vpMatrix, meshes.pauldron, heroTex.chainmail, sideSign * 0.015f, 0.025f, 0f, 0.84f, 0.82f, 0.84f, metalR * 0.90f, metalG * 0.90f, metalB * 0.92f, metalSpec * 0.75f, flash)
        } else if (armorClass == ArmorClass.HEAVY) {
            emitScaled(lit, vpMatrix, meshes.pauldron, heroTex.plateSteel, sideSign * 0.02f, 0.03f, 0f, 1.12f, 1.12f, 1.12f, metalR, metalG, metalB, metalSpec, flash)
        }

        rotX(armPitch)
        rotZ(armRoll)
        rotY(armYaw)

        when (armorClass) {
            null -> emit(lit, vpMatrix, meshes.upperArm, heroTex.skin, skinR, skinG, skinB, 0.10f, flash)
            ArmorClass.LIGHT -> emit(lit, vpMatrix, meshes.upperArm, heroTex.gambeson, gambR * 1.08f, gambG * 1.08f, gambB * 1.08f, 0.12f, flash)
            ArmorClass.MEDIUM -> emit(lit, vpMatrix, meshes.upperArm, heroTex.chainmail, metalR * 0.88f, metalG * 0.89f, metalB * 0.92f, 0.42f, flash)
            ArmorClass.HEAVY -> emit(lit, vpMatrix, meshes.upperArm, heroTex.gambeson, gambR * 1.12f, gambG * 1.12f, gambB * 1.12f, 0.12f, flash)
        }

        translate(0f, -0.32f, 0f)
        if (armorClass == ArmorClass.HEAVY) {
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, sideSign * 0.01f, 0f, -0.035f, 0.145f, 0.135f, 0.135f, metalR, metalG, metalB, metalSpec, flash)
        } else if (armorClass == ArmorClass.MEDIUM) {
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.leather, sideSign * 0.01f, 0f, -0.03f, 0.115f, 0.105f, 0.105f, leatherR, leatherG, leatherB, 0.24f, flash)
        }
        rotX(elbowPitch)

        when (armorClass) {
            null -> emit(lit, vpMatrix, meshes.forearm, heroTex.skin, skinR * 0.97f, skinG * 0.97f, skinB * 0.97f, 0.10f, flash)
            ArmorClass.LIGHT -> emit(lit, vpMatrix, meshes.forearm, heroTex.leather, leatherR * 1.1f, leatherG * 1.1f, leatherB * 1.1f, 0.24f, flash)
            ArmorClass.MEDIUM -> emit(lit, vpMatrix, meshes.forearm, heroTex.leather, leatherR * 1.0f, leatherG * 1.0f, leatherB * 1.0f, 0.28f, flash)
            ArmorClass.HEAVY -> emit(lit, vpMatrix, meshes.forearm, heroTex.plateSteel, metalR * 0.94f, metalG * 0.94f, metalB * 0.94f, metalSpec * 0.95f, flash)
        }

        translate(0f, -0.31f, 0f)
        if (armorClass == null) {
            emit(lit, vpMatrix, meshes.gauntlet, heroTex.skin, skinR * 0.94f, skinG * 0.94f, skinB * 0.94f, 0.08f, flash)
        } else if (armorClass == ArmorClass.HEAVY) {
            emit(lit, vpMatrix, meshes.gauntlet, heroTex.plateSteel, metalR * 0.88f, metalG * 0.88f, metalB * 0.90f, metalSpec * 0.85f, flash)
        } else {
            emit(lit, vpMatrix, meshes.gauntlet, heroTex.leather, leatherR * 1.2f, leatherG * 1.2f, leatherB * 1.2f, 0.30f, flash)
        }

        if (isLeft && offhandItem != null) {
            drawShield(lit, vpMatrix, offhandItem, pose, flash)
        } else if (!isLeft && wpnItem != null) {
            val wpnKind = wpnItem.weaponKind ?: WeaponKind.SWORD
            loadTrimPalette(wpnItem.rarity)
            drawWeapon(lit, vpMatrix, textures, wpnKind, pose, tr * wpnWear, tg * wpnWear, tb * wpnWear, wpnWear, flash)
        }
        pop()
    }

    private fun drawShield(
        lit: LitProgram,
        vpMatrix: FloatArray,
        offhand: GearItem,
        pose: HeroPose,
        flash: Float
    ) {
        val wear = wearTint(offhand)
        loadArmorPalette(offhand, wear)
        val sr = mr; val sg = mg; val sb = mb; val ss = ms
        loadTrimPalette(offhand.rarity)
        val str = tr; val stg = tg; val stb = tb
        val cls = offhand.armorClass ?: ArmorClass.MEDIUM

        push()
        translate(-0.085f, 0.09f, 0.06f + pose.shieldPushZ)
        rotY(pose.shieldYaw)
        when (cls) {
            ArmorClass.LIGHT -> {
                rotZ(90f)
                emit(lit, vpMatrix, meshes.shieldBuckler, heroTex.plateSteel, sr * 0.90f, sg * 0.88f, sb * 0.84f, ss * 0.9f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.045f, 0f, 0.15f, 0.07f, 0.15f, str, stg, stb, 0.80f, flash)
            }
            ArmorClass.MEDIUM -> {
                rotX(90f)
                emit(lit, vpMatrix, meshes.shieldHeater, heroTex.shieldWood, 0.58f * wear, 0.40f * wear, 0.28f * wear, 0.18f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.10f, 0.02f, 0f, 0.028f, 0.44f, 0.06f, str, stg, stb, 0.74f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.10f, 0.08f, 0f, 0.028f, 0.06f, 0.34f, str, stg, stb, 0.74f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, -0.115f, 0.08f, 0f, 0.06f, 0.11f, 0.11f, str, stg, stb, 0.82f, flash)
            }
            ArmorClass.HEAVY -> {
                rotX(90f)
                scale(1.16f, 1.16f, 1.10f)
                emit(lit, vpMatrix, meshes.shieldHeater, heroTex.plateSteel, sr * 0.82f, sg * 0.82f, sb * 0.86f, ss, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.102f, 0.0f, 0f, 0.032f, 0.48f, 0.075f, str, stg, stb, 0.82f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.102f, 0.08f, 0f, 0.032f, 0.075f, 0.38f, str, stg, stb, 0.82f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, -0.12f, 0.08f, 0f, 0.07f, 0.125f, 0.125f, str, stg, stb, 0.88f, flash)
            }
        }
        pop()
    }

    private fun drawLeg(
        lit: LitProgram,
        vpMatrix: FloatArray,
        hipX: Float,
        thighPitch: Float,
        thighRoll: Float,
        kneePitch: Float,
        anklePitch: Float,
        armorClass: ArmorClass?,
        skinR: Float, skinG: Float, skinB: Float,
        linenR: Float, linenG: Float, linenB: Float,
        trouserR: Float, trouserG: Float, trouserB: Float,
        metalR: Float, metalG: Float, metalB: Float, metalSpec: Float,
        leatherR: Float, leatherG: Float, leatherB: Float,
        flash: Float
    ) {
        push()
        translate(hipX, 0f, 0f)
        rotX(thighPitch)
        rotZ(thighRoll)

        if (armorClass == null) {
            emit(lit, vpMatrix, meshes.thigh, heroTex.skin, skinR, skinG, skinB, 0.09f, flash)
        } else {
            emit(lit, vpMatrix, meshes.thigh, heroTex.trousers, trouserR, trouserG, trouserB, 0.10f, flash)
            if (armorClass == ArmorClass.HEAVY) {
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, -0.43f, 0.088f, 0.165f, 0.155f, 0.11f, metalR, metalG, metalB, metalSpec, flash)
            }
        }

        translate(0f, -0.44f, 0f)
        rotX(kneePitch)
        when (armorClass) {
            null -> emit(lit, vpMatrix, meshes.calf, heroTex.skin, skinR * 0.96f, skinG * 0.96f, skinB * 0.96f, 0.08f, flash)
            ArmorClass.LIGHT -> emit(lit, vpMatrix, meshes.calf, heroTex.leather, leatherR * 1.1f, leatherG * 1.1f, leatherB * 1.1f, 0.22f, flash)
            ArmorClass.MEDIUM -> emit(lit, vpMatrix, meshes.calf, heroTex.leather, leatherR * 0.95f, leatherG * 0.95f, leatherB * 0.95f, 0.26f, flash)
            ArmorClass.HEAVY -> emit(lit, vpMatrix, meshes.calf, heroTex.plateSteel, metalR, metalG, metalB, metalSpec, flash)
        }

        translate(0f, -0.42f, 0f)
        rotX(anklePitch)
        rotY(if (hipX < 0f) -7f else 7f)
        if (armorClass == null) {
            // Bare feet with simple homespun foot-wraps
            emit(lit, vpMatrix, meshes.boot, heroTex.skin, skinR * 0.92f, skinG * 0.90f, skinB * 0.88f, 0.07f, flash)
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.trousers, 0f, 0.06f, 0f, 0.36f, 0.65f, 0.42f, linenR * 0.85f, linenG * 0.84f, linenB * 0.80f, 0.04f, flash)
        } else {
            emit(lit, vpMatrix, meshes.boot, heroTex.leather, leatherR, leatherG, leatherB, 0.24f, flash)
        }
        pop()
    }

    private fun drawWeapon(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        kind: WeaponKind,
        pose: HeroPose,
        trimR: Float, trimG: Float, trimB: Float,
        wear: Float,
        flash: Float
    ) {
        push()
        translate(0.01f, -0.04f, 0.03f)
        rotX(pose.weaponPitch)
        rotZ(pose.weaponRoll)
        rotY(pose.weaponYaw)

        val bladeR = 0.90f * wear; val bladeG = 0.92f * wear; val bladeB = 0.95f * wear
        val bladeSpec = 0.92f * wear

        when (kind) {
            WeaponKind.SWORD -> {
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0f, -0.22f, 0.085f, 0.085f, 0.085f, trimR, trimG, trimB, 0.78f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.10f, 0.045f, 0.05f, 0.22f, 0.36f, 0.24f, 0.16f, 0.16f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.02f, 0.30f, 0.06f, 0.055f, trimR, trimG, trimB, 0.78f * wear, flash)
                push()
                translate(0f, 0f, 0.03f)
                emit(lit, vpMatrix, meshes.swordBlade, heroTex.bladeSteel, bladeR, bladeG, bladeB, bladeSpec, flash)
                pop()
            }
            WeaponKind.AXE -> {
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.36f, 0.065f, 0.065f, 1.32f, 0.46f, 0.30f, 0.18f, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.84f, 0.10f, 0.10f, 0.16f, trimR, trimG, trimB, 0.70f * wear, flash)
                push()
                translate(0f, 0f, 0.84f)
                rotZ(90f)
                emit(lit, vpMatrix, meshes.axeBlade, heroTex.bladeSteel, bladeR * 0.95f, bladeG * 0.95f, bladeB * 0.97f, bladeSpec, flash)
                pop()
            }
            WeaponKind.MACE -> {
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.28f, 0.06f, 0.06f, 0.98f, 0.40f, 0.27f, 0.17f, 0.18f, flash)
                push()
                translate(0f, 0f, 0.78f)
                rotX(90f)
                emit(lit, vpMatrix, meshes.maceHead, heroTex.plateSteel, bladeR * 0.92f, bladeG * 0.92f, bladeB * 0.94f, bladeSpec * 0.95f, flash)
                pop()
            }
            WeaponKind.SABER -> {
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.09f, 0.042f, 0.048f, 0.20f, 0.34f, 0.22f, 0.15f, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0.06f, 0f, 0.00f, 0.14f, 0.045f, 0.16f, trimR, trimG, trimB, 0.76f * wear, flash)
                push()
                translate(0f, 0f, 0.02f)
                emit(lit, vpMatrix, meshes.saberBlade, heroTex.bladeSteel, bladeR, bladeG, bladeB, bladeSpec, flash)
                pop()
            }
            WeaponKind.HALBERD -> {
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.56f, 0.062f, 0.062f, 1.76f, 0.46f, 0.30f, 0.18f, 0.15f, flash)
                push()
                translate(0f, 0f, 1.38f)
                emit(lit, vpMatrix, meshes.halberdHead, heroTex.bladeSteel, bladeR * 0.98f, bladeG * 0.98f, bladeB, bladeSpec, flash)
                pop()
            }
        }
        pop()
    }

    private fun wearTint(item: GearItem?): Float {
        if (item == null || item.maxDurability <= 0) return 1.0f
        val r = item.durabilityRatio
        return if (r >= 0.45f) 1.0f else 0.70f + (r / 0.45f) * 0.30f
    }

    private fun loadClothPalette(set: ArmorSetId?, origin: HeroOrigin) {
        when (set) {
            ArmorSetId.SCOUT_LEATHER -> { cr = 0.22f; cg = 0.34f; cb = 0.21f }
            ArmorSetId.REAVER_GAMBESON -> { cr = 0.44f; cg = 0.24f; cb = 0.16f }
            ArmorSetId.GARRISON_MAIL -> { cr = 0.56f; cg = 0.18f; cb = 0.15f }
            ArmorSetId.MERCENARY_SCALE -> { cr = 0.46f; cg = 0.36f; cb = 0.22f }
            ArmorSetId.IRON_VOW_PLATE -> { cr = 0.58f; cg = 0.15f; cb = 0.14f }
            ArmorSetId.EXECUTIONER_PLATE -> { cr = 0.24f; cg = 0.14f; cb = 0.14f }
            null -> when (origin) {
                HeroOrigin.MAN_AT_ARMS -> { cr = 0.58f; cg = 0.16f; cb = 0.14f }
                HeroOrigin.EXECUTIONER -> { cr = 0.32f; cg = 0.15f; cb = 0.14f }
                HeroOrigin.RANGER -> { cr = 0.24f; cg = 0.35f; cb = 0.22f }
            }
        }
    }

    private fun loadArmorPalette(item: GearItem?, wear: Float) {
        if (item == null) {
            mr = 0.54f; mg = 0.53f; mb = 0.52f; ms = 0.38f
            return
        }
        val baseR: Float; val baseG: Float; val baseB: Float; val spec: Float
        when (item.armorSet) {
            ArmorSetId.EXECUTIONER_PLATE -> { baseR = 0.42f; baseG = 0.40f; baseB = 0.42f; spec = 0.56f }
            ArmorSetId.MERCENARY_SCALE -> { baseR = 0.72f; baseG = 0.66f; baseB = 0.54f; spec = 0.60f }
            ArmorSetId.IRON_VOW_PLATE -> { baseR = 0.76f; baseG = 0.78f; baseB = 0.82f; spec = 0.78f }
            else -> when (item.rarity) {
                ItemRarity.WORN -> { baseR = 0.60f; baseG = 0.58f; baseB = 0.56f; spec = 0.44f }
                ItemRarity.FORGED -> { baseR = 0.72f; baseG = 0.74f; baseB = 0.78f; spec = 0.64f }
                ItemRarity.MASTERWORK -> { baseR = 0.80f; baseG = 0.78f; baseB = 0.74f; spec = 0.78f }
                ItemRarity.RELIC -> { baseR = 0.52f; baseG = 0.41f; baseB = 0.40f; spec = 0.88f }
            }
        }
        mr = baseR * wear; mg = baseG * wear; mb = baseB * wear; ms = spec * wear
    }

    private fun loadTrimPalette(rarity: ItemRarity) {
        when (rarity) {
            ItemRarity.WORN -> { tr = 0.62f; tg = 0.58f; tb = 0.52f }
            ItemRarity.FORGED -> { tr = 0.80f; tg = 0.76f; tb = 0.68f }
            ItemRarity.MASTERWORK -> { tr = 0.90f; tg = 0.68f; tb = 0.30f }
            ItemRarity.RELIC -> { tr = 0.92f; tg = 0.38f; tb = 0.26f }
        }
    }
}
