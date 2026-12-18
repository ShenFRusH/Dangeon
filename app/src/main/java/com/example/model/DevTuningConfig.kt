package com.example.model

import com.squareup.moshi.JsonClass
import java.util.Locale
import kotlin.math.abs

enum class DevTuningCategory(val title: String, val subtitle: String) {
    MOVEMENT("Движение", "Физика, джойстик, рывок и коллизии"),
    CAMERA("Камера", "Зум, высота, плавность и угол обзора"),
    HERO("Герой", "Характеристики ГГ, броня и фляга"),
    COMBAT("Бой", "Дальность, отдача, комбо и откаты"),
    ENEMIES("Мобы", "Здоровье, урон, скорость и ИИ врагов"),
    ITEMS("Предметы", "Лут, качество, статы, золото и опыт"),
    DUNGEON("Этажи", "Генерация подземелий (следующий этаж)")
}

@JsonClass(generateAdapter = true)
data class DevTuningConfig(
    // Movement & Physics
    val fixedStickSpeed: Boolean = true,
    val moveSpeed: Float = 4.15f,
    val moveAccel: Float = 14.0f,
    val moveDecel: Float = 10.0f,
    val turnSpeed: Float = 16.0f,
    val joystickDeadzone: Float = 0.10f,
    val dashSpeed: Float = 12.2f,
    val dashDuration: Float = 0.22f,
    val dashCooldown: Float = 0.85f,
    val dashStaminaCost: Float = 25f,
    val inputBufferMs: Int = 170,
    val heroRadius: Float = 0.36f,

    // Camera
    val cameraZoom: Float = 1.0f,
    val cameraDistOffset: Float = 9.2f,
    val cameraHeight: Float = 11.4f,
    val cameraSmooth: Float = 7.5f,
    val cameraFovPortrait: Float = 46f,
    val cameraFovLandscape: Float = 33f,
    val cameraShakeMult: Float = 1.0f,

    // Hero stats
    val heroHpMult: Float = 1.0f,
    val heroStaminaMult: Float = 1.0f,
    val heroStaminaRegenMult: Float = 1.0f,
    val heroDamageMult: Float = 1.0f,
    val heroArmorMult: Float = 1.0f,
    val heroAttackSpeedMult: Float = 1.0f,
    val heroCritChanceBonus: Float = 0f,
    val heroCritMult: Float = 1.65f,
    val flaskHealMult: Float = 1.0f,
    val extraFlasks: Int = 0,
    val godMode: Boolean = false,

    // Combat
    val meleeRangeMult: Float = 1.0f,
    val meleeLungeMult: Float = 1.0f,
    val knockbackMult: Float = 1.0f,
    val hitStopMult: Float = 1.0f,
    val comboResetSec: Float = 0.95f,
    val attackMoveSlow: Float = 0.42f,
    val cooldownMult: Float = 1.0f,
    val dashInvulnBonusSec: Float = 0.08f,

    // Enemies & AI
    val enemyHpMult: Float = 1.0f,
    val enemyDamageMult: Float = 1.0f,
    val enemySpeedMult: Float = 1.0f,
    val enemyAggroMult: Float = 1.0f,
    val enemyWindupMult: Float = 1.0f,
    val enemyCooldownMult: Float = 1.0f,
    val enemySpawnMult: Float = 1.0f,

    // Items & Loot
    val itemDropChanceMult: Float = 1.0f,
    val itemQualityBonus: Float = 0.0f,
    val itemStatMult: Float = 1.0f,
    val goldMult: Float = 1.0f,
    val ironMult: Float = 1.0f,
    val xpMult: Float = 1.0f,
    val lootMagnetRadius: Float = 2.2f,

    // Dungeon generation & visibility
    val roomCountDelta: Int = 0,
    val corridorHalfWidth: Int = 1,
    val fogRevealRadius: Float = 7.2f,
    val propCountMult: Float = 1.0f
) {
    fun sanitized(): DevTuningConfig {
        fun clean(v: Float, def: Float, min: Float, max: Float): Float =
            if (v.isFinite()) v.coerceIn(min, max) else def

        return copy(
            moveSpeed = clean(moveSpeed, DEFAULT.moveSpeed, 1.5f, 10.0f),
            moveAccel = clean(moveAccel, DEFAULT.moveAccel, 1.0f, 40.0f),
            moveDecel = clean(moveDecel, DEFAULT.moveDecel, 1.0f, 40.0f),
            turnSpeed = clean(turnSpeed, DEFAULT.turnSpeed, 2.0f, 40.0f),
            joystickDeadzone = clean(joystickDeadzone, DEFAULT.joystickDeadzone, 0.02f, 0.45f),
            dashSpeed = clean(dashSpeed, DEFAULT.dashSpeed, 4.0f, 24.0f),
            dashDuration = clean(dashDuration, DEFAULT.dashDuration, 0.08f, 0.60f),
            dashCooldown = clean(dashCooldown, DEFAULT.dashCooldown, 0.05f, 3.0f),
            dashStaminaCost = clean(dashStaminaCost, DEFAULT.dashStaminaCost, 0f, 80f),
            inputBufferMs = inputBufferMs.coerceIn(40, 400),
            heroRadius = clean(heroRadius, DEFAULT.heroRadius, 0.18f, 0.48f),
            cameraZoom = clean(cameraZoom, DEFAULT.cameraZoom, 0.55f, 2.0f),
            cameraDistOffset = clean(cameraDistOffset, DEFAULT.cameraDistOffset, 4.0f, 18.0f),
            cameraHeight = clean(cameraHeight, DEFAULT.cameraHeight, 4.0f, 22.0f),
            cameraSmooth = clean(cameraSmooth, DEFAULT.cameraSmooth, 1.0f, 25.0f),
            cameraFovPortrait = clean(cameraFovPortrait, DEFAULT.cameraFovPortrait, 24f, 72f),
            cameraFovLandscape = clean(cameraFovLandscape, DEFAULT.cameraFovLandscape, 20f, 65f),
            cameraShakeMult = clean(cameraShakeMult, DEFAULT.cameraShakeMult, 0.0f, 2.5f),
            heroHpMult = clean(heroHpMult, DEFAULT.heroHpMult, 0.2f, 5.0f),
            heroStaminaMult = clean(heroStaminaMult, DEFAULT.heroStaminaMult, 0.2f, 5.0f),
            heroStaminaRegenMult = clean(heroStaminaRegenMult, DEFAULT.heroStaminaRegenMult, 0.2f, 5.0f),
            heroDamageMult = clean(heroDamageMult, DEFAULT.heroDamageMult, 0.2f, 5.0f),
            heroArmorMult = clean(heroArmorMult, DEFAULT.heroArmorMult, 0.0f, 5.0f),
            heroAttackSpeedMult = clean(heroAttackSpeedMult, DEFAULT.heroAttackSpeedMult, 0.4f, 3.0f),
            heroCritChanceBonus = clean(heroCritChanceBonus, DEFAULT.heroCritChanceBonus, -20f, 100f),
            heroCritMult = clean(heroCritMult, DEFAULT.heroCritMult, 1.0f, 4.0f),
            flaskHealMult = clean(flaskHealMult, DEFAULT.flaskHealMult, 0.2f, 3.0f),
            extraFlasks = extraFlasks.coerceIn(-2, 10),
            meleeRangeMult = clean(meleeRangeMult, DEFAULT.meleeRangeMult, 0.5f, 2.5f),
            meleeLungeMult = clean(meleeLungeMult, DEFAULT.meleeLungeMult, 0.0f, 2.5f),
            knockbackMult = clean(knockbackMult, DEFAULT.knockbackMult, 0.0f, 3.0f),
            hitStopMult = clean(hitStopMult, DEFAULT.hitStopMult, 0.0f, 3.0f),
            comboResetSec = clean(comboResetSec, DEFAULT.comboResetSec, 0.3f, 2.5f),
            attackMoveSlow = clean(attackMoveSlow, DEFAULT.attackMoveSlow, 0.0f, 1.0f),
            cooldownMult = clean(cooldownMult, DEFAULT.cooldownMult, 0.1f, 3.0f),
            dashInvulnBonusSec = clean(dashInvulnBonusSec, DEFAULT.dashInvulnBonusSec, 0.0f, 0.5f),
            enemyHpMult = clean(enemyHpMult, DEFAULT.enemyHpMult, 0.1f, 5.0f),
            enemyDamageMult = clean(enemyDamageMult, DEFAULT.enemyDamageMult, 0.1f, 5.0f),
            enemySpeedMult = clean(enemySpeedMult, DEFAULT.enemySpeedMult, 0.2f, 3.0f),
            enemyAggroMult = clean(enemyAggroMult, DEFAULT.enemyAggroMult, 0.2f, 2.5f),
            enemyWindupMult = clean(enemyWindupMult, DEFAULT.enemyWindupMult, 0.3f, 3.0f),
            enemyCooldownMult = clean(enemyCooldownMult, DEFAULT.enemyCooldownMult, 0.3f, 3.0f),
            enemySpawnMult = clean(enemySpawnMult, DEFAULT.enemySpawnMult, 0.0f, 3.0f),
            itemDropChanceMult = clean(itemDropChanceMult, DEFAULT.itemDropChanceMult, 0.0f, 4.0f),
            itemQualityBonus = clean(itemQualityBonus, DEFAULT.itemQualityBonus, -0.5f, 1.5f),
            itemStatMult = clean(itemStatMult, DEFAULT.itemStatMult, 0.2f, 4.0f),
            goldMult = clean(goldMult, DEFAULT.goldMult, 0.0f, 5.0f),
            ironMult = clean(ironMult, DEFAULT.ironMult, 0.0f, 5.0f),
            xpMult = clean(xpMult, DEFAULT.xpMult, 0.1f, 5.0f),
            lootMagnetRadius = clean(lootMagnetRadius, DEFAULT.lootMagnetRadius, 0.5f, 8.0f),
            roomCountDelta = roomCountDelta.coerceIn(-4, 6),
            corridorHalfWidth = corridorHalfWidth.coerceIn(1, 2),
            fogRevealRadius = clean(fogRevealRadius, DEFAULT.fogRevealRadius, 3.0f, 18.0f),
            propCountMult = clean(propCountMult, DEFAULT.propCountMult, 0.0f, 3.0f)
        )
    }

    fun resetCategory(category: DevTuningCategory): DevTuningConfig = when (category) {
        DevTuningCategory.MOVEMENT -> copy(
            fixedStickSpeed = DEFAULT.fixedStickSpeed,
            moveSpeed = DEFAULT.moveSpeed,
            moveAccel = DEFAULT.moveAccel,
            moveDecel = DEFAULT.moveDecel,
            turnSpeed = DEFAULT.turnSpeed,
            joystickDeadzone = DEFAULT.joystickDeadzone,
            dashSpeed = DEFAULT.dashSpeed,
            dashDuration = DEFAULT.dashDuration,
            dashCooldown = DEFAULT.dashCooldown,
            dashStaminaCost = DEFAULT.dashStaminaCost,
            inputBufferMs = DEFAULT.inputBufferMs,
            heroRadius = DEFAULT.heroRadius
        )
        DevTuningCategory.CAMERA -> copy(
            cameraZoom = DEFAULT.cameraZoom,
            cameraDistOffset = DEFAULT.cameraDistOffset,
            cameraHeight = DEFAULT.cameraHeight,
            cameraSmooth = DEFAULT.cameraSmooth,
            cameraFovPortrait = DEFAULT.cameraFovPortrait,
            cameraFovLandscape = DEFAULT.cameraFovLandscape,
            cameraShakeMult = DEFAULT.cameraShakeMult
        )
        DevTuningCategory.HERO -> copy(
            heroHpMult = DEFAULT.heroHpMult,
            heroStaminaMult = DEFAULT.heroStaminaMult,
            heroStaminaRegenMult = DEFAULT.heroStaminaRegenMult,
            heroDamageMult = DEFAULT.heroDamageMult,
            heroArmorMult = DEFAULT.heroArmorMult,
            heroAttackSpeedMult = DEFAULT.heroAttackSpeedMult,
            heroCritChanceBonus = DEFAULT.heroCritChanceBonus,
            heroCritMult = DEFAULT.heroCritMult,
            flaskHealMult = DEFAULT.flaskHealMult,
            extraFlasks = DEFAULT.extraFlasks,
            godMode = DEFAULT.godMode
        )
        DevTuningCategory.COMBAT -> copy(
            meleeRangeMult = DEFAULT.meleeRangeMult,
            meleeLungeMult = DEFAULT.meleeLungeMult,
            knockbackMult = DEFAULT.knockbackMult,
            hitStopMult = DEFAULT.hitStopMult,
            comboResetSec = DEFAULT.comboResetSec,
            attackMoveSlow = DEFAULT.attackMoveSlow,
            cooldownMult = DEFAULT.cooldownMult,
            dashInvulnBonusSec = DEFAULT.dashInvulnBonusSec
        )
        DevTuningCategory.ENEMIES -> copy(
            enemyHpMult = DEFAULT.enemyHpMult,
            enemyDamageMult = DEFAULT.enemyDamageMult,
            enemySpeedMult = DEFAULT.enemySpeedMult,
            enemyAggroMult = DEFAULT.enemyAggroMult,
            enemyWindupMult = DEFAULT.enemyWindupMult,
            enemyCooldownMult = DEFAULT.enemyCooldownMult,
            enemySpawnMult = DEFAULT.enemySpawnMult
        )
        DevTuningCategory.ITEMS -> copy(
            itemDropChanceMult = DEFAULT.itemDropChanceMult,
            itemQualityBonus = DEFAULT.itemQualityBonus,
            itemStatMult = DEFAULT.itemStatMult,
            goldMult = DEFAULT.goldMult,
            ironMult = DEFAULT.ironMult,
            xpMult = DEFAULT.xpMult,
            lootMagnetRadius = DEFAULT.lootMagnetRadius
        )
        DevTuningCategory.DUNGEON -> copy(
            roomCountDelta = DEFAULT.roomCountDelta,
            corridorHalfWidth = DEFAULT.corridorHalfWidth,
            fogRevealRadius = DEFAULT.fogRevealRadius,
            propCountMult = DEFAULT.propCountMult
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
                f("Разгон", moveAccel, DEFAULT.moveAccel)
                f("Торможение (инерция)", moveDecel, DEFAULT.moveDecel)
                f("Скорость поворота", turnSpeed, DEFAULT.turnSpeed)
                f("Мёртвая зона", joystickDeadzone, DEFAULT.joystickDeadzone)
                f("Скорость рывка", dashSpeed, DEFAULT.dashSpeed, "кл/с")
                f("Длительность рывка", dashDuration, DEFAULT.dashDuration, "с")
                f("Откат рывка", dashCooldown, DEFAULT.dashCooldown, "с")
                f("Цена рывка (вын.)", dashStaminaCost, DEFAULT.dashStaminaCost)
                i("Буфер нажатия", inputBufferMs, DEFAULT.inputBufferMs, "мс")
                f("Радиус героя", heroRadius, DEFAULT.heroRadius, "кл.")
            }
            DevTuningCategory.CAMERA -> {
                f("Зум камеры", cameraZoom, DEFAULT.cameraZoom, "×")
                f("Смещение камеры", cameraDistOffset, DEFAULT.cameraDistOffset)
                f("Высота камеры", cameraHeight, DEFAULT.cameraHeight)
                f("Плавность камеры", cameraSmooth, DEFAULT.cameraSmooth)
                f("FOV (портрет)", cameraFovPortrait, DEFAULT.cameraFovPortrait, "°")
                f("FOV (альбом)", cameraFovLandscape, DEFAULT.cameraFovLandscape, "°")
                f("Тряска камеры", cameraShakeMult, DEFAULT.cameraShakeMult, "×")
            }
            DevTuningCategory.HERO -> {
                f("Множитель ОЗ", heroHpMult, DEFAULT.heroHpMult, "×")
                f("Множитель выносливости", heroStaminaMult, DEFAULT.heroStaminaMult, "×")
                f("Реген выносливости", heroStaminaRegenMult, DEFAULT.heroStaminaRegenMult, "×")
                f("Множитель урона", heroDamageMult, DEFAULT.heroDamageMult, "×")
                f("Множитель брони", heroArmorMult, DEFAULT.heroArmorMult, "×")
                f("Скорость атаки", heroAttackSpeedMult, DEFAULT.heroAttackSpeedMult, "×")
                f("Бонус шанса крита", heroCritChanceBonus, DEFAULT.heroCritChanceBonus, "%")
                f("Базовый крит. урон", heroCritMult, DEFAULT.heroCritMult, "×")
                f("Лечение фляги", flaskHealMult, DEFAULT.flaskHealMult, "×")
                i("Доп. заряды фляги", extraFlasks, DEFAULT.extraFlasks)
                b("Неуязвимость", godMode, DEFAULT.godMode)
            }
            DevTuningCategory.COMBAT -> {
                f("Дальность удара", meleeRangeMult, DEFAULT.meleeRangeMult, "×")
                f("Шаг вперёд при ударе", meleeLungeMult, DEFAULT.meleeLungeMult, "×")
                f("Отдача (отбрасывание)", knockbackMult, DEFAULT.knockbackMult, "×")
                f("Пауза при ударе", hitStopMult, DEFAULT.hitStopMult, "×")
                f("Окно сброса комбо", comboResetSec, DEFAULT.comboResetSec, "с")
                f("Скорость во время удара", attackMoveSlow, DEFAULT.attackMoveSlow, "×")
                f("Множитель откатов", cooldownMult, DEFAULT.cooldownMult, "×")
                f("Доп. неуязвимость рывка", dashInvulnBonusSec, DEFAULT.dashInvulnBonusSec, "с")
            }
            DevTuningCategory.ENEMIES -> {
                f("ОЗ врагов", enemyHpMult, DEFAULT.enemyHpMult, "×")
                f("Урон врагов", enemyDamageMult, DEFAULT.enemyDamageMult, "×")
                f("Скорость врагов", enemySpeedMult, DEFAULT.enemySpeedMult, "×")
                f("Дальность агра", enemyAggroMult, DEFAULT.enemyAggroMult, "×")
                f("Время замаха", enemyWindupMult, DEFAULT.enemyWindupMult, "×")
                f("Пауза между атаками", enemyCooldownMult, DEFAULT.enemyCooldownMult, "×")
                f("Кол-во врагов (спавн)", enemySpawnMult, DEFAULT.enemySpawnMult, "×")
            }
            DevTuningCategory.ITEMS -> {
                f("Шанс выпадения", itemDropChanceMult, DEFAULT.itemDropChanceMult, "×")
                f("Бонус качества", itemQualityBonus, DEFAULT.itemQualityBonus)
                f("Сила статов предметов", itemStatMult, DEFAULT.itemStatMult, "×")
                f("Золото", goldMult, DEFAULT.goldMult, "×")
                f("Железная руда", ironMult, DEFAULT.ironMult, "×")
                f("Опыт", xpMult, DEFAULT.xpMult, "×")
                f("Радиус магнита лута", lootMagnetRadius, DEFAULT.lootMagnetRadius, "кл.")
            }
            DevTuningCategory.DUNGEON -> {
                i("Сдвиг числа комнат", roomCountDelta, DEFAULT.roomCountDelta)
                i("Полуширина коридора", corridorHalfWidth, DEFAULT.corridorHalfWidth, "кл.")
                f("Радиус обзора (туман)", fogRevealRadius, DEFAULT.fogRevealRadius, "кл.")
                f("Кол-во ящиков/бочек", propCountMult, DEFAULT.propCountMult, "×")
            }
        }
        return out
    }

    companion object {
        val DEFAULT = DevTuningConfig()

        fun fmt(v: Float): String {
            val s = String.format(Locale.US, "%.2f", v)
            return s.trimEnd('0').trimEnd('.')
        }
    }
}
