package com.example.model

import com.squareup.moshi.JsonClass
import java.util.Locale
import kotlin.math.abs

enum class DevTuningCategory(val title: String, val subtitle: String) {
    MOVEMENT("Движение", "Физика, джойстик, рывок и коллизии"),
    CAMERA("Камера", "Отдаление, высота, плавность и угол обзора"),
    HERO("Герой", "Характеристики ГГ, броня и фляга"),
    COMBAT("Бой", "Дальность, отдача, комбо и откаты"),
    ENEMIES("Мобы", "Здоровье, урон, скорость и ИИ врагов"),
    ITEMS("Предметы", "Лут, качество, статы, золото и опыт"),
    DUNGEON("Этажи", "Генерация подземелий (следующий этаж)")
}

@JsonClass(generateAdapter = true)
data class DevTuningConfig(
    // Movement & Physics (abstract parameters in у.е., baseline = 20)
    val fixedStickSpeed: Boolean = true,
    val moveSpeed: Float = 4.15f,
    val moveAccelUnits: Int = BASE_UNITS,
    val moveDecelUnits: Int = BASE_UNITS,
    val turnSpeedUnits: Int = BASE_UNITS,
    val joystickDeadzoneUnits: Int = BASE_UNITS,
    val dashSpeed: Float = 12.2f,
    val dashDuration: Float = 0.22f,
    val dashCooldown: Float = 0.85f,
    val dashStaminaCost: Float = 25f,
    val inputBufferMs: Int = 170,
    val heroRadius: Float = 0.36f,

    // Camera
    val cameraZoomUnits: Int = BASE_UNITS,
    val cameraDistOffset: Float = 9.2f,
    val cameraHeight: Float = 11.4f,
    val cameraSmoothUnits: Int = BASE_UNITS,
    val cameraFovPortrait: Float = 46f,
    val cameraFovLandscape: Float = 33f,
    val cameraShakeUnits: Int = BASE_UNITS,

    // Hero stats
    val heroHpUnits: Int = BASE_UNITS,
    val heroStaminaUnits: Int = BASE_UNITS,
    val heroStaminaRegenUnits: Int = BASE_UNITS,
    val heroDamageUnits: Int = BASE_UNITS,
    val heroArmorUnits: Int = BASE_UNITS,
    val heroAttackSpeedUnits: Int = BASE_UNITS,
    val heroCritChanceBonus: Float = 0f,
    val heroCritDamageUnits: Int = BASE_UNITS,
    val flaskHealUnits: Int = BASE_UNITS,
    val extraFlasks: Int = 0,
    val godMode: Boolean = false,

    // Combat
    val meleeRangeUnits: Int = BASE_UNITS,
    val meleeLungeUnits: Int = BASE_UNITS,
    val knockbackUnits: Int = BASE_UNITS,
    val hitStopUnits: Int = BASE_UNITS,
    val comboResetSec: Float = 0.95f,
    val attackMoveSpeedUnits: Int = BASE_UNITS,
    val cooldownUnits: Int = BASE_UNITS,
    val dashInvulnBonusSec: Float = 0.08f,

    // Enemies & AI
    val enemyHpUnits: Int = BASE_UNITS,
    val enemyDamageUnits: Int = BASE_UNITS,
    val enemySpeedUnits: Int = BASE_UNITS,
    val enemyAggroUnits: Int = BASE_UNITS,
    val enemyWindupUnits: Int = BASE_UNITS,
    val enemyCooldownUnits: Int = BASE_UNITS,
    val enemySpawnUnits: Int = BASE_UNITS,

    // Items & Loot
    val itemDropChanceUnits: Int = BASE_UNITS,
    val itemQualityUnits: Int = BASE_UNITS,
    val itemStatUnits: Int = BASE_UNITS,
    val goldUnits: Int = BASE_UNITS,
    val ironUnits: Int = BASE_UNITS,
    val xpUnits: Int = BASE_UNITS,
    val lootMagnetRadius: Float = 2.2f,

    // Dungeon generation & visibility
    val roomCountDelta: Int = 0,
    val corridorHalfWidth: Int = 1,
    val fogRevealRadius: Float = 7.2f,
    val propCountUnits: Int = BASE_UNITS
) {
    // Internal derived values (no backing fields — ignored by Moshi JSON)
    val moveAccelRate: Float get() = BASE_MOVE_ACCEL * (moveAccelUnits / BASE_UNITS_F)
    val moveDecelRate: Float get() = BASE_MOVE_DECEL * (moveDecelUnits / BASE_UNITS_F)
    val turnSpeedRate: Float get() = BASE_TURN_SPEED * (turnSpeedUnits / BASE_UNITS_F)
    val joystickDeadzoneFraction: Float get() = BASE_DEADZONE * (joystickDeadzoneUnits / BASE_UNITS_F)

    val cameraZoomFactor: Float get() = cameraZoomUnits / BASE_UNITS_F
    val cameraSmoothRate: Float get() = BASE_CAM_SMOOTH * (cameraSmoothUnits / BASE_UNITS_F)
    val cameraShakeFactor: Float get() = cameraShakeUnits / BASE_UNITS_F

    val heroHpFactor: Float get() = heroHpUnits / BASE_UNITS_F
    val heroStaminaFactor: Float get() = heroStaminaUnits / BASE_UNITS_F
    val heroStaminaRegenFactor: Float get() = heroStaminaRegenUnits / BASE_UNITS_F
    val heroDamageFactor: Float get() = heroDamageUnits / BASE_UNITS_F
    val heroArmorFactor: Float get() = heroArmorUnits / BASE_UNITS_F
    val heroAttackSpeedFactor: Float get() = heroAttackSpeedUnits / BASE_UNITS_F
    val heroCritDamageBase: Float get() = BASE_CRIT_DAMAGE * (heroCritDamageUnits / BASE_UNITS_F)
    val flaskHealFactor: Float get() = flaskHealUnits / BASE_UNITS_F

    val meleeRangeFactor: Float get() = meleeRangeUnits / BASE_UNITS_F
    val meleeLungeFactor: Float get() = meleeLungeUnits / BASE_UNITS_F
    val knockbackFactor: Float get() = knockbackUnits / BASE_UNITS_F
    val hitStopFactor: Float get() = hitStopUnits / BASE_UNITS_F
    val attackMoveSpeedRatio: Float get() = (BASE_ATTACK_MOVE_RATIO * (attackMoveSpeedUnits / BASE_UNITS_F)).coerceIn(0f, 1f)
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

        return copy(
            moveSpeed = clean(moveSpeed, DEFAULT.moveSpeed, 1.5f, 10.0f),
            moveAccelUnits = moveAccelUnits.coerceIn(1, 60),
            moveDecelUnits = moveDecelUnits.coerceIn(1, 80),
            turnSpeedUnits = turnSpeedUnits.coerceIn(2, 50),
            joystickDeadzoneUnits = joystickDeadzoneUnits.coerceIn(4, 90),
            dashSpeed = clean(dashSpeed, DEFAULT.dashSpeed, 4.0f, 24.0f),
            dashDuration = clean(dashDuration, DEFAULT.dashDuration, 0.08f, 0.60f),
            dashCooldown = clean(dashCooldown, DEFAULT.dashCooldown, 0.05f, 3.0f),
            dashStaminaCost = clean(dashStaminaCost, DEFAULT.dashStaminaCost, 0f, 80f),
            inputBufferMs = inputBufferMs.coerceIn(40, 400),
            heroRadius = clean(heroRadius, DEFAULT.heroRadius, 0.18f, 0.48f),
            cameraZoomUnits = cameraZoomUnits.coerceIn(11, 40),
            cameraDistOffset = clean(cameraDistOffset, DEFAULT.cameraDistOffset, 4.0f, 18.0f),
            cameraHeight = clean(cameraHeight, DEFAULT.cameraHeight, 4.0f, 22.0f),
            cameraSmoothUnits = cameraSmoothUnits.coerceIn(2, 66),
            cameraFovPortrait = clean(cameraFovPortrait, DEFAULT.cameraFovPortrait, 24f, 72f),
            cameraFovLandscape = clean(cameraFovLandscape, DEFAULT.cameraFovLandscape, 20f, 65f),
            cameraShakeUnits = cameraShakeUnits.coerceIn(0, 50),
            heroHpUnits = heroHpUnits.coerceIn(4, 100),
            heroStaminaUnits = heroStaminaUnits.coerceIn(4, 100),
            heroStaminaRegenUnits = heroStaminaRegenUnits.coerceIn(4, 100),
            heroDamageUnits = heroDamageUnits.coerceIn(4, 100),
            heroArmorUnits = heroArmorUnits.coerceIn(0, 100),
            heroAttackSpeedUnits = heroAttackSpeedUnits.coerceIn(8, 60),
            heroCritChanceBonus = clean(heroCritChanceBonus, DEFAULT.heroCritChanceBonus, -20f, 100f),
            heroCritDamageUnits = heroCritDamageUnits.coerceIn(12, 50),
            flaskHealUnits = flaskHealUnits.coerceIn(4, 60),
            extraFlasks = extraFlasks.coerceIn(-2, 10),
            meleeRangeUnits = meleeRangeUnits.coerceIn(10, 50),
            meleeLungeUnits = meleeLungeUnits.coerceIn(0, 50),
            knockbackUnits = knockbackUnits.coerceIn(0, 60),
            hitStopUnits = hitStopUnits.coerceIn(0, 60),
            comboResetSec = clean(comboResetSec, DEFAULT.comboResetSec, 0.3f, 2.5f),
            attackMoveSpeedUnits = attackMoveSpeedUnits.coerceIn(0, 48),
            cooldownUnits = cooldownUnits.coerceIn(2, 60),
            dashInvulnBonusSec = clean(dashInvulnBonusSec, DEFAULT.dashInvulnBonusSec, 0.0f, 0.5f),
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
            moveAccelUnits = DEFAULT.moveAccelUnits,
            moveDecelUnits = DEFAULT.moveDecelUnits,
            turnSpeedUnits = DEFAULT.turnSpeedUnits,
            joystickDeadzoneUnits = DEFAULT.joystickDeadzoneUnits,
            dashSpeed = DEFAULT.dashSpeed,
            dashDuration = DEFAULT.dashDuration,
            dashCooldown = DEFAULT.dashCooldown,
            dashStaminaCost = DEFAULT.dashStaminaCost,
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
            heroHpUnits = DEFAULT.heroHpUnits,
            heroStaminaUnits = DEFAULT.heroStaminaUnits,
            heroStaminaRegenUnits = DEFAULT.heroStaminaRegenUnits,
            heroDamageUnits = DEFAULT.heroDamageUnits,
            heroArmorUnits = DEFAULT.heroArmorUnits,
            heroAttackSpeedUnits = DEFAULT.heroAttackSpeedUnits,
            heroCritChanceBonus = DEFAULT.heroCritChanceBonus,
            heroCritDamageUnits = DEFAULT.heroCritDamageUnits,
            flaskHealUnits = DEFAULT.flaskHealUnits,
            extraFlasks = DEFAULT.extraFlasks,
            godMode = DEFAULT.godMode
        )
        DevTuningCategory.COMBAT -> copy(
            meleeRangeUnits = DEFAULT.meleeRangeUnits,
            meleeLungeUnits = DEFAULT.meleeLungeUnits,
            knockbackUnits = DEFAULT.knockbackUnits,
            hitStopUnits = DEFAULT.hitStopUnits,
            comboResetSec = DEFAULT.comboResetSec,
            attackMoveSpeedUnits = DEFAULT.attackMoveSpeedUnits,
            cooldownUnits = DEFAULT.cooldownUnits,
            dashInvulnBonusSec = DEFAULT.dashInvulnBonusSec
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
                i("Разгон", moveAccelUnits, DEFAULT.moveAccelUnits, UNIT_LABEL)
                i("Торможение (инерция)", moveDecelUnits, DEFAULT.moveDecelUnits, UNIT_LABEL)
                i("Скорость поворота", turnSpeedUnits, DEFAULT.turnSpeedUnits, UNIT_LABEL)
                i("Мёртвая зона джойстика", joystickDeadzoneUnits, DEFAULT.joystickDeadzoneUnits, UNIT_LABEL)
                f("Скорость рывка", dashSpeed, DEFAULT.dashSpeed, "кл/с")
                f("Длительность рывка", dashDuration, DEFAULT.dashDuration, "с")
                f("Откат рывка", dashCooldown, DEFAULT.dashCooldown, "с")
                f("Цена рывка", dashStaminaCost, DEFAULT.dashStaminaCost, "ед.")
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
                i("Здоровье героя (ОЗ)", heroHpUnits, DEFAULT.heroHpUnits, UNIT_LABEL)
                i("Запас выносливости", heroStaminaUnits, DEFAULT.heroStaminaUnits, UNIT_LABEL)
                i("Реген выносливости", heroStaminaRegenUnits, DEFAULT.heroStaminaRegenUnits, UNIT_LABEL)
                i("Урон героя", heroDamageUnits, DEFAULT.heroDamageUnits, UNIT_LABEL)
                i("Броня героя", heroArmorUnits, DEFAULT.heroArmorUnits, UNIT_LABEL)
                i("Скорость атаки", heroAttackSpeedUnits, DEFAULT.heroAttackSpeedUnits, UNIT_LABEL)
                f("Бонус шанса крита", heroCritChanceBonus, DEFAULT.heroCritChanceBonus, "%")
                i("Сила крита", heroCritDamageUnits, DEFAULT.heroCritDamageUnits, UNIT_LABEL)
                i("Лечение фляги", flaskHealUnits, DEFAULT.flaskHealUnits, UNIT_LABEL)
                i("Доп. заряды фляги", extraFlasks, DEFAULT.extraFlasks, "шт.")
            }
            DevTuningCategory.COMBAT -> {
                i("Дальность удара", meleeRangeUnits, DEFAULT.meleeRangeUnits, UNIT_LABEL)
                i("Шаг вперёд при ударе", meleeLungeUnits, DEFAULT.meleeLungeUnits, UNIT_LABEL)
                i("Отдача (отбрасывание)", knockbackUnits, DEFAULT.knockbackUnits, UNIT_LABEL)
                i("Пауза при ударе", hitStopUnits, DEFAULT.hitStopUnits, UNIT_LABEL)
                f("Окно сброса комбо", comboResetSec, DEFAULT.comboResetSec, "с")
                i("Подвижность при ударе", attackMoveSpeedUnits, DEFAULT.attackMoveSpeedUnits, UNIT_LABEL)
                i("Откаты умений", cooldownUnits, DEFAULT.cooldownUnits, UNIT_LABEL)
                f("Доп. неуязвимость рывка", dashInvulnBonusSec, DEFAULT.dashInvulnBonusSec, "с")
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

        private const val BASE_MOVE_ACCEL = 14.0f
        private const val BASE_MOVE_DECEL = 10.0f
        private const val BASE_TURN_SPEED = 16.0f
        private const val BASE_DEADZONE = 0.10f
        private const val BASE_CAM_SMOOTH = 7.5f
        private const val BASE_CRIT_DAMAGE = 1.65f
        private const val BASE_ATTACK_MOVE_RATIO = 0.42f

        val DEFAULT = DevTuningConfig()

        fun fmt(v: Float): String {
            val s = String.format(Locale.US, "%.2f", v)
            return s.trimEnd('0').trimEnd('.')
        }
    }
}
