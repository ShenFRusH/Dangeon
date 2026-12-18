package com.example.gl

import com.example.game.DungeonSimulation
import com.example.model.HeroOrigin
import com.example.model.WeaponKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Joint angles (degrees) and root offsets for the articulated heavy-warrior rig.
 * Coordinate rules (RH: +Y up, +Z forward, +X weapon side, -X shield side):
 * - Upward segments (torso, neck, head): +X leans FORWARD (+Z).
 * - Downward segments (thigh, calf, arm, cloak): -X swings FORWARD (+Z), +X swings BACK (-Z).
 * - Knee bend (calf backward): +X. Elbow bend (forearm forward/up): -X.
 * - Yaw (+Y): turns +Z toward +X (weapon side).
 * - Roll (+Z): lifts weapon arm (+X) outward; -Z lifts shield arm (-X) outward.
 */
class HeroPose {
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

    // Secondary cloak hinges (positive X swings backward toward -Z)
    var cloakUpperPitch = 10f
    var cloakLowerPitch = 8f
    var cloakRoll = 0f

    // Full-body extra spin (used by Executioner Whirlwind)
    var extraSpinYaw = 0f

    fun resetToIdle() {
        rootY = 0f; rootZ = 0f
        pelvisYaw = 0f; pelvisRoll = 0f; pelvisPitch = 0f
        spineYaw = 0f; spinePitch = 0f; spineRoll = 0f; breathScale = 1f
        headYaw = 0f; headPitch = 0f

        leftThighPitch = -4f; leftThighRoll = -4f; leftKneePitch = 10f; leftAnklePitch = -6f
        rightThighPitch = 4f; rightThighRoll = 4f; rightKneePitch = 10f; rightAnklePitch = -14f

        leftArmPitch = -22f; leftArmRoll = -14f; leftArmYaw = 10f; leftElbowPitch = -56f
        rightArmPitch = -16f; rightArmRoll = 14f; rightArmYaw = -6f; rightElbowPitch = -44f

        weaponPitch = 0f; weaponRoll = 0f; weaponYaw = 0f
        shieldPushZ = 0f; shieldYaw = 0f
        cloakUpperPitch = 10f; cloakLowerPitch = 8f; cloakRoll = 0f
        extraSpinYaw = 0f
    }
}

/**
 * Generates weighty, grounded animations tailored to a tall, heavy, broad-shouldered
 * warrior in plate armor carrying steel weapons.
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

        // Trigger crisp hit recoil on upward spike of hitFlash
        if (h.hitFlash > lastHitFlash + 0.25f) {
            recoil = 1f
        }
        lastHitFlash = h.hitFlash
        recoil = (recoil - dt * 4.5f).coerceAtLeast(0f)

        // Smooth blends
        val speedNorm = (h.currentSpeed / sim.stats.moveSpeed.coerceAtLeast(0.5f)).coerceIn(0f, 1.3f)
        val targetWalk = if (h.dashTimer <= 0f && h.currentSpeed > 0.2f) speedNorm.coerceAtMost(1f) else 0f
        walkBlend += (targetWalk - walkBlend) * (10f * dt).coerceAtMost(1f)

        val targetDash = if (h.dashTimer > 0f) 1f else 0f
        dashBlend += (targetDash - dashBlend) * (18f * dt).coerceAtMost(1f)

        // 1. Base Heavy Warrior Idle Breathing (wide grounded stance, knees softly bent)
        pose.resetToIdle()
        val breath = sin(t * 2.1f) // slow deep breath (~0.33 Hz)
        val microShift = sin(t * 0.95f)
        pose.breathScale = 1f + breath * 0.024f
        pose.rootY = -0.02f + breath * 0.012f
        pose.pelvisYaw = -8f + microShift * 2.2f
        pose.spineYaw = 6f - microShift * 1.8f
        pose.spinePitch = 4f - breath * 1.6f
        pose.headYaw = 2f
        pose.headPitch = -2f + breath * 1.2f

        // Per-weapon natural ready carry angle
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
                pose.rightArmPitch = -12f; pose.rightArmRoll = 16f; pose.rightElbowPitch = -38f
                pose.weaponPitch = 8f
            }
            WeaponKind.SWORD -> {
                pose.rightArmPitch = -16f; pose.rightArmRoll = 14f; pose.rightElbowPitch = -44f
            }
        }
        if (hasShield) {
            pose.leftArmPitch = -28f + breath * 1.5f
            pose.leftArmRoll = -14f
            pose.leftArmYaw = 18f
            pose.leftElbowPitch = -62f
        } else {
            // Heavy open balance arm when carrying no shield (Executioner)
            pose.leftArmPitch = -10f + breath * 2f
            pose.leftArmRoll = -18f
            pose.leftArmYaw = 4f
            pose.leftElbowPitch = -34f
        }

        // 2. Weighted Armored Walk Cycle (layered over idle via walkBlend)
        if (walkBlend > 0.01f) {
            val w = walkBlend
            val c = sin(h.walkCycle)
            val s = cos(h.walkCycle)
            val dbl = abs(c) // double-frequency grounded step drop

            // Heavy vertical dip at each heel strike
            pose.rootY += (0.045f * dbl - 0.042f) * w
            pose.pelvisRoll += c * 4.5f * w
            pose.pelvisYaw += c * 9.5f * w
            pose.spineYaw -= c * 11.5f * w
            pose.spineRoll -= c * 3.0f * w
            pose.spinePitch += (8.5f + dbl * 2.5f) * w
            pose.headPitch -= 6.5f * w
            pose.headYaw += c * 2.5f * w

            // Left leg (opposite phase of right)
            val lSwing = c
            val lLift = ((-s).coerceAtLeast(0f))
            pose.leftThighPitch += (-lSwing * 32f - lLift * 8f) * w
            pose.leftKneePitch += (8f + lLift * 36f + lSwing.coerceAtLeast(0f) * 10f) * w
            pose.leftAnklePitch += (lSwing * 14f - lLift * 12f) * w

            // Right leg
            val rSwing = -c
            val rLift = (s.coerceAtLeast(0f))
            pose.rightThighPitch += (-rSwing * 32f - rLift * 8f) * w
            pose.rightKneePitch += (8f + rLift * 36f + rSwing.coerceAtLeast(0f) * 10f) * w
            pose.rightAnklePitch += (rSwing * 14f - rLift * 12f) * w

            // Arms counterbalance with armored weight lag
            val armSwing = c * 22f * w
            if (hasShield) {
                pose.leftArmPitch += (-8f - armSwing * 0.45f) * w
                pose.leftElbowPitch -= 8f * w
            } else {
                pose.leftArmPitch += (-armSwing * 0.95f) * w
                pose.leftElbowPitch -= (lLift * 10f) * w
            }
            pose.rightArmPitch += (armSwing * 0.85f + 6f * w)
            pose.rightElbowPitch -= (rLift * 8f + 6f) * w
        }

        // 3. Heavy 3-Hit Melee Combo (activeStep recovers the step that just started)
        if (h.attackTimer > 0f && h.skillAnimTimer <= 0f) {
            val p = (1f - (h.attackTimer / h.attackDuration.coerceAtLeast(0.05f))).coerceIn(0f, 1f)
            val activeStep = (h.comboStep + 2) % 3
            val heavyWeaponFactor = when (wpn) {
                WeaponKind.HALBERD -> 1.18f
                WeaponKind.AXE -> 1.14f
                WeaponKind.MACE -> 1.08f
                WeaponKind.SWORD -> 1.0f
                WeaponKind.SABER -> 0.88f
            }
            applyComboAnimation(activeStep, p, heavyWeaponFactor, hasShield)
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

        // 5. War Cry Defiant Roar (first 0.55s of active timer)
        val cryElapsed = (sim.tuning.warCryDurationSec - h.cryActiveTimer)
        if (h.cryActiveTimer > 0f && cryElapsed in 0f..0.55f) {
            val env = sin((cryElapsed / 0.55f) * PI.toFloat())
            pose.spinePitch -= 16f * env
            pose.headPitch -= 20f * env
            pose.rightArmPitch -= 88f * env
            pose.rightArmRoll += 26f * env
            pose.rightElbowPitch += 18f * env
            pose.leftArmRoll -= 24f * env
            pose.breathScale += 0.06f * env
        }

        // 6. Directional Dash (forward shoulder charge OR standing backward evade step)
        if (dashBlend > 0.01f) {
            val d = dashBlend
            val forwardDot = sin(h.yaw) * h.dashDirX + cos(h.yaw) * h.dashDirZ
            val isBackDash = forwardDot < -0.2f
            if (isBackDash) {
                // Standing back-dash: athletic defensive hop backward keeping guard raised
                pose.rootY -= 0.06f * d
                pose.spinePitch += 12f * d
                pose.headPitch -= 10f * d
                pose.leftThighPitch += 18f * d
                pose.leftKneePitch += 32f * d
                pose.rightThighPitch -= 28f * d
                pose.rightKneePitch += 36f * d
                pose.leftArmPitch -= 32f * d
                pose.leftElbowPitch -= 22f * d
                pose.rightArmPitch -= 14f * d
                pose.rightElbowPitch -= 16f * d
                pose.shieldPushZ += 0.14f * d
            } else {
                // Walking forward dash: low aggressive armored shoulder-charge
                pose.rootY -= 0.14f * d
                pose.pelvisPitch += 14f * d
                pose.spinePitch += 30f * d
                pose.headPitch -= 26f * d
                pose.leftThighPitch -= 42f * d
                pose.leftKneePitch += 56f * d
                pose.rightThighPitch += 28f * d
                pose.rightKneePitch += 32f * d
                pose.rightArmPitch += 36f * d
                pose.rightElbowPitch -= 28f * d
                pose.leftArmPitch -= 24f * d
                pose.leftArmRoll -= 8f * d
                pose.shieldPushZ += 0.18f * d
            }
        }

        // 7. Hit Recoil
        if (recoil > 0.01f) {
            val k = recoil * recoil
            pose.spinePitch -= 18f * k
            pose.headPitch -= 14f * k
            pose.spineRoll += 6f * k
            pose.rightArmPitch += 12f * k
            pose.leftArmPitch -= 10f * k
        }

        // 8. Secondary Cloak Physics (damped spring reacting to speed, dash & turn spin)
        val forwardDashFactor = if (h.dashTimer > 0f) {
            val forwardDot = sin(h.yaw) * h.dashDirX + cos(h.yaw) * h.dashDirZ
            if (forwardDot >= -0.2f) 58f else -24f
        } else 0f
        val spinFlare = if (h.skillAnimTimer > 0f && sim.origin == HeroOrigin.EXECUTIONER) 46f else 0f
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

    private fun applyComboAnimation(step: Int, p: Float, heavy: Float, hasShield: Boolean) {
        when (step) {
            0 -> {
                // Step 1: Heavy Right-to-Left horizontal cleave (0..30 windup, 30..54 slash, 54..100 follow)
                if (p < 0.30f) {
                    val k = easeInOut(p / 0.30f)
                    pose.pelvisYaw += 18f * k
                    pose.spineYaw += 34f * k * heavy.coerceAtMost(1.15f)
                    pose.spinePitch -= 6f * k
                    pose.headYaw -= 44f * k
                    pose.rightArmPitch = lerp(-16f, -52f, k)
                    pose.rightArmRoll = lerp(14f, 62f, k)
                    pose.rightElbowPitch = lerp(-44f, -34f, k)
                    pose.rightThighPitch += 14f * k
                    pose.rightKneePitch += 18f * k
                    pose.leftThighPitch -= 12f * k
                    if (hasShield) pose.leftArmYaw += 18f * k
                } else if (p < 0.54f) {
                    val k = easeOutCubic((p - 0.30f) / 0.24f)
                    pose.rootY -= 0.06f * k
                    pose.pelvisYaw = lerp(18f, -24f, k)
                    pose.spineYaw = lerp(34f, -46f, k)
                    pose.spinePitch = lerp(-6f, 16f, k)
                    pose.headYaw = lerp(-44f, 52f, k)
                    pose.rightArmPitch = lerp(-52f, -86f, k)
                    pose.rightArmRoll = lerp(62f, 44f, k)
                    pose.rightArmYaw = lerp(0f, -56f, k)
                    pose.rightElbowPitch = lerp(-34f, -14f, k)
                    pose.weaponPitch = lerp(0f, 88f, k)
                    pose.leftThighPitch -= 18f * k
                    pose.leftKneePitch += 24f * k
                    pose.rightThighPitch += 10f * k
                } else {
                    val k = easeInOut((p - 0.54f) / 0.46f)
                    pose.rootY -= 0.06f * (1f - k)
                    pose.pelvisYaw = lerp(-24f, 0f, k)
                    pose.spineYaw = lerp(-46f, 4f, k)
                    pose.spinePitch = lerp(16f, 4f, k)
                    pose.headYaw = lerp(52f, 2f, k)
                    pose.rightArmPitch = lerp(-86f, -16f, k)
                    pose.rightArmRoll = lerp(44f, 14f, k)
                    pose.rightArmYaw = lerp(-56f, -6f, k)
                    pose.rightElbowPitch = lerp(-14f, -44f, k)
                    pose.weaponPitch = lerp(88f, 0f, k)
                }
            }
            1 -> {
                // Step 2: Cross-body Backhand slash (Left -> Right)
                if (p < 0.28f) {
                    val k = easeInOut(p / 0.28f)
                    pose.pelvisYaw -= 20f * k
                    pose.spineYaw -= 40f * k
                    pose.spinePitch += 12f * k
                    pose.headYaw += 46f * k
                    pose.rightArmPitch = lerp(-16f, -72f, k)
                    pose.rightArmYaw = lerp(0f, -64f, k)
                    pose.rightArmRoll = lerp(14f, 22f, k)
                    pose.rightElbowPitch = lerp(-44f, -52f, k)
                    pose.leftThighPitch -= 10f * k
                } else if (p < 0.52f) {
                    val k = easeOutCubic((p - 0.28f) / 0.24f)
                    pose.rootY -= 0.05f * k
                    pose.pelvisYaw = lerp(-20f, 26f, k)
                    pose.spineYaw = lerp(-40f, 48f, k)
                    pose.spinePitch = lerp(12f, 6f, k)
                    pose.headYaw = lerp(46f, -54f, k)
                    pose.rightArmPitch = lerp(-72f, -92f, k)
                    pose.rightArmYaw = lerp(-64f, 38f, k)
                    pose.rightArmRoll = lerp(22f, 58f, k)
                    pose.rightElbowPitch = lerp(-52f, -16f, k)
                    pose.weaponPitch = lerp(0f, 92f, k)
                    pose.rightThighPitch -= 20f * k
                    pose.rightKneePitch += 24f * k
                } else {
                    val k = easeInOut((p - 0.52f) / 0.48f)
                    pose.rootY -= 0.05f * (1f - k)
                    pose.pelvisYaw = lerp(26f, 0f, k)
                    pose.spineYaw = lerp(48f, 4f, k)
                    pose.spinePitch = lerp(6f, 4f, k)
                    pose.headYaw = lerp(-54f, 2f, k)
                    pose.rightArmPitch = lerp(-92f, -16f, k)
                    pose.rightArmYaw = lerp(38f, -6f, k)
                    pose.rightArmRoll = lerp(58f, 14f, k)
                    pose.rightElbowPitch = lerp(-16f, -44f, k)
                    pose.weaponPitch = lerp(92f, 0f, k)
                }
            }
            else -> {
                // Step 3: Heavy Overhead Finisher (0.85s: dramatic windup -> brutal slam -> heavy settle)
                if (p < 0.38f) {
                    val k = easeInOut(p / 0.38f)
                    pose.rootY += 0.04f * k
                    pose.spinePitch -= 18f * k * heavy.coerceAtMost(1.2f)
                    pose.spineYaw += 18f * k
                    pose.headPitch += 14f * k
                    pose.rightArmPitch = lerp(-16f, -158f, k)
                    pose.rightArmRoll = lerp(14f, 22f, k)
                    pose.rightElbowPitch = lerp(-44f, -38f, k)
                    pose.weaponPitch = lerp(0f, 48f, k)
                    pose.leftArmPitch = lerp(-24f, -96f, k)
                    pose.leftElbowPitch = lerp(-52f, -48f, k)
                    pose.rightThighPitch += 16f * k
                    pose.rightKneePitch += 20f * k
                    pose.leftThighPitch -= 16f * k
                    pose.leftKneePitch += 22f * k
                } else if (p < 0.56f) {
                    val k = easeOutCubic((p - 0.38f) / 0.18f)
                    pose.rootY = lerp(0.04f, -0.17f, k)
                    pose.pelvisPitch += 12f * k
                    pose.spinePitch = lerp(-18f, 32f, k)
                    pose.spineYaw = lerp(18f, -20f, k)
                    pose.headPitch = lerp(14f, -22f, k)
                    pose.rightArmPitch = lerp(-158f, -48f, k)
                    pose.rightArmRoll = lerp(22f, 10f, k)
                    pose.rightElbowPitch = lerp(-38f, -12f, k)
                    pose.weaponPitch = lerp(48f, 78f, k)
                    pose.leftArmPitch = lerp(-96f, -32f, k)
                    pose.leftThighPitch = lerp(-16f, -38f, k)
                    pose.leftKneePitch = lerp(22f, 52f, k)
                    pose.rightThighPitch = lerp(16f, 28f, k)
                    pose.rightKneePitch = lerp(20f, 32f, k)
                } else {
                    val k = easeInOut((p - 0.56f) / 0.44f)
                    pose.rootY = lerp(-0.17f, 0f, k)
                    pose.pelvisPitch = lerp(12f, 0f, k)
                    pose.spinePitch = lerp(32f, 4f, k)
                    pose.spineYaw = lerp(-20f, 4f, k)
                    pose.headPitch = lerp(-22f, -2f, k)
                    pose.rightArmPitch = lerp(-48f, -16f, k)
                    pose.rightArmRoll = lerp(10f, 14f, k)
                    pose.rightElbowPitch = lerp(-12f, -44f, k)
                    pose.weaponPitch = lerp(78f, 0f, k)
                    pose.leftArmPitch = lerp(-32f, -24f, k)
                    pose.leftThighPitch = lerp(-38f, -4f, k)
                    pose.leftKneePitch = lerp(52f, 10f, k)
                    pose.rightThighPitch = lerp(28f, 4f, k)
                    pose.rightKneePitch = lerp(32f, 10f, k)
                }
            }
        }
    }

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
        pose.rightArmPitch += 26f * k
        pose.leftThighPitch -= 32f * k
        pose.leftKneePitch += 42f * k
        pose.rightThighPitch += 22f * k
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
