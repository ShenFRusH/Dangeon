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
 * Coordinate rules (RH: +Y up, +Z forward, +X right/weapon side, -X left/shield side):
 * - Upward segments (torso, neck, head): +X leans FORWARD (+Z).
 * - Downward segments (thigh, calf, arm, cloak): -X swings FORWARD (+Z), +X swings BACK (-Z).
 * - Knee bend (calf backward toward -Z): +X.
 * - Elbow bend (forearm forward/up toward +Z): -X.
 * - Ankle: +X tilts toes DOWN (plantarflexion), -X lifts toes UP (dorsiflexion).
 * - Yaw (+Y): turns +Z toward +X (so left hip/shoulder advances forward).
 * - Roll (+Z): lifts +X (right) side UP and drops -X (left) side DOWN.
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

    // Legs (L = -X shield side, R = +X weapon side)
    var leftThighPitch = 0f
    var leftThighRoll = -2f
    var leftKneePitch = 8f
    var leftAnklePitch = 0f

    var rightThighPitch = 0f
    var rightThighRoll = 2f
    var rightKneePitch = 8f
    var rightAnklePitch = 0f

    // Arms
    var leftArmPitch = -18f
    var leftArmRoll = -12f
    var leftArmYaw = 0f
    var leftElbowPitch = -48f

    var rightArmPitch = -14f
    var rightArmRoll = 12f
    var rightArmYaw = 0f
    var rightElbowPitch = -42f

    // Weapon wrist adjustment relative to forearm (+X weapon hand)
    var weaponPitch = 0f
    var weaponRoll = 0f
    var weaponYaw = 0f

    // Shield orientation adjustment (-X shield hand)
    var shieldPushZ = 0f
    var shieldYaw = 0f
    var shieldPitch = 0f
    var shieldRoll = 0f

    // Whether the left hand is currently holding the healing flask
    var holdingFlask = false

    // Secondary cloak hinges (positive X swings backward toward -Z)
    var cloakUpperPitch = 10f
    var cloakLowerPitch = 8f
    var cloakRoll = 0f

    // Full-body extra spin (Executioner Whirlwind, Saber spinning riposte)
    var extraSpinYaw = 0f

    fun resetToIdle() {
        rootX = 0f; rootY = 0f; rootZ = 0f
        pelvisYaw = 0f; pelvisRoll = 0f; pelvisPitch = 0f
        spineYaw = 0f; spinePitch = 0f; spineRoll = 0f; breathScale = 1f
        headYaw = 0f; headPitch = 0f

        leftThighPitch = -4f; leftThighRoll = -4f; leftKneePitch = 10f; leftAnklePitch = -6f
        rightThighPitch = 4f; rightThighRoll = 4f; rightKneePitch = 10f; rightAnklePitch = -14f

        leftArmPitch = -22f; leftArmRoll = -14f; leftArmYaw = 10f; leftElbowPitch = -56f
        rightArmPitch = -16f; rightArmRoll = 14f; rightArmYaw = -6f; rightElbowPitch = -44f

        weaponPitch = 0f; weaponRoll = 0f; weaponYaw = 0f
        shieldPushZ = 0f; shieldYaw = 0f; shieldPitch = 0f; shieldRoll = 0f
        holdingFlask = false
        cloakUpperPitch = 10f; cloakLowerPitch = 8f; cloakRoll = 0f
        extraSpinYaw = 0f
    }
}

/**
 * Biomechanically grounded animation generator for the warrior hero.
 * Features contralateral human gait, 5 tailored weapon-specific 3-hit combos,
 * class martial skills, a healing flask drinking animation, dash, and cloak physics.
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

        // 1. Idle Breathing (grounded stance)
        pose.resetToIdle()
        val breath = sin(t * 2.1f)
        val microShift = sin(t * 0.95f)
        pose.breathScale = 1f + breath * 0.022f
        pose.rootY = -0.02f + breath * 0.010f
        pose.rootX = microShift * 0.010f
        pose.pelvisYaw = -8f + microShift * 2.0f
        pose.spineYaw = 6f - microShift * 1.8f
        pose.spinePitch = 4f - breath * 1.5f
        pose.headYaw = 2f
        pose.headPitch = -2f + breath * 1.1f

        when (wpn) {
            WeaponKind.HALBERD -> {
                pose.rightArmPitch = -28f; pose.rightArmRoll = 16f; pose.rightElbowPitch = -58f
                pose.weaponPitch = -22f
            }
            WeaponKind.AXE -> {
                pose.rightArmPitch = -18f; pose.rightArmRoll = 18f; pose.rightElbowPitch = -52f
                pose.weaponPitch = -10f
            }
            WeaponKind.MACE -> {
                pose.rightArmPitch = -22f; pose.rightArmRoll = 15f; pose.rightElbowPitch = -48f
            }
            WeaponKind.SABER -> {
                pose.rightArmPitch = -14f; pose.rightArmRoll = 16f; pose.rightElbowPitch = -40f
                pose.weaponPitch = 8f
            }
            WeaponKind.SWORD -> {
                pose.rightArmPitch = -18f; pose.rightArmRoll = 14f; pose.rightElbowPitch = -46f
            }
        }
        if (hasShield) {
            pose.leftArmPitch = -28f + breath * 1.5f
            pose.leftArmRoll = -14f
            pose.leftArmYaw = 18f
            pose.leftElbowPitch = -62f
        } else {
            pose.leftArmPitch = -10f + breath * 2f
            pose.leftArmRoll = -18f
            pose.leftArmYaw = 4f
            pose.leftElbowPitch = -34f
        }

        // 2. Contralateral Human Walk Cycle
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

            pose.leftThighPitch = lerp(pose.leftThighPitch, lThigh, w)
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
            pose.rightKneePitch = lerp(pose.rightKneePitch, rKnee, w)
            pose.rightAnklePitch = lerp(pose.rightAnklePitch, rAnkle, w)

            val leftFwdPhase = (-c).coerceAtLeast(0f)
            val rightFwdPhase = c.coerceAtLeast(0f)

            if (hasShield) {
                pose.leftArmPitch += (c * 14f - 4f) * w
                pose.leftArmYaw += c * 5f * w
                pose.leftElbowPitch -= (6f + leftFwdPhase * 8f) * w
            } else {
                pose.leftArmPitch += (c * 28f) * w
                pose.leftElbowPitch -= (6f + leftFwdPhase * 18f) * w
                pose.leftArmRoll -= (leftFwdPhase * 4f) * w
            }
            pose.rightArmPitch += (-c * 22f + 4f) * w
            pose.rightElbowPitch -= (4f + rightFwdPhase * 14f) * w
            pose.weaponPitch += (s * 5f) * w
        }

        // 3. Weapon-Specific 3-Hit Melee Combos
        if (h.attackTimer > 0f && h.skillAnimTimer <= 0f) {
            val p = (1f - (h.attackTimer / h.attackDuration.coerceAtLeast(0.05f))).coerceIn(0f, 1f)
            val activeStep = (h.comboStep + 2) % 3
            applyWeaponCombo(wpn, activeStep, p, hasShield)
        }

        // 4. Class Martial Skills
        if (h.skillAnimTimer > 0f) {
            val p = (1f - (h.skillAnimTimer / 0.34f)).coerceIn(0f, 1f)
            when (sim.origin) {
                HeroOrigin.MAN_AT_ARMS -> applyShieldBash(p)
                HeroOrigin.EXECUTIONER -> applyWhirlwind(p)
                HeroOrigin.RANGER -> applyCrossbowShot(p)
            }
        }

        // 5. Healing Flask Drinking (blends smoothly over upper body while legs can still walk)
        if (h.flaskAnimTimer > 0f && h.dashTimer <= 0f) {
            val p = (1f - (h.flaskAnimTimer / h.flaskAnimDuration.coerceAtLeast(0.1f))).coerceIn(0f, 1f)
            applyFlaskDrink(p, hasShield)
        }

        // 6. War Cry Defiant Roar
        val cryElapsed = (sim.tuning.warCryDurationSec - h.cryActiveTimer)
        if (h.cryActiveTimer > 0f && cryElapsed in 0f..0.55f) {
            val env = sin((cryElapsed / 0.55f) * PI.toFloat())
            pose.spinePitch -= 16f * env
            pose.headPitch -= 20f * env
            pose.rightArmPitch -= 88f * env
            pose.rightArmRoll += 26f * env
            pose.rightElbowPitch += 18f * env
            if (!pose.holdingFlask) pose.leftArmRoll -= 24f * env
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
                pose.leftThighPitch += 18f * d
                pose.leftKneePitch += 32f * d
                pose.leftAnklePitch -= 28f * d
                pose.rightThighPitch -= 28f * d
                pose.rightKneePitch += 36f * d
                pose.rightAnklePitch -= 12f * d
                pose.leftArmPitch -= 30f * d
                pose.leftElbowPitch -= 22f * d
                pose.rightArmPitch += 12f * d
                pose.rightElbowPitch -= 16f * d
                pose.shieldPushZ += 0.14f * d
            } else {
                pose.rootY -= 0.14f * d
                pose.pelvisPitch += 14f * d
                pose.spinePitch += 30f * d
                pose.headPitch -= 26f * d
                pose.leftThighPitch -= 42f * d
                pose.leftKneePitch += 56f * d
                pose.leftAnklePitch -= 14f * d
                pose.rightThighPitch += 28f * d
                pose.rightKneePitch += 32f * d
                pose.rightAnklePitch -= 36f * d
                if (hasShield) {
                    pose.leftArmPitch -= 28f * d
                    pose.leftArmRoll -= 8f * d
                    pose.rightArmPitch += 36f * d
                    pose.shieldPushZ += 0.18f * d
                    pose.shieldYaw -= 12f * d
                } else {
                    pose.rightArmPitch += 34f * d
                    pose.rightElbowPitch -= 28f * d
                    pose.leftArmPitch += 18f * d
                }
            }
        }

        // 8. Hit Recoil
        if (recoil > 0.01f) {
            val k = recoil * recoil
            pose.spinePitch -= 16f * k
            pose.headPitch -= 12f * k
            pose.spineRoll += 5f * k
            pose.rightArmPitch += 10f * k
            if (!pose.holdingFlask) pose.leftArmPitch -= 8f * k
        }

        // 9. Secondary Cloak Physics
        val forwardDashFactor = if (h.dashTimer > 0f) {
            val forwardDot = sin(h.yaw) * h.dashDirX + cos(h.yaw) * h.dashDirZ
            if (forwardDot >= -0.2f) 58f else -24f
        } else 0f
        val spinFlare = if (abs(pose.extraSpinYaw) > 10f) 46f else 0f
        val targetCloakUpper = (10f + walkBlend * 24f + forwardDashFactor + spinFlare +
            sin(t * 3.1f) * (2f + walkBlend * 3f)).coerceIn(-22f, 74f)
        val springForce = (targetCloakUpper - cloakUpperAngle) * 34f - cloakUpperVel * 6.5f
        cloakUpperVel += springForce * dt
        cloakUpperAngle = (cloakUpperAngle + cloakUpperVel * dt).coerceIn(-24f, 78f)
        val targetLower = (cloakUpperAngle * 0.42f + 4f + sin(t * 3.8f - 0.8f) * (2f + walkBlend * 4f)).coerceIn(-18f, 45f)
        cloakLowerAngle += (targetLower - cloakLowerAngle) * (9f * dt).coerceAtMost(1f)
        val targetRoll = (-smoothedTurnRate * 4.5f).coerceIn(-24f, 24f)
        cloakRollAngle += (targetRoll - cloakRollAngle) * (8f * dt).coerceAtMost(1f)

        pose.cloakUpperPitch = cloakUpperAngle
        pose.cloakLowerPitch = cloakLowerAngle
        pose.cloakRoll = cloakRollAngle

        return pose
    }

    // =========================================================================
    // 5 Weapon-Specific 3-Hit Combos
    // =========================================================================

    private fun applyWeaponCombo(wpn: WeaponKind, step: Int, p: Float, hasShield: Boolean) {
        when (wpn) {
            WeaponKind.SWORD -> when (step) {
                0 -> applyForehandSlash(p, windEnd = 0.25f, hitEnd = 0.49f, yawSpan = 38f, armPitchHi = -96f, armRoll = 50f, weaponRoll = -22f, drop = 0.045f, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.24f, hitEnd = 0.48f, yawSpan = 44f, armPitchHi = -88f, weaponRoll = 14f, drop = 0.045f, hasShield = hasShield)
                else -> applyThrust(p, windEnd = 0.26f, hitEnd = 0.50f, deep = true, hasShield = hasShield)
            }
            WeaponKind.SABER -> when (step) {
                0 -> applyForehandSlash(p, windEnd = 0.22f, hitEnd = 0.44f, yawSpan = 46f, armPitchHi = -84f, armRoll = 56f, weaponRoll = -12f, drop = 0.04f, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.21f, hitEnd = 0.44f, yawSpan = 52f, armPitchHi = -102f, weaponRoll = 26f, drop = 0.04f, hasShield = hasShield)
                else -> applySpinRiposte(p, hasShield = hasShield)
            }
            WeaponKind.MACE -> when (step) {
                0 -> applyForehandSlash(p, windEnd = 0.32f, hitEnd = 0.56f, yawSpan = 52f, armPitchHi = -82f, armRoll = 66f, weaponRoll = 10f, drop = 0.07f, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.30f, hitEnd = 0.54f, yawSpan = 50f, armPitchHi = -106f, weaponRoll = -24f, drop = 0.065f, hasShield = hasShield)
                else -> applyOverheadSlam(p, windEnd = 0.38f, slamEnd = 0.54f, coilPitch = -162f, drop = 0.17f, hasShield = hasShield)
            }
            WeaponKind.AXE -> when (step) {
                0 -> applyForehandSlash(p, windEnd = 0.33f, hitEnd = 0.58f, yawSpan = 56f, armPitchHi = -112f, armRoll = 62f, weaponRoll = 24f, drop = 0.08f, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.31f, hitEnd = 0.56f, yawSpan = 60f, armPitchHi = -90f, weaponRoll = 6f, drop = 0.08f, hasShield = hasShield)
                else -> applyOverheadSlam(p, windEnd = 0.40f, slamEnd = 0.56f, coilPitch = -170f, drop = 0.19f, hasShield = hasShield)
            }
            WeaponKind.HALBERD -> when (step) {
                0 -> applyThrust(p, windEnd = 0.28f, hitEnd = 0.52f, deep = false, hasShield = hasShield)
                1 -> applyBackhandSlash(p, windEnd = 0.34f, hitEnd = 0.58f, yawSpan = 58f, armPitchHi = -88f, weaponRoll = 6f, drop = 0.07f, hasShield = hasShield)
                else -> applyOverheadSlam(p, windEnd = 0.40f, slamEnd = 0.56f, coilPitch = -166f, drop = 0.18f, hasShield = hasShield)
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
            pose.pelvisYaw += yawSpan * 0.45f * k
            pose.spineYaw += yawSpan * 0.85f * k
            pose.spinePitch -= 6f * k
            pose.headYaw -= yawSpan * 0.95f * k
            pose.rightArmPitch = lerp(-18f, -54f, k)
            pose.rightArmRoll = lerp(14f, armRoll + 14f, k)
            pose.rightElbowPitch = lerp(-44f, -36f, k)
            pose.weaponRoll = lerp(0f, weaponRoll * 0.5f, k)
            pose.rightThighPitch += 14f * k; pose.rightKneePitch += 18f * k; pose.rightAnklePitch -= 18f * k
            pose.leftThighPitch -= 12f * k; pose.leftKneePitch += 16f * k; pose.leftAnklePitch -= 4f * k
            if (hasShield) pose.leftArmYaw += 18f * k else pose.leftArmPitch -= 18f * k
        } else if (p < hitEnd) {
            val k = easeOutCubic((p - windEnd) / (hitEnd - windEnd))
            pose.rootY -= drop * k
            pose.pelvisYaw = lerp(yawSpan * 0.45f, -yawSpan * 0.55f, k)
            pose.spineYaw = lerp(yawSpan * 0.85f, -yawSpan * 1.05f, k)
            pose.spinePitch = lerp(-6f, 16f, k)
            pose.headYaw = lerp(-yawSpan * 0.95f, yawSpan * 1.05f, k)
            pose.rightArmPitch = lerp(-54f, armPitchHi, k)
            pose.rightArmRoll = lerp(armRoll + 14f, armRoll - 6f, k)
            pose.rightArmYaw = lerp(0f, -58f, k)
            pose.rightElbowPitch = lerp(-36f, -14f, k)
            pose.weaponPitch = lerp(0f, 86f, k)
            pose.weaponRoll = lerp(weaponRoll * 0.5f, weaponRoll, k)
            pose.leftThighPitch -= 18f * k; pose.leftKneePitch += 24f * k; pose.leftAnklePitch -= 6f * k
            pose.rightThighPitch += 10f * k; pose.rightAnklePitch -= 12f * k
            if (!hasShield) pose.leftArmPitch += 22f * k
        } else {
            val k = easeInOut((p - hitEnd) / (1f - hitEnd))
            pose.rootY -= drop * (1f - k)
            pose.pelvisYaw = lerp(-yawSpan * 0.55f, 0f, k)
            pose.spineYaw = lerp(-yawSpan * 1.05f, 4f, k)
            pose.spinePitch = lerp(16f, 4f, k)
            pose.headYaw = lerp(yawSpan * 1.05f, 2f, k)
            pose.rightArmPitch = lerp(armPitchHi, -16f, k)
            pose.rightArmRoll = lerp(armRoll - 6f, 14f, k)
            pose.rightArmYaw = lerp(-58f, -6f, k)
            pose.rightElbowPitch = lerp(-14f, -44f, k)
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
            pose.pelvisYaw -= yawSpan * 0.45f * k
            pose.spineYaw -= yawSpan * 0.85f * k
            pose.spinePitch += 12f * k
            pose.headYaw += yawSpan * 0.95f * k
            pose.rightArmPitch = lerp(-16f, -72f, k)
            pose.rightArmYaw = lerp(0f, -64f, k)
            pose.rightArmRoll = lerp(14f, 22f, k)
            pose.rightElbowPitch = lerp(-44f, -52f, k)
            pose.leftThighPitch -= 10f * k
        } else if (p < hitEnd) {
            val k = easeOutCubic((p - windEnd) / (hitEnd - windEnd))
            pose.rootY -= drop * k
            pose.pelvisYaw = lerp(-yawSpan * 0.45f, yawSpan * 0.58f, k)
            pose.spineYaw = lerp(-yawSpan * 0.85f, yawSpan * 1.08f, k)
            pose.spinePitch = lerp(12f, 6f, k)
            pose.headYaw = lerp(yawSpan * 0.95f, -yawSpan * 1.08f, k)
            pose.rightArmPitch = lerp(-72f, armPitchHi, k)
            pose.rightArmYaw = lerp(-64f, 40f, k)
            pose.rightArmRoll = lerp(22f, 60f, k)
            pose.rightElbowPitch = lerp(-52f, -14f, k)
            pose.weaponPitch = lerp(0f, 90f, k)
            pose.weaponRoll = lerp(0f, weaponRoll, k)
            pose.rightThighPitch -= 20f * k; pose.rightKneePitch += 24f * k; pose.rightAnklePitch -= 4f * k
            if (!hasShield) pose.leftArmPitch -= 18f * k
        } else {
            val k = easeInOut((p - hitEnd) / (1f - hitEnd))
            pose.rootY -= drop * (1f - k)
            pose.pelvisYaw = lerp(yawSpan * 0.58f, 0f, k)
            pose.spineYaw = lerp(yawSpan * 1.08f, 4f, k)
            pose.spinePitch = lerp(6f, 4f, k)
            pose.headYaw = lerp(-yawSpan * 1.08f, 2f, k)
            pose.rightArmPitch = lerp(armPitchHi, -16f, k)
            pose.rightArmYaw = lerp(40f, -6f, k)
            pose.rightArmRoll = lerp(60f, 14f, k)
            pose.rightElbowPitch = lerp(-14f, -44f, k)
            pose.weaponPitch = lerp(90f, 0f, k)
            pose.weaponRoll = lerp(weaponRoll, 0f, k)
        }
    }

    /** Crisp fencing lunge-thrust (Sword finisher) or long spear poke (Halberd opener). */
    private fun applyThrust(p: Float, windEnd: Float, hitEnd: Float, deep: Boolean, hasShield: Boolean) {
        val drop = if (deep) 0.13f else 0.06f
        val lean = if (deep) 24f else 14f
        if (p < windEnd) {
            val k = easeInOut(p / windEnd)
            pose.pelvisYaw += 16f * k
            pose.spineYaw += 26f * k
            pose.spinePitch -= 4f * k
            pose.headYaw -= 30f * k
            pose.rightArmPitch = lerp(-16f, 18f, k) // draw elbow back behind ribcage
            pose.rightArmRoll = lerp(14f, 20f, k)
            pose.rightArmYaw = lerp(0f, 10f, k)
            pose.rightElbowPitch = lerp(-44f, -104f, k)
            pose.weaponPitch = lerp(0f, 16f, k)
            pose.rightThighPitch += 14f * k; pose.rightKneePitch += 20f * k
            pose.leftThighPitch -= 14f * k; pose.leftKneePitch += 18f * k
            if (hasShield) {
                pose.leftArmPitch = lerp(-28f, -42f, k)
                pose.leftArmYaw += 16f * k
            } else {
                // Brace halberd haft forward-center with left hand
                pose.leftArmPitch = lerp(-10f, -54f, k)
                pose.leftArmYaw = lerp(4f, 34f, k)
                pose.leftElbowPitch = lerp(-34f, -68f, k)
            }
        } else if (p < hitEnd) {
            val k = easeOutCubic((p - windEnd) / (hitEnd - windEnd))
            pose.rootY -= drop * k
            pose.pelvisYaw = lerp(16f, -24f, k)
            pose.spineYaw = lerp(26f, -34f, k)
            pose.spinePitch = lerp(-4f, lean, k)
            pose.headYaw = lerp(-30f, 44f, k)
            pose.headPitch = lerp(0f, -lean * 0.7f, k)
            pose.rightArmPitch = lerp(18f, -92f, k)
            pose.rightArmRoll = lerp(20f, 8f, k)
            pose.rightArmYaw = lerp(10f, -8f, k)
            pose.rightElbowPitch = lerp(-104f, -6f, k)
            pose.weaponPitch = lerp(16f, 0f, k) // blade spears straight along +Z
            pose.rightThighPitch = lerp(14f, 28f, k); pose.rightKneePitch = lerp(20f, 18f, k); pose.rightAnklePitch -= 28f * k
            pose.leftThighPitch = lerp(-14f, if (deep) -42f else -28f, k)
            pose.leftKneePitch = lerp(18f, if (deep) 52f else 34f, k)
            pose.leftAnklePitch -= 10f * k
            if (hasShield) {
                pose.leftArmPitch = lerp(-42f, 10f, k) // swing shield wide-back for reach & balance
                pose.leftArmRoll = lerp(-14f, -44f, k)
                pose.shieldYaw = 24f * k
            } else {
                pose.leftArmPitch = lerp(-54f, -82f, k)
                pose.leftArmYaw = lerp(34f, 24f, k)
                pose.leftElbowPitch = lerp(-68f, -28f, k)
            }
        } else {
            val k = easeInOut((p - hitEnd) / (1f - hitEnd))
            pose.rootY -= drop * (1f - k)
            pose.pelvisYaw = lerp(-24f, 0f, k)
            pose.spineYaw = lerp(-34f, 4f, k)
            pose.spinePitch = lerp(lean, 4f, k)
            pose.headYaw = lerp(44f, 2f, k)
            pose.headPitch = lerp(-lean * 0.7f, -2f, k)
            pose.rightArmPitch = lerp(-92f, -16f, k)
            pose.rightArmRoll = lerp(8f, 14f, k)
            pose.rightArmYaw = lerp(-8f, -6f, k)
            pose.rightElbowPitch = lerp(-6f, -44f, k)
            pose.leftArmPitch = lerp(if (hasShield) 10f else -82f, if (hasShield) -28f else -10f, k)
            pose.leftArmRoll = lerp(if (hasShield) -44f else -18f, if (hasShield) -14f else -18f, k)
            pose.shieldYaw = lerp(if (hasShield) 24f else 0f, 0f, k)
        }
    }

    /** Agile 360-degree spinning riposte (Saber finisher). */
    private fun applySpinRiposte(p: Float, hasShield: Boolean) {
        if (p < 0.24f) {
            val k = easeInOut(p / 0.24f)
            pose.rootY -= 0.08f * k
            pose.spinePitch += 14f * k
            pose.spineYaw += 34f * k
            pose.rightArmPitch = lerp(-14f, -72f, k)
            pose.rightArmRoll = lerp(16f, 58f, k)
            pose.rightElbowPitch = lerp(-40f, -22f, k)
        } else if (p < 0.68f) {
            val k = easeOutCubic((p - 0.24f) / 0.44f)
            val env = sin(k * PI.toFloat())
            pose.extraSpinYaw = -k * 360f
            pose.rootY -= 0.11f * (0.4f + 0.6f * env)
            pose.spinePitch += 16f
            pose.rightArmPitch = -88f
            pose.rightArmRoll = 68f
            pose.rightElbowPitch = -10f
            pose.weaponPitch = 84f * env
            if (hasShield) {
                pose.leftArmPitch = -46f
                pose.leftArmRoll = -22f
            } else {
                pose.leftArmRoll = -52f
            }
            pose.leftThighPitch -= 16f * env; pose.leftKneePitch += 28f * env
            pose.rightThighPitch += 14f * env; pose.rightKneePitch += 24f * env
        } else {
            val k = easeInOut((p - 0.68f) / 0.32f)
            pose.rootY -= 0.044f * (1f - k)
            pose.spinePitch = lerp(16f, 4f, k)
            pose.rightArmPitch = lerp(-88f, -14f, k)
            pose.rightArmRoll = lerp(68f, 16f, k)
            pose.rightElbowPitch = lerp(-10f, -40f, k)
        }
    }

    private fun applyOverheadSlam(
        p: Float,
        windEnd: Float,
        slamEnd: Float,
        coilPitch: Float,
        drop: Float,
        hasShield: Boolean
    ) {
        if (p < windEnd) {
            val k = easeInOut(p / windEnd)
            pose.rootY += 0.04f * k
            pose.spinePitch -= 20f * k
            pose.spineYaw += 18f * k
            pose.headPitch += 14f * k
            pose.rightArmPitch = lerp(-16f, coilPitch, k)
            pose.rightArmRoll = lerp(14f, 22f, k)
            pose.rightElbowPitch = lerp(-44f, -38f, k)
            pose.weaponPitch = lerp(0f, 48f, k)
            pose.leftArmPitch = lerp(if (hasShield) -28f else -10f, -96f, k)
            pose.leftElbowPitch = lerp(-52f, -48f, k)
            pose.rightThighPitch += 16f * k; pose.rightKneePitch += 20f * k; pose.rightAnklePitch -= 20f * k
            pose.leftThighPitch -= 16f * k; pose.leftKneePitch += 22f * k; pose.leftAnklePitch -= 6f * k
        } else if (p < slamEnd) {
            val k = easeOutCubic((p - windEnd) / (slamEnd - windEnd))
            pose.rootY = lerp(0.04f, -drop, k)
            pose.pelvisPitch += 12f * k
            pose.spinePitch = lerp(-20f, 34f, k)
            pose.spineYaw = lerp(18f, -20f, k)
            pose.headPitch = lerp(14f, -22f, k)
            pose.rightArmPitch = lerp(coilPitch, -46f, k)
            pose.rightArmRoll = lerp(22f, 10f, k)
            pose.rightElbowPitch = lerp(-38f, -12f, k)
            pose.weaponPitch = lerp(48f, 80f, k)
            pose.leftArmPitch = lerp(-96f, -32f, k)
            pose.leftThighPitch = lerp(-16f, -38f, k); pose.leftKneePitch = lerp(22f, 52f, k); pose.leftAnklePitch = lerp(-6f, -16f, k)
            pose.rightThighPitch = lerp(16f, 28f, k); pose.rightKneePitch = lerp(20f, 32f, k); pose.rightAnklePitch = lerp(-20f, -38f, k)
        } else {
            val k = easeInOut((p - slamEnd) / (1f - slamEnd))
            pose.rootY = lerp(-drop, 0f, k)
            pose.pelvisPitch = lerp(12f, 0f, k)
            pose.spinePitch = lerp(34f, 4f, k)
            pose.spineYaw = lerp(-20f, 4f, k)
            pose.headPitch = lerp(-22f, -2f, k)
            pose.rightArmPitch = lerp(-46f, -16f, k)
            pose.rightArmRoll = lerp(10f, 14f, k)
            pose.rightElbowPitch = lerp(-12f, -44f, k)
            pose.weaponPitch = lerp(80f, 0f, k)
            pose.leftArmPitch = lerp(-32f, -24f, k)
            pose.leftThighPitch = lerp(-38f, -4f, k); pose.leftKneePitch = lerp(52f, 10f, k); pose.leftAnklePitch = lerp(-16f, -6f, k)
            pose.rightThighPitch = lerp(28f, 4f, k); pose.rightKneePitch = lerp(32f, 10f, k); pose.rightAnklePitch = lerp(-38f, -14f, k)
        }
    }

    // =========================================================================
    // Healing Flask Drink Animation (0.75s)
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
                // Two deliberate swallowing bobs aligned with FLASK_GULP (~0.22s & ~0.44s)
                gulpBob = sin(u * 2f * PI.toFloat()).coerceAtLeast(0f)
            }
            else -> {
                val u = (p - 0.68f) / 0.32f
                raiseWeight = 1f - easeInOut(u)
                exhale = sin(u * PI.toFloat())
            }
        }
        val baseLeftPitch = if (hasShield) -28f else -10f
        val baseLeftElbow = if (hasShield) -62f else -34f
        val baseLeftYaw = if (hasShield) 18f else 4f

        pose.leftArmPitch = lerp(baseLeftPitch, -106f - gulpBob * 8f, raiseWeight)
        pose.leftElbowPitch = lerp(baseLeftElbow, -114f + gulpBob * 10f, raiseWeight)
        pose.leftArmYaw = lerp(baseLeftYaw, 38f, raiseWeight)
        pose.leftArmRoll = lerp(-14f, -10f, raiseWeight)

        // Relax right weapon arm while drinking
        pose.rightArmPitch = lerp(pose.rightArmPitch, -6f, raiseWeight * 0.85f)
        pose.rightArmRoll = lerp(pose.rightArmRoll, 20f, raiseWeight * 0.85f)
        pose.rightElbowPitch = lerp(pose.rightElbowPitch, -24f, raiseWeight * 0.85f)
        pose.weaponPitch = lerp(pose.weaponPitch, -8f, raiseWeight * 0.85f)

        // Tilt head back to swallow & open chest slightly
        pose.headPitch = lerp(pose.headPitch, -24f - gulpBob * 6f, raiseWeight)
        pose.spinePitch = lerp(pose.spinePitch, -5f - gulpBob * 2f, raiseWeight)
        pose.breathScale += 0.045f * exhale
    }

    // =========================================================================
    // Class Martial Skills
    // =========================================================================

    private fun applyShieldBash(p: Float) {
        val k = sin(p * PI.toFloat())
        pose.rootY -= 0.12f * k
        pose.spinePitch += 24f * k
        pose.spineYaw += 26f * k
        pose.headPitch -= 16f * k
        pose.headYaw -= 20f * k
        pose.leftArmPitch = lerp(-28f, -88f, k)
        pose.leftArmYaw = lerp(18f, 6f, k)
        pose.leftElbowPitch = lerp(-62f, -40f, k)
        pose.shieldPushZ = 0.24f * k
        pose.shieldYaw = -16f * k
        pose.shieldRoll = 12f * k
        pose.rightArmPitch += 26f * k
        pose.leftThighPitch -= 32f * k
        pose.leftKneePitch += 42f * k
        pose.leftAnklePitch -= 10f * k
        pose.rightThighPitch += 22f * k
        pose.rightAnklePitch -= 26f * k
    }

    private fun applyWhirlwind(p: Float) {
        val env = sin(p * PI.toFloat())
        pose.extraSpinYaw = p * 360f
        pose.rootY -= 0.10f * env
        pose.spinePitch += 14f * env
        pose.rightArmPitch = lerp(-16f, -88f, env)
        pose.rightArmRoll = lerp(14f, 68f, env)
        pose.rightElbowPitch = lerp(-44f, -12f, env)
        pose.weaponPitch = 82f * env
        pose.leftArmRoll = lerp(-18f, -52f, env)
        pose.leftThighPitch -= 18f * env
        pose.leftKneePitch += 28f * env
        pose.rightThighPitch += 14f * env
        pose.rightKneePitch += 24f * env
    }

    private fun applyCrossbowShot(p: Float) {
        val recoilEnv = if (p < 0.35f) 1f else (1f - (p - 0.35f) / 0.65f)
        val kick = if (p in 0.25f..0.48f) sin(((p - 0.25f) / 0.23f) * PI.toFloat()) else 0f
        pose.rootY -= 0.05f * recoilEnv
        pose.spinePitch += (10f * recoilEnv - 10f * kick)
        pose.spineYaw -= 16f * recoilEnv
        pose.headYaw += 18f * recoilEnv
        pose.leftArmPitch = lerp(-24f, -82f, recoilEnv)
        pose.rightArmPitch = lerp(-16f, -72f + 16f * kick, recoilEnv)
        pose.rightElbowPitch = lerp(-44f, -24f, recoilEnv)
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
}
