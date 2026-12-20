package com.example.gl

import android.opengl.GLES20
import android.opengl.Matrix
import com.example.game.DungeonSimulation
import com.example.model.ArmorClass
import com.example.model.ArmorSetId
import com.example.model.EquipSlot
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
 *  - MEDIUM armor: worn brass-riveted brigandine, chainmail skirt/sleeves, plate legs & sallet
 *    (GARRISON_MAIL) or overlapping scale mail & kettle helm (MERCENARY_SCALE)
 *  - HEAVY armor: forged steel cuirass, pauldrons, greaves, cloak & barbute/greathelm
 *  - OFFHAND: 6 distinct thin curved shields on right arm (+X), slung while drinking
 *  - WEAPON: exact mesh on left arm (-X) + rarity trim + subtle tarnish when durability drops low
 *  - FLASK: leather-wrapped canteen raised in the right hand during the drink animation
 */
class HeroRenderer(
    private val meshes: HeroMeshSet,
    private val heroTex: HeroTextures
) {
    private val stack = Array(14) { FloatArray(16) }
    private var top = 0
    private val mvp = FloatArray(16)
    private val trailIn = FloatArray(4)
    private val trailOut = FloatArray(4)

    var hasWeaponTrailSample = false
        private set
    var trailWeaponKind = WeaponKind.SWORD
        private set
    var trailBaseX = 0f
        private set
    var trailBaseY = 0f
        private set
    var trailBaseZ = 0f
        private set
    var trailTipX = 0f
        private set
    var trailTipY = 0f
        private set
    var trailTipZ = 0f
        private set
    var hasTorchTip = false
        private set
    var torchTipX = 0f
        private set
    var torchTipY = 0f
        private set
    var torchTipZ = 0f
        private set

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
        lit.draw(mesh, stack[top], vpMatrix, texId, r, g, b, spec, flash)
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
        pose: HeroPose,
        groundY: Float = 0f
    ) {
        hasWeaponTrailSample = false
        hasTorchTip = false
        val h = sim.hero
        val flash = h.hitFlash
        val origin = sim.origin
        val wpnItem = sim.equippedWeapon
        val offhandItem = sim.equippedOffhand
        val armorItem = sim.equippedArmor
        val helmItem = sim.equippedHelm
        val armorClass = armorItem?.armorClass
        val armorSet = armorItem?.armorSet

        val armorWear = wearTint(armorItem)
        val helmWear = wearTint(helmItem)
        val wpnWear = wearTint(wpnItem)

        val skinR = 0.84f; val skinG = 0.66f; val skinB = 0.53f
        val hairR = 0.28f; val hairG = 0.20f; val hairB = 0.13f
        val leatherR = 0.36f; val leatherG = 0.25f; val leatherB = 0.17f
        val linenR = 0.86f; val linenG = 0.82f; val linenB = 0.74f
        val trouserR = 0.29f; val trouserG = 0.25f; val trouserB = 0.22f

        loadClothPalette(armorSet, origin)
        val clothR = cr; val clothG = cg; val clothB = cb

        loadArmorPalette(armorItem, armorWear)
        val metalR = mr; val metalG = mg; val metalB = mb; val metalSpec = ms
        loadTrimPalette(armorItem?.rarity ?: ItemRarity.WORN)
        val trimR = tr; val trimG = tg; val trimB = tb

        val gambR: Float; val gambG: Float; val gambB: Float
        when (armorSet) {
            ArmorSetId.SCOUT_LEATHER -> { gambR = 0.34f * armorWear; gambG = 0.26f * armorWear; gambB = 0.18f * armorWear }
            ArmorSetId.REAVER_GAMBESON -> { gambR = 0.44f * armorWear; gambG = 0.30f * armorWear; gambB = 0.20f * armorWear }
            ArmorSetId.GARRISON_MAIL -> { gambR = 0.42f * armorWear; gambG = 0.28f * armorWear; gambB = 0.21f * armorWear }
            ArmorSetId.MERCENARY_SCALE -> { gambR = 0.38f * armorWear; gambG = 0.32f * armorWear; gambB = 0.24f * armorWear }
            else -> { gambR = 0.32f * armorWear; gambG = 0.25f * armorWear; gambB = 0.20f * armorWear }
        }
        val isGarrisonArmor = usesGarrisonBrigandine(armorItem)
        val medTex = if (armorSet == ArmorSetId.MERCENARY_SCALE) heroTex.scaleMail else heroTex.chainmail
        val garSteelR: Float; val garSteelG: Float; val garSteelB: Float; val garSteelSpec: Float
        val garBrigR: Float; val garBrigG: Float; val garBrigB: Float
        val garMailR: Float; val garMailG: Float; val garMailB: Float
        val garGambR = 0.78f * armorWear; val garGambG = 0.71f * armorWear; val garGambB = 0.58f * armorWear
        val garStrapR = 0.36f * armorWear; val garStrapG = 0.23f * armorWear; val garStrapB = 0.14f * armorWear
        val garBrassR = (0.76f * 0.65f + trimR * 0.35f) * armorWear
        val garBrassG = (0.60f * 0.65f + trimG * 0.35f) * armorWear
        val garBrassB = (0.32f * 0.65f + trimB * 0.35f) * armorWear
        when (armorItem?.rarity) {
            ItemRarity.FORGED -> {
                garSteelR = 0.96f * armorWear; garSteelG = 0.97f * armorWear; garSteelB = 0.98f * armorWear; garSteelSpec = 0.66f * armorWear
                garBrigR = 0.98f * armorWear; garBrigG = 0.95f * armorWear; garBrigB = 0.92f * armorWear
                garMailR = 0.92f * armorWear; garMailG = 0.90f * armorWear; garMailB = 0.87f * armorWear
            }
            ItemRarity.MASTERWORK -> {
                garSteelR = 1.00f * armorWear; garSteelG = 0.96f * armorWear; garSteelB = 0.88f * armorWear; garSteelSpec = 0.76f * armorWear
                garBrigR = 1.00f * armorWear; garBrigG = 0.94f * armorWear; garBrigB = 0.86f * armorWear
                garMailR = 0.96f * armorWear; garMailG = 0.92f * armorWear; garMailB = 0.86f * armorWear
            }
            ItemRarity.RELIC -> {
                garSteelR = 0.76f * armorWear; garSteelG = 0.65f * armorWear; garSteelB = 0.63f * armorWear; garSteelSpec = 0.84f * armorWear
                garBrigR = 0.88f * armorWear; garBrigG = 0.70f * armorWear; garBrigB = 0.66f * armorWear
                garMailR = 0.78f * armorWear; garMailG = 0.70f * armorWear; garMailB = 0.68f * armorWear
            }
            else -> {
                // WORN starting medium armor: exact weathered dark brigandine & rusted gunmetal steel
                garSteelR = 0.90f * armorWear; garSteelG = 0.88f * armorWear; garSteelB = 0.85f * armorWear; garSteelSpec = 0.56f * armorWear
                garBrigR = 0.96f * armorWear; garBrigG = 0.93f * armorWear; garBrigB = 0.90f * armorWear
                garMailR = 0.88f * armorWear; garMailG = 0.85f * armorWear; garMailB = 0.80f * armorWear
            }
        }

        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(h.x, groundY, h.z)
        rotY(h.yaw * (180f / PI.toFloat()) + pose.extraSpinYaw)
        // 1.880 * 0.92 = 1.73 world units tall
        scale(0.92f, 0.92f, 0.92f)

        // Root / Pelvis at y = 0.94 so soles rest solidly on stone floor (y = 0.000)
        push()
        translate(pose.rootX, 0.94f + pose.rootY, pose.rootZ)
        rotY(pose.pelvisYaw)
        rotX(pose.pelvisPitch)
        rotZ(pose.pelvisRoll)

        if (armorClass == null) {
            // Unarmored: snug homespun linen drawers + thin woven cord
            emit(lit, vpMatrix, meshes.underwear, heroTex.linen, linenR, linenG, linenB, 0.05f, flash)
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.105f, 0f, 0.96f, 0.34f, 0.96f, 0.42f, 0.32f, 0.22f, 0.08f, flash)
        } else if (isGarrisonArmor) {
            emit(lit, vpMatrix, meshes.pelvis, heroTex.trousers, 0.22f * armorWear, 0.17f * armorWear, 0.13f * armorWear, 0.08f, flash)
            // Long rusted-iron chainmail haubergeon skirt extending to mid-thigh
            emit(lit, vpMatrix, meshes.garrison.chainmailSkirt, heroTex.rustedChainmail, garMailR, garMailG, garMailB, 0.36f * armorWear, flash)
            // Asymmetric peeking dirty-oatmeal quilted gambeson tab on wearer's left hip (+X)
            emit(lit, vpMatrix, meshes.garrison.gambesonHipTab, heroTex.gambeson, garGambR, garGambG, garGambB, 0.06f, flash)
            // Short jagged tattered brass-riveted brigandine fauld over the chainmail
            emit(lit, vpMatrix, meshes.garrison.brigandineFauld, heroTex.brigandine, garBrigR, garBrigG, garBrigB, 0.20f * armorWear, flash)
            // Worn brown leather waist belt, twin dangling front strap ends & aged brass buckle
            emit(lit, vpMatrix, meshes.garrison.waistBelt, heroTex.leather, garStrapR, garStrapG, garStrapB, 0.22f, flash)
            emit(lit, vpMatrix, meshes.garrison.beltStraps, heroTex.leather, garStrapR * 1.04f, garStrapG * 1.02f, garStrapB * 0.98f, 0.20f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0.012f, 0.084f, 0.172f, 0.072f, 0.060f, 0.028f, garBrassR, garBrassG, garBrassB, 0.72f, flash)
        } else {
            emit(lit, vpMatrix, meshes.pelvis, heroTex.trousers, trouserR, trouserG, trouserB, 0.08f, flash)
            val skirtTex = when (armorClass) {
                ArmorClass.LIGHT -> if (armorSet == ArmorSetId.SCOUT_LEATHER) heroTex.leather else heroTex.gambeson
                ArmorClass.MEDIUM -> medTex
                ArmorClass.HEAVY -> heroTex.plateSteel
            }
            val skirtR = when (armorClass) {
                ArmorClass.LIGHT -> gambR
                ArmorClass.MEDIUM -> metalR * 0.88f
                ArmorClass.HEAVY -> metalR * 0.92f
            }
            val skirtG = when (armorClass) {
                ArmorClass.LIGHT -> gambG
                ArmorClass.MEDIUM -> metalG * 0.88f
                ArmorClass.HEAVY -> metalG * 0.92f
            }
            val skirtB = when (armorClass) {
                ArmorClass.LIGHT -> gambB
                ArmorClass.MEDIUM -> metalB * 0.90f
                ArmorClass.HEAVY -> metalB * 0.92f
            }
            val skirtSy = if (armorClass == ArmorClass.LIGHT) 0.78f else 1.0f
            emitScaled(lit, vpMatrix, meshes.skirt, skirtTex, 0f, 0.01f, 0f, 1.0f, skirtSy, 1.0f, skirtR, skirtG, skirtB, if (armorClass == ArmorClass.LIGHT) 0.12f else metalSpec * 0.7f, flash)
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.105f, 0f, 1.0f, 1.0f, 1.0f, leatherR, leatherG, leatherB, 0.24f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.105f, 0.156f, 0.095f, 0.082f, 0.042f, trimR, trimG, trimB, 0.78f, flash)
        }

        // === LEGS ===
        drawLeg(
            lit, vpMatrix, hipX = -0.112f,
            pelvisYaw = pose.pelvisYaw, pelvisRoll = pose.pelvisRoll,
            thighPitch = pose.leftThighPitch, thighRoll = pose.leftThighRoll,
            kneePitch = pose.leftKneePitch, anklePitch = pose.leftAnklePitch,
            armorClass = armorClass,
            isGarrison = isGarrisonArmor,
            skinR = skinR, skinG = skinG, skinB = skinB,
            linenR = linenR, linenG = linenG, linenB = linenB,
            trouserR = trouserR, trouserG = trouserG, trouserB = trouserB,
            metalR = if (isGarrisonArmor) garSteelR else metalR,
            metalG = if (isGarrisonArmor) garSteelG else metalG,
            metalB = if (isGarrisonArmor) garSteelB else metalB,
            metalSpec = if (isGarrisonArmor) garSteelSpec else metalSpec,
            leatherR = if (isGarrisonArmor) garStrapR else leatherR,
            leatherG = if (isGarrisonArmor) garStrapG else leatherG,
            leatherB = if (isGarrisonArmor) garStrapB else leatherB,
            brassR = garBrassR, brassG = garBrassG, brassB = garBrassB,
            flash = flash
        )
        drawLeg(
            lit, vpMatrix, hipX = 0.112f,
            pelvisYaw = pose.pelvisYaw, pelvisRoll = pose.pelvisRoll,
            thighPitch = pose.rightThighPitch, thighRoll = pose.rightThighRoll,
            kneePitch = pose.rightKneePitch, anklePitch = pose.rightAnklePitch,
            armorClass = armorClass,
            isGarrison = isGarrisonArmor,
            skinR = skinR, skinG = skinG, skinB = skinB,
            linenR = linenR, linenG = linenG, linenB = linenB,
            trouserR = trouserR, trouserG = trouserG, trouserB = trouserB,
            metalR = if (isGarrisonArmor) garSteelR else metalR,
            metalG = if (isGarrisonArmor) garSteelG else metalG,
            metalB = if (isGarrisonArmor) garSteelB else metalB,
            metalSpec = if (isGarrisonArmor) garSteelSpec else metalSpec,
            leatherR = if (isGarrisonArmor) garStrapR else leatherR,
            leatherG = if (isGarrisonArmor) garStrapG else leatherG,
            leatherB = if (isGarrisonArmor) garStrapB else leatherB,
            brassR = garBrassR, brassG = garBrassG, brassB = garBrassB,
            flash = flash
        )

        // === SPINE / TORSO ===
        push()
        translate(0f, 0.105f, 0f)
        rotY(pose.spineYaw)
        rotX(pose.spinePitch)
        rotZ(pose.spineRoll)

        push()
        scale(pose.breathScale, 1f + (pose.breathScale - 1f) * 0.4f, pose.breathScale)
        when (armorClass) {
            null -> {
                emit(lit, vpMatrix, meshes.torso, heroTex.skin, skinR, skinG, skinB, 0.10f, flash)
            }
            ArmorClass.LIGHT -> {
                val tex = if (armorSet == ArmorSetId.SCOUT_LEATHER) heroTex.leather else heroTex.gambeson
                emit(lit, vpMatrix, meshes.torso, tex, gambR, gambG, gambB, 0.16f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0.28f, 0.168f, 0.068f, 0.34f, 0.022f, leatherR * 0.85f, leatherG * 0.85f, leatherB * 0.85f, 0.22f, flash)
            }
            ArmorClass.MEDIUM -> {
                if (isGarrisonArmor) {
                    // Fitted distressed dark leather brigandine studded with brass rivets
                    emit(lit, vpMatrix, meshes.garrison.brigandineTorso, heroTex.brigandine, garBrigR, garBrigG, garBrigB, 0.20f * armorWear, flash)
                    drawGarrisonShoulderStraps(lit, vpMatrix, garStrapR, garStrapG, garStrapB, garBrassR, garBrassG, garBrassB, flash)
                } else {
                    val mailSpec = if (armorSet == ArmorSetId.MERCENARY_SCALE) 0.58f else 0.44f
                    emit(lit, vpMatrix, meshes.torso, medTex, metalR * 0.92f, metalG * 0.92f, metalB * 0.94f, mailSpec, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, heroTex.woolCloak, 0f, 0.26f, 0.180f, 0.098f, 0.30f, 0.020f, clothR, clothG, clothB, 0.06f, flash)
                    emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.495f, 0f, 0.68f, 0.70f, 0.68f, leatherR, leatherG, leatherB, 0.24f, flash)
                }
            }
            ArmorClass.HEAVY -> {
                emit(lit, vpMatrix, meshes.torso, heroTex.chainmail, 0.66f * armorWear, 0.68f * armorWear, 0.72f * armorWear, 0.42f, flash)
                emit(lit, vpMatrix, meshes.cuirassPlate, heroTex.plateSteel, metalR, metalG, metalB, metalSpec, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.woolCloak, 0f, 0.27f, 0.198f, 0.112f, 0.33f, 0.020f, clothR, clothG, clothB, 0.06f, flash)
                emitScaled(lit, vpMatrix, meshes.belt, heroTex.plateSteel, 0f, 0.500f, 0f, 0.70f, 0.82f, 0.70f, trimR, trimG, trimB, 0.72f, flash)
            }
        }
        pop()

        // === DYNAMIC CLOAK ===
        if (armorClass == ArmorClass.HEAVY) {
            push()
            translate(0f, 0.485f, -0.165f)
            rotX(pose.cloakUpperPitch)
            rotZ(pose.cloakRoll)
            emit(lit, vpMatrix, meshes.capeTop, heroTex.woolCloak, clothR, clothG, clothB, 0.05f, flash)
            translate(0f, -0.42f, -0.050f)
            rotX(pose.cloakLowerPitch)
            emit(lit, vpMatrix, meshes.capeLower, heroTex.woolCloak, clothR * 0.90f, clothG * 0.90f, clothB * 0.90f, 0.04f, flash)
            pop()
        } else if (armorClass == ArmorClass.MEDIUM && !isGarrisonArmor) {
            push()
            translate(0f, 0.485f, -0.156f)
            rotX(pose.cloakUpperPitch)
            rotZ(pose.cloakRoll)
            emitScaled(lit, vpMatrix, meshes.capeTop, heroTex.woolCloak, 0f, 0f, 0f, 0.84f, 0.80f, 0.84f, clothR, clothG, clothB, 0.05f, flash)
            pop()
        }

        // === NECK & HEAD / MODULAR HELMET ===
        push()
        translate(0f, 0.520f, 0.008f)
        rotY(pose.headYaw)
        rotX(pose.headPitch)
        if (isGarrisonArmor) {
            emit(lit, vpMatrix, meshes.garrison.neckCollar, heroTex.gambeson, garGambR, garGambG, garGambB, 0.06f, flash)
        } else {
            emit(lit, vpMatrix, meshes.neck, heroTex.skin, skinR, skinG, skinB, 0.08f, flash)
        }

        translate(0f, 0.070f, 0.006f)
        drawHeadAndHelm(
            lit, vpMatrix, textures, helmItem, helmWear,
            skinR, skinG, skinB, hairR, hairG, hairB,
            clothR, clothG, clothB, flash
        )
        pop()

        // === LEFT ARM (-X weapon side) ===
        drawArm(
            lit, vpMatrix, textures,
            isLeft = true,
            shoulderX = -0.244f,
            armPitch = pose.leftArmPitch, armRoll = pose.leftArmRoll, armYaw = pose.leftArmYaw,
            elbowPitch = pose.leftElbowPitch,
            armorClass = armorClass,
            isGarrison = isGarrisonArmor,
            medTex = medTex,
            skinR = skinR, skinG = skinG, skinB = skinB,
            gambR = if (isGarrisonArmor) garGambR else gambR,
            gambG = if (isGarrisonArmor) garGambG else gambG,
            gambB = if (isGarrisonArmor) garGambB else gambB,
            metalR = if (isGarrisonArmor) garSteelR else metalR,
            metalG = if (isGarrisonArmor) garSteelG else metalG,
            metalB = if (isGarrisonArmor) garSteelB else metalB,
            metalSpec = if (isGarrisonArmor) garSteelSpec else metalSpec,
            mailR = garMailR, mailG = garMailG, mailB = garMailB,
            leatherR = if (isGarrisonArmor) garStrapR else leatherR,
            leatherG = if (isGarrisonArmor) garStrapG else leatherG,
            leatherB = if (isGarrisonArmor) garStrapB else leatherB,
            wpnItem = wpnItem, offhandItem = null, pose = pose,
            wpnWear = wpnWear, flash = flash
        )

        // === RIGHT ARM (+X shield / flask side) ===
        drawArm(
            lit, vpMatrix, textures,
            isLeft = false,
            shoulderX = 0.244f,
            armPitch = pose.rightArmPitch, armRoll = pose.rightArmRoll, armYaw = pose.rightArmYaw,
            elbowPitch = pose.rightElbowPitch,
            armorClass = armorClass,
            isGarrison = isGarrisonArmor,
            medTex = medTex,
            skinR = skinR, skinG = skinG, skinB = skinB,
            gambR = if (isGarrisonArmor) garGambR else gambR,
            gambG = if (isGarrisonArmor) garGambG else gambG,
            gambB = if (isGarrisonArmor) garGambB else gambB,
            metalR = if (isGarrisonArmor) garSteelR else metalR,
            metalG = if (isGarrisonArmor) garSteelG else metalG,
            metalB = if (isGarrisonArmor) garSteelB else metalB,
            metalSpec = if (isGarrisonArmor) garSteelSpec else metalSpec,
            mailR = garMailR, mailG = garMailG, mailB = garMailB,
            leatherR = if (isGarrisonArmor) garStrapR else leatherR,
            leatherG = if (isGarrisonArmor) garStrapG else leatherG,
            leatherB = if (isGarrisonArmor) garStrapB else leatherB,
            wpnItem = null, offhandItem = offhandItem, pose = pose,
            wpnWear = 1f, flash = flash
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
            emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.skin, 0f, 0.160f, 0.092f, 0.90f, 0.88f, 0.88f, skinR * 0.86f, skinG * 0.82f, skinB * 0.78f, 0.08f, flash)
            emitScaled(lit, vpMatrix, meshes.nose, heroTex.skin, 0f, 0.114f, 0.100f, 0.95f, 1.0f, 1.0f, skinR * 0.95f, skinG * 0.90f, skinB * 0.86f, 0.08f, flash)
            emitScaled(lit, vpMatrix, meshes.ear, heroTex.skin, -0.086f, 0.120f, -0.006f, 1f, 1f, 1f, skinR * 0.92f, skinG * 0.88f, skinB * 0.84f, 0.07f, flash)
            emitScaled(lit, vpMatrix, meshes.ear, heroTex.skin, 0.086f, 0.120f, -0.006f, 1f, 1f, 1f, skinR * 0.92f, skinG * 0.88f, skinB * 0.84f, 0.07f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, -0.034f, 0.144f, 0.096f, 0.024f, 0.014f, 0.014f, 0.16f, 0.12f, 0.10f, 0.12f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, 0.034f, 0.144f, 0.096f, 0.024f, 0.014f, 0.014f, 0.16f, 0.12f, 0.10f, 0.12f, flash)
            return
        }

        loadArmorPalette(helmItem, helmWear)
        val hr = mr; val hg = mg; val hb = mb; val hs = ms
        loadTrimPalette(helmItem.rarity)
        val htr = tr; val htg = tg; val htb = tb

        val isGarrisonHelm = usesGarrisonBrigandine(helmItem)
        if (isGarrisonHelm) {
            // Deeply shadowed interior head under the overhanging visored sallet
            emitScaled(lit, vpMatrix, meshes.head, heroTex.leather, 0f, 0.005f, 0f, 0.90f, 0.88f, 0.90f, 0.08f, 0.07f, 0.07f, 0.04f, flash)
        } else {
            emit(lit, vpMatrix, meshes.head, heroTex.skin, skinR * 0.88f, skinG * 0.84f, skinB * 0.80f, 0.08f, flash)
        }
        when (helmItem.armorClass ?: ArmorClass.MEDIUM) {
            ArmorClass.LIGHT -> {
                val cowlR = if (helmItem.armorSet == ArmorSetId.SCOUT_LEATHER) 0.25f * helmWear else clothR * 0.85f
                val cowlG = if (helmItem.armorSet == ArmorSetId.SCOUT_LEATHER) 0.34f * helmWear else clothG * 0.85f
                val cowlB = if (helmItem.armorSet == ArmorSetId.SCOUT_LEATHER) 0.22f * helmWear else clothB * 0.85f
                emitScaled(lit, vpMatrix, meshes.hairCap, heroTex.leather, 0f, -0.008f, -0.008f, 1.12f, 1.14f, 1.14f, cowlR, cowlG, cowlB, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.leather, 0f, 0.168f, 0.098f, 1.05f, 1.0f, 1.05f, cowlR * 0.82f, cowlG * 0.82f, cowlB * 0.82f, 0.18f, flash)
                emitScaled(lit, vpMatrix, meshes.nose, heroTex.skin, 0f, 0.114f, 0.100f, 0.95f, 1.0f, 1.0f, skinR * 0.92f, skinG * 0.88f, skinB * 0.84f, 0.08f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, -0.034f, 0.142f, 0.096f, 0.022f, 0.013f, 0.013f, 0.14f, 0.11f, 0.10f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, textures.white, 0.034f, 0.142f, 0.096f, 0.022f, 0.013f, 0.013f, 0.14f, 0.11f, 0.10f, 0.12f, flash)
            }
            ArmorClass.MEDIUM -> {
                if (isGarrisonHelm) {
                    drawGarrisonSallet(lit, vpMatrix, helmItem.rarity, helmWear, flash)
                } else {
                    emit(lit, vpMatrix, meshes.helmKettle, heroTex.plateSteel, hr, hg, hb, hs, flash)
                    emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.skin, 0f, 0.136f, 0.094f, 0.85f, 0.75f, 0.85f, skinR * 0.85f, skinG * 0.80f, skinB * 0.75f, 0.08f, flash)
                    emitScaled(lit, vpMatrix, meshes.nose, heroTex.skin, 0f, 0.108f, 0.100f, 0.95f, 0.95f, 0.95f, skinR * 0.92f, skinG * 0.88f, skinB * 0.84f, 0.08f, flash)
                }
            }
            ArmorClass.HEAVY -> {
                if (helmItem.armorSet == ArmorSetId.EXECUTIONER_PLATE) {
                    emit(lit, vpMatrix, meshes.helmExecutioner, heroTex.plateSteel, hr * 0.78f, hg * 0.76f, hb * 0.78f, hs, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, textures.white, 0f, 0.128f, 0.128f, 0.17f, 0.028f, 0.020f, 0.08f, 0.07f, 0.07f, 0.05f, flash)
                } else {
                    emit(lit, vpMatrix, meshes.helmBarbute, heroTex.plateSteel, hr, hg, hb, hs, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.140f, 0.128f, 0.18f, 0.034f, 0.024f, htr, htg, htb, 0.76f, flash)
                    emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.090f, 0.132f, 0.032f, 0.098f, 0.024f, htr, htg, htb, 0.76f, flash)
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
        isGarrison: Boolean,
        medTex: Int,
        skinR: Float, skinG: Float, skinB: Float,
        gambR: Float, gambG: Float, gambB: Float,
        metalR: Float, metalG: Float, metalB: Float, metalSpec: Float,
        mailR: Float, mailG: Float, mailB: Float,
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

        // Seamless anatomical deltoid bridge overlapping torso (eliminates armpit gaps)
        when (armorClass) {
            null -> emitScaled(lit, vpMatrix, meshes.deltoidCap, heroTex.skin, -sideSign * 0.012f, -0.002f, 0f, 1.0f, 1.0f, 1.0f, skinR, skinG, skinB, 0.10f, flash)
            ArmorClass.LIGHT -> emitScaled(lit, vpMatrix, meshes.deltoidCap, heroTex.gambeson, -sideSign * 0.012f, -0.002f, 0f, 1.04f, 1.02f, 1.04f, gambR * 1.06f, gambG * 1.06f, gambB * 1.06f, 0.12f, flash)
            ArmorClass.MEDIUM -> {
                if (isGarrison) {
                    // Dirty-oatmeal quilted gambeson shoulder/armpit padding peeking under pauldron
                    emitScaled(lit, vpMatrix, meshes.deltoidCap, heroTex.gambeson, -sideSign * 0.012f, -0.002f, 0f, 1.06f, 1.04f, 1.06f, gambR, gambG, gambB, 0.06f, flash)
                    // Multi-lame rusted steel pauldron with gentle arm-follow tilt (no negative scale)
                    push()
                    rotX(armPitch * 0.22f)
                    rotZ(armRoll * 0.28f)
                    val pauldronMesh = if (isLeft) meshes.garrison.pauldronLeft else meshes.garrison.pauldronRight
                    emit(lit, vpMatrix, pauldronMesh, heroTex.rustedSteel, metalR, metalG, metalB, metalSpec, flash)
                    pop()
                } else {
                    emitScaled(lit, vpMatrix, meshes.deltoidCap, medTex, -sideSign * 0.012f, -0.002f, 0f, 1.04f, 1.02f, 1.04f, metalR * 0.88f, metalG * 0.89f, metalB * 0.92f, 0.42f, flash)
                    emitScaled(lit, vpMatrix, meshes.pauldron, medTex, sideSign * 0.014f, 0.022f, 0f, 0.86f, 0.84f, 0.86f, metalR * 0.90f, metalG * 0.90f, metalB * 0.92f, metalSpec * 0.78f, flash)
                }
            }
            ArmorClass.HEAVY -> {
                emitScaled(lit, vpMatrix, meshes.deltoidCap, heroTex.gambeson, -sideSign * 0.012f, -0.002f, 0f, 1.04f, 1.02f, 1.04f, gambR * 1.10f, gambG * 1.10f, gambB * 1.10f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.pauldron, heroTex.plateSteel, sideSign * 0.018f, 0.026f, 0f, 1.12f, 1.12f, 1.12f, metalR, metalG, metalB, metalSpec, flash)
            }
        }

        rotX(armPitch)
        rotZ(armRoll)
        rotY(armYaw)

        when (armorClass) {
            null -> emit(lit, vpMatrix, meshes.upperArm, heroTex.skin, skinR, skinG, skinB, 0.10f, flash)
            ArmorClass.LIGHT -> emit(lit, vpMatrix, meshes.upperArm, heroTex.gambeson, gambR * 1.08f, gambG * 1.08f, gambB * 1.08f, 0.12f, flash)
            ArmorClass.MEDIUM -> {
                if (isGarrison) {
                    emit(lit, vpMatrix, meshes.upperArm, heroTex.rustedChainmail, mailR, mailG, mailB, 0.36f, flash)
                    emit(lit, vpMatrix, meshes.garrison.gambesonSleeveCap, heroTex.gambeson, gambR, gambG, gambB, 0.06f, flash)
                    // Thin brown leather pauldron-retaining bicep strap
                    emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, -0.145f, 0f, 0.49f, 0.28f, 0.65f, leatherR, leatherG, leatherB, 0.20f, flash)
                } else {
                    emit(lit, vpMatrix, meshes.upperArm, medTex, metalR * 0.88f, metalG * 0.89f, metalB * 0.92f, 0.44f, flash)
                }
            }
            ArmorClass.HEAVY -> emit(lit, vpMatrix, meshes.upperArm, heroTex.gambeson, gambR * 1.12f, gambG * 1.12f, gambB * 1.12f, 0.12f, flash)
        }

        translate(0f, -0.31f, 0f)
        if (armorClass == ArmorClass.HEAVY) {
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, sideSign * 0.008f, 0f, -0.028f, 0.118f, 0.110f, 0.110f, metalR, metalG, metalB, metalSpec, flash)
        } else if (armorClass == ArmorClass.MEDIUM) {
            if (isGarrison) {
                // Winged pointed steel couter + thin leather retaining strap around elbow crook
                push()
                rotX(elbowPitch * 0.45f)
                val couterMesh = if (isLeft) meshes.garrison.couterLeft else meshes.garrison.couterRight
                emit(lit, vpMatrix, couterMesh, heroTex.rustedSteel, metalR, metalG, metalB, metalSpec, flash)
                emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, -0.002f, 0f, 0.35f, 0.26f, 0.46f, leatherR, leatherG, leatherB, 0.20f, flash)
                pop()
            } else {
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.leather, sideSign * 0.008f, 0f, -0.024f, 0.094f, 0.088f, 0.088f, leatherR, leatherG, leatherB, 0.24f, flash)
            }
        }
        rotX(elbowPitch)

        when (armorClass) {
            null -> emit(lit, vpMatrix, meshes.forearm, heroTex.skin, skinR * 0.97f, skinG * 0.97f, skinB * 0.97f, 0.10f, flash)
            ArmorClass.LIGHT -> emit(lit, vpMatrix, meshes.forearm, heroTex.leather, leatherR * 1.1f, leatherG * 1.1f, leatherB * 1.1f, 0.24f, flash)
            ArmorClass.MEDIUM -> {
                if (isGarrison) {
                    emit(lit, vpMatrix, meshes.forearm, heroTex.rustedChainmail, mailR, mailG, mailB, 0.36f, flash)
                } else {
                    emit(lit, vpMatrix, meshes.forearm, heroTex.leather, leatherR * 1.0f, leatherG * 1.0f, leatherB * 1.0f, 0.28f, flash)
                }
            }
            ArmorClass.HEAVY -> emit(lit, vpMatrix, meshes.forearm, heroTex.plateSteel, metalR * 0.94f, metalG * 0.94f, metalB * 0.94f, metalSpec * 0.95f, flash)
        }

        translate(0f, -0.29f, 0f)
        if (armorClass == null) {
            emit(lit, vpMatrix, meshes.hand, heroTex.skin, skinR * 0.94f, skinG * 0.94f, skinB * 0.94f, 0.08f, flash)
        } else if (armorClass == ArmorClass.HEAVY) {
            emit(lit, vpMatrix, meshes.gauntlet, heroTex.plateSteel, metalR * 0.88f, metalG * 0.88f, metalB * 0.90f, metalSpec * 0.85f, flash)
        } else if (isGarrison) {
            emit(lit, vpMatrix, meshes.garrison.gauntlet, heroTex.rustedSteel, metalR, metalG, metalB, metalSpec, flash)
        } else {
            emit(lit, vpMatrix, meshes.gauntlet, heroTex.leather, leatherR * 1.2f, leatherG * 1.2f, leatherB * 1.2f, 0.30f, flash)
        }

        if (isLeft) {
            if (wpnItem != null) {
                val wpnKind = wpnItem.weaponKind ?: WeaponKind.SWORD
                loadTrimPalette(wpnItem.rarity)
                drawWeapon(lit, vpMatrix, textures, wpnKind, pose, tr * wpnWear, tg * wpnWear, tb * wpnWear, wpnWear, flash)
            }
        } else {
            if (offhandItem != null && !pose.holdingTorch) {
                drawShield(lit, vpMatrix, offhandItem, pose, flash)
            }
            if (pose.holdingFlask) {
                drawFlask(lit, vpMatrix, flash)
            } else if (pose.holdingTorch) {
                drawHeldTorch(lit, vpMatrix, textures, flash)
            }
        }
        pop()
    }

    private fun drawHeldTorch(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        flash: Float
    ) {
        push()
        translate(0.02f, -0.02f, 0.05f)
        // Angle torch upright relative to world while gripped in the raised right hand
        rotX(108f)
        // Wooden handle & pitch-soaked burning head
        emitScaled(lit, vpMatrix, meshes.cylinder, textures.torchTex, 0f, 0.16f, 0f, 0.055f, 0.52f, 0.055f, 0.90f, 0.78f, 0.66f, 0.12f, flash)
        emitScaled(lit, vpMatrix, meshes.cylinder, textures.iron, 0f, 0.36f, 0f, 0.095f, 0.045f, 0.095f, 0.50f, 0.46f, 0.44f, 0.45f, flash)
        emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.linen, 0f, 0.42f, 0f, 0.115f, 0.12f, 0.115f, 0.24f, 0.16f, 0.12f, 0.06f, flash)
        emitScaled(lit, vpMatrix, meshes.cylinder, textures.iron, 0f, 0.47f, 0f, 0.092f, 0.045f, 0.092f, 0.95f, 0.36f, 0.08f, 0.22f, flash)

        trailIn[0] = 0f; trailIn[1] = 0.56f; trailIn[2] = 0f; trailIn[3] = 1f
        Matrix.multiplyMV(trailOut, 0, stack[top], 0, trailIn, 0)
        torchTipX = trailOut[0]
        torchTipY = trailOut[1]
        torchTipZ = trailOut[2]
        hasTorchTip = true
        pop()
    }

    /**
     * Renders a dropped or displayed piece of equipment as its exact textured 3D model
     * (weapons, all 6 curved shield silhouettes, articulated torso armor + pauldrons, or helms).
     */
    fun drawDroppedGear(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        item: GearItem,
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        scaleFactor: Float = 1.0f
    ) {
        val wear = wearTint(item)
        loadTrimPalette(item.rarity)
        val trimR = tr * wear; val trimG = tg * wear; val trimB = tb * wear

        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(x, y, z)
        rotY(yawDeg)

        when (item.slot) {
            EquipSlot.WEAPON -> {
                val kind = item.weaponKind ?: WeaponKind.SWORD
                val sc = (if (kind == WeaponKind.HALBERD) 0.54f else 0.78f) * scaleFactor
                val centerZ = when (kind) {
                    WeaponKind.SWORD -> 0.34f
                    WeaponKind.AXE -> 0.42f
                    WeaponKind.MACE -> 0.30f
                    WeaponKind.SABER -> 0.34f
                    WeaponKind.HALBERD -> 0.62f
                }
                translate(0f, 0.24f * scaleFactor, 0f)
                rotX(-32f)
                rotZ(24f)
                scale(sc, sc, sc)
                translate(0f, 0f, -centerZ)
                drawWeaponGeometry(lit, vpMatrix, textures, kind, trimR, trimG, trimB, wear, 0f)
            }
            EquipSlot.OFFHAND -> {
                val sc = 0.86f * scaleFactor
                translate(0f, 0.20f * scaleFactor, 0f)
                // Shield outer boss faces -X; negative Z rotation tilts it upward toward the isometric camera.
                rotZ(-56f)
                scale(sc, sc, sc)
                drawShieldGeometry(lit, vpMatrix, item, 0f)
            }
            EquipSlot.ARMOR -> {
                val armorClass = item.armorClass ?: ArmorClass.MEDIUM
                val armorSet = item.armorSet
                loadArmorPalette(item, wear)
                val metalR = mr; val metalG = mg; val metalB = mb; val metalSpec = ms
                loadClothPalette(armorSet, HeroOrigin.MAN_AT_ARMS)
                val clothR = cr; val clothG = cg; val clothB = cb
                val leatherR = 0.36f * wear; val leatherG = 0.25f * wear; val leatherB = 0.17f * wear
                val gambR: Float; val gambG: Float; val gambB: Float
                when (armorSet) {
                    ArmorSetId.SCOUT_LEATHER -> { gambR = 0.34f * wear; gambG = 0.26f * wear; gambB = 0.18f * wear }
                    ArmorSetId.REAVER_GAMBESON -> { gambR = 0.44f * wear; gambG = 0.30f * wear; gambB = 0.20f * wear }
                    ArmorSetId.GARRISON_MAIL -> { gambR = 0.42f * wear; gambG = 0.28f * wear; gambB = 0.21f * wear }
                    ArmorSetId.MERCENARY_SCALE -> { gambR = 0.38f * wear; gambG = 0.32f * wear; gambB = 0.24f * wear }
                    else -> { gambR = 0.32f * wear; gambG = 0.25f * wear; gambB = 0.20f * wear }
                }
                val medTex = if (armorSet == ArmorSetId.MERCENARY_SCALE) heroTex.scaleMail else heroTex.chainmail
                val sc = 0.80f * scaleFactor
                translate(0f, 0.24f * scaleFactor, 0f)
                rotX(-20f)
                scale(sc, sc, sc)
                translate(0f, -0.22f, 0f)
                when (armorClass) {
                    ArmorClass.LIGHT -> {
                        val tex = if (armorSet == ArmorSetId.SCOUT_LEATHER) heroTex.leather else heroTex.gambeson
                        emit(lit, vpMatrix, meshes.torso, tex, gambR, gambG, gambB, 0.18f, 0f)
                        emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0.28f, 0.168f, 0.068f, 0.34f, 0.022f, leatherR * 0.85f, leatherG * 0.85f, leatherB * 0.85f, 0.24f, 0f)
                        emitScaled(lit, vpMatrix, meshes.skirt, tex, 0f, -0.04f, 0f, 0.98f, 0.56f, 0.98f, gambR * 0.92f, gambG * 0.92f, gambB * 0.92f, 0.14f, 0f)
                        emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.02f, 0f, 1.0f, 0.95f, 1.0f, leatherR, leatherG, leatherB, 0.24f, 0f)
                        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.02f, 0.156f, 0.09f, 0.08f, 0.042f, trimR, trimG, trimB, 0.78f, 0f)
                    }
                    ArmorClass.MEDIUM -> {
                        if (usesGarrisonBrigandine(item)) {
                            val sr: Float; val sg: Float; val sb: Float; val ss: Float
                            val br: Float; val bg: Float; val bb: Float
                            when (item.rarity) {
                                ItemRarity.FORGED -> { sr = 0.96f * wear; sg = 0.97f * wear; sb = 0.98f * wear; ss = 0.66f * wear; br = 0.98f * wear; bg = 0.95f * wear; bb = 0.92f * wear }
                                ItemRarity.MASTERWORK -> { sr = 1.00f * wear; sg = 0.96f * wear; sb = 0.88f * wear; ss = 0.76f * wear; br = 1.00f * wear; bg = 0.94f * wear; bb = 0.86f * wear }
                                ItemRarity.RELIC -> { sr = 0.76f * wear; sg = 0.65f * wear; sb = 0.63f * wear; ss = 0.84f * wear; br = 0.88f * wear; bg = 0.70f * wear; bb = 0.66f * wear }
                                else -> { sr = 0.90f * wear; sg = 0.88f * wear; sb = 0.85f * wear; ss = 0.56f * wear; br = 0.96f * wear; bg = 0.93f * wear; bb = 0.90f * wear }
                            }
                            val strapR = 0.36f * wear; val strapG = 0.23f * wear; val strapB = 0.14f * wear
                            val brassR = (0.76f * 0.65f + trimR * 0.35f)
                            val brassG = (0.60f * 0.65f + trimG * 0.35f)
                            val brassB = (0.32f * 0.65f + trimB * 0.35f)
                            emit(lit, vpMatrix, meshes.garrison.brigandineTorso, heroTex.brigandine, br, bg, bb, 0.20f * wear, 0f)
                            emitScaled(lit, vpMatrix, meshes.garrison.neckCollar, heroTex.gambeson, 0f, 0.515f, 0.008f, 1f, 1f, 1f, 0.78f * wear, 0.71f * wear, 0.58f * wear, 0.06f, 0f)
                            drawGarrisonShoulderStraps(lit, vpMatrix, strapR, strapG, strapB, brassR, brassG, brassB, 0f)
                            // Pelvis-relative fauld, peeking gambeson tab, chainmail skirt & belt (offset -0.105 from spine origin)
                            push()
                            translate(0f, -0.095f, 0f)
                            emitScaled(lit, vpMatrix, meshes.garrison.chainmailSkirt, heroTex.rustedChainmail, 0f, 0.02f, 0f, 0.98f, 0.62f, 0.98f, 0.88f * wear, 0.85f * wear, 0.80f * wear, 0.36f * wear, 0f)
                            emit(lit, vpMatrix, meshes.garrison.gambesonHipTab, heroTex.gambeson, 0.78f * wear, 0.71f * wear, 0.58f * wear, 0.06f, 0f)
                            emit(lit, vpMatrix, meshes.garrison.brigandineFauld, heroTex.brigandine, br, bg, bb, 0.20f * wear, 0f)
                            emit(lit, vpMatrix, meshes.garrison.waistBelt, heroTex.leather, strapR, strapG, strapB, 0.22f, 0f)
                            emit(lit, vpMatrix, meshes.garrison.beltStraps, heroTex.leather, strapR * 1.04f, strapG * 1.02f, strapB * 0.98f, 0.20f, 0f)
                            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0.012f, 0.084f, 0.172f, 0.072f, 0.060f, 0.028f, brassR, brassG, brassB, 0.74f, 0f)
                            pop()
                            emitScaled(lit, vpMatrix, meshes.garrison.pauldronLeft, heroTex.rustedSteel, -0.244f, 0.435f, 0f, 1f, 1f, 1f, sr, sg, sb, ss, 0f)
                            emitScaled(lit, vpMatrix, meshes.garrison.pauldronRight, heroTex.rustedSteel, 0.244f, 0.435f, 0f, 1f, 1f, 1f, sr, sg, sb, ss, 0f)
                        } else {
                            val mailSpec = if (armorSet == ArmorSetId.MERCENARY_SCALE) 0.60f else 0.46f
                            emit(lit, vpMatrix, meshes.torso, medTex, metalR * 0.92f, metalG * 0.92f, metalB * 0.94f, mailSpec, 0f)
                            emitScaled(lit, vpMatrix, meshes.cube, heroTex.woolCloak, 0f, 0.26f, 0.180f, 0.098f, 0.30f, 0.020f, clothR, clothG, clothB, 0.06f, 0f)
                            emitScaled(lit, vpMatrix, meshes.skirt, medTex, 0f, -0.05f, 0f, 0.98f, 0.62f, 0.98f, metalR * 0.86f, metalG * 0.86f, metalB * 0.88f, mailSpec * 0.8f, 0f)
                            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.02f, 0f, 1.0f, 1.0f, 1.0f, leatherR, leatherG, leatherB, 0.24f, 0f)
                            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.02f, 0.156f, 0.095f, 0.082f, 0.042f, trimR, trimG, trimB, 0.78f, 0f)
                            emitScaled(lit, vpMatrix, meshes.pauldron, medTex, -0.255f, 0.44f, 0f, 0.86f, 0.84f, 0.86f, metalR * 0.90f, metalG * 0.90f, metalB * 0.92f, metalSpec * 0.85f, 0f)
                            emitScaled(lit, vpMatrix, meshes.pauldron, medTex, 0.255f, 0.44f, 0f, 0.86f, 0.84f, 0.86f, metalR * 0.90f, metalG * 0.90f, metalB * 0.92f, metalSpec * 0.85f, 0f)
                        }
                    }
                    ArmorClass.HEAVY -> {
                        emit(lit, vpMatrix, meshes.torso, heroTex.chainmail, 0.66f * wear, 0.68f * wear, 0.72f * wear, 0.42f, 0f)
                        emit(lit, vpMatrix, meshes.cuirassPlate, heroTex.plateSteel, metalR, metalG, metalB, metalSpec, 0f)
                        emitScaled(lit, vpMatrix, meshes.cube, heroTex.woolCloak, 0f, 0.27f, 0.198f, 0.112f, 0.33f, 0.020f, clothR, clothG, clothB, 0.06f, 0f)
                        emitScaled(lit, vpMatrix, meshes.belt, heroTex.plateSteel, 0f, 0.495f, 0f, 0.70f, 0.82f, 0.70f, trimR, trimG, trimB, 0.76f, 0f)
                        emitScaled(lit, vpMatrix, meshes.skirt, heroTex.plateSteel, 0f, -0.05f, 0f, 1.0f, 0.64f, 1.0f, metalR * 0.92f, metalG * 0.92f, metalB * 0.94f, metalSpec * 0.8f, 0f)
                        emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.02f, 0f, 1.02f, 1.0f, 1.02f, leatherR, leatherG, leatherB, 0.24f, 0f)
                        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.02f, 0.160f, 0.10f, 0.088f, 0.044f, trimR, trimG, trimB, 0.82f, 0f)
                        emitScaled(lit, vpMatrix, meshes.pauldron, heroTex.plateSteel, -0.268f, 0.445f, 0f, 1.08f, 1.08f, 1.08f, metalR, metalG, metalB, metalSpec, 0f)
                        emitScaled(lit, vpMatrix, meshes.pauldron, heroTex.plateSteel, 0.268f, 0.445f, 0f, 1.08f, 1.08f, 1.08f, metalR, metalG, metalB, metalSpec, 0f)
                    }
                }
            }
            EquipSlot.HELM -> {
                val sc = 1.48f * scaleFactor
                loadArmorPalette(item, wear)
                val hr = mr; val hg = mg; val hb = mb; val hs = ms
                loadClothPalette(item.armorSet, HeroOrigin.RANGER)
                val clothR = cr; val clothG = cg; val clothB = cb
                translate(0f, 0.04f * scaleFactor, 0f)
                rotX(-12f)
                scale(sc, sc, sc)
                // Dark recessed interior shadow so open helm bottoms never look empty or glowing
                emitScaled(lit, vpMatrix, meshes.head, heroTex.leather, 0f, 0.01f, 0f, 0.86f, 0.82f, 0.86f, 0.09f, 0.08f, 0.08f, 0.04f, 0f)
                when (item.armorClass ?: ArmorClass.MEDIUM) {
                    ArmorClass.LIGHT -> {
                        val cowlR = if (item.armorSet == ArmorSetId.SCOUT_LEATHER) 0.26f * wear else clothR * 0.90f
                        val cowlG = if (item.armorSet == ArmorSetId.SCOUT_LEATHER) 0.36f * wear else clothG * 0.90f
                        val cowlB = if (item.armorSet == ArmorSetId.SCOUT_LEATHER) 0.23f * wear else clothB * 0.90f
                        val tex = if (item.armorSet == ArmorSetId.SCOUT_LEATHER) heroTex.leather else heroTex.gambeson
                        emitScaled(lit, vpMatrix, meshes.hairCap, tex, 0f, -0.008f, -0.008f, 1.14f, 1.16f, 1.16f, cowlR, cowlG, cowlB, 0.16f, 0f)
                        emitScaled(lit, vpMatrix, meshes.browRidge, heroTex.leather, 0f, 0.168f, 0.098f, 1.06f, 1.0f, 1.06f, trimR * 0.85f, trimG * 0.85f, trimB * 0.85f, 0.28f, 0f)
                    }
                    ArmorClass.MEDIUM -> {
                        if (usesGarrisonBrigandine(item)) {
                            drawGarrisonSallet(lit, vpMatrix, item.rarity, wear, 0f)
                        } else {
                            val tex = if (item.armorSet == ArmorSetId.MERCENARY_SCALE) heroTex.scaleMail else heroTex.plateSteel
                            emit(lit, vpMatrix, meshes.helmKettle, tex, hr, hg, hb, hs, 0f)
                            emitScaled(lit, vpMatrix, meshes.belt, heroTex.plateSteel, 0f, 0.135f, 0f, 0.62f, 0.32f, 0.62f, trimR, trimG, trimB, 0.72f, 0f)
                        }
                    }
                    ArmorClass.HEAVY -> {
                        if (item.armorSet == ArmorSetId.EXECUTIONER_PLATE) {
                            emit(lit, vpMatrix, meshes.helmExecutioner, heroTex.plateSteel, hr * 0.82f, hg * 0.80f, hb * 0.82f, hs, 0f)
                            emitScaled(lit, vpMatrix, meshes.cube, textures.white, 0f, 0.128f, 0.128f, 0.17f, 0.028f, 0.020f, 0.07f, 0.06f, 0.06f, 0.05f, 0f)
                            emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.155f, 0.124f, 0.19f, 0.016f, 0.018f, trimR, trimG, trimB, 0.78f, 0f)
                        } else {
                            emit(lit, vpMatrix, meshes.helmBarbute, heroTex.plateSteel, hr, hg, hb, hs, 0f)
                            emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.140f, 0.128f, 0.18f, 0.034f, 0.024f, trimR, trimG, trimB, 0.78f, 0f)
                            emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.090f, 0.132f, 0.032f, 0.098f, 0.024f, trimR, trimG, trimB, 0.78f, 0f)
                        }
                    }
                }
            }
        }
    }

    /** Renders the actual lootable weapon leaning upright in front of a weapon rack. */
    fun drawWeaponOnRack(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        weapon: GearItem,
        x: Float,
        y: Float,
        z: Float,
        rackYawDeg: Float,
        scaleFade: Float = 1f,
        breakPitchDeg: Float = 0f,
        breakRollDeg: Float = 0f
    ) {
        val kind = weapon.weaponKind ?: WeaponKind.SWORD
        val wear = wearTint(weapon)
        loadTrimPalette(weapon.rarity)
        val sc = (if (kind == WeaponKind.HALBERD) 0.72f else 0.94f) * scaleFade
        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(x, y, z)
        rotY(rackYawDeg)
        rotX(-82f + breakPitchDeg)
        rotZ(16f + breakRollDeg)
        scale(sc, sc, sc)
        drawWeaponGeometry(lit, vpMatrix, textures, kind, tr * wear, tg * wear, tb * wear, wear, 0f)
    }

    /** Gleaming cluster of stamped brass-gold coins (replaces abstract flat disk). */
    fun drawDroppedGold(
        lit: LitProgram,
        vpMatrix: FloatArray,
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        amount: Int
    ) {
        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(x, y - 0.06f, z)
        rotY(yawDeg)
        val stacks = when {
            amount >= 20 -> 4
            amount >= 10 -> 3
            else -> 2
        }
        // Main center coin stack
        emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.plateSteel, 0f, 0.045f, 0f, 0.17f, 0.055f, 0.17f, 0.96f, 0.76f, 0.22f, 0.88f, 0f)
        emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.plateSteel, 0.01f, 0.095f, -0.01f, 0.16f, 0.040f, 0.16f, 1.0f, 0.82f, 0.28f, 0.94f, 0f)
        if (stacks >= 2) {
            emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.plateSteel, 0.13f, 0.030f, 0.07f, 0.15f, 0.036f, 0.15f, 0.90f, 0.68f, 0.18f, 0.84f, 0f)
            emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.plateSteel, -0.11f, 0.024f, 0.09f, 0.14f, 0.028f, 0.14f, 0.98f, 0.80f, 0.26f, 0.90f, 0f)
        }
        if (stacks >= 3) {
            emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.plateSteel, -0.09f, 0.055f, -0.11f, 0.16f, 0.068f, 0.16f, 0.94f, 0.74f, 0.20f, 0.88f, 0f)
        }
        if (stacks >= 4) {
            push()
            translate(0.11f, 0.08f, -0.08f)
            rotZ(24f)
            emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.plateSteel, 0f, 0f, 0f, 0.15f, 0.032f, 0.15f, 1.0f, 0.84f, 0.30f, 0.94f, 0f)
            pop()
        }
    }

    /** Faceted cluster of raw iron ore chunks with metallic glint veins. */
    fun drawDroppedIron(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float
    ) {
        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(x, y - 0.02f, z)
        rotY(yawDeg)
        push()
        rotX(18f); rotZ(-14f)
        emitScaled(lit, vpMatrix, meshes.cube, textures.iron, 0f, 0.09f, 0f, 0.22f, 0.17f, 0.19f, 0.60f, 0.65f, 0.74f, 0.62f, 0f)
        pop()
        push()
        translate(0.13f, 0.06f, 0.08f)
        rotY(42f); rotX(-22f); rotZ(20f)
        emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0f, 0.15f, 0.13f, 0.14f, 0.76f, 0.82f, 0.90f, 0.82f, 0f)
        pop()
        push()
        translate(-0.12f, 0.05f, -0.06f)
        rotY(-34f); rotX(28f); rotZ(-18f)
        emitScaled(lit, vpMatrix, meshes.cube, textures.stoneWall, 0f, 0f, 0f, 0.16f, 0.12f, 0.15f, 0.44f, 0.48f, 0.56f, 0.34f, 0f)
        pop()
        emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.03f, 0.16f, 0.04f, 0.09f, 0.07f, 0.08f, 0.84f, 0.88f, 0.96f, 0.90f, 0f)
    }

    /** Rolled homespun linen bandage bound in crimson cloth + small leather remedy vial (replaces abstract red cube). */
    fun drawDroppedBandage(
        lit: LitProgram,
        vpMatrix: FloatArray,
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float
    ) {
        top = 0
        Matrix.setIdentityM(stack[0], 0)
        translate(x, y + 0.04f, z)
        rotY(yawDeg)
        // Main rolled linen bandage lying slightly angled horizontally
        push()
        translate(-0.04f, 0.06f, 0f)
        rotX(90f)
        emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.linen, 0f, 0f, 0f, 0.19f, 0.24f, 0.19f, 0.90f, 0.86f, 0.78f, 0.08f, 0f)
        // Close bottom end of cylinder so both spiral faces stay solid
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.linen, 0f, -0.118f, 0f, 0.18f, 0.015f, 0.18f, 0.82f, 0.77f, 0.68f, 0.06f, 0f)
        // Dark recessed spiral core marks on both ends
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.linen, 0f, 0.122f, 0f, 0.065f, 0.012f, 0.065f, 0.56f, 0.50f, 0.42f, 0.04f, 0f)
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.linen, 0f, -0.122f, 0f, 0.065f, 0.012f, 0.065f, 0.56f, 0.50f, 0.42f, 0.04f, 0f)
        // Crimson woven medical binding strap around the middle
        emitScaled(lit, vpMatrix, meshes.cylinder, heroTex.woolCloak, 0f, 0f, 0f, 0.205f, 0.068f, 0.205f, 0.68f, 0.14f, 0.14f, 0.10f, 0f)
        pop()
        // Short unrolled linen tail resting beside the roll
        emitScaled(lit, vpMatrix, meshes.cube, heroTex.linen, 0.10f, -0.02f, 0.02f, 0.18f, 0.024f, 0.22f, 0.88f, 0.83f, 0.74f, 0.06f, 0f)
        // Companion compact leather-wrapped remedy flask (matches +1 flask charge / heal pickup)
        push()
        translate(0.14f, 0.09f, -0.11f)
        rotZ(-18f)
        scale(1.15f, 1.15f, 1.15f)
        emit(lit, vpMatrix, meshes.flask, heroTex.leather, 0.52f, 0.30f, 0.18f, 0.24f, 0f)
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.068f, 0f, 0.048f, 0.018f, 0.048f, 0.80f, 0.66f, 0.34f, 0.76f, 0f)
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.linen, 0f, 0.088f, 0f, 0.030f, 0.022f, 0.030f, 0.78f, 0.62f, 0.42f, 0.08f, 0f)
        pop()
    }

    private fun drawFlask(lit: LitProgram, vpMatrix: FloatArray, flash: Float) {
        push()
        translate(-0.02f, -0.04f, 0.04f)
        rotX(90f)
        emit(lit, vpMatrix, meshes.flask, heroTex.leather, 0.50f, 0.30f, 0.18f, 0.22f, flash)
        // Brass neck collar & pale cork stopper
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0.068f, 0f, 0.048f, 0.018f, 0.048f, 0.78f, 0.64f, 0.34f, 0.76f, flash)
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.linen, 0f, 0.088f, 0f, 0.030f, 0.022f, 0.030f, 0.76f, 0.60f, 0.40f, 0.08f, flash)
        pop()
    }

    private fun drawShield(
        lit: LitProgram,
        vpMatrix: FloatArray,
        offhand: GearItem,
        pose: HeroPose,
        flash: Float
    ) {
        val isBuckler = (offhand.armorSet ?: when (offhand.armorClass ?: ArmorClass.MEDIUM) {
            ArmorClass.LIGHT -> ArmorSetId.SCOUT_LEATHER
            ArmorClass.MEDIUM -> ArmorSetId.GARRISON_MAIL
            ArmorClass.HEAVY -> ArmorSetId.IRON_VOW_PLATE
        }) == ArmorSetId.SCOUT_LEATHER
        if (pose.holdingFlask && isBuckler) return

        push()
        // Shield meshes have outer boss face along -X; rotY(180) turns it outward along +X on the right arm
        // while preserving triangle winding and keeping top (+Y) pointing upward along the bent forearm.
        if (pose.holdingFlask) {
            // Sling forearm-strapped shield slightly back & aside while drinking with right hand
            translate(0.085f, 0.21f, -0.01f)
            rotX(90f)
            rotY(180f + 52f)
        } else if (isBuckler) {
            translate(0.055f, -0.02f, 0.03f + pose.shieldPushZ)
            rotX(90f + pose.shieldPitch)
            rotY(180f - 18f - pose.shieldYaw)
            rotZ(6f - pose.shieldRoll)
        } else {
            translate(0.070f, 0.145f, 0.015f + pose.shieldPushZ)
            rotX(90f + pose.shieldPitch)
            rotY(180f - 18f - pose.shieldYaw)
            rotZ(6f - pose.shieldRoll)
        }
        drawShieldGeometry(lit, vpMatrix, offhand, flash)
        pop()
    }

    private fun drawShieldGeometry(
        lit: LitProgram,
        vpMatrix: FloatArray,
        offhand: GearItem,
        flash: Float
    ) {
        val set = offhand.armorSet ?: when (offhand.armorClass ?: ArmorClass.MEDIUM) {
            ArmorClass.LIGHT -> ArmorSetId.SCOUT_LEATHER
            ArmorClass.MEDIUM -> ArmorSetId.GARRISON_MAIL
            ArmorClass.HEAVY -> ArmorSetId.IRON_VOW_PLATE
        }
        val wear = wearTint(offhand)
        loadArmorPalette(offhand, wear)
        val sr = mr; val sg = mg; val sb = mb; val ss = ms
        loadTrimPalette(offhand.rarity)
        val str = tr * wear; val stg = tg * wear; val stb = tb * wear

        val shieldMesh: ShieldMesh
        val bodyTex: Int
        val br: Float; val bg: Float; val bb: Float; val bSpec: Float
        val trimR: Float; val trimG: Float; val trimB: Float; val trimSpec: Float

        when (set) {
            ArmorSetId.SCOUT_LEATHER -> {
                shieldMesh = meshes.shieldBuckler
                bodyTex = heroTex.plateSteel
                br = sr * 0.84f; bg = sg * 0.82f; bb = sb * 0.78f; bSpec = ss * 0.90f
                trimR = str; trimG = stg; trimB = stb; trimSpec = 0.82f
            }
            ArmorSetId.REAVER_GAMBESON -> {
                shieldMesh = meshes.shieldTarge
                bodyTex = heroTex.shieldWood
                br = 0.50f * wear; bg = 0.34f * wear; bb = 0.22f * wear; bSpec = 0.16f
                trimR = str * 0.90f; trimG = stg * 0.88f; trimB = stb * 0.84f; trimSpec = 0.68f
            }
            ArmorSetId.GARRISON_MAIL -> {
                shieldMesh = meshes.shieldKite
                bodyTex = heroTex.shieldWood
                br = 0.56f * wear; bg = 0.22f * wear; bb = 0.18f * wear; bSpec = 0.20f
                trimR = str; trimG = stg; trimB = stb; trimSpec = 0.78f
            }
            ArmorSetId.MERCENARY_SCALE -> {
                shieldMesh = meshes.shieldRound
                bodyTex = heroTex.shieldWood
                br = 0.58f * wear; bg = 0.44f * wear; bb = 0.26f * wear; bSpec = 0.22f
                trimR = (0.80f * 0.6f + str * 0.4f); trimG = (0.66f * 0.6f + stg * 0.4f); trimB = (0.38f * 0.6f + stb * 0.4f); trimSpec = 0.84f
            }
            ArmorSetId.IRON_VOW_PLATE -> {
                shieldMesh = meshes.shieldPavise
                bodyTex = heroTex.plateSteel
                br = sr * 0.78f; bg = sg * 0.80f; bb = sb * 0.84f; bSpec = ss * 0.96f
                trimR = str; trimG = stg; trimB = stb; trimSpec = 0.88f
            }
            ArmorSetId.EXECUTIONER_PLATE -> {
                shieldMesh = meshes.shieldEcu
                bodyTex = heroTex.plateSteel
                br = 0.34f * wear; bg = 0.32f * wear; bb = 0.35f * wear; bSpec = 0.62f * wear
                trimR = str; trimG = stg; trimB = stb; trimSpec = 0.86f
            }
        }
        emit(lit, vpMatrix, shieldMesh.body, bodyTex, br, bg, bb, bSpec, flash)
        emit(lit, vpMatrix, shieldMesh.trim, heroTex.plateSteel, trimR, trimG, trimB, trimSpec, flash)
    }

    private fun drawLeg(
        lit: LitProgram,
        vpMatrix: FloatArray,
        hipX: Float,
        pelvisYaw: Float,
        pelvisRoll: Float,
        thighPitch: Float,
        thighRoll: Float,
        kneePitch: Float,
        anklePitch: Float,
        armorClass: ArmorClass?,
        isGarrison: Boolean,
        skinR: Float, skinG: Float, skinB: Float,
        linenR: Float, linenG: Float, linenB: Float,
        trouserR: Float, trouserG: Float, trouserB: Float,
        metalR: Float, metalG: Float, metalB: Float, metalSpec: Float,
        leatherR: Float, leatherG: Float, leatherB: Float,
        brassR: Float, brassG: Float, brassB: Float,
        flash: Float
    ) {
        val isLeft = hipX < 0f
        val sideSign = if (isLeft) -1f else 1f
        push()
        translate(hipX, 0f, 0f)
        // Compensate pelvis twist/tilt so the thigh swings cleanly in the travel plane
        rotZ(-pelvisRoll * 0.85f)
        rotY(-pelvisYaw * 0.80f)
        rotX(thighPitch)
        rotZ(thighRoll)

        if (armorClass == null) {
            emit(lit, vpMatrix, meshes.thigh, heroTex.skin, skinR, skinG, skinB, 0.09f, flash)
            emit(lit, vpMatrix, meshes.underwearLeg, heroTex.linen, linenR, linenG, linenB, 0.05f, flash)
        } else if (isGarrison) {
            // Dark worn leather/fabric backing peeking behind the strapped steel cuisse
            emit(lit, vpMatrix, meshes.thigh, heroTex.leather, leatherR * 0.68f, leatherG * 0.64f, leatherB * 0.60f, 0.10f, flash)
            emit(lit, vpMatrix, meshes.garrison.cuisse, heroTex.rustedSteel, metalR, metalG, metalB, metalSpec, flash)
            // Horizontal leather thigh-harness straps & small brass outer buckles
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, -0.355f, -0.002f, 0.47f, 0.24f, 0.62f, leatherR, leatherG, leatherB, 0.20f, flash)
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, -0.255f, 0.002f, 0.54f, 0.24f, 0.72f, leatherR, leatherG, leatherB, 0.20f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, sideSign * 0.096f, -0.355f, -0.012f, 0.024f, 0.026f, 0.028f, brassR, brassG, brassB, 0.68f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, sideSign * 0.108f, -0.255f, -0.010f, 0.024f, 0.026f, 0.028f, brassR, brassG, brassB, 0.68f, flash)
        } else {
            emit(lit, vpMatrix, meshes.thigh, heroTex.trousers, trouserR, trouserG, trouserB, 0.10f, flash)
            if (armorClass == ArmorClass.HEAVY) {
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, -0.435f, 0.072f, 0.132f, 0.126f, 0.088f, metalR, metalG, metalB, metalSpec, flash)
            }
        }

        translate(0f, -0.44f, 0f)
        if (isGarrison) {
            push()
            rotX(kneePitch * 0.45f)
            val poleynMesh = if (isLeft) meshes.garrison.poleynLeft else meshes.garrison.poleynRight
            emit(lit, vpMatrix, poleynMesh, heroTex.rustedSteel, metalR, metalG, metalB, metalSpec, flash)
            // Rear knee leather strap
            emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, 0.0f, -0.008f, 0.42f, 0.26f, 0.56f, leatherR, leatherG, leatherB, 0.20f, flash)
            pop()
        }
        rotX(kneePitch)
        when (armorClass) {
            null -> emit(lit, vpMatrix, meshes.calf, heroTex.skin, skinR * 0.96f, skinG * 0.96f, skinB * 0.96f, 0.08f, flash)
            ArmorClass.LIGHT -> emit(lit, vpMatrix, meshes.calf, heroTex.leather, leatherR * 1.1f, leatherG * 1.1f, leatherB * 1.1f, 0.22f, flash)
            ArmorClass.MEDIUM -> {
                if (isGarrison) {
                    emit(lit, vpMatrix, meshes.calf, heroTex.leather, leatherR * 0.66f, leatherG * 0.62f, leatherB * 0.58f, 0.10f, flash)
                    emit(lit, vpMatrix, meshes.garrison.greave, heroTex.rustedSteel, metalR, metalG, metalB, metalSpec, flash)
                    // Three leather greave straps wrapping the calf with outer buckles
                    emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, -0.145f, -0.010f, 0.44f, 0.22f, 0.64f, leatherR, leatherG, leatherB, 0.20f, flash)
                    emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, -0.265f, -0.008f, 0.39f, 0.22f, 0.58f, leatherR, leatherG, leatherB, 0.20f, flash)
                    emitScaled(lit, vpMatrix, meshes.belt, heroTex.leather, 0f, -0.365f, -0.004f, 0.32f, 0.20f, 0.46f, leatherR, leatherG, leatherB, 0.20f, flash)
                    emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, sideSign * 0.088f, -0.145f, -0.022f, 0.022f, 0.024f, 0.026f, brassR, brassG, brassB, 0.68f, flash)
                    emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, sideSign * 0.078f, -0.265f, -0.020f, 0.022f, 0.024f, 0.026f, brassR, brassG, brassB, 0.68f, flash)
                } else {
                    emit(lit, vpMatrix, meshes.calf, heroTex.leather, leatherR * 0.95f, leatherG * 0.95f, leatherB * 0.95f, 0.26f, flash)
                }
            }
            ArmorClass.HEAVY -> emit(lit, vpMatrix, meshes.calf, heroTex.plateSteel, metalR, metalG, metalB, metalSpec, flash)
        }

        translate(0f, -0.425f, 0f)
        rotX(anklePitch)
        rotY(if (isLeft) -2f else 2f)
        if (armorClass == null) {
            emit(lit, vpMatrix, meshes.bareFoot, heroTex.skin, skinR * 0.93f, skinG * 0.91f, skinB * 0.89f, 0.07f, flash)
        } else if (isGarrison) {
            emit(lit, vpMatrix, meshes.garrison.sabaton, heroTex.rustedSteel, metalR * 0.96f, metalG * 0.94f, metalB * 0.91f, metalSpec * 0.92f, flash)
        } else {
            emit(lit, vpMatrix, meshes.boot, heroTex.leather, leatherR, leatherG, leatherB, 0.24f, flash)
        }
        pop()
    }

    private fun drawGarrisonSallet(
        lit: LitProgram,
        vpMatrix: FloatArray,
        rarity: ItemRarity,
        wear: Float,
        flash: Float
    ) {
        val sr: Float; val sg: Float; val sb: Float; val ss: Float
        when (rarity) {
            ItemRarity.FORGED -> { sr = 0.96f * wear; sg = 0.97f * wear; sb = 0.98f * wear; ss = 0.66f * wear }
            ItemRarity.MASTERWORK -> { sr = 1.00f * wear; sg = 0.96f * wear; sb = 0.88f * wear; ss = 0.76f * wear }
            ItemRarity.RELIC -> { sr = 0.76f * wear; sg = 0.65f * wear; sb = 0.63f * wear; ss = 0.84f * wear }
            else -> { sr = 0.92f * wear; sg = 0.90f * wear; sb = 0.87f * wear; ss = 0.58f * wear }
        }
        emit(lit, vpMatrix, meshes.garrison.helmSallet, heroTex.salletSteel, sr, sg, sb, ss, flash)
        // Twin domed steel visor pivot rivets at the temples
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.rustedSteel, -0.118f, 0.146f, 0.012f, 0.022f, 0.022f, 0.022f, sr * 0.92f, sg * 0.90f, sb * 0.88f, ss, flash)
        emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.rustedSteel, 0.118f, 0.146f, 0.012f, 0.022f, 0.022f, 0.022f, sr * 0.92f, sg * 0.90f, sb * 0.88f, ss, flash)
    }

    private fun drawGarrisonShoulderStraps(
        lit: LitProgram,
        vpMatrix: FloatArray,
        strapR: Float, strapG: Float, strapB: Float,
        brassR: Float, brassG: Float, brassB: Float,
        flash: Float
    ) {
        // Worn brown leather collarbone straps & buckles fastening the pauldrons to the brigandine
        for (sign in floatArrayOf(-1f, 1f)) {
            push()
            translate(sign * 0.156f, 0.498f, 0.012f)
            rotZ(-sign * 20f)
            rotX(10f)
            emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, 0f, 0.044f, 0.022f, 0.24f, strapR, strapG, strapB, 0.20f, flash)
            emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, -sign * 0.004f, -0.006f, 0.118f, 0.036f, 0.028f, 0.020f, brassR, brassG, brassB, 0.72f, flash)
            pop()
        }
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
        translate(-0.01f, -0.04f, 0.03f)
        rotX(pose.weaponPitch)
        rotZ(pose.weaponRoll)
        rotY(pose.weaponYaw)
        // Unified edge-forward alignment: all weapon meshes author their sharp cutting edge along +X
        // and shaft along +Z. Rotating -90 deg around Z maps +X -> -Y (forward/down from the forearm),
        // keeping the sharp edge facing straight ahead in guard and leading overhead chops cleanly.
        rotZ(-90f)
        sampleWeaponTrailAnchors(kind, pose.swingIsThrust)
        drawWeaponGeometry(lit, vpMatrix, textures, kind, trimR, trimG, trimB, wear, flash)
        pop()
    }

    private fun sampleWeaponTrailAnchors(kind: WeaponKind, isThrust: Boolean) {
        val bx: Float; val by: Float; val bz: Float
        val tx: Float; val ty: Float; val tz: Float
        when (kind) {
            WeaponKind.SWORD -> {
                bx = 0f; by = 0f; bz = 0.14f
                tx = 0f; ty = 0f; tz = 1.08f
            }
            WeaponKind.SABER -> {
                bx = 0.01f; by = 0f; bz = 0.12f
                tx = 0.16f; ty = 0f; tz = 0.96f
            }
            WeaponKind.AXE -> {
                // Track the forged bearded cutting edge only (not the wooden shaft)
                bx = 0.14f; by = 0f; bz = 0.66f
                tx = 0.42f; ty = 0f; tz = 1.16f
            }
            WeaponKind.MACE -> {
                bx = 0f; by = 0f; bz = 0.56f
                tx = 0f; ty = 0f; tz = 1.06f
            }
            WeaponKind.HALBERD -> if (isThrust) {
                bx = 0f; by = 0f; bz = 1.24f
                tx = 0f; ty = 0f; tz = 2.04f
            } else {
                bx = 0.14f; by = 0f; bz = 1.10f
                tx = 0.36f; ty = 0f; tz = 1.78f
            }
        }
        trailIn[0] = bx; trailIn[1] = by; trailIn[2] = bz; trailIn[3] = 1f
        Matrix.multiplyMV(trailOut, 0, stack[top], 0, trailIn, 0)
        trailBaseX = trailOut[0]; trailBaseY = trailOut[1]; trailBaseZ = trailOut[2]

        trailIn[0] = tx; trailIn[1] = ty; trailIn[2] = tz; trailIn[3] = 1f
        Matrix.multiplyMV(trailOut, 0, stack[top], 0, trailIn, 0)
        trailTipX = trailOut[0]; trailTipY = trailOut[1]; trailTipZ = trailOut[2]

        trailWeaponKind = kind
        hasWeaponTrailSample = true
    }

    private fun drawWeaponGeometry(
        lit: LitProgram,
        vpMatrix: FloatArray,
        textures: TextureAtlas,
        kind: WeaponKind,
        trimR: Float, trimG: Float, trimB: Float,
        wear: Float,
        flash: Float
    ) {
        val bladeR = 0.90f * wear; val bladeG = 0.92f * wear; val bladeB = 0.95f * wear
        val bladeSpec = 0.92f * wear

        when (kind) {
            WeaponKind.SWORD -> {
                // Wheel pommel + peen block, wire-wrapped riser grip, flared crossguard + central ecusson collar
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0f, -0.23f, 0.086f, 0.044f, 0.086f, trimR, trimG, trimB, 0.80f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, -0.28f, 0.032f, 0.032f, 0.026f, trimR, trimG, trimB, 0.78f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.105f, 0.040f, 0.044f, 0.21f, 0.36f, 0.24f, 0.16f, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, -0.105f, 0.046f, 0.050f, 0.022f, trimR, trimG, trimB, 0.76f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.015f, 0.30f, 0.048f, 0.044f, trimR, trimG, trimB, 0.82f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0.16f, 0f, 0.025f, 0.036f, 0.036f, 0.046f, trimR, trimG, trimB, 0.82f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, -0.16f, 0f, 0.025f, 0.036f, 0.036f, 0.046f, trimR, trimG, trimB, 0.82f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.045f, 0.088f, 0.056f, 0.058f, trimR, trimG, trimB, 0.80f * wear, flash)
                push()
                translate(0f, 0f, 0.04f)
                emit(lit, vpMatrix, meshes.swordBlade, heroTex.bladeSteel, bladeR, bladeG, bladeB, bladeSpec, flash)
                pop()
            }
            WeaponKind.AXE -> {
                // Ash haft with iron butt cap, twin leather grip wraps, socket collar & langet straps
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.36f, 0.056f, 0.056f, 1.32f, 0.48f, 0.32f, 0.20f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, -0.29f, 0.068f, 0.068f, 0.06f, trimR, trimG, trimB, 0.72f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.02f, 0.064f, 0.064f, 0.20f, 0.32f, 0.22f, 0.15f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.84f, 0.088f, 0.092f, 0.18f, trimR, trimG, trimB, 0.76f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.032f, 0.65f, 0.032f, 0.016f, 0.30f, trimR, trimG, trimB, 0.72f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, -0.032f, 0.65f, 0.032f, 0.016f, 0.30f, trimR, trimG, trimB, 0.72f * wear, flash)
                push()
                translate(0f, 0f, 0.84f)
                emit(lit, vpMatrix, meshes.axeBlade, heroTex.bladeSteel, bladeR * 0.96f, bladeG * 0.96f, bladeB * 0.98f, bladeSpec, flash)
                pop()
            }
            WeaponKind.MACE -> {
                // Iron-banded haft, leather grip, heavy pommel knop, flanged collar & Gothic mace head
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.28f, 0.050f, 0.050f, 0.98f, 0.40f, 0.28f, 0.18f, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0f, -0.22f, 0.072f, 0.072f, 0.072f, trimR, trimG, trimB, 0.78f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.04f, 0.058f, 0.058f, 0.24f, 0.32f, 0.20f, 0.14f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.48f, 0.064f, 0.064f, 0.045f, trimR, trimG, trimB, 0.78f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 0.63f, 0.078f, 0.078f, 0.06f, trimR, trimG, trimB, 0.80f * wear, flash)
                push()
                translate(0f, 0f, 0.78f)
                rotX(90f)
                emit(lit, vpMatrix, meshes.maceHead, heroTex.plateSteel, bladeR * 0.92f, bladeG * 0.92f, bladeB * 0.95f, bladeSpec * 0.95f, flash)
                pop()
            }
            WeaponKind.SABER -> {
                // Pommel cap, wrapped grip, swept rear quillon + knuckle bow protecting the leading (+X -> forward -Y) edge side
                emitScaled(lit, vpMatrix, meshes.jointCap, heroTex.plateSteel, 0f, 0f, -0.20f, 0.064f, 0.056f, 0.064f, trimR, trimG, trimB, 0.80f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.leather, 0f, 0f, -0.09f, 0.038f, 0.042f, 0.21f, 0.34f, 0.22f, 0.15f, 0.14f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0.062f, 0f, -0.03f, 0.14f, 0.036f, 0.17f, trimR, trimG, trimB, 0.80f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, -0.055f, 0f, 0.02f, 0.12f, 0.038f, 0.040f, trimR, trimG, trimB, 0.80f * wear, flash)
                push()
                translate(0f, 0f, 0.025f)
                emit(lit, vpMatrix, meshes.saberBlade, heroTex.bladeSteel, bladeR, bladeG, bladeB, bladeSpec, flash)
                pop()
            }
            WeaponKind.HALBERD -> {
                // Long ash pole with iron shoe, grip ring, long socket langets & multi-bladed head
                emitScaled(lit, vpMatrix, meshes.cube, textures.wood, 0f, 0f, 0.56f, 0.054f, 0.054f, 1.78f, 0.46f, 0.30f, 0.18f, 0.12f, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, -0.32f, 0.064f, 0.064f, 0.08f, trimR, trimG, trimB, 0.72f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0f, 1.32f, 0.078f, 0.082f, 0.18f, trimR, trimG, trimB, 0.78f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, 0.030f, 1.06f, 0.028f, 0.016f, 0.44f, trimR, trimG, trimB, 0.74f * wear, flash)
                emitScaled(lit, vpMatrix, meshes.cube, heroTex.plateSteel, 0f, -0.030f, 1.06f, 0.028f, 0.016f, 0.44f, trimR, trimG, trimB, 0.74f * wear, flash)
                push()
                translate(0f, 0f, 1.38f)
                emit(lit, vpMatrix, meshes.halberdHead, heroTex.bladeSteel, bladeR * 0.98f, bladeG * 0.98f, bladeB, bladeSpec, flash)
                pop()
            }
        }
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
            ArmorSetId.MERCENARY_SCALE -> { baseR = 0.78f; baseG = 0.70f; baseB = 0.54f; spec = 0.62f }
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
            ItemRarity.WORN -> { tr = 0.64f; tg = 0.60f; tb = 0.54f }
            ItemRarity.FORGED -> { tr = 0.80f; tg = 0.76f; tb = 0.68f }
            ItemRarity.MASTERWORK -> { tr = 0.90f; tg = 0.68f; tb = 0.30f }
            ItemRarity.RELIC -> { tr = 0.92f; tg = 0.38f; tb = 0.26f }
        }
    }

    companion object {
        /** Returns true for the starting medium armor set ([ArmorSetId.GARRISON_MAIL], plus untagged medium fallback). */
        fun usesGarrisonBrigandine(item: GearItem?): Boolean {
            if (item == null) return false
            if (item.armorSet == ArmorSetId.GARRISON_MAIL) return true
            return item.armorSet == null && item.armorClass == ArmorClass.MEDIUM
        }
    }
}
