package com.example.gl

import com.example.game.DungeonSimulation
import com.example.model.HeroOrigin
import com.example.model.WeaponKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Joint angles (degrees) and root offsets for the articulated warrior rig.
 * Coordinate rules (RH: +Y up, +Z forward, -X left/weapon side, +X right/shield side):
 * - Upward segments (torso, neck, head): +X leans FORWARD (+Z).
 * - Downward segments (thigh, calf, arm, cloak): -X swings FORWARD (+Z), +X swings BACK (-Z).
 * - Knee bend (calf backward toward -Z): +X.
 * - Elbow bend (forearm forward/up toward +Z): -X.
 * - Ankle: +X tilts toes DOWN (plantarflexion), -X lifts toes UP (dorsiflexion).
 * - Yaw (+Y): turns +Z toward +X (so left/weapon shoulder advances forward).
 * - Roll (+Z): lifts +X (right/shield) side UP and drops -X (left/weapon) side DOWN.
 */
class HeroPose {
    var rootX = 0f
    var rootY = 0f
    var rootZ = 0f
    var pelvisYaw = 0f
    var pelvisRoll = 0f
    var pelvisPitch = 0f

    var spineYaw = 0f
    var spinePitch = 0f
    var spineRoll = 0f
    var breathScale = 1f

    var headYaw = 0f
    var headPitch = 0f

    // Legs (L = -X weapon side, R = +X shield side)
    var leftThighPitch = 0f
    var leftThighRoll = -2f
    var leftKneePitch = 8f
    var leftAnklePitch = 0f

    var rightThighPitch = 0f
    var rightThighRoll = 2f
    var rightKneePitch = 8f
    var rightAnklePitch = 0f

    // Arms (Left = -X weapon hand, Right = +X shield / flask hand)
    var leftArmPitch = -18f
    var leftArmRoll = -14f
    var leftArmYaw = 6f
    var leftElbowPitch = -46f

    var rightArmPitch = -28f
    var rightArmRoll = 14f
    var rightArmYaw = -18f
    var rightElbowPitch = -62f

    // Weapon wrist adjustment relative to forearm (-X weapon hand)
    var weaponPitch = 0f
    var weaponRoll = 0f
    var weaponYaw = 0f

    // Shield orientation adjustment (+X shield hand)
    var shieldPushZ = 0f
    var shieldYaw = 0f
    var shieldPitch = 0f
    var shieldRoll = 0f

    // Whether the right (shield) hand is currently holding the healing flask or offhand torch
    var holdingFlask = false
    var holdingTorch = false
    var torchRaiseAlpha = 0f

    // Secondary cloak hinges (positive X swings backward toward -Z)
    var cloakUpperPitch = 10f
    var cloakLowerPitch = 8f
    var cloakRoll = 0f

    // Full-body extra spin (Executioner Whirlwind, Saber spinning riposte)
    var extraSpinYaw = 0f

    // Active weapon strike metadata driving the real 3D blade trail ribbon
    var swingActive = false
    var swingId = 0
    var swingProgress = 0f
    var swingStrength = 1f
    var swingIsThrust = false
    var swingIsHeavy = false
    var swingIsSpin = false

    fun resetToIdle() {
        rootX = 0f; rootY = 0f; rootZ = 0f
        pelvisYaw = 0f; pelvisRoll = 0f; pelvisPitch = 0f
        spineYaw = 0f; spinePitch = 0f; spineRoll = 0f; breathScale = 1f
        headYaw = 0f; headPitch = 0f

        leftThighPitch = 4f; leftThighRoll = -1.5f; leftKneePitch = 10f; leftAnklePitch = -14f
        rightThighPitch = -4f; rightThighRoll = 1.5f; rightKneePitch = 10f; rightAnklePitch = -6f

        leftArmPitch = -16f; leftArmRoll = -14f; leftArmYaw = 6f; leftElbowPitch = -44f
        rightArmPitch = -22f; rightArmRoll = 14f; rightArmYaw = -10f; rightElbowPitch = -56f

        weaponPitch = 0f; weaponRoll = 0f; weaponYaw = 0f
        shieldPushZ = 0f; shieldYaw = 0f; shieldPitch = 0f; shieldRoll = 0f
        holdingFlask = false
        holdingTorch = false
        torchRaiseAlpha = 0f
        cloakUpperPitch = 10f; cloakLowerPitch = 8f; cloakRoll = 0f
        extraSpinYaw = 0f
        swingActive = false
        swingProgress = 0f
        swingStrength = 1f
        swingIsThrust = false
        swingIsHeavy = false
        swingIsSpin = false
    }
}

/** Snapshot of upper-body and weapon-arm angles for seamless chained sword combo transitions. */
private class SwordKeyframe(
    var rootY: Float = 0f,
    var pelvisYaw: Float = 0f,
    var pelvisPitch: Float = 0f,
    var spineYaw: Float = 0f,
    var spinePitch: Float = 0f,
    var spineRoll: Float = 0f,
    var headYaw: Float = 0f,
    var headPitch: Float = 0f,
    var armPitch: Float = -18f,
    var armRoll: Float = -14f,
    var armYaw: Float = 6f,
    var elbowPitch: Float = -46f,
    var weaponPitch: Float = 0f,
    var weaponRoll: Float = 0f,
    var weaponYaw: Float = 0f,
    var lThigh: Float = 4f,
    var lKnee: Float = 10f,
    var lAnkle: Float = -14f,
    var rThigh: Float = -4f,
    var rKnee: Float = 10f,
    var rAnkle: Float = -6f,
    var shdPitch: Float = -28f,
    var shdRoll: Float = 14f,
    var shdYaw: Float = -18f,
    var shdElbow: Float = -62f
) {
    fun copyFrom(src: SwordKeyframe) {
        rootY = src.rootY
        pelvisYaw = src.pelvisYaw; pelvisPitch = src.pelvisPitch
        spineYaw = src.spineYaw; spinePitch = src.spinePitch; spineRoll = src.spineRoll
        headYaw = src.headYaw; headPitch = src.headPitch
        armPitch = src.armPitch; armRoll = src.armRoll; armYaw = src.armYaw; elbowPitch = src.elbowPitch
        weaponPitch = src.weaponPitch; weaponRoll = src.weaponRoll; weaponYaw = src.weaponYaw
        lThigh = src.lThigh; lKnee = src.lKnee; lAnkle = src.lAnkle
        rThigh = src.rThigh; rKnee = src.rKnee; rAnkle = src.rAnkle
        shdPitch = src.shdPitch; shdRoll = src.shdRoll; shdYaw = src.shdYaw; shdElbow = src.shdElbow
    }

    fun captureFrom(p: HeroPose) {
        rootY = p.rootY
        pelvisYaw = p.pelvisYaw; pelvisPitch = p.pelvisPitch
        spineYaw = p.spineYaw; spinePitch = p.spinePitch; spineRoll = p.spineRoll
        headYaw = p.headYaw; headPitch = p.headPitch
        armPitch = p.leftArmPitch; armRoll = p.leftArmRoll; armYaw = p.leftArmYaw; elbowPitch = p.leftElbowPitch
        weaponPitch = p.weaponPitch; weaponRoll = p.weaponRoll; weaponYaw = p.weaponYaw
        lThigh = p.leftThighPitch; lKnee = p.leftKneePitch; lAnkle = p.leftAnklePitch
        rThigh = p.rightThighPitch; rKnee = p.rightKneePitch; rAnkle = p.rightAnklePitch
        shdPitch = p.rightArmPitch; shdRoll = p.rightArmRoll; shdYaw = p.rightArmYaw; shdElbow = p.rightElbowPitch
    }
}

private class SwordComboVariation(
    val h1WindEnd: Float, val h1HitEnd: Float,
    val h1Wind: SwordKeyframe, val h1Hit: SwordKeyframe,
    val h2WindEnd: Float, val h2HitEnd: Float,
    val h2Wind: SwordKeyframe, val h2Hit: SwordKeyframe,
    val h3WindEnd: Float, val h3HitEnd: Float,
    val h3Wind: SwordKeyframe, val h3Hit: SwordKeyframe
)

/**
 * Biomechanically grounded animation generator for the warrior hero.
 * Weapon is held in the LEFT arm (-X) and shield/flask in the RIGHT arm (+X).
 * Features contralateral human gait, 3 seamless rotating sword combo variations
 * (descending mid-torso forehand -> chained descending backhand -> chained overhead cleave),
 * tailored combos for the other 4 weapon classes, class martial skills, flask drinking, and cloak physics.
 */
class HeroAnimator {
    private val pose = HeroPose()
    private var walkBlend = 0f
    private var dashBlend = 0f
    private var recoil = 0f
    private var lastHitFlash = 0f
    private var lastYaw = 0f
    private var yawInitialized = false
    private var smoothedTurnRate = 0f
    private var cloakUpperVel = 0f
    private var cloakUpperAngle = 10f
    private var cloakLowerAngle = 8f
    private var cloakRollAngle = 0f

    // Continuous sword combo state: captures live pose at each strike boundary so Hit 2 starts
    // seamlessly from where Hit 1 ended, and Hit 3 starts seamlessly from where Hit 2 ended.
    private var lastAttackTimer = 0f
    private var lastAttackStep = -1
    private var wasAttacking = false
    private var lastSkillTimer = 0f
    private var wasSkillAnim = false
    private var swingSeq = 0
    private var lastSwordStep = -1
    private val swordAnchor = SwordKeyframe()
    private val swordPrevLive = SwordKeyframe()
    private val swordIdleReturn = SwordKeyframe()
    private var swordPrevValid = false

    fun update(sim: DungeonSimulation, dtRaw: Float): HeroPose {
        val dt = dtRaw.coerceIn(0f, 0.05f)
        val h = sim.hero
        val t = sim.elapsedTime
        val wpn = sim.equippedWeapon.weaponKind ?: WeaponKind.SWORD
        val hasShield = sim.equippedOffhand != null

        if (!yawInitialized) {
            lastYaw = h.yaw
            yawInitialized = true
        }
        val yawDelta = normalizeRad(h.yaw - lastYaw)
        lastYaw = h.yaw
        val rawTurnRate = if (dt > 0.0005f) (yawDelta / dt).coerceIn(-12f, 12f) else 0f
        smoothedTurnRate += (rawTurnRate - smoothedTurnRate) * (10f * dt).coerceAtMost(1f)

        if (h.hitFlash > lastHitFlash + 0.25f) {
            recoil = 1f
        }
        lastHitFlash = h.hitFlash
        recoil = (recoil - dt * 4.5f).coerceAtLeast(0f)

        val speedNorm = (h.currentSpeed / sim.stats.moveSpeed.coerceAtLeast(0.5f)).coerceIn(0f, 1.3f)
        val targetWalk = if (h.dashTimer <= 0f && h.currentSpeed > 0.2f) speedNorm.coerceAtMost(1f) else 0f
        walkBlend += (targetWalk - walkBlend) * (10f * dt).coerceAtMost(1f)

        val targetDash = if (h.dashTimer > 0f) 1f else 0f
        dashBlend += (targetDash - dashBlend) * (18f * dt).coerceAtMost(1f)

        // 1. Idle Breathing (grounded stance — weapon LEFT, shield RIGHT)
        pose.resetToIdle()
        val breath = sin(t * 2.1f)
        val microShift = sin(t * 0.95f)
        pose.breathScale = 1f + breath * 0.022f
        pose.rootY = -0.02f + breath * 0.010f
        pose.rootX = microShift * 0.010f
        pose.pelvisYaw = 8f + microShift * 2.0f
        pose.spineYaw = -6f - microShift * 1.8f
        pose.spinePitch = 4f - breath * 1.5f
        pose.headYaw = -2f
        pose.headPitch = -2f + breath * 1.1f

        when (wpn) {
            WeaponKind.HALBERD -> {
                pose.leftArmPitch = -28f; pose.leftArmRoll = -16f; pose.leftElbowPitch = -58f
                pose.weaponPitch = -22f
            }
            WeaponKind.AXE -> {
                pose.leftArmPitch = -18f; pose.leftArmRoll = -18f; pose.leftElbowPitch = -52f
                pose.weaponPitch = -10f
            }
            WeaponKind.MACE -> {
                pose.leftArmPitch = -22f; pose.leftArmRoll = -15f; pose.leftElbowPitch = -48f
            }
            WeaponKind.SABER -> {
                pose.leftArmPitch = -14f; pose.leftArmRoll = -16f; pose.leftElbowPitch = -40f
                pose.weaponPitch = 8f
            }
            WeaponKind.SWORD -> {
                pose.leftArmPitch = -18f; pose.leftArmRoll = -14f; pose.leftElbowPitch = -46f
            }
        }
        if (hasShield) {
            pose.rightArmPitch = -28f + breath * 1.5f
            pose.rightArmRoll = 14f
            pose.rightArmYaw = -18f
            pose.rightElbowPitch = -62f
        } else {
            pose.rightArmPitch = -10f + breath * 2f
            pose.rightArmRoll = 18f
            pose.rightArmYaw = -4f
            pose.rightElbowPitch = -34f
        }

        // Capture base idle stance for smooth sword recovery
        swordIdleReturn.captureFrom(pose)

        // 2. Contralateral Human Walk Cycle
        // When c > 0: left leg swings forward -> right (shield) arm swings forward, left (weapon) arm swings back.
        if (walkBlend > 0.01f) {
            val w = walkBlend
            val c = sin(h.walkCycle)
            val s = cos(h.walkCycle)
            val dbl = abs(c)

            pose.rootY = lerp(pose.rootY, (0.042f * (1f - dbl) - 0.052f), w)
            pose.rootX = lerp(pose.rootX, s * 0.024f, w)

            val walkPelvisRoll = s * 3.6f
            val walkPelvisYaw = c * 8.5f
            val walkSpineYaw = -c * 11.5f
            val walkSpineRoll = -s * 3.0f
            val walkSpinePitch = 8.0f + dbl * 2.4f

            pose.pelvisRoll = lerp(pose.pelvisRoll, walkPelvisRoll, w)
            pose.pelvisYaw = lerp(pose.pelvisYaw, walkPelvisYaw, w)
            pose.spineYaw = lerp(pose.spineYaw, walkSpineYaw, w)
            pose.spineRoll = lerp(pose.spineRoll, walkSpineRoll, w)
            pose.spinePitch = lerp(pose.spinePitch, walkSpinePitch, w)
            pose.headYaw = lerp(pose.headYaw, -(walkPelvisYaw + walkSpineYaw) * 0.72f, w)
            pose.headPitch = lerp(pose.headPitch, -6.5f - dbl * 1.4f, w)

            val lSwing = c
            val lForwardSwing = s.coerceAtLeast(0f)
            val lLoading = (c * (-s)).coerceAtLeast(0f)
            val lPushOff = ((-c).coerceAtLeast(0f) * (-s).coerceAtLeast(0f))
            val lThigh = -lSwing * 30f - lForwardSwing * 6f
            val lKnee = 6f + lForwardSwing * 44f + lLoading * 16f + lPushOff * 22f
            val lAnkleTarget = if (lForwardSwing > 0.1f) -4f else -lSwing * 16f
            val lAnkle = lAnkleTarget - (lThigh + lKnee) * 0.58f

            // Keep thighs tracking straight in the sagittal plane (prevent outward splay)
            pose.leftThighPitch = lerp(pose.leftThighPitch, lThigh, w)
            pose.leftThighRoll = lerp(pose.leftThighRoll, 0f, w)
            pose.leftKneePitch = lerp(pose.leftKneePitch, lKnee, w)
            pose.leftAnklePitch = lerp(pose.leftAnklePitch, lAnkle, w)

            val rSwing = -c
            val rForwardSwing = (-s).coerceAtLeast(0f)
            val rLoading = ((-c) * s).coerceAtLeast(0f)
            val rPushOff = (c.coerceAtLeast(0f) * s.coerceAtLeast(0f))
            val rThigh = -rSwing * 30f - rForwardSwing * 6f
            val rKnee = 6f + rForwardSwing * 44f + rLoading * 16f + rPushOff * 22f
            val rAnkleTarget = if (rForwardSwing > 0.1f) -4f else -rSwing * 16f
            val rAnkle = rAnkleTarget - (rThigh + rKnee) * 0.58f

            pose.rightThighPitch = lerp(pose.rightThighPitch, rThigh, w)
            pose.rightThighRoll = lerp(pose.rightThighRoll, 0f, w)
            pose.rightKneePitch = lerp(pose.rightKneePitch, rKnee, w)
            pose.rightAnklePitch = lerp(pose.rightAnklePitch, rAnkle, w)

            val leftFwdPhase = (-c).coerceAtLeast(0f)
            val rightFwdPhase = c.coerceAtLeast(0f)

            // Left arm = weapon (opposite to left leg)
            pose.leftArmPitch += (c * 22f + 4f) * w
            pose.leftElbowPitch -= (4f + leftFwdPhase * 14f) * w
            pose.weaponPitch += (s * 5f) * w

            // Right arm = shield (opposite to right leg -> swings forward when left leg is forward)
            if (hasShield) {
                pose.rightArmPitch += (-c * 14f - 4f) * w
                pose.rightArmYaw -= c * 5f * w
                pose.rightElbowPitch -= (6f + rightFwdPhase * 8f) * w
            } else {
                pose.rightArmPitch += (-c * 28f) * w
                pose.rightElbowPitch -= (6f + rightFwdPhase * 18f) * w
                pose.rightArmRoll += (rightFwdPhase * 4f) * w
            }
        }

        // 3. Weapon-Specific 3-Hit Melee Combos
        val isAttacking = h.attackTimer > 0f && h.skillAnimTimer <= 0f
        if (isAttacking) {
            val p = (1f - (h.attackTimer / h.attackDuration.coerceAtLeast(0.05f))).coerceIn(0f, 1f)
            val activeStep = (h.comboStep + 2) % 3
            val anyNewStrike = !wasAttacking || h.attackTimer > lastAttackTimer + 0.04f || activeStep != lastAttackStep
            if (anyNewStrike) {
                swingSeq++
                lastAttackStep = activeStep
            }
            pose.swingId = swingSeq
            val newStrikeStarted = h.attackTimer > lastAttackTimer + 0.04f || activeStep != lastSwordStep
            if (wpn == WeaponKind.SWORD) {
                if (newStrikeStarted) {
                    if (activeStep > 0 && swordPrevValid) {
                        // Chain seamlessly from exact pose where previous hit ended
                        swordAnchor.copyFrom(swordPrevLive)
                    } else {
                        swordAnchor.captureFrom(pose)
                    }
                    lastSwordStep = activeStep
                }
                val variation = SWORD_VARIATIONS[h.swordComboVariant.mod(SWORD_VARIATIONS.size)]
                applySwordVariation(variation, activeStep, p, swordAnchor, swordIdleReturn, hasShield)
                swordPrevLive.captureFrom(pose)
                swordPrevValid = true
            } else {
                applyWeaponCombo(wpn, activeStep, p, hasShield)
                swordPrevValid = false
                lastSwordStep = -1
            }
        } else {
            lastAttackStep = -1
            // Keep swordPrevLive valid through the combo reset window so a chained tap still starts from the exact end pose
            if (h.comboResetTimer <= 0f) {
                swordPrevValid = false
                lastSwordStep = -1
            } else if (swordPrevValid) {
                val blendOut = (1f - (h.comboResetTimer / sim.tuning.comboResetSec.coerceAtLeast(0.2f))).coerceIn(0f, 1f)
                if (blendOut > 0.02f && wpn == WeaponKind.SWORD) {
                    // Gently relax only after attack ends without snapping
                    val k = easeInOut((blendOut * 0.55f).coerceIn(0f, 0.55f))
                    pose.leftArmPitch = lerp(swordPrevLive.armPitch, pose.leftArmPitch, k)
                    pose.leftArmRoll = lerp(swordPrevLive.armRoll, pose.leftArmRoll, k)
                    pose.leftArmYaw = lerp(swordPrevLive.armYaw, pose.leftArmYaw, k)
                    pose.leftElbowPitch = lerp(swordPrevLive.elbowPitch, pose.leftElbowPitch, k)
                    pose.weaponPitch = lerp(swordPrevLive.weaponPitch, pose.weaponPitch, k)
                    pose.weaponRoll = lerp(swordPrevLive.weaponRoll, pose.weaponRoll, k)
                    pose.weaponYaw = lerp(swordPrevLive.weaponYaw, pose.weaponYaw, k)
                    swordPrevLive.captureFrom(pose)
                }
            }
        }
        wasAttacking = isAttacking
        lastAttackTimer = h.attackTimer

        // 4. Class Martial Skills
        val isSkillAnim = h.skillAnimTimer > 0f
        if (isSkillAnim) {
            if (!wasSkillAnim || h.skillAnimTimer > lastSkillTimer + 0.04f) {
                swingSeq++
            }
            pose.swingId = swingSeq
            val p = (1f - (h.skillAnimTimer / 0.34f)).coerceIn(0f, 1f)
            when (sim.origin) {
                HeroOrigin.MAN_AT_ARMS -> applyShieldBash(p)
                HeroOrigin.EXECUTIONER -> applyWhirlwind(p)
                HeroOrigin.RANGER -> applyCrossbowShot(p)
            }
        }
        wasSkillAnim = isSkillAnim
        lastSkillTimer = h.skillAnimTimer

        // 5. Healing Flask Drinking (right / shield arm raises canteen while left weapon relaxes)
        if (h.flaskAnimTimer > 0f && h.dashTimer <= 0f) {
            val p = (1f - (h.flaskAnimTimer / h.flaskAnimDuration.coerceAtLeast(0.1f))).coerceIn(0f, 1f)
            applyFlaskDrink(p, hasShield)
        } else if (h.torchActive && h.dashTimer <= 0f) {
            // 5a. Offhand Torch held high in the right (+X) hand, displacing the shield
            val swapDur = com.example.game.LEVEL1_CONFIG.torchSwapDurationSec.coerceAtLeast(0.05f)
            val raise = (1f - (h.torchSwapTimer / swapDur)).coerceIn(0f, 1f)
            val ease = easeOutCubic(raise)
            pose.holdingTorch = true
            pose.torchRaiseAlpha = ease
            val bob = sin(t * 2.6f) * 2.0f
            pose.rightArmPitch = lerp(pose.rightArmPitch, -64f + bob, ease)
            pose.rightArmRoll = lerp(pose.rightArmRoll, 16f, ease)
            pose.rightArmYaw = lerp(pose.rightArmYaw, -12f, ease)
            pose.rightElbowPitch = lerp(pose.rightElbowPitch, -48f - bob * 0.6f, ease)
        }

        // 5b. Shield Block / Parry Braced Guard (right shield raised forward, left weapon ready edge-forward)
        if (h.isBlocking && hasShield && h.dashTimer <= 0f && h.flaskAnimTimer <= 0f && h.skillAnimTimer <= 0f) {
            val parryPulse = if (h.parryFlashTimer > 0f) sin((h.parryFlashTimer / 0.28f).coerceIn(0f, 1f) * PI.toFloat()) else 0f
            val windowPulse = if (h.parryWindowTimer > 0f) 1f else 0f
            pose.rootY -= 0.065f
            pose.pelvisYaw = -12f
            pose.spineYaw = -22f + parryPulse * 8f
            pose.spinePitch = 10f - parryPulse * 10f
            pose.headYaw = 24f
            pose.headPitch = -6f
            pose.rightThighPitch = -18f; pose.rightKneePitch = 28f; pose.rightAnklePitch = -10f
            pose.leftThighPitch = 16f; pose.leftKneePitch = 22f; pose.leftAnklePitch = -22f
            pose.rightArmPitch = -68f - windowPulse * 8f + parryPulse * 14f
            pose.rightArmRoll = 12f
            pose.rightArmYaw = 18f
            pose.rightElbowPitch = -76f
            pose.shieldPushZ = 0.16f + windowPulse * 0.06f + parryPulse * 0.08f
            pose.shieldYaw = -10f - parryPulse * 12f
            pose.shieldRoll = 6f + windowPulse * 4f
            // Keep weapon coiled at side with sharp edge facing forward (weaponRoll = 0)
            pose.leftArmPitch = -24f
            pose.leftArmRoll = -22f
            pose.leftElbowPitch = -62f
            pose.weaponPitch = 10f
            pose.weaponRoll = 0f
        }

        // 6. War Cry Defiant Roar (raises LEFT weapon arm)
        val cryElapsed = (sim.tuning.warCryDurationSec - h.cryActiveTimer)
        if (h.cryActiveTimer > 0f && cryElapsed in 0f..0.55f) {
            val env = sin((cryElapsed / 0.55f) * PI.toFloat())
            pose.spinePitch -= 16f * env
            pose.headPitch -= 20f * env
            pose.leftArmPitch -= 88f * env
            pose.leftArmRoll -= 26f * env
            pose.leftElbowPitch += 18f * env
            if (!pose.holdingFlask) pose.rightArmRoll += 24f * env
            pose.breathScale += 0.06f * env
        }

        // 7. Directional Dash
        if (dashBlend > 0.01f) {
            val d = dashBlend
            val forwardDot = sin(h.yaw) * h.dashDirX + cos(h.yaw) * h.dashDirZ
            val isBackDash = forwardDot < -0.2f
            if (isBackDash) {
                pose.rootY -= 0.06f * d
                pose.spinePitch += 12f * d
                pose.headPitch -= 10f * d
                pose.rightThighPitch += 18f * d
                pose.rightKneePitch += 32f * d
                pose.rightAnklePitch -= 28f * d
                pose.leftThighPitch -= 28f * d
                pose.leftKneePitch += 36f * d
                pose.leftAnklePitch -= 12f * d
                pose.rightArmPitch -= 30f * d
                pose.rightElbowPitch -= 22f * d
                pose.leftArmPitch += 12f * d
                pose.leftElbowPitch -= 16f * d
                pose.shieldPushZ += 0.14f * d
            } else {
                pose.rootY -= 0.14f * d
                pose.pelvisPitch += 14f * d
                pose.spinePitch += 30f * d
                pose.headPitch -= 26f * d
                pose.rightThighPitch -= 42f * d
                pose.rightKneePitch += 56f * d
                pose.rightAnklePitch -= 14f * d
                pose.leftThighPitch += 28f * d
                pose.leftKneePitch += 32f * d
                pose.leftAnklePitch -= 36f * d
                if (hasShield) {
                    pose.rightArmPitch -= 28f * d
                    pose.rightArmRoll += 8f * d
                    pose.leftArmPitch += 36f * d
                    pose.shieldPushZ += 0.18f * d
                    pose.shieldYaw -= 12f * d
                } else {
                    pose.leftArmPitch += 34f * d
                    pose.leftElbowPitch -= 28f * d
                    pose.rightArmPitch += 18f * d
                }
            }
        }

        // 8. Hit Recoil
        if (recoil > 0.01f) {
            val k = recoil * recoil
            pose.spinePitch -= 16f * k
            pose.headPitch -= 12f * k
            pose.spineRoll -= 5f * k
            pose.leftArmPitch += 10f * k
            if (!pose.holdingFlask) pose.rightArmPitch -= 8f * k
        }

        // 9. Secondary Cloak Physics
        val forwardDashFactor = if (h.dashTimer > 0f) {
            val forwardDot = sin(h.yaw) * h.dashDirX + cos(h.yaw) * h.dashDirZ
            if (forwardDot >= -0.2f) 58f else -24f
        } else 0f
        val spinFlare = if (abs(pose.extraSpinYaw) > 10f) 46f else 0f
        val strideSway = sin(h.walkCycle) * walkBlend
        val strideBounce = abs(cos(h.walkCycle)) * walkBlend
        val targetCloakUpper = (10f + walkBlend * 24f + forwardDashFactor + spinFlare +
            strideBounce * 3.5f + sin(t * 2.4f) * (1.8f + walkBlend * 1.2f)).coerceIn(-22f, 74f)
        val springForce = (targetCloakUpper - cloakUpperAngle) * 34f - cloakUpperVel * 6.5f
        cloakUpperVel += springForce * dt
        cloakUpperAngle = (cloakUpperAngle + cloakUpperVel * dt).coerceIn(-24f, 78f)
        val targetLower = (cloakUpperAngle * 0.42f + 4f + strideBounce * 4.5f +
            sin(t * 2.8f - 0.7f) * (1.6f + walkBlend * 2.0f)).coerceIn(-18f, 45f)
        cloakLowerAngle += (targetLower - cloakLowerAngle) * (9f * dt).coerceAtMost(1f)
        val targetRoll = (-smoothedTurnRate * 4.5f + strideSway * 3.2f).coerceIn(-24f, 24f)
        cloakRollAngle += (targetRoll - cloakRollAngle) * (8f * dt).coerceAtMost(1f)

        pose.cloakUpperPitch = cloakUpperAngle
        pose.cloakLowerPitch = cloakLowerAngle
        pose.cloakRoll = cloakRollAngle

        if (h.dashTimer > 0f || h.flaskAnimTimer > 0f || (h.isBlocking && hasShield)) {
            pose.swingActive = false
        }

        return pose
    }

    // =========================================================================
    // Seamless 3-Variation Sword Combo (Left Arm = Weapon, Right Arm = Shield)
    // Hit 1: Windup -> mid-torso descending diagonal cut (L->R, higher to lower)
    // Hit 2: Starts from Hit 1 end -> mid-torso descending diagonal cut (R->L, higher to lower)
    // Hit 3: Starts from Hit 2 end -> overhead vertical cleaving strike
    // =========================================================================

    private fun applySwordVariation(
        v: SwordComboVariation,
        step: Int,
        p: Float,
        anchor: SwordKeyframe,
        idle: SwordKeyframe,
        hasShield: Boolean
    ) {
        val windEnd: Float
        val hitEnd: Float
        val wind: SwordKeyframe
        val hit: SwordKeyframe
        when (step) {
            0 -> { windEnd = v.h1WindEnd; hitEnd = v.h1HitEnd; wind = v.h1Wind; hit = v.h1Hit }
            1 -> { windEnd = v.h2WindEnd; hitEnd = v.h2HitEnd; wind = v.h2Wind; hit = v.h2Hit }
            else -> { windEnd = v.h3WindEnd; hitEnd = v.h3HitEnd; wind = v.h3Wind; hit = v.h3Hit }
        }
        when {
            p < windEnd -> {
                val k = easeInOut(p / windEnd)
                blendSwordFrame(anchor, wind, k, hasShield)
            }
            p < hitEnd -> {
                val raw = (p - windEnd) / (hitEnd - windEnd).coerceAtLeast(0.01f)
                pose.swingActive = true
                pose.swingProgress = raw
                pose.swingIsHeavy = step == 2
                pose.swingStrength = if (step == 2) 1.0f else 0.88f
                val k = if (step == 2) easeInOut(raw) * 0.25f + easeOutCubic(raw) * 0.75f else easeOutCubic(raw)
                blendSwordFrame(wind, hit, k, hasShield)
                // Lead sharply with the cutting edge through the entire strike arc (align = 1.00)
                val edgeK = easeOutCubic((raw / 0.24f).coerceIn(0f, 1f))
                pose.weaponRoll = lerp(wind.weaponRoll, hit.weaponRoll, edgeK)
            }
            else -> {
                val k = easeInOut((p - hitEnd) / (1f - hitEnd).coerceAtLeast(0.01f))
                // Hold the follow-through pose firmly through early recovery so rapid combo chains start right from it
                val returnFrac = if (step < 2) (k * 0.22f) else k
                blendSwordFrame(hit, idle, returnFrac, hasShield)
                // Return wrist smoothly to natural edge-forward grip during recovery
                pose.weaponRoll = lerp(hit.weaponRoll, 0f, if (step < 2) k * 0.80f else k)
            }
        }
    }

    private fun blendSwordFrame(a: SwordKeyframe, b: SwordKeyframe, k: Float, hasShield: Boolean) {
        pose.rootY = lerp(a.rootY, b.rootY, k)
        pose.pelvisYaw = lerp(a.pelvisYaw, b.pelvisYaw, k)
        pose.pelvisPitch = lerp(a.pelvisPitch, b.pelvisPitch, k)
        pose.spineYaw = lerp(a.spineYaw, b.spineYaw, k)
        pose.spinePitch = lerp(a.spinePitch, b.spinePitch, k)
        pose.spineRoll = lerp(a.spineRoll, b.spineRoll, k)
        pose.headYaw = lerp(a.headYaw, b.headYaw, k)
        pose.headPitch = lerp(a.headPitch, b.headPitch, k)

        pose.leftArmPitch = lerp(a.armPitch, b.armPitch, k)
        pose.leftArmRoll = lerp(a.armRoll, b.armRoll, k)
        pose.leftArmYaw = lerp(a.armYaw, b.armYaw, k)
        pose.leftElbowPitch = lerp(a.elbowPitch, b.elbowPitch, k)
        pose.weaponPitch = lerp(a.weaponPitch, b.weaponPitch, k)
        pose.weaponRoll = lerp(a.weaponRoll, b.weaponRoll, k)
        pose.weaponYaw = lerp(a.weaponYaw, b.weaponYaw, k)

        pose.leftThighPitch = lerp(a.lThigh, b.lThigh, k)
        pose.leftKneePitch = lerp(a.lKnee, b.lKnee, k)
        pose.leftAnklePitch = lerp(a.lAnkle, b.lAnkle, k)
        pose.rightThighPitch = lerp(a.rThigh, b.rThigh, k)
        pose.rightKneePitch = lerp(a.rKnee, b.rKnee, k)
        pose.rightAnklePitch = lerp(a.rAnkle, b.rAnkle, k)

        if (hasShield) {
            pose.rightArmPitch = lerp(a.shdPitch, b.shdPitch, k)
            pose.rightArmRoll = lerp(a.shdRoll, b.shdRoll, k)
            pose.rightArmYaw = lerp(a.shdYaw, b.shdYaw, k)
            pose.rightElbowPitch = lerp(a.shdElbow, b.shdElbow, k)
        } else {
            pose.rightArmPitch = lerp(a.shdPitch * 0.5f, b.shdPitch * 0.5f, k)
            pose.rightArmRoll = lerp(18f, 24f, k)
            pose.rightArmYaw = lerp(0f, -8f, k)
            pose.rightElbowPitch = lerp(-34f, -40f, k)
        }
    }

    // =========================================================================
    // Other 4 Weapon-Specific 3-Hit Combos (Mirrored: Left = Weapon, Right = Shield)
    // =========================================================================

    private fun applyWeaponCombo(wpn: WeaponKind, step: Int, p: Float, hasShield: Boolean) {
        when (wpn) {
            WeaponKind.SWORD -> Unit // Handled by applySwordVariation
            WeaponKind.SABER -> when (step) {
                0 -> applyForehandSlash(p, windEnd = 0.22f, hitEnd = 0.44f, yawSpan = 46f, armPitchHi = -84f, armRoll = 56f, weaponRoll = 106f, drop = 0.04f, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.21f, hitEnd = 0.44f, yawSpan = 52f, armPitchHi = -102f, weaponRoll = -60f, drop = 0.04f, hasShield = hasShield)
                else -> applySpinRiposte(p, hasShield = hasShield)
            }
            WeaponKind.MACE -> when (step) {
                0 -> applyForehandSlash(p, windEnd = 0.32f, hitEnd = 0.56f, yawSpan = 52f, armPitchHi = -82f, armRoll = 66f, weaponRoll = 112f, drop = 0.07f, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.30f, hitEnd = 0.54f, yawSpan = 50f, armPitchHi = -106f, weaponRoll = -62f, drop = 0.065f, hasShield = hasShield)
                else -> applyOverheadSlam(p, windEnd = 0.38f, slamEnd = 0.54f, coilPitch = -162f, drop = 0.17f, weaponRoll = 18f, hasShield = hasShield)
            }
            WeaponKind.AXE -> when (step) {
                0 -> applyForehandSlash(p, windEnd = 0.33f, hitEnd = 0.58f, yawSpan = 56f, armPitchHi = -112f, armRoll = 62f, weaponRoll = 110f, drop = 0.08f, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.31f, hitEnd = 0.56f, yawSpan = 60f, armPitchHi = -90f, weaponRoll = -58f, drop = 0.08f, hasShield = hasShield)
                else -> applyOverheadSlam(p, windEnd = 0.40f, slamEnd = 0.56f, coilPitch = -170f, drop = 0.19f, weaponRoll = 18f, hasShield = hasShield)
            }
            WeaponKind.HALBERD -> when (step) {
                0 -> applyThrust(p, windEnd = 0.28f, hitEnd = 0.52f, deep = false, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.34f, hitEnd = 0.58f, yawSpan = 58f, armPitchHi = -88f, weaponRoll = -60f, drop = 0.07f, hasShield = hasShield)
                else -> applyOverheadSlam(p, windEnd = 0.40f, slamEnd = 0.56f, coilPitch = -166f, drop = 0.18f, weaponRoll = 18f, hasShield = hasShield)
            }
        }
    }

    private fun applyForehandSlash(
        p: Float,
        windEnd: Float,
        hitEnd: Float,
        yawSpan: Float,
        armPitchHi: Float,
        armRoll: Float,
        weaponRoll: Float,
        drop: Float,
        hasShield: Boolean
    ) {
        if (p < windEnd) {
            val k = easeInOut(p / windEnd)
            pose.pelvisYaw -= yawSpan * 0.45f * k
            pose.spineYaw -= yawSpan * 0.85f * k
            pose.spinePitch -= 6f * k
            pose.headYaw += yawSpan * 0.95f * k
            pose.leftArmPitch = lerp(-18f, -54f, k)
            pose.leftArmRoll = lerp(-14f, -(armRoll + 14f), k)
            pose.leftElbowPitch = lerp(-44f, -36f, k)
            // Keep blade in natural edge-forward position during windup
            pose.weaponRoll = 0f
            pose.leftThighPitch += 14f * k; pose.leftKneePitch += 18f * k; pose.leftAnklePitch -= 18f * k
            pose.rightThighPitch -= 12f * k; pose.rightKneePitch += 16f * k; pose.rightAnklePitch -= 4f * k
            if (hasShield) pose.rightArmYaw -= 18f * k else pose.rightArmPitch -= 18f * k
        } else if (p < hitEnd) {
            val raw = (p - windEnd) / (hitEnd - windEnd)
            pose.swingActive = true
            pose.swingProgress = raw
            pose.swingStrength = 0.88f
            val k = easeOutCubic(raw)
            pose.rootY -= drop * k
            pose.pelvisYaw = lerp(-yawSpan * 0.45f, yawSpan * 0.55f, k)
            pose.spineYaw = lerp(-yawSpan * 0.85f, yawSpan * 1.05f, k)
            pose.spinePitch = lerp(-6f, 16f, k)
            pose.headYaw = lerp(yawSpan * 0.95f, -yawSpan * 1.05f, k)
            pose.leftArmPitch = lerp(-54f, armPitchHi, k)
            pose.leftArmRoll = lerp(-(armRoll + 14f), -(armRoll - 6f), k)
            pose.leftArmYaw = lerp(0f, 58f, k)
            pose.leftElbowPitch = lerp(-36f, -14f, k)
            pose.weaponPitch = lerp(0f, 86f, k)
            pose.weaponRoll = lerp(0f, weaponRoll, easeOutCubic((raw / 0.22f).coerceIn(0f, 1f)))
            pose.rightThighPitch -= 18f * k; pose.rightKneePitch += 24f * k; pose.rightAnklePitch -= 6f * k
            pose.leftThighPitch += 10f * k; pose.leftAnklePitch -= 12f * k
            if (!hasShield) pose.rightArmPitch += 22f * k
        } else {
            val k = easeInOut((p - hitEnd) / (1f - hitEnd))
            pose.rootY -= drop * (1f - k)
            pose.pelvisYaw = lerp(yawSpan * 0.55f, 0f, k)
            pose.spineYaw = lerp(yawSpan * 1.05f, -4f, k)
            pose.spinePitch = lerp(16f, 4f, k)
            pose.headYaw = lerp(-yawSpan * 1.05f, -2f, k)
            pose.leftArmPitch = lerp(armPitchHi, -16f, k)
            pose.leftArmRoll = lerp(-(armRoll - 6f), -14f, k)
            pose.leftArmYaw = lerp(58f, 6f, k)
            pose.leftElbowPitch = lerp(-14f, -44f, k)
            pose.weaponPitch = lerp(86f, 0f, k)
            pose.weaponRoll = lerp(weaponRoll, 0f, k)
        }
    }

    private fun applyBackhandSlash(
        p: Float,
        windEnd: Float,
        hitEnd: Float,
        yawSpan: Float,
        armPitchHi: Float,
        weaponRoll: Float,
        drop: Float,
        hasShield: Boolean
    ) {
        if (p < windEnd) {
            val k = easeInOut(p / windEnd)
            pose.pelvisYaw += yawSpan * 0.45f * k
            pose.spineYaw += yawSpan * 0.85f * k
            pose.spinePitch += 12f * k
            pose.headYaw -= yawSpan * 0.95f * k
            pose.leftArmPitch = lerp(-16f, -72f, k)
            pose.leftArmYaw = lerp(0f, 64f, k)
            pose.leftArmRoll = lerp(-14f, -22f, k)
            pose.leftElbowPitch = lerp(-44f, -52f, k)
            pose.rightThighPitch -= 10f * k
        } else if (p < hitEnd) {
            val raw = (p - windEnd) / (hitEnd - windEnd)
            pose.swingActive = true
            pose.swingProgress = raw
            pose.swingStrength = 0.90f
            val k = easeOutCubic(raw)
            pose.rootY -= drop * k
            pose.pelvisYaw = lerp(yawSpan * 0.45f, -yawSpan * 0.58f, k)
            pose.spineYaw = lerp(yawSpan * 0.85f, -yawSpan * 1.08f, k)
            pose.spinePitch = lerp(12f, 6f, k)
            pose.headYaw = lerp(-yawSpan * 0.95f, yawSpan * 1.08f, k)
            pose.leftArmPitch = lerp(-72f, armPitchHi, k)
            pose.leftArmYaw = lerp(64f, -40f, k)
            pose.leftArmRoll = lerp(-22f, -60f, k)
            pose.leftElbowPitch = lerp(-52f, -14f, k)
            pose.weaponPitch = lerp(0f, 90f, k)
            pose.weaponRoll = lerp(0f, weaponRoll, easeOutCubic((raw / 0.22f).coerceIn(0f, 1f)))
            pose.leftThighPitch -= 20f * k; pose.leftKneePitch += 24f * k; pose.leftAnklePitch -= 4f * k
            if (!hasShield) pose.rightArmPitch -= 18f * k
        } else {
            val k = easeInOut((p - hitEnd) / (1f - hitEnd))
            pose.rootY -= drop * (1f - k)
            pose.pelvisYaw = lerp(-yawSpan * 0.58f, 0f, k)
            pose.spineYaw = lerp(-yawSpan * 1.08f, -4f, k)
            pose.spinePitch = lerp(6f, 4f, k)
            pose.headYaw = lerp(yawSpan * 1.08f, -2f, k)
            pose.leftArmPitch = lerp(armPitchHi, -16f, k)
            pose.leftArmYaw = lerp(-40f, 6f, k)
            pose.leftArmRoll = lerp(-60f, -14f, k)
            pose.leftElbowPitch = lerp(-14f, -44f, k)
            pose.weaponPitch = lerp(90f, 0f, k)
            pose.weaponRoll = lerp(weaponRoll, 0f, k)
        }
    }

    /** Crisp spear poke (Halberd opener) with weapon in left hand. */
    private fun applyThrust(p: Float, windEnd: Float, hitEnd: Float, deep: Boolean, hasShield: Boolean) {
        val drop = if (deep) 0.13f else 0.06f
        val lean = if (deep) 24f else 14f
        if (p < windEnd) {
            val k = easeInOut(p / windEnd)
            pose.pelvisYaw -= 16f * k
            pose.spineYaw -= 26f * k
            pose.spinePitch -= 4f * k
            pose.headYaw += 30f * k
            pose.leftArmPitch = lerp(-16f, 18f, k)
            pose.leftArmRoll = lerp(-14f, -20f, k)
            pose.leftArmYaw = lerp(0f, -10f, k)
            pose.leftElbowPitch = lerp(-44f, -104f, k)
            pose.weaponPitch = lerp(0f, 16f, k)
            pose.leftThighPitch += 14f * k; pose.leftKneePitch += 20f * k
            pose.rightThighPitch -= 14f * k; pose.rightKneePitch += 18f * k
            if (hasShield) {
                pose.rightArmPitch = lerp(-28f, -42f, k)
                pose.rightArmYaw -= 16f * k
            } else {
                pose.rightArmPitch = lerp(-10f, -54f, k)
                pose.rightArmYaw = lerp(-4f, -34f, k)
                pose.rightElbowPitch = lerp(-34f, -68f, k)
            }
        } else if (p < hitEnd) {
            val raw = (p - windEnd) / (hitEnd - windEnd)
            pose.swingActive = true
            pose.swingProgress = raw
            pose.swingIsThrust = true
            pose.swingStrength = if (deep) 1.0f else 0.92f
            val k = easeOutCubic(raw)
            pose.rootY -= drop * k
            pose.pelvisYaw = lerp(-16f, 24f, k)
            pose.spineYaw = lerp(-26f, 34f, k)
            pose.spinePitch = lerp(-4f, lean, k)
            pose.headYaw = lerp(30f, -44f, k)
            pose.headPitch = lerp(0f, -lean * 0.7f, k)
            pose.leftArmPitch = lerp(18f, -92f, k)
            pose.leftArmRoll = lerp(-20f, -8f, k)
            pose.leftArmYaw = lerp(-10f, 8f, k)
            pose.leftElbowPitch = lerp(-104f, -6f, k)
            pose.weaponPitch = lerp(16f, 0f, k)
            pose.leftThighPitch = lerp(14f, 28f, k); pose.leftKneePitch = lerp(20f, 18f, k); pose.leftAnklePitch -= 28f * k
            pose.rightThighPitch = lerp(-14f, if (deep) -42f else -28f, k)
            pose.rightKneePitch = lerp(18f, if (deep) 52f else 34f, k)
            pose.rightAnklePitch -= 10f * k
            if (hasShield) {
                pose.rightArmPitch = lerp(-42f, 10f, k)
                pose.rightArmRoll = lerp(14f, 44f, k)
                pose.shieldYaw = -24f * k
            } else {
                pose.rightArmPitch = lerp(-54f, -82f, k)
                pose.rightArmYaw = lerp(-34f, -24f, k)
                pose.rightElbowPitch = lerp(-68f, -28f, k)
            }
        } else {
            val k = easeInOut((p - hitEnd) / (1f - hitEnd))
            pose.rootY -= drop * (1f - k)
            pose.pelvisYaw = lerp(24f, 0f, k)
            pose.spineYaw = lerp(34f, -4f, k)
            pose.spinePitch = lerp(lean, 4f, k)
            pose.headYaw = lerp(-44f, -2f, k)
            pose.headPitch = lerp(-lean * 0.7f, -2f, k)
            pose.leftArmPitch = lerp(-92f, -16f, k)
            pose.leftArmRoll = lerp(-8f, -14f, k)
            pose.leftArmYaw = lerp(8f, 6f, k)
            pose.leftElbowPitch = lerp(-6f, -44f, k)
            pose.rightArmPitch = lerp(if (hasShield) 10f else -82f, if (hasShield) -28f else -10f, k)
            pose.rightArmRoll = lerp(if (hasShield) 44f else 18f, if (hasShield) 14f else 18f, k)
            pose.shieldYaw = lerp(if (hasShield) -24f else 0f, 0f, k)
        }
    }

    /** Agile 360-degree spinning riposte (Saber finisher). */
    private fun applySpinRiposte(p: Float, hasShield: Boolean) {
        if (p < 0.24f) {
            val k = easeInOut(p / 0.24f)
            pose.rootY -= 0.08f * k
            pose.spinePitch += 14f * k
            pose.spineYaw -= 34f * k
            pose.leftArmPitch = lerp(-14f, -72f, k)
            pose.leftArmRoll = lerp(-16f, -58f, k)
            pose.leftElbowPitch = lerp(-40f, -22f, k)
        } else if (p < 0.68f) {
            val raw = (p - 0.24f) / 0.44f
            if (p < 0.64f) {
                pose.swingActive = true
                pose.swingProgress = ((p - 0.24f) / 0.40f).coerceIn(0f, 1f)
                pose.swingIsSpin = true
                pose.swingIsHeavy = true
                pose.swingStrength = 0.96f
            }
            val k = easeOutCubic(raw)
            val env = sin(k * PI.toFloat())
            pose.extraSpinYaw = k * 360f
            pose.rootY -= 0.11f * (0.4f + 0.6f * env)
            pose.spinePitch += 16f
            pose.leftArmPitch = -88f
            pose.leftArmRoll = -68f
            pose.leftElbowPitch = -10f
            pose.weaponPitch = 84f * env
            pose.weaponRoll = 90f * env
            if (hasShield) {
                pose.rightArmPitch = -46f
                pose.rightArmRoll = 22f
            } else {
                pose.rightArmRoll = 52f
            }
            pose.rightThighPitch -= 16f * env; pose.rightKneePitch += 28f * env
            pose.leftThighPitch += 14f * env; pose.leftKneePitch += 24f * env
        } else {
            val k = easeInOut((p - 0.68f) / 0.32f)
            pose.rootY -= 0.044f * (1f - k)
            pose.spinePitch = lerp(16f, 4f, k)
            pose.leftArmPitch = lerp(-88f, -14f, k)
            pose.leftArmRoll = lerp(-68f, -16f, k)
            pose.leftElbowPitch = lerp(-10f, -40f, k)
        }
    }

    private fun applyOverheadSlam(
        p: Float,
        windEnd: Float,
        slamEnd: Float,
        coilPitch: Float,
        drop: Float,
        weaponRoll: Float,
        hasShield: Boolean
    ) {
        if (p < windEnd) {
            val k = easeInOut(p / windEnd)
            pose.rootY += 0.04f * k
            pose.spinePitch -= 20f * k
            pose.spineYaw -= 18f * k
            pose.headPitch += 14f * k
            pose.leftArmPitch = lerp(-16f, coilPitch, k)
            pose.leftArmRoll = lerp(-14f, -22f, k)
            pose.leftElbowPitch = lerp(-44f, -38f, k)
            pose.weaponPitch = lerp(0f, 48f, k)
            pose.weaponRoll = 0f
            pose.rightArmPitch = lerp(if (hasShield) -28f else -10f, -96f, k)
            pose.rightElbowPitch = lerp(-52f, -48f, k)
            pose.leftThighPitch += 16f * k; pose.leftKneePitch += 20f * k; pose.leftAnklePitch -= 20f * k
            pose.rightThighPitch -= 16f * k; pose.rightKneePitch += 22f * k; pose.rightAnklePitch -= 6f * k
        } else if (p < slamEnd) {
            val raw = (p - windEnd) / (slamEnd - windEnd)
            pose.swingActive = true
            pose.swingProgress = raw
            pose.swingIsHeavy = true
            pose.swingStrength = 1.0f
            val k = easeOutCubic(raw)
            pose.rootY = lerp(0.04f, -drop, k)
            pose.pelvisPitch += 12f * k
            pose.spinePitch = lerp(-20f, 34f, k)
            pose.spineYaw = lerp(-18f, 20f, k)
            pose.headPitch = lerp(14f, -22f, k)
            pose.leftArmPitch = lerp(coilPitch, -46f, k)
            pose.leftArmRoll = lerp(-22f, -10f, k)
            pose.leftElbowPitch = lerp(-38f, -12f, k)
            pose.weaponPitch = lerp(48f, 80f, k)
            pose.weaponRoll = lerp(0f, weaponRoll, easeOutCubic((raw / 0.25f).coerceIn(0f, 1f)))
            pose.rightArmPitch = lerp(-96f, -32f, k)
            pose.rightThighPitch = lerp(-16f, -38f, k); pose.rightKneePitch = lerp(22f, 52f, k); pose.rightAnklePitch = lerp(-6f, -16f, k)
            pose.leftThighPitch = lerp(16f, 28f, k); pose.leftKneePitch = lerp(20f, 32f, k); pose.leftAnklePitch = lerp(-20f, -38f, k)
        } else {
            val k = easeInOut((p - slamEnd) / (1f - slamEnd))
            pose.rootY = lerp(-drop, 0f, k)
            pose.pelvisPitch = lerp(12f, 0f, k)
            pose.spinePitch = lerp(34f, 4f, k)
            pose.spineYaw = lerp(20f, -4f, k)
            pose.headPitch = lerp(-22f, -2f, k)
            pose.leftArmPitch = lerp(-46f, -16f, k)
            pose.leftArmRoll = lerp(-10f, -14f, k)
            pose.leftElbowPitch = lerp(-12f, -44f, k)
            pose.weaponPitch = lerp(80f, 0f, k)
            pose.weaponRoll = lerp(weaponRoll, 0f, k)
            pose.rightArmPitch = lerp(-32f, -24f, k)
            pose.rightThighPitch = lerp(-38f, -4f, k); pose.rightKneePitch = lerp(52f, 10f, k); pose.rightAnklePitch = lerp(-16f, -6f, k)
            pose.leftThighPitch = lerp(28f, 4f, k); pose.leftKneePitch = lerp(32f, 10f, k); pose.leftAnklePitch = lerp(-38f, -14f, k)
        }
    }

    // =========================================================================
    // Healing Flask Drink Animation (0.75s — RIGHT / shield hand)
    // =========================================================================

    private fun applyFlaskDrink(p: Float, hasShield: Boolean) {
        pose.holdingFlask = true
        val raiseWeight: Float
        var gulpBob = 0f
        var exhale = 0f
        when {
            p < 0.22f -> {
                raiseWeight = easeInOut(p / 0.22f)
            }
            p < 0.68f -> {
                raiseWeight = 1f
                val u = (p - 0.22f) / 0.46f
                // Two deliberate swallowing bobs aligned with FLASK_GULP (0.22s & 0.44s)
                gulpBob = sin(u * 2f * PI.toFloat()).coerceAtLeast(0f)
            }
            else -> {
                val u = (p - 0.68f) / 0.32f
                raiseWeight = 1f - easeInOut(u)
                exhale = sin(u * PI.toFloat())
            }
        }
        val baseRightPitch = if (hasShield) -28f else -10f
        val baseRightElbow = if (hasShield) -62f else -34f
        val baseRightYaw = if (hasShield) -18f else -4f

        pose.rightArmPitch = lerp(baseRightPitch, -106f - gulpBob * 8f, raiseWeight)
        pose.rightElbowPitch = lerp(baseRightElbow, -114f + gulpBob * 10f, raiseWeight)
        pose.rightArmYaw = lerp(baseRightYaw, -38f, raiseWeight)
        pose.rightArmRoll = lerp(14f, 10f, raiseWeight)

        // Relax left weapon arm while drinking
        pose.leftArmPitch = lerp(pose.leftArmPitch, -6f, raiseWeight * 0.85f)
        pose.leftArmRoll = lerp(pose.leftArmRoll, -20f, raiseWeight * 0.85f)
        pose.leftElbowPitch = lerp(pose.leftElbowPitch, -24f, raiseWeight * 0.85f)
        pose.weaponPitch = lerp(pose.weaponPitch, -8f, raiseWeight * 0.85f)

        // Tilt head back to swallow & open chest slightly
        pose.headPitch = lerp(pose.headPitch, -24f - gulpBob * 6f, raiseWeight)
        pose.spinePitch = lerp(pose.spinePitch, -5f - gulpBob * 2f, raiseWeight)
        pose.breathScale += 0.045f * exhale
    }

    // =========================================================================
    // Class Martial Skills (Shield = RIGHT, Weapon = LEFT)
    // =========================================================================

    private fun applyShieldBash(p: Float) {
        // Brief brace -> explosive forward shield slam peaking at p=0.36 (~0.12s) -> grounded recovery
        val k = when {
            p < 0.14f -> -0.18f * easeInOut(p / 0.14f)
            p < 0.36f -> lerp(-0.18f, 1.0f, easeOutCubic((p - 0.14f) / 0.22f))
            else -> 1f - easeInOut((p - 0.36f) / 0.64f)
        }
        val crouch = k.coerceAtLeast(0f)
        pose.rootY -= 0.12f * crouch
        pose.spinePitch += 24f * k
        pose.spineYaw -= 26f * k
        pose.headPitch -= 16f * k
        pose.headYaw += 20f * k
        pose.rightArmPitch = lerp(-28f, -88f, k)
        pose.rightArmYaw = lerp(-18f, -6f, k)
        pose.rightElbowPitch = lerp(-62f, -40f, k)
        pose.shieldPushZ = 0.26f * crouch
        pose.shieldYaw = -16f * k
        pose.shieldRoll = 12f * k
        pose.leftArmPitch += 26f * k
        pose.rightThighPitch -= 32f * k
        pose.rightKneePitch += 42f * crouch
        pose.rightAnklePitch -= 10f * crouch
        pose.leftThighPitch += 22f * k
        pose.leftAnklePitch -= 26f * crouch
    }

    private fun applyWhirlwind(p: Float) {
        val env = sin(p * PI.toFloat())
        if (p in 0.08f..0.88f) {
            pose.swingActive = true
            pose.swingProgress = ((p - 0.08f) / 0.80f).coerceIn(0f, 1f)
            pose.swingIsSpin = true
            pose.swingIsHeavy = true
            pose.swingStrength = 1.0f
        }
        pose.extraSpinYaw = -p * 360f
        pose.rootY -= 0.10f * env
        pose.spinePitch += 14f * env
        pose.leftArmPitch = lerp(-16f, -88f, env)
        pose.leftArmRoll = lerp(-14f, -68f, env)
        pose.leftElbowPitch = lerp(-44f, -12f, env)
        pose.weaponPitch = 82f * env
        pose.weaponRoll = -90f * env
        pose.rightArmRoll = lerp(18f, 52f, env)
        pose.rightThighPitch -= 18f * env
        pose.rightKneePitch += 28f * env
        pose.leftThighPitch += 14f * env
        pose.leftKneePitch += 24f * env
    }

    private fun applyCrossbowShot(p: Float) {
        // Immediate recoil kick matching bolt spawn & twang at p=0.0, then smooth recovery
        val recoilEnv = if (p < 0.34f) 1f else (1f - easeInOut((p - 0.34f) / 0.66f))
        val kick = if (p < 0.24f) sin((p / 0.24f) * PI.toFloat()) else 0f
        pose.rootY -= 0.05f * recoilEnv
        pose.spinePitch += (10f * recoilEnv - 10f * kick)
        pose.spineYaw += 16f * recoilEnv
        pose.headYaw -= 18f * recoilEnv
        pose.rightArmPitch = lerp(-24f, -82f, recoilEnv)
        pose.leftArmPitch = lerp(-16f, -72f + 16f * kick, recoilEnv)
        pose.leftElbowPitch = lerp(-44f, -24f, recoilEnv)
    }

    private fun easeInOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun easeOutCubic(t: Float): Float {
        val x = 1f - t.coerceIn(0f, 1f)
        return 1f - x * x * x
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun normalizeRad(angle: Float): Float {
        var a = angle
        while (a > PI) a -= (2.0 * PI).toFloat()
        while (a < -PI) a += (2.0 * PI).toFloat()
        return a
    }

    companion object {
        // 3 distinct full sword combo variations rotated randomly per combo start:
        //  0 = Classical Guard (balanced mid-torso descending diagonals -> vertical cleave)
        //  1 = Wide Cleaver (deeper hip coil, steeper sweeping diagonals -> angled shoulder cleave)
        //  2 = Crisp Duelist (tighter high-guard cuts -> leaping vertical chop)
        private val SWORD_VARIATIONS = arrayOf(
            // Variation 0: Classical Guard
            SwordComboVariation(
                h1WindEnd = 0.26f, h1HitEnd = 0.50f,
                h1Wind = SwordKeyframe(
                    rootY = -0.02f, pelvisYaw = -16f, spineYaw = -32f, spinePitch = -5f, headYaw = 34f, headPitch = -2f,
                    armPitch = -76f, armRoll = -46f, armYaw = -22f, elbowPitch = -40f, weaponPitch = 96f, weaponRoll = 0f,
                    lThigh = 12f, lKnee = 16f, lAnkle = -18f, rThigh = -12f, rKnee = 16f, rAnkle = -6f,
                    shdPitch = -32f, shdRoll = 16f, shdYaw = -24f, shdElbow = -64f
                ),
                h1Hit = SwordKeyframe(
                    rootY = -0.055f, pelvisYaw = 18f, spineYaw = 36f, spinePitch = 14f, headYaw = -36f, headPitch = -8f,
                    armPitch = -46f, armRoll = 28f, armYaw = 54f, elbowPitch = -14f, weaponPitch = 58f, weaponRoll = 98f,
                    lThigh = 8f, lKnee = 12f, lAnkle = -12f, rThigh = -18f, rKnee = 24f, rAnkle = -8f,
                    shdPitch = -20f, shdRoll = 20f, shdYaw = -10f, shdElbow = -56f
                ),
                h2WindEnd = 0.25f, h2HitEnd = 0.49f,
                h2Wind = SwordKeyframe(
                    rootY = -0.03f, pelvisYaw = 24f, spineYaw = 40f, spinePitch = 8f, headYaw = -40f, headPitch = -6f,
                    armPitch = -82f, armRoll = 42f, armYaw = 58f, elbowPitch = -50f, weaponPitch = 104f, weaponRoll = 0f,
                    lThigh = 6f, lKnee = 14f, lAnkle = -12f, rThigh = -14f, rKnee = 20f, rAnkle = -8f,
                    shdPitch = -24f, shdRoll = 24f, shdYaw = -8f, shdElbow = -58f
                ),
                h2Hit = SwordKeyframe(
                    rootY = -0.06f, pelvisYaw = -20f, spineYaw = -38f, spinePitch = 15f, headYaw = 38f, headPitch = -9f,
                    armPitch = -42f, armRoll = -44f, armYaw = -48f, elbowPitch = -16f, weaponPitch = 54f, weaponRoll = -78f,
                    lThigh = -20f, lKnee = 24f, lAnkle = -6f, rThigh = 10f, rKnee = 14f, rAnkle = -14f,
                    shdPitch = -36f, shdRoll = 14f, shdYaw = -26f, shdElbow = -64f
                ),
                h3WindEnd = 0.36f, h3HitEnd = 0.56f,
                h3Wind = SwordKeyframe(
                    rootY = 0.035f, pelvisYaw = -10f, spineYaw = -16f, spinePitch = -20f, headYaw = 14f, headPitch = 14f,
                    armPitch = -164f, armRoll = -12f, armYaw = 0f, elbowPitch = -32f, weaponPitch = 46f, weaponRoll = 0f,
                    lThigh = 14f, lKnee = 20f, lAnkle = -20f, rThigh = -14f, rKnee = 22f, rAnkle = -6f,
                    shdPitch = -56f, shdRoll = 22f, shdYaw = -12f, shdElbow = -52f
                ),
                h3Hit = SwordKeyframe(
                    rootY = -0.155f, pelvisYaw = 12f, pelvisPitch = 10f, spineYaw = 20f, spinePitch = 32f, headYaw = -18f, headPitch = -20f,
                    armPitch = -42f, armRoll = 6f, armYaw = 12f, elbowPitch = -10f, weaponPitch = 78f, weaponRoll = 26f,
                    lThigh = 26f, lKnee = 30f, lAnkle = -34f, rThigh = -36f, rKnee = 50f, rAnkle = -16f,
                    shdPitch = -18f, shdRoll = 24f, shdYaw = -8f, shdElbow = -48f
                )
            ),
            // Variation 1: Wide Cleaver
            SwordComboVariation(
                h1WindEnd = 0.28f, h1HitEnd = 0.52f,
                h1Wind = SwordKeyframe(
                    rootY = -0.025f, pelvisYaw = -22f, spineYaw = -42f, spinePitch = -6f, headYaw = 42f, headPitch = -2f,
                    armPitch = -84f, armRoll = -62f, armYaw = -30f, elbowPitch = -34f, weaponPitch = 102f, weaponRoll = 0f,
                    lThigh = 16f, lKnee = 20f, lAnkle = -20f, rThigh = -16f, rKnee = 18f, rAnkle = -6f,
                    shdPitch = -36f, shdRoll = 18f, shdYaw = -28f, shdElbow = -66f
                ),
                h1Hit = SwordKeyframe(
                    rootY = -0.07f, pelvisYaw = 24f, spineYaw = 44f, spinePitch = 16f, spineRoll = 6f, headYaw = -44f, headPitch = -10f,
                    armPitch = -40f, armRoll = 34f, armYaw = 62f, elbowPitch = -12f, weaponPitch = 52f, weaponRoll = 100f,
                    lThigh = 12f, lKnee = 14f, lAnkle = -14f, rThigh = -22f, rKnee = 28f, rAnkle = -8f,
                    shdPitch = -16f, shdRoll = 26f, shdYaw = -6f, shdElbow = -50f
                ),
                h2WindEnd = 0.27f, h2HitEnd = 0.51f,
                h2Wind = SwordKeyframe(
                    rootY = -0.035f, pelvisYaw = 26f, spineYaw = 46f, spinePitch = 10f, headYaw = -44f, headPitch = -6f,
                    armPitch = -88f, armRoll = 48f, armYaw = 66f, elbowPitch = -56f, weaponPitch = 108f, weaponRoll = 0f,
                    lThigh = 8f, lKnee = 16f, lAnkle = -14f, rThigh = -16f, rKnee = 22f, rAnkle = -8f,
                    shdPitch = -22f, shdRoll = 28f, shdYaw = -4f, shdElbow = -56f
                ),
                h2Hit = SwordKeyframe(
                    rootY = -0.075f, pelvisYaw = -24f, spineYaw = -44f, spinePitch = 16f, spineRoll = -6f, headYaw = 44f, headPitch = -10f,
                    armPitch = -38f, armRoll = -54f, armYaw = -56f, elbowPitch = -14f, weaponPitch = 50f, weaponRoll = -76f,
                    lThigh = -24f, lKnee = 28f, lAnkle = -6f, rThigh = 14f, rKnee = 16f, rAnkle = -16f,
                    shdPitch = -38f, shdRoll = 12f, shdYaw = -30f, shdElbow = -66f
                ),
                h3WindEnd = 0.38f, h3HitEnd = 0.58f,
                h3Wind = SwordKeyframe(
                    rootY = 0.045f, pelvisYaw = 14f, spineYaw = 22f, spinePitch = -22f, spineRoll = 6f, headYaw = -18f, headPitch = 15f,
                    armPitch = -170f, armRoll = 18f, armYaw = 20f, elbowPitch = -36f, weaponPitch = 44f, weaponRoll = 0f,
                    lThigh = 16f, lKnee = 22f, lAnkle = -22f, rThigh = -16f, rKnee = 24f, rAnkle = -6f,
                    shdPitch = -58f, shdRoll = 24f, shdYaw = -14f, shdElbow = -54f
                ),
                h3Hit = SwordKeyframe(
                    rootY = -0.18f, pelvisYaw = -16f, pelvisPitch = 12f, spineYaw = -24f, spinePitch = 35f, spineRoll = -6f, headYaw = 22f, headPitch = -22f,
                    armPitch = -40f, armRoll = -18f, armYaw = -16f, elbowPitch = -10f, weaponPitch = 82f, weaponRoll = -28f,
                    lThigh = 28f, lKnee = 34f, lAnkle = -36f, rThigh = -40f, rKnee = 54f, rAnkle = -16f,
                    shdPitch = -14f, shdRoll = 28f, shdYaw = -6f, shdElbow = -44f
                )
            ),
            // Variation 2: Crisp Duelist
            SwordComboVariation(
                h1WindEnd = 0.23f, h1HitEnd = 0.46f,
                h1Wind = SwordKeyframe(
                    rootY = -0.015f, pelvisYaw = -12f, spineYaw = -24f, spinePitch = -2f, headYaw = 26f, headPitch = -2f,
                    armPitch = -78f, armRoll = -34f, armYaw = -16f, elbowPitch = -60f, weaponPitch = 94f, weaponRoll = 0f,
                    lThigh = 10f, lKnee = 14f, lAnkle = -14f, rThigh = -10f, rKnee = 14f, rAnkle = -6f,
                    shdPitch = -30f, shdRoll = 14f, shdYaw = -20f, shdElbow = -62f
                ),
                h1Hit = SwordKeyframe(
                    rootY = -0.045f, pelvisYaw = 14f, spineYaw = 28f, spinePitch = 12f, headYaw = -28f, headPitch = -6f,
                    armPitch = -48f, armRoll = 22f, armYaw = 46f, elbowPitch = -12f, weaponPitch = 62f, weaponRoll = 86f,
                    lThigh = 6f, lKnee = 10f, lAnkle = -10f, rThigh = -16f, rKnee = 20f, rAnkle = -6f,
                    shdPitch = -24f, shdRoll = 18f, shdYaw = -14f, shdElbow = -58f
                ),
                h2WindEnd = 0.22f, h2HitEnd = 0.45f,
                h2Wind = SwordKeyframe(
                    rootY = -0.02f, pelvisYaw = 16f, spineYaw = 30f, spinePitch = 6f, headYaw = -30f, headPitch = -4f,
                    armPitch = -76f, armRoll = 36f, armYaw = 48f, elbowPitch = -58f, weaponPitch = 96f, weaponRoll = 0f,
                    lThigh = 6f, lKnee = 12f, lAnkle = -10f, rThigh = -12f, rKnee = 16f, rAnkle = -6f,
                    shdPitch = -26f, shdRoll = 22f, shdYaw = -10f, shdElbow = -60f
                ),
                h2Hit = SwordKeyframe(
                    rootY = -0.05f, pelvisYaw = -16f, spineYaw = -30f, spinePitch = 13f, headYaw = 30f, headPitch = -7f,
                    armPitch = -46f, armRoll = -38f, armYaw = -42f, elbowPitch = -12f, weaponPitch = 58f, weaponRoll = -76f,
                    lThigh = -18f, lKnee = 22f, lAnkle = -6f, rThigh = 8f, rKnee = 12f, rAnkle = -12f,
                    shdPitch = -34f, shdRoll = 14f, shdYaw = -22f, shdElbow = -62f
                ),
                h3WindEnd = 0.34f, h3HitEnd = 0.54f,
                h3Wind = SwordKeyframe(
                    rootY = 0.06f, pelvisYaw = -6f, spineYaw = -10f, spinePitch = -24f, headYaw = 8f, headPitch = 16f,
                    armPitch = -174f, armRoll = -6f, armYaw = 0f, elbowPitch = -22f, weaponPitch = 40f, weaponRoll = 0f,
                    lThigh = 14f, lKnee = 18f, lAnkle = -18f, rThigh = -16f, rKnee = 24f, rAnkle = -4f,
                    shdPitch = -52f, shdRoll = 20f, shdYaw = -10f, shdElbow = -50f
                ),
                h3Hit = SwordKeyframe(
                    rootY = -0.20f, pelvisYaw = 6f, pelvisPitch = 14f, spineYaw = 10f, spinePitch = 36f, headYaw = -10f, headPitch = -24f,
                    armPitch = -38f, armRoll = 4f, armYaw = 6f, elbowPitch = -8f, weaponPitch = 84f, weaponRoll = 14f,
                    lThigh = 30f, lKnee = 34f, lAnkle = -38f, rThigh = -42f, rKnee = 56f, rAnkle = -18f,
                    shdPitch = -18f, shdRoll = 22f, shdYaw = -10f, shdElbow = -46f
                )
            )
        )
    }
}
