package com.example.model

import com.squareup.moshi.JsonClass
import java.util.Locale
import kotlin.math.abs

enum class DevTuningCategory(val title: String, val subtitle: String) {
    MOVEMENT("Движение", "Физика, джойстик, рывок и коллизии"),
    CAMERA("Камера", "Отдаление, высота, плавность и угол обзора"),
    HERO("Герой", "Базовые характеристики, крит, фляга и реген"),
    COMBAT("Бой", "Комбо, шаг, отдача, hit-stop и боевой клич"),
    ENEMIES("Мобы", "Здоровье, урон, скорость и ИИ врагов"),
    ITEMS("Предметы", "Лут, качество, статы, золото и опыт"),
    DUNGEON("Этажи", "Генерация подземелий (следующий этаж)")
}

@JsonClass(generateAdapter = true)
data class DevTuningConfig(
    // 1. Movement, Dash & Collisions (concrete physical units)
    val fixedStickSpeed: Boolean = true,
    val moveSpeed: Float = 2.2f,
    val moveSpeedPerAgi: Float = 0.02f,
    val moveAccel: Float = 10.0f,
    val moveDecel: Float = 9.0f,
    val turnSpeedDeg: Float = 298.0f,
    val joystickDeadzone: Float = 0.11f,
    val dashSpeed: Float = 7.5f,
    val dashDuration: Float = 0.17f,
    val dashCooldown: Float = 1.19f,
    val dashStaminaCost: Float = 15.0f,
    val dashInvulnBonusSec: Float = 0.08f,
    val inputBufferMs: Int = 100,
    val heroRadius: Float = 0.25f,

    // 2. Camera
    val cameraZoomUnits: Int = BASE_UNITS,
    val cameraDistOffset: Float = 9.2f,
    val cameraHeight: Float = 11.4f,
    val cameraSmoothUnits: Int = BASE_UNITS,
    val cameraFovPortrait: Float = 46f,
    val cameraFovLandscape: Float = 33f,
    val cameraShakeUnits: Int = BASE_UNITS,

    // 3. Hero concrete stats (from Section 2)
    val godMode: Boolean = false,
    val baseHp: Int = 20,
    val hpPerVit: Int = 4,
    val baseStamina: Int = 40,
    val staminaPerEnd: Int = 5,
    val baseStaminaRegen: Float = 4.0f,
    val staminaRegenPerEnd: Float = 1.0f,
    val damagePerStr: Int = 2,
    val damageSpreadMinPct: Int = 85,
    val damageSpreadMaxPct: Int = 100,
    val baseCritChancePct: Float = 5.0f,
    val critPerAgiPct: Float = 2.0f,
    val baseCritDamagePct: Float = 150.0f,
    val attackSpeedPerAgiPct: Float = 5.0f,
    val baseFlasks: Int = 3,
    val flaskHealPct: Float = 35.0f,
    val hitInvulnSec: Float = 0.20f,

    // 4. Combat concrete timings & distances
    val attackStaminaCost: Float = 8.0f,
    val comboResetSec: Float = 0.75f,
    val attackDurStep12Sec: Float = 0.50f,
    val attackDurStep3Sec: Float = 0.85f,
    val comboDmgStep1: Float = 1.00f,
    val comboDmgStep2: Float = 1.05f,
    val comboDmgStep3: Float = 1.15f,
    val lungeDistStep12: Float = 0.20f,
    val lungeDistStep3: Float = 0.50f,
    val knockbackDistStep12: Float = 0.20f,
    val knockbackDistStep3: Float = 0.40f,
    val attackMoveSpeedRatio: Float = 0.15f,
    val warCryCooldownSec: Float = 16.0f,
    val warCryDurationSec: Float = 4.0f,
    val warCryMoveBonusPct: Float = 12.0f,
    val warCryAttackSpeedBonusPct: Float = 15.0f,
    val warCryDamageBonusPct: Float = 20.0f,
    val meleeRangeUnits: Int = BASE_UNITS,
    val cooldownUnits: Int = BASE_UNITS,

    // 5. Enemies & AI (у.е., baseline = 20)
    val enemyHpUnits: Int = BASE_UNITS,
    val enemyDamageUnits: Int = BASE_UNITS,
    val enemySpeedUnits: Int = BASE_UNITS,
    val enemyAggroUnits: Int = BASE_UNITS,
    val enemyWindupUnits: Int = BASE_UNITS,
    val enemyCooldownUnits: Int = BASE_UNITS,
    val enemySpawnUnits: Int = BASE_UNITS,

    // 6. Items & Loot
    val itemDropChanceUnits: Int = BASE_UNITS,
    val itemQualityUnits: Int = BASE_UNITS,
    val itemStatUnits: Int = BASE_UNITS,
    val goldUnits: Int = BASE_UNITS,
    val ironUnits: Int = BASE_UNITS,
    val xpUnits: Int = BASE_UNITS,
    val lootMagnetRadius: Float = 1.5f,

    // 7. Dungeon generation & visibility
    val roomCountDelta: Int = 0,
    val corridorHalfWidth: Int = 1,
    val fogRevealRadius: Float = 7.2f,
    val propCountUnits: Int = BASE_UNITS
) {
    // Internal derived values (no backing fields — ignored by Moshi JSON)
    val turnSpeedRadPerSec: Float get() = turnSpeedDeg * (Math.PI.toFloat() / 180f)
    val cameraZoomFactor: Float get() = cameraZoomUnits / BASE_UNITS_F
    val cameraSmoothRate: Float get() = BASE_CAM_SMOOTH * (cameraSmoothUnits / BASE_UNITS_F)
    val cameraShakeFactor: Float get() = cameraShakeUnits / BASE_UNITS_F

    val meleeRangeFactor: Float get() = meleeRangeUnits / BASE_UNITS_F
    val cooldownFactor: Float get() = cooldownUnits / BASE_UNITS_F

    val enemyHpFactor: Float get() = enemyHpUnits / BASE_UNITS_F
    val enemyDamageFactor: Float get() = enemyDamageUnits / BASE_UNITS_F
    val enemySpeedFactor: Float get() = enemySpeedUnits / BASE_UNITS_F
    val enemyAggroFactor: Float get() = enemyAggroUnits / BASE_UNITS_F
    val enemyWindupFactor: Float get() = enemyWindupUnits / BASE_UNITS_F
    val enemyCooldownFactor: Float get() = enemyCooldownUnits / BASE_UNITS_F
    val enemySpawnFactor: Float get() = enemySpawnUnits / BASE_UNITS_F

    val itemDropChanceFactor: Float get() = itemDropChanceUnits / BASE_UNITS_F
    val itemQualityDelta: Float get() = (itemQualityUnits - BASE_UNITS) * 0.025f
    val itemStatFactor: Float get() = itemStatUnits / BASE_UNITS_F
    val goldFactor: Float get() = goldUnits / BASE_UNITS_F
    val ironFactor: Float get() = ironUnits / BASE_UNITS_F
    val xpFactor: Float get() = xpUnits / BASE_UNITS_F
    val propCountFactor: Float get() = propCountUnits / BASE_UNITS_F

    fun sanitized(): DevTuningConfig {
        fun clean(v: Float, def: Float, min: Float, max: Float): Float =
            if (v.isFinite()) v.coerceIn(min, max) else def

        val minSpread = damageSpreadMinPct.coerceIn(10, 150)
        val maxSpread = damageSpreadMaxPct.coerceIn(minSpread, 200)

        return copy(
            moveSpeed = clean(moveSpeed, DEFAULT.moveSpeed, 0.5f, 10.0f),
            moveSpeedPerAgi = clean(moveSpeedPerAgi, DEFAULT.moveSpeedPerAgi, 0.0f, 0.5f),
            moveAccel = clean(moveAccel, DEFAULT.moveAccel, 0.5f, 60.0f),
            moveDecel = clean(moveDecel, DEFAULT.moveDecel, 0.5f, 60.0f),
            turnSpeedDeg = clean(turnSpeedDeg, DEFAULT.turnSpeedDeg, 10f, 720f),
            joystickDeadzone = clean(joystickDeadzone, DEFAULT.joystickDeadzone, 0.02f, 0.50f),
            dashSpeed = clean(dashSpeed, DEFAULT.dashSpeed, 1.0f, 24.0f),
            dashDuration = clean(dashDuration, DEFAULT.dashDuration, 0.05f, 0.60f),
            dashCooldown = clean(dashCooldown, DEFAULT.dashCooldown, 0.05f, 4.0f),
            dashStaminaCost = clean(dashStaminaCost, DEFAULT.dashStaminaCost, 0f, 80f),
            dashInvulnBonusSec = clean(dashInvulnBonusSec, DEFAULT.dashInvulnBonusSec, 0.0f, 0.8f),
            inputBufferMs = inputBufferMs.coerceIn(20, 400),
            heroRadius = clean(heroRadius, DEFAULT.heroRadius, 0.15f, 0.48f),

            cameraZoomUnits = cameraZoomUnits.coerceIn(11, 40),
            cameraDistOffset = clean(cameraDistOffset, DEFAULT.cameraDistOffset, 4.0f, 18.0f),
            cameraHeight = clean(cameraHeight, DEFAULT.cameraHeight, 4.0f, 22.0f),
            cameraSmoothUnits = cameraSmoothUnits.coerceIn(2, 66),
            cameraFovPortrait = clean(cameraFovPortrait, DEFAULT.cameraFovPortrait, 24f, 72f),
            cameraFovLandscape = clean(cameraFovLandscape, DEFAULT.cameraFovLandscape, 20f, 65f),
            cameraShakeUnits = cameraShakeUnits.coerceIn(0, 50),

            baseHp = baseHp.coerceIn(1, 500),
            hpPerVit = hpPerVit.coerceIn(0, 50),
            baseStamina = baseStamina.coerceIn(5, 300),
            staminaPerEnd = staminaPerEnd.coerceIn(0, 40),
            baseStaminaRegen = clean(baseStaminaRegen, DEFAULT.baseStaminaRegen, 0.5f, 80f),
            staminaRegenPerEnd = clean(staminaRegenPerEnd, DEFAULT.staminaRegenPerEnd, 0f, 15f),
            damagePerStr = damagePerStr.coerceIn(0, 30),
            damageSpreadMinPct = minSpread,
            damageSpreadMaxPct = maxSpread,
            baseCritChancePct = clean(baseCritChancePct, DEFAULT.baseCritChancePct, 0f, 100f),
            critPerAgiPct = clean(critPerAgiPct, DEFAULT.critPerAgiPct, 0f, 20f),
            baseCritDamagePct = clean(baseCritDamagePct, DEFAULT.baseCritDamagePct, 100f, 400f),
            attackSpeedPerAgiPct = clean(attackSpeedPerAgiPct, DEFAULT.attackSpeedPerAgiPct, 0f, 30f),
            baseFlasks = baseFlasks.coerceIn(0, 15),
            flaskHealPct = clean(flaskHealPct, DEFAULT.flaskHealPct, 1f, 100f),
            hitInvulnSec = clean(hitInvulnSec, DEFAULT.hitInvulnSec, 0f, 2.0f),

            attackStaminaCost = clean(attackStaminaCost, DEFAULT.attackStaminaCost, 0f, 60f),
            comboResetSec = clean(comboResetSec, DEFAULT.comboResetSec, 0.2f, 3.0f),
            attackDurStep12Sec = clean(attackDurStep12Sec, DEFAULT.attackDurStep12Sec, 0.08f, 1.0f),
            attackDurStep3Sec = clean(attackDurStep3Sec, DEFAULT.attackDurStep3Sec, 0.08f, 1.2f),
            comboDmgStep1 = clean(comboDmgStep1, DEFAULT.comboDmgStep1, 0.2f, 3.0f),
            comboDmgStep2 = clean(comboDmgStep2, DEFAULT.comboDmgStep2, 0.2f, 3.0f),
            comboDmgStep3 = clean(comboDmgStep3, DEFAULT.comboDmgStep3, 0.2f, 4.0f),
            lungeDistStep12 = clean(lungeDistStep12, DEFAULT.lungeDistStep12, 0f, 2.0f),
            lungeDistStep3 = clean(lungeDistStep3, DEFAULT.lungeDistStep3, 0f, 2.5f),
            knockbackDistStep12 = clean(knockbackDistStep12, DEFAULT.knockbackDistStep12, 0f, 3.0f),
            knockbackDistStep3 = clean(knockbackDistStep3, DEFAULT.knockbackDistStep3, 0f, 3.5f),
            attackMoveSpeedRatio = clean(attackMoveSpeedRatio, DEFAULT.attackMoveSpeedRatio, 0f, 1.0f),
            warCryCooldownSec = clean(warCryCooldownSec, DEFAULT.warCryCooldownSec, 1.0f, 45.0f),
            warCryDurationSec = clean(warCryDurationSec, DEFAULT.warCryDurationSec, 0.5f, 20.0f),
            warCryMoveBonusPct = clean(warCryMoveBonusPct, DEFAULT.warCryMoveBonusPct, 0f, 100f),
            warCryAttackSpeedBonusPct = clean(warCryAttackSpeedBonusPct, DEFAULT.warCryAttackSpeedBonusPct, 0f, 100f),
            warCryDamageBonusPct = clean(warCryDamageBonusPct, DEFAULT.warCryDamageBonusPct, 0f, 100f),
            meleeRangeUnits = meleeRangeUnits.coerceIn(10, 50),
            cooldownUnits = cooldownUnits.coerceIn(2, 60),

            enemyHpUnits = enemyHpUnits.coerceIn(2, 100),
            enemyDamageUnits = enemyDamageUnits.coerceIn(2, 100),
            enemySpeedUnits = enemySpeedUnits.coerceIn(4, 60),
            enemyAggroUnits = enemyAggroUnits.coerceIn(4, 50),
            enemyWindupUnits = enemyWindupUnits.coerceIn(6, 60),
            enemyCooldownUnits = enemyCooldownUnits.coerceIn(6, 60),
            enemySpawnUnits = enemySpawnUnits.coerceIn(0, 60),

            itemDropChanceUnits = itemDropChanceUnits.coerceIn(0, 80),
            itemQualityUnits = itemQualityUnits.coerceIn(0, 80),
            itemStatUnits = itemStatUnits.coerceIn(4, 80),
            goldUnits = goldUnits.coerceIn(0, 100),
            ironUnits = ironUnits.coerceIn(0, 100),
            xpUnits = xpUnits.coerceIn(2, 100),
            lootMagnetRadius = clean(lootMagnetRadius, DEFAULT.lootMagnetRadius, 0.5f, 8.0f),

            roomCountDelta = roomCountDelta.coerceIn(-4, 6),
            corridorHalfWidth = corridorHalfWidth.coerceIn(1, 2),
            fogRevealRadius = clean(fogRevealRadius, DEFAULT.fogRevealRadius, 3.0f, 18.0f),
            propCountUnits = propCountUnits.coerceIn(0, 60)
        )
    }

    fun resetCategory(category: DevTuningCategory): DevTuningConfig = when (category) {
        DevTuningCategory.MOVEMENT -> copy(
            fixedStickSpeed = DEFAULT.fixedStickSpeed,
            moveSpeed = DEFAULT.moveSpeed,
            moveSpeedPerAgi = DEFAULT.moveSpeedPerAgi,
            moveAccel = DEFAULT.moveAccel,
            moveDecel = DEFAULT.moveDecel,
            turnSpeedDeg = DEFAULT.turnSpeedDeg,
            joystickDeadzone = DEFAULT.joystickDeadzone,
            dashSpeed = DEFAULT.dashSpeed,
            dashDuration = DEFAULT.dashDuration,
            dashCooldown = DEFAULT.dashCooldown,
            dashStaminaCost = DEFAULT.dashStaminaCost,
            dashInvulnBonusSec = DEFAULT.dashInvulnBonusSec,
            inputBufferMs = DEFAULT.inputBufferMs,
            heroRadius = DEFAULT.heroRadius
        )
        DevTuningCategory.CAMERA -> copy(
            cameraZoomUnits = DEFAULT.cameraZoomUnits,
            cameraDistOffset = DEFAULT.cameraDistOffset,
            cameraHeight = DEFAULT.cameraHeight,
            cameraSmoothUnits = DEFAULT.cameraSmoothUnits,
            cameraFovPortrait = DEFAULT.cameraFovPortrait,
            cameraFovLandscape = DEFAULT.cameraFovLandscape,
            cameraShakeUnits = DEFAULT.cameraShakeUnits
        )
        DevTuningCategory.HERO -> copy(
            godMode = DEFAULT.godMode,
            baseHp = DEFAULT.baseHp,
            hpPerVit = DEFAULT.hpPerVit,
            baseStamina = DEFAULT.baseStamina,
            staminaPerEnd = DEFAULT.staminaPerEnd,
            baseStaminaRegen = DEFAULT.baseStaminaRegen,
            staminaRegenPerEnd = DEFAULT.staminaRegenPerEnd,
            damagePerStr = DEFAULT.damagePerStr,
            damageSpreadMinPct = DEFAULT.damageSpreadMinPct,
            damageSpreadMaxPct = DEFAULT.damageSpreadMaxPct,
            baseCritChancePct = DEFAULT.baseCritChancePct,
            critPerAgiPct = DEFAULT.critPerAgiPct,
            baseCritDamagePct = DEFAULT.baseCritDamagePct,
            attackSpeedPerAgiPct = DEFAULT.attackSpeedPerAgiPct,
            baseFlasks = DEFAULT.baseFlasks,
            flaskHealPct = DEFAULT.flaskHealPct,
            hitInvulnSec = DEFAULT.hitInvulnSec
        )
        DevTuningCategory.COMBAT -> copy(
            attackStaminaCost = DEFAULT.attackStaminaCost,
            comboResetSec = DEFAULT.comboResetSec,
            attackDurStep12Sec = DEFAULT.attackDurStep12Sec,
            attackDurStep3Sec = DEFAULT.attackDurStep3Sec,
            comboDmgStep1 = DEFAULT.comboDmgStep1,
            comboDmgStep2 = DEFAULT.comboDmgStep2,
            comboDmgStep3 = DEFAULT.comboDmgStep3,
            lungeDistStep12 = DEFAULT.lungeDistStep12,
            lungeDistStep3 = DEFAULT.lungeDistStep3,
            knockbackDistStep12 = DEFAULT.knockbackDistStep12,
            knockbackDistStep3 = DEFAULT.knockbackDistStep3,
            attackMoveSpeedRatio = DEFAULT.attackMoveSpeedRatio,
            warCryCooldownSec = DEFAULT.warCryCooldownSec,
            warCryDurationSec = DEFAULT.warCryDurationSec,
            warCryMoveBonusPct = DEFAULT.warCryMoveBonusPct,
            warCryAttackSpeedBonusPct = DEFAULT.warCryAttackSpeedBonusPct,
            warCryDamageBonusPct = DEFAULT.warCryDamageBonusPct,
            meleeRangeUnits = DEFAULT.meleeRangeUnits,
            cooldownUnits = DEFAULT.cooldownUnits
        )
        DevTuningCategory.ENEMIES -> copy(
            enemyHpUnits = DEFAULT.enemyHpUnits,
            enemyDamageUnits = DEFAULT.enemyDamageUnits,
            enemySpeedUnits = DEFAULT.enemySpeedUnits,
            enemyAggroUnits = DEFAULT.enemyAggroUnits,
            enemyWindupUnits = DEFAULT.enemyWindupUnits,
            enemyCooldownUnits = DEFAULT.enemyCooldownUnits,
            enemySpawnUnits = DEFAULT.enemySpawnUnits
        )
        DevTuningCategory.ITEMS -> copy(
            itemDropChanceUnits = DEFAULT.itemDropChanceUnits,
            itemQualityUnits = DEFAULT.itemQualityUnits,
            itemStatUnits = DEFAULT.itemStatUnits,
            goldUnits = DEFAULT.goldUnits,
            ironUnits = DEFAULT.ironUnits,
            xpUnits = DEFAULT.xpUnits,
            lootMagnetRadius = DEFAULT.lootMagnetRadius
        )
        DevTuningCategory.DUNGEON -> copy(
            roomCountDelta = DEFAULT.roomCountDelta,
            corridorHalfWidth = DEFAULT.corridorHalfWidth,
            fogRevealRadius = DEFAULT.fogRevealRadius,
            propCountUnits = DEFAULT.propCountUnits
        )
    }

    fun diffCount(category: DevTuningCategory? = null): Int {
        val list = if (category == null) DevTuningCategory.entries else listOf(category)
        return list.sumOf { cat -> changedEntries(cat).size }
    }

    fun toSummaryText(): String {
        val sb = StringBuilder()
        for (cat in DevTuningCategory.entries) {
            val entries = changedEntries(cat)
            if (entries.isNotEmpty()) {
                sb.appendLine("[${cat.title}]")
                for (line in entries) sb.appendLine("- $line")
            }
        }
        return if (sb.isEmpty()) "Все параметры по умолчанию." else sb.toString().trim()
    }

    private fun changedEntries(category: DevTuningCategory): List<String> {
        val out = mutableListOf<String>()
        fun f(label: String, cur: Float, def: Float, unit: String = "") {
            if (abs(cur - def) > 0.004f) {
                val u = if (unit.isNotEmpty()) " $unit" else ""
                out.add("$label: ${fmt(cur)}$u (было ${fmt(def)}$u)")
            }
        }
        fun i(label: String, cur: Int, def: Int, unit: String = "") {
            if (cur != def) {
                val u = if (unit.isNotEmpty()) " $unit" else ""
                out.add("$label: $cur$u (было $def$u)")
            }
        }
        fun b(label: String, cur: Boolean, def: Boolean) {
            if (cur != def) out.add("$label: ${if (cur) "ВКЛ" else "ВЫКЛ"}")
        }
        when (category) {
            DevTuningCategory.MOVEMENT -> {
                b("Фикс. скорость джойстика", fixedStickSpeed, DEFAULT.fixedStickSpeed)
                f("Скорость бега", moveSpeed, DEFAULT.moveSpeed, "кл/с")
                f("Скорость бега за ЛОВ", moveSpeedPerAgi, DEFAULT.moveSpeedPerAgi, "кл/с")
                f("Разгон", moveAccel, DEFAULT.moveAccel, "кл/с²")
                f("Торможение (инерция)", moveDecel, DEFAULT.moveDecel, "кл/с²")
                f("Скорость поворота", turnSpeedDeg, DEFAULT.turnSpeedDeg, "°/с")
                f("Мёртвая зона джойстика", joystickDeadzone, DEFAULT.joystickDeadzone)
                f("Скорость рывка", dashSpeed, DEFAULT.dashSpeed, "кл/с")
                f("Длительность рывка", dashDuration, DEFAULT.dashDuration, "с")
                f("Откат рывка", dashCooldown, DEFAULT.dashCooldown, "с")
                f("Цена рывка", dashStaminaCost, DEFAULT.dashStaminaCost, "ед.")
                f("Доп. неуязвимость рывка", dashInvulnBonusSec, DEFAULT.dashInvulnBonusSec, "с")
                i("Буфер нажатия", inputBufferMs, DEFAULT.inputBufferMs, "мс")
                f("Радиус героя", heroRadius, DEFAULT.heroRadius, "кл.")
            }
            DevTuningCategory.CAMERA -> {
                i("Отдаление камеры", cameraZoomUnits, DEFAULT.cameraZoomUnits, UNIT_LABEL)
                f("Гориз. смещение", cameraDistOffset, DEFAULT.cameraDistOffset, "кл.")
                f("Высота камеры", cameraHeight, DEFAULT.cameraHeight, "кл.")
                i("Плавность камеры", cameraSmoothUnits, DEFAULT.cameraSmoothUnits, UNIT_LABEL)
                f("FOV (портрет)", cameraFovPortrait, DEFAULT.cameraFovPortrait, "°")
                f("FOV (альбом)", cameraFovLandscape, DEFAULT.cameraFovLandscape, "°")
                i("Сила тряски", cameraShakeUnits, DEFAULT.cameraShakeUnits, UNIT_LABEL)
            }
            DevTuningCategory.HERO -> {
                b("Неуязвимость", godMode, DEFAULT.godMode)
                i("Базовое ОЗ", baseHp, DEFAULT.baseHp, "ед.")
                i("ОЗ за 1 СТО", hpPerVit, DEFAULT.hpPerVit, "ед.")
                i("Базовая выносливость", baseStamina, DEFAULT.baseStamina, "ед.")
                i("Выносливость за 1 ВЫД", staminaPerEnd, DEFAULT.staminaPerEnd, "ед.")
                f("Базовый реген вын.", baseStaminaRegen, DEFAULT.baseStaminaRegen, "ед/с")
                f("Реген вын. за 1 ВЫД", staminaRegenPerEnd, DEFAULT.staminaRegenPerEnd, "ед/с")
                i("Урон за 1 СИЛ", damagePerStr, DEFAULT.damagePerStr, "ед.")
                i("Мин. разброс урона", damageSpreadMinPct, DEFAULT.damageSpreadMinPct, "%")
                i("Макс. разброс урона", damageSpreadMaxPct, DEFAULT.damageSpreadMaxPct, "%")
                f("Базовый шанс крита", baseCritChancePct, DEFAULT.baseCritChancePct, "%")
                f("Крит за 1 ЛОВ", critPerAgiPct, DEFAULT.critPerAgiPct, "%")
                f("Базовая сила крита", baseCritDamagePct, DEFAULT.baseCritDamagePct, "%")
                f("Скор. атаки за 1 ЛОВ", attackSpeedPerAgiPct, DEFAULT.attackSpeedPerAgiPct, "%")
                i("Базовые заряды фляги", baseFlasks, DEFAULT.baseFlasks, "шт.")
                f("Лечение фляги", flaskHealPct, DEFAULT.flaskHealPct, "%")
                f("Неуязвимость после удара", hitInvulnSec, DEFAULT.hitInvulnSec, "с")
            }
            DevTuningCategory.COMBAT -> {
                f("Цена удара (выносл.)", attackStaminaCost, DEFAULT.attackStaminaCost, "ед.")
                f("Окно сброса комбо", comboResetSec, DEFAULT.comboResetSec, "с")
                f("Длит. удара (шаг 1–2)", attackDurStep12Sec, DEFAULT.attackDurStep12Sec, "с")
                f("Длит. удара (шаг 3)", attackDurStep3Sec, DEFAULT.attackDurStep3Sec, "с")
                f("Урон комбо (шаг 1)", comboDmgStep1, DEFAULT.comboDmgStep1)
                f("Урон комбо (шаг 2)", comboDmgStep2, DEFAULT.comboDmgStep2)
                f("Урон комбо (шаг 3)", comboDmgStep3, DEFAULT.comboDmgStep3)
                f("Шаг вперёд (шаг 1–2)", lungeDistStep12, DEFAULT.lungeDistStep12, "кл.")
                f("Шаг вперёд (шаг 3)", lungeDistStep3, DEFAULT.lungeDistStep3, "кл.")
                f("Отдача (шаг 1–2)", knockbackDistStep12, DEFAULT.knockbackDistStep12, "кл.")
                f("Отдача (шаг 3)", knockbackDistStep3, DEFAULT.knockbackDistStep3, "кл.")
                f("Скорость при ударе", attackMoveSpeedRatio, DEFAULT.attackMoveSpeedRatio)
                f("Откат боевого клича", warCryCooldownSec, DEFAULT.warCryCooldownSec, "с")
                f("Длит. боевого клича", warCryDurationSec, DEFAULT.warCryDurationSec, "с")
                f("Бонус бега (клич)", warCryMoveBonusPct, DEFAULT.warCryMoveBonusPct, "%")
                f("Бонус атаки (клич)", warCryAttackSpeedBonusPct, DEFAULT.warCryAttackSpeedBonusPct, "%")
                f("Бонус урона (клич)", warCryDamageBonusPct, DEFAULT.warCryDamageBonusPct, "%")
                i("Дальность удара", meleeRangeUnits, DEFAULT.meleeRangeUnits, UNIT_LABEL)
                i("Откаты умений", cooldownUnits, DEFAULT.cooldownUnits, UNIT_LABEL)
            }
            DevTuningCategory.ENEMIES -> {
                i("ОЗ врагов", enemyHpUnits, DEFAULT.enemyHpUnits, UNIT_LABEL)
                i("Урон врагов", enemyDamageUnits, DEFAULT.enemyDamageUnits, UNIT_LABEL)
                i("Скорость врагов", enemySpeedUnits, DEFAULT.enemySpeedUnits, UNIT_LABEL)
                i("Дальность агра", enemyAggroUnits, DEFAULT.enemyAggroUnits, UNIT_LABEL)
                i("Время замаха", enemyWindupUnits, DEFAULT.enemyWindupUnits, UNIT_LABEL)
                i("Пауза между атаками", enemyCooldownUnits, DEFAULT.enemyCooldownUnits, UNIT_LABEL)
                i("Кол-во врагов (спавн)", enemySpawnUnits, DEFAULT.enemySpawnUnits, UNIT_LABEL)
            }
            DevTuningCategory.ITEMS -> {
                i("Шанс выпадения", itemDropChanceUnits, DEFAULT.itemDropChanceUnits, UNIT_LABEL)
                i("Качество предметов", itemQualityUnits, DEFAULT.itemQualityUnits, UNIT_LABEL)
                i("Сила статов предметов", itemStatUnits, DEFAULT.itemStatUnits, UNIT_LABEL)
                i("Золото", goldUnits, DEFAULT.goldUnits, UNIT_LABEL)
                i("Железная руда", ironUnits, DEFAULT.ironUnits, UNIT_LABEL)
                i("Опыт", xpUnits, DEFAULT.xpUnits, UNIT_LABEL)
                f("Радиус магнита лута", lootMagnetRadius, DEFAULT.lootMagnetRadius, "кл.")
            }
            DevTuningCategory.DUNGEON -> {
                i("Сдвиг числа комнат", roomCountDelta, DEFAULT.roomCountDelta, "комн.")
                i("Полуширина коридора", corridorHalfWidth, DEFAULT.corridorHalfWidth, "кл.")
                f("Радиус обзора (туман)", fogRevealRadius, DEFAULT.fogRevealRadius, "кл.")
                i("Кол-во ящиков/бочек", propCountUnits, DEFAULT.propCountUnits, UNIT_LABEL)
            }
        }
        return out
    }

    companion object {
        const val BASE_UNITS = 20
        const val UNIT_LABEL = "у.е."
        private const val BASE_UNITS_F = 20f
        private const val BASE_CAM_SMOOTH = 7.5f

        val DEFAULT = DevTuningConfig()

        fun fmt(v: Float): String {
            val s = String.format(Locale.US, "%.2f", v)
            return s.trimEnd('0').trimEnd('.')
        }
    }
}
