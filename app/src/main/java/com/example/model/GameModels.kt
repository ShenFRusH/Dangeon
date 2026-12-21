package com.example.model

import com.squareup.moshi.JsonClass
import kotlin.math.roundToInt

enum class ScreenRoute {
    MENU,
    CAMP,
    FORGE,
    CHRONICLE,
    SETTINGS,
    GAME
}

enum class HeroOrigin(
    val title: String,
    val roleTag: String,
    val description: String,
    val skillName: String,
    val skillShort: String,
    val skillDesc: String,
    val baseStr: Int,
    val baseAgi: Int,
    val baseVit: Int,
    val baseEnd: Int,
    val skillCooldown: Float,
    val skillStaminaCost: Float,
    val skillStunSec: Float,
    val startingWeaponKind: WeaponKind,
    val startingWeaponName: String,
    val startingWeaponDmg: Int,
    val hasStartingShield: Boolean,
    val startingShieldName: String,
    val startingShieldArmor: Int,
    val startingShieldBonusHp: Int
) {
    MAN_AT_ARMS(
        title = "Латник",
        roleTag = "Стойкость",
        description = "Ветеран крепостной стражи. Тяжёлый меч, щит и крепкая выдержка.",
        skillName = "Удар щитом",
        skillShort = "Щит",
        skillDesc = "Мощный толчок вперёд: урон, отбрасывание и оглушение на 1,2 с.",
        baseStr = 4,
        baseAgi = 6,
        baseVit = 4,
        baseEnd = 5,
        skillCooldown = 4.5f,
        skillStaminaCost = 10f,
        skillStunSec = 1.2f,
        startingWeaponKind = WeaponKind.SWORD,
        startingWeaponName = "Гарнизонный меч",
        startingWeaponDmg = 7,
        hasStartingShield = true,
        startingShieldName = "Обитый каплевидный щит",
        startingShieldArmor = 4,
        startingShieldBonusHp = 8
    ),
    EXECUTIONER(
        title = "Палач",
        roleTag = "Сокрушение",
        description = "Мрачный боец с двуручной секирой. Рвёт строй и вызывает кровотечение.",
        skillName = "Рассекающий вихрь",
        skillShort = "Вихрь",
        skillDesc = "Широкий круговой удар вокруг себя, наносящий кровотечение всем врагам.",
        baseStr = 6,
        baseAgi = 3,
        baseVit = 6,
        baseEnd = 5,
        skillCooldown = 5.5f,
        skillStaminaCost = 34f,
        skillStunSec = 0.35f,
        startingWeaponKind = WeaponKind.AXE,
        startingWeaponName = "Тяжёлая секира палача",
        startingWeaponDmg = 8,
        hasStartingShield = false,
        startingShieldName = "",
        startingShieldArmor = 0,
        startingShieldBonusHp = 0
    ),
    RANGER(
        title = "Следопыт",
        roleTag = "Ловкость",
        description = "Быстрый охотник-разведчик. Частые криты и пробивной арбалет за спиной.",
        skillName = "Тяжёлый болт",
        skillShort = "Болт",
        skillDesc = "Пронзающий стальной болт по прямой, игнорирующий половину брони.",
        baseStr = 5,
        baseAgi = 9,
        baseVit = 5,
        baseEnd = 6,
        skillCooldown = 3.2f,
        skillStaminaCost = 22f,
        skillStunSec = 0f,
        startingWeaponKind = WeaponKind.SABER,
        startingWeaponName = "Тесак егеря",
        startingWeaponDmg = 12,
        hasStartingShield = true,
        startingShieldName = "Малый кулачный баклер",
        startingShieldArmor = 5,
        startingShieldBonusHp = 0
    )
}

enum class WeaponKind(val label: String, val range: Float, val arcDeg: Float, val speedMult: Float) {
    SWORD("Меч", 1.45f, 80f, 1.0f),
    AXE("Секира", 2.05f, 130f, 0.84f),
    MACE("Булава", 1.85f, 105f, 0.92f),
    SABER("Тесак", 1.70f, 110f, 1.16f),
    HALBERD("Алебарда", 2.60f, 90f, 0.80f)
}

enum class ArmorClass(
    val label: String,
    val shortLabel: String,
    val moveSpeedMult: Float,
    val staminaRegenMult: Float,
    val attackSpeedMult: Float,
    val critBonusPct: Int,
    val dashCostMult: Float,
    val armorMult: Float,
    val hpMult: Float,
    val damageTakenMult: Float,
    val buffSummary: String,
    val debuffSummary: String
) {
    LIGHT(
        label = "Лёгкая",
        shortLabel = "Лёг.",
        moveSpeedMult = 1.06f,
        staminaRegenMult = 1.12f,
        attackSpeedMult = 1.00f,
        critBonusPct = 4,
        dashCostMult = 0.90f,
        armorMult = 1.00f,
        hpMult = 1.00f,
        damageTakenMult = 1.10f,
        buffSummary = "+6% подв., +12% реген сил, +4% крит, −10% рывок",
        debuffSummary = "+10% получаемый урон"
    ),
    MEDIUM(
        label = "Средняя",
        shortLabel = "Сред.",
        moveSpeedMult = 0.97f,
        staminaRegenMult = 1.00f,
        attackSpeedMult = 0.97f,
        critBonusPct = 0,
        dashCostMult = 1.00f,
        armorMult = 1.08f,
        hpMult = 1.06f,
        damageTakenMult = 1.00f,
        buffSummary = "+8% броня снаряж., +6% ОЗ",
        debuffSummary = "−3% подв., −3% скор. удара"
    ),
    HEAVY(
        label = "Тяжёлая",
        shortLabel = "Тяж.",
        moveSpeedMult = 0.90f,
        staminaRegenMult = 0.85f,
        attackSpeedMult = 0.92f,
        critBonusPct = 0,
        dashCostMult = 1.15f,
        armorMult = 1.22f,
        hpMult = 1.14f,
        damageTakenMult = 0.90f,
        buffSummary = "+22% броня, +14% ОЗ, −10% получ. урон",
        debuffSummary = "−10% подв., −8% скор. удара, −15% реген, +15% рывок"
    )
}

enum class ArmorSetId(
    val title: String,
    val armorClass: ArmorClass,
    val bonusSummary: String,
    val bonusArmor: Int = 0,
    val bonusHp: Int = 0,
    val bonusStamina: Int = 0,
    val bonusCritPct: Int = 0,
    val bonusCritDmgPct: Int = 0,
    val bonusMoveSpeed: Float = 0f,
    val bonusAttackSpeed: Float = 0f
) {
    SCOUT_LEATHER(
        title = "Дозор егеря",
        armorClass = ArmorClass.LIGHT,
        bonusSummary = "+5% крит, +0.18 подв.",
        bonusCritPct = 5,
        bonusMoveSpeed = 0.18f
    ),
    REAVER_GAMBESON(
        title = "Стёганка наёмника",
        armorClass = ArmorClass.LIGHT,
        bonusSummary = "+10 выносл., +0.05 скор. удара",
        bonusStamina = 10,
        bonusAttackSpeed = 0.05f
    ),
    GARRISON_MAIL(
        title = "Кольчуга стражи",
        armorClass = ArmorClass.MEDIUM,
        bonusSummary = "+12 выносл., +5 броня",
        bonusStamina = 12,
        bonusArmor = 5
    ),
    MERCENARY_SCALE(
        title = "Чешуя ветерана",
        armorClass = ArmorClass.MEDIUM,
        bonusSummary = "+6 броня, +12 ОЗ",
        bonusArmor = 6,
        bonusHp = 12
    ),
    IRON_VOW_PLATE(
        title = "Латы Обета",
        armorClass = ArmorClass.HEAVY,
        bonusSummary = "+18 броня, +18 ОЗ",
        bonusArmor = 18,
        bonusHp = 18
    ),
    EXECUTIONER_PLATE(
        title = "Доспех палача",
        armorClass = ArmorClass.HEAVY,
        bonusSummary = "+12 броня, +12% урон крит.",
        bonusArmor = 12,
        bonusCritDmgPct = 12
    )
}

enum class LoadTier(val label: String, val speedPenaltyPerKg: Float) {
    LIGHT("Лёгкий", 0f),
    MEDIUM("Средний", 0f),
    HEAVY("Тяжёлый", 0.008f),
    OVERLOAD("Перегруз", 0.025f);

    companion object {
        const val LIGHT_LIMIT_KG = 12f
        const val MEDIUM_LIMIT_KG = 22f
        const val HEAVY_LIMIT_KG = 32f

        fun forWeight(kg: Float): LoadTier = when {
            kg <= LIGHT_LIMIT_KG -> LIGHT
            kg <= MEDIUM_LIMIT_KG -> MEDIUM
            kg <= HEAVY_LIMIT_KG -> HEAVY
            else -> OVERLOAD
        }
    }
}

enum class EquipSlot(val label: String) {
    WEAPON("Оружие"),
    OFFHAND("Щит"),
    ARMOR("Доспех"),
    HELM("Шлем")
}

enum class ItemRarity(
    val label: String,
    val statMult: Float,
    val colorHex: Long,
    val salvageGold: Int,
    val salvageIron: Int
) {
    WORN("Поношенное", 1.00f, 0xFF9A9288, 8, 1),
    FORGED("Кованое", 1.22f, 0xFFCBD4DC, 18, 3),
    MASTERWORK("Мастерское", 1.48f, 0xFFD4A244, 38, 7),
    RELIC("Именное", 1.80f, 0xFFD14B3A, 80, 15)
}

@JsonClass(generateAdapter = true)
data class GearItem(
    val id: String,
    val name: String,
    val slot: EquipSlot,
    val rarity: ItemRarity,
    val weaponKind: WeaponKind? = null,
    val damage: Int = 0,
    val armor: Int = 0,
    val bonusHp: Int = 0,
    val bonusStamina: Int = 0,
    val critBonusPct: Int = 0,
    val bonusStr: Int = 0,
    val bonusAgi: Int = 0,
    val bonusVit: Int = 0,
    val bonusEnd: Int = 0,
    val sharpenCount: Int = 0,
    val armorClass: ArmorClass? = null,
    val armorSet: ArmorSetId? = null,
    val weight: Float = 0f,
    val durability: Int = 100,
    val maxDurability: Int = 100,
    val itemLevel: Int = 1
) {
    val durabilityRatio: Float
        get() = if (maxDurability <= 0) 1f else (durability.toFloat() / maxDurability).coerceIn(0f, 1f)

    val durabilityPercent: Int
        get() = (durabilityRatio * 100f).roundToInt()

    val durabilityMult: Float
        get() {
            if (maxDurability <= 0) return 1f
            val r = durabilityRatio
            return when {
                r >= 0.70f -> 1.00f
                r >= 0.35f -> 0.75f + (r - 0.35f) / 0.35f * 0.25f
                r > 0f -> 0.50f + (r / 0.35f) * 0.25f
                else -> 0.35f
            }
        }

    val isDamaged: Boolean get() = maxDurability > 0 && durability < maxDurability
    val isBroken: Boolean get() = maxDurability > 0 && durability <= 0

    val missingDurability: Int get() = (maxDurability - durability).coerceAtLeast(0)
    val repairGoldCost: Int
        get() = if (!isDamaged) 0 else (missingDurability * 0.45f).roundToInt().coerceAtLeast(2)
    val repairIronCost: Int
        get() = if (!isDamaged) 0 else ((missingDurability + 15) / 16).coerceAtLeast(1)

    val rawTotalDamage: Float get() = damage * (1f + sharpenCount * 0.015f) * durabilityMult
    val totalDamage: Int get() = rawTotalDamage.roundToInt()
    val effectiveArmor: Int get() = (armor * durabilityMult).roundToInt()
    val effectiveBonusHp: Int get() = (bonusHp * durabilityMult).roundToInt()
    val effectiveBonusStamina: Int get() = (bonusStamina * durabilityMult).roundToInt()
    val effectiveCritBonusPct: Int get() = (critBonusPct * durabilityMult).roundToInt()
    val displayName: String get() = if (sharpenCount > 0) "$name +$sharpenCount" else name
}

enum class StatAttribute(val label: String, val shortLabel: String, val summary: String) {
    STR("Сила", "СИЛ", "+2 к урону оружия за очко."),
    AGI("Ловкость", "ЛОВ", "+5% к скорости атаки и +0.02 кл/с к бегу за каждое очко выше 4. +2% к шансу крита за очко."),
    VIT("Стойкость", "СТО", "+4 к максимуму ОЗ за очко."),
    END("Выдержка", "ВЫД", "+5 к максимуму выносливости и +1.0 к её восстановлению в секунду за очко.")
}

enum class PerkArchetype(val label: String) {
    STEEL("Сталь / Урон"),
    FORTITUDE("Стойкость / Защита"),
    MOBILITY("Подвижность"),
    BLOOD_CONTROL("Кровь и контроль"),
    TACTICS("Тактика и оружие")
}

enum class PerkId(
    val title: String,
    val description: String,
    val tag: String,
    val maxStacks: Int = 2,
    val archetype: PerkArchetype = PerkArchetype.STEEL,
    val weaponKind: WeaponKind? = null,
    val requiresEnemyBleed: Boolean = false
) {
    // 1–4: Steel / Damage
    KEEN_EDGE("Заточенное лезвие", "+7% к урону. Складывается до 3 раз.", "Урон", 3, PerkArchetype.STEEL),
    COLD_NERVE("Хладнокровие", "+8% к шансу крита (общий предел 50%).", "Крит", 2, PerkArchetype.STEEL),
    MORTAL_THRUST("Смертельный выпад", "+25% к урону критических ударов (предел 250%).", "Крит", 2, PerkArchetype.STEEL),
    EXECUTION("Добивание", "+20% урона по врагам с ОЗ ниже 35%.", "Урон", 2, PerkArchetype.STEEL),

    // 5–8: Fortitude / Defense
    TEMPERED_PLATE("Закалённые пластины", "+9 брони и +5 к максимуму ОЗ.", "Защита", 2, PerkArchetype.FORTITUDE),
    IRON_RESOLVE("Несокрушимость", "+12% к максимуму ОЗ и мгновенное лечение 15%.", "Защита", 2, PerkArchetype.FORTITUDE),
    SPARE_FLASK("Запасная фляга", "+1 к максимуму зарядов фляги и +1 заряд сейчас.", "Припасы", 2, PerkArchetype.FORTITUDE),
    TIGHT_BANDAGE("Тугая повязка", "Фляга и бинт снимают кровотечение; оно слабее на 50%.", "Защита", 1, PerkArchetype.FORTITUDE, requiresEnemyBleed = true),

    // 9–12: Mobility / Stamina
    SECOND_WIND("Второе дыхание", "После рывка выносливость восстанавливается вдвое быстрее 2.5 с.", "Подвижность", 1, PerkArchetype.MOBILITY),
    TIRELESS_MARCH("Неутомимый шаг", "+10% к бегу, рывок стоит на 15% меньше выносливости.", "Подвижность", 1, PerkArchetype.MOBILITY),
    WAR_VETERAN("Бывалый боец", "−20% к откату приёма и боевого клича. Рывок не затронут.", "Тактика", 1, PerkArchetype.MOBILITY),
    DASH_LUNGE("Выпад из рывка", "Первый удар в течение 1 с после рывка: +20% урона.", "Подвижность", 2, PerkArchetype.MOBILITY),

    // 13–16: Blood / Control
    DEEP_WOUND("Глубокая рана", "Удары вызывают кровотечение на 3 с (20% удара в секунду, боссам 50%).", "Кровь", 2, PerkArchetype.BLOOD_CONTROL),
    BLOOD_TRAIL("Кровавый след", "+12% урона по кровоточащим врагам.", "Кровь", 2, PerkArchetype.BLOOD_CONTROL),
    BLOOD_FERVOR("Боевой пыл", "Убийство лечит 2% макс. ОЗ (элитный враг — 6%).", "Выживание", 2, PerkArchetype.BLOOD_CONTROL),
    HEAVY_IMPACT("Тяжёлая поступь", "Легче сбить замах (порог 20%, шанс 75%), +25% отдача. −8% к скорости атаки.", "Контроль", 1, PerkArchetype.BLOOD_CONTROL),

    // 17–24: Tactics & Weapon Specialization
    FENCER("Фехтовальщик", "Меч: окно комбо +0.15 с, 3-й удар комбо сильнее на 0.10.", "Меч", 2, PerkArchetype.TACTICS, WeaponKind.SWORD),
    BUTCHER("Мясник", "Секира: +6% урона за каждого лишнего врага в дуге (до 3), −5% по одной цели.", "Секира", 2, PerkArchetype.TACTICS, WeaponKind.AXE),
    CRUSHER("Крушитель", "Булава: игнорирует 18% брони, 3-й удар оглушает на 0.2 с. −8% к скорости атаки.", "Булава", 2, PerkArchetype.TACTICS, WeaponKind.MACE),
    RAGGED_RHYTHM("Рваный ритм", "Тесак: +6% к скорости атаки; 3-й удар +20% крита, удары 1–2 −5% урона.", "Тесак", 2, PerkArchetype.TACTICS, WeaponKind.SABER),
    POLEARM_BRACE("Упор древка", "Алебарда: +0.25 кл дальности; пронзает вторую цель, −15% ближе 1 кл.", "Алебарда", 2, PerkArchetype.TACTICS, WeaponKind.HALBERD),
    BIG_GAME_HUNTER("Охотник на крупную дичь", "+10% урона по элитным и боссам, −5% по обычным врагам.", "Тактика", 2, PerkArchetype.TACTICS),
    MEASURED_STEP("Выверенный шаг", "Рывок сквозь удар врага: следующий удар за 2 с наносит +40% урона.", "Тактика", 1, PerkArchetype.TACTICS),
    FIELD_CRAFT("Полевая смекалка", "+20% золота, +1 руда с элитных и боссов, ящики чаще дают вещи.", "Добыча", 2, PerkArchetype.TACTICS)
}

enum class ForgeUpgradeType(
    val title: String,
    val description: String,
    val maxLevel: Int,
    val baseGold: Int,
    val baseIron: Int,
    val perLevelSummary: (Int) -> String
) {
    TEMPER_STEEL(
        title = "Закалка стали",
        description = "+8% к урону за уровень (до +64%).",
        maxLevel = 8,
        baseGold = 45,
        baseIron = 6,
        perLevelSummary = { lvl -> "+${lvl * 8}% урона" }
    ),
    FIT_ARMOR(
        title = "Подгонка лат",
        description = "+15 к максимуму ОЗ и +3 к броне за уровень.",
        maxLevel = 8,
        baseGold = 45,
        baseIron = 6,
        perLevelSummary = { lvl -> "+${lvl * 15} ОЗ, +${lvl * 3} брони" }
    ),
    DRILL_STAMINA(
        title = "Выучка бега",
        description = "+12 к выносливости и +8% к её восстановлению за уровень.",
        maxLevel = 6,
        baseGold = 40,
        baseIron = 5,
        perLevelSummary = { lvl -> "+${lvl * 12} сил, +${lvl * 8}% реген" }
    ),
    FIELD_SATCHEL(
        title = "Походная сумка",
        description = "+1 заряд фляги на уровнях 1, 3 и 5. +6% к лечению фляги за уровень.",
        maxLevel = 5,
        baseGold = 60,
        baseIron = 8,
        perLevelSummary = { lvl -> "+${lvl / 2 + (if (lvl > 0) 1 else 0)} заряд, +${lvl * 6}% лечения" }
    ),
    KEEN_EYE(
        title = "Острый глаз",
        description = "+15% к золоту и руде из добычи за уровень (до +90%).",
        maxLevel = 6,
        baseGold = 50,
        baseIron = 5,
        perLevelSummary = { lvl -> "+${lvl * 15}% добычи" }
    ),
    MASTER_HEARTH(
        title = "Именная кузня",
        description = "+9% к качеству добычи за уровень: выше шанс Мастерских и Именных вещей.",
        maxLevel = 6,
        baseGold = 70,
        baseIron = 10,
        perLevelSummary = { lvl -> "+${lvl * 9}% шанс качества" }
    );

    fun goldCostFor(nextLevel: Int): Int = (baseGold * (1.0 + (nextLevel - 1) * 0.65)).toInt()
    fun ironCostFor(nextLevel: Int): Int = (baseIron * (1.0 + (nextLevel - 1) * 0.60)).toInt()
}

enum class Biome(
    val title: String,
    val ambientR: Float, val ambientG: Float, val ambientB: Float,
    val fogR: Float, val fogG: Float, val fogB: Float,
    val floorTintR: Float, val floorTintG: Float, val floorTintB: Float,
    val wallTintR: Float, val wallTintG: Float, val wallTintB: Float,
    val torchR: Float, val torchG: Float, val torchB: Float
) {
    CASEMATE(
        title = "Сырые казематы",
        ambientR = 0.14f, ambientG = 0.16f, ambientB = 0.21f,
        fogR = 0.035f, fogG = 0.035f, fogB = 0.045f,
        floorTintR = 0.90f, floorTintG = 0.92f, floorTintB = 0.96f,
        wallTintR = 0.86f, wallTintG = 0.88f, wallTintB = 0.94f,
        torchR = 1.0f, torchG = 0.68f, torchB = 0.34f
    ),
    ARMORY(
        title = "Оружейные склепы",
        ambientR = 0.19f, ambientG = 0.13f, ambientB = 0.10f,
        fogR = 0.050f, fogG = 0.028f, fogB = 0.022f,
        floorTintR = 0.98f, floorTintG = 0.88f, floorTintB = 0.82f,
        wallTintR = 0.94f, wallTintG = 0.82f, wallTintB = 0.76f,
        torchR = 1.0f, torchG = 0.56f, torchB = 0.24f
    ),
    CITADEL(
        title = "Внутренняя цитадель",
        ambientR = 0.16f, ambientG = 0.12f, ambientB = 0.13f,
        fogR = 0.040f, fogG = 0.020f, fogB = 0.022f,
        floorTintR = 0.88f, floorTintG = 0.84f, floorTintB = 0.86f,
        wallTintR = 0.82f, wallTintG = 0.78f, wallTintB = 0.82f,
        torchR = 1.0f, torchG = 0.62f, torchB = 0.30f
    ),
    CEMETERY(
        title = "Кладбище",
        ambientR = 0.14f, ambientG = 0.16f, ambientB = 0.22f,
        fogR = 0.055f, fogG = 0.060f, fogB = 0.082f,
        floorTintR = 0.90f, floorTintG = 0.88f, floorTintB = 0.86f,
        wallTintR = 0.88f, wallTintG = 0.84f, wallTintB = 0.82f,
        torchR = 1.0f, torchG = 0.60f, torchB = 0.24f
    );

    companion object {
        fun forFloor(floor: Int): Biome = when {
            floor == 1 -> CEMETERY
            floor <= 2 -> CASEMATE
            floor <= 4 -> ARMORY
            else -> CITADEL
        }
    }
}

enum class EnemyKind(
    val title: String,
    val baseHp: Int,
    val baseDamage: Int,
    val armor: Int,
    val moveSpeed: Float,
    val attackRange: Float,
    val windupSec: Float,
    val cooldownSec: Float,
    val radius: Float,
    val scale: Float,
    val xpReward: Int,
    val isRanged: Boolean = false,
    val isBoss: Boolean = false,
    val isElite: Boolean = false,
    val inflictsBleed: Boolean = false
) {
    LOOTER("Мародёр", 44, 9, 2, 2.55f, 1.35f, 0.50f, 1.20f, 0.36f, 0.95f, 18),
    HOUND("Боевой пёс", 34, 8, 1, 3.65f, 1.20f, 0.40f, 1.05f, 0.32f, 0.78f, 16, inflictsBleed = true),
    CROSSBOWMAN("Арбалетчик", 36, 12, 2, 2.05f, 6.8f, 0.95f, 2.30f, 0.35f, 0.96f, 24, isRanged = true),
    ZEALOT("Фанатик", 56, 12, 3, 3.05f, 1.50f, 0.55f, 1.15f, 0.36f, 1.02f, 28, inflictsBleed = true),
    SPEARMAN("Копейщик", 76, 14, 8, 2.25f, 2.25f, 0.70f, 1.40f, 0.40f, 1.05f, 34),
    EXECUTIONER("Кат в латах", 220, 19, 12, 1.85f, 2.05f, 1.00f, 1.90f, 0.48f, 1.30f, 80, isElite = true),
    GRAVEDIGGER("Смотритель", 58, 11, 3, 2.35f, 1.65f, 0.62f, 1.35f, 0.38f, 1.00f, 30),
    ARMORED_GUARD("Охранник в доспехах", 150, 17, 10, 2.05f, 1.95f, 0.85f, 1.65f, 0.44f, 1.16f, 65, isElite = true),
    // Boss base HP preserved (505 / 820) because decision 5.4 was not confirmed
    BOSS_WARDEN("Варден Корвус", 505, 21, 14, 2.15f, 2.35f, 0.90f, 1.60f, 0.62f, 1.58f, 260, isBoss = true),
    BOSS_INQUISITOR("Грегор Кровавый", 820, 27, 18, 2.35f, 2.75f, 0.85f, 1.50f, 0.68f, 1.72f, 400, isBoss = true, inflictsBleed = true)
}

@JsonClass(generateAdapter = true)
data class ActiveRunData(
    val floor: Int,
    val seed: Long,
    val origin: HeroOrigin,
    val level: Int,
    val xp: Int,
    val xpToNext: Int,
    val currentHp: Float,
    val flaskCharges: Int,
    val str: Int,
    val agi: Int,
    val vit: Int,
    val end: Int,
    val runGold: Int,
    val runIron: Int,
    val kills: Int,
    val totalDamageDealt: Int,
    val perks: List<PerkId>,
    val equippedWeapon: GearItem,
    val equippedOffhand: GearItem?,
    val equippedArmor: GearItem?,
    val equippedHelm: GearItem?,
    val bag: List<GearItem>,
    val anvilRestUsed: Boolean = false
)

enum class FloatingTextKind {
    DAMAGE,
    CRIT,
    PLAYER_HIT,
    BLEED,
    HEAL,
    GOLD,
    STATUS
}

data class FloatingTextItem(
    val id: Int,
    val text: String,
    val kind: FloatingTextKind,
    val screenX: Float, // normalized 0..1
    val screenY: Float, // normalized 0..1
    val alpha: Float,
    val scale: Float
)

data class EnemyBarItem(
    val id: Int,
    val screenX: Float,
    val screenY: Float,
    val hpFraction: Float,
    val isElite: Boolean,
    val stunned: Boolean,
    val bleeding: Boolean
)

sealed interface InteractPrompt {
    data class PickupGear(val dropId: Int, val item: GearItem) : InteractPrompt
    data class DescendStairs(val nextFloor: Int, val lockedByBoss: Boolean) : InteractPrompt
    data class OpenChest(val chestId: Int, val guaranteedNextLevel: Boolean) : InteractPrompt
    data class LightTorch(val torchX: Float, val torchZ: Float) : InteractPrompt
}

data class PerfMetricsSnapshot(
    val fps: Int = 0,
    val frameAvgMs: Float = 0f,
    val frameP95Ms: Float = 0f,
    val prepMs: Float = 0f,
    val shadowMs: Float = 0f,
    val opaqueMs: Float = 0f,
    val actorsMs: Float = 0f,
    val transparentMs: Float = 0f,
    val fogMs: Float = 0f,
    val overlaysMs: Float = 0f,
    val shadowDrawCalls: Int = 0,
    val shadowTris: Int = 0,
    val opaqueDrawCalls: Int = 0,
    val opaqueTris: Int = 0,
    val actorsDrawCalls: Int = 0,
    val actorsTris: Int = 0,
    val transparentDrawCalls: Int = 0,
    val transparentTris: Int = 0,
    val fogDrawCalls: Int = 0,
    val fogTris: Int = 0,
    val overlaysDrawCalls: Int = 0,
    val overlaysTris: Int = 0,
    val totalDrawCalls: Int = 0,
    val totalTriangles: Int = 0,
    val visibleObjects: Int = 0,
    val activeDynamicLights: Int = 0,
    val gcCountDelta: Int = 0,
    val allocRateKBPerSec: Float = 0f,
    val simMs: Float = 0f,
    val simSteps: Int = 0,
    val hudBuildMs: Float = 0f,
    val renderCpuMs: Float = 0f,
    val waitMs: Float = 0f,
    val thermalStatusCode: Int = 0,
    val thermalStatusLabel: String = "N/A",
    val usedMemMb: Float = 0f,
    val gcPerMin: Float = 0f,
    val targetFps: Int = 60,
    val simHz: Int = 60,
    val activeQualityMode: String = "max",
    val soakActive: Boolean = false,
    val soakElapsedSec: Int = 0
)

data class Level1DebugSnapshot(
    val seed: Long = 0L,
    val gridWidth: Int = 0,
    val gridHeight: Int = 0,
    val mapMetersW: Float = 0f,
    val mapMetersH: Float = 0f,
    val mapAreaM2: Float = 0f,
    val graveOrientationsSummary: String = "",
    val cryptCellX: Int = 0,
    val cryptCellY: Int = 0,
    val storehouseCellX: Int = 0,
    val storehouseCellY: Int = 0,
    val houndPacksCount: Int = 0,
    val totalHounds: Int = 0,
    val gravediggersCount: Int = 0,
    val totalEnemies: Int = 0,
    val cratesCount: Int = 0,
    val chestsCount: Int = 0,
    val graveBlocksCount: Int = 0,
    val treesCount: Int = 0,
    val enemyDensityPer1000m2: Float = 0f,
    val levelTimerSec: Float = 0f,
    val drawCalls: Int = 0,
    val vramMiB: Float = 0f,
    val insideBuilding: Boolean = false,
    val cryptRoofHide: Float = 0f,
    val storeRoofHide: Float = 0f,
    val activeCutRInner: Float = 0f,
    val activeCutROuter: Float = 0f
)

data class StatBreakdown(
    val baseHp: Int = 0,
    val gearHp: Int = 0,
    val baseArmor: Int = 0,
    val gearArmor: Int = 0,
    val baseStamina: Float = 0f,
    val gearStamina: Float = 0f,
    val baseMoveSpeed: Float = 0f,
    val gearMoveSpeed: Float = 0f,
    val baseDamageAvg: Int = 0,
    val gearDamageAvg: Int = 0,
    val baseAttackSpeed: Float = 1f,
    val gearAttackSpeed: Float = 0f,
    val baseCritChancePct: Float = 0f,
    val gearCritChancePct: Float = 0f,
    val baseCritDmgPct: Int = 150,
    val gearCritDmgPct: Int = 0,
    val totalWeight: Float = 0f,
    val loadTier: LoadTier = LoadTier.LIGHT
)

data class ComputedHeroStats(
    val maxHp: Int,
    val maxStamina: Float,
    val staminaRegen: Float,
    val damageMin: Int,
    val damageMax: Int,
    val armor: Int,
    val critChancePct: Float,
    val critMult: Float,
    val attackSpeedMult: Float,
    val moveSpeed: Float,
    val maxFlasks: Int,
    val flaskHealAmount: Int,
    val cooldownMult: Float,
    val dashCost: Float,
    val lootMult: Float,
    val qualityBonus: Float,
    val bleedOnHit: Int,
    val healOnKill: Int,
    val heavyImpact: Boolean,
    val secondWind: Boolean,
    val str: Int,
    val agi: Int,
    val vit: Int,
    val end: Int,
    val totalWeight: Float = 0f,
    val loadTier: LoadTier = LoadTier.LIGHT,
    val dominantArmorClass: ArmorClass? = null,
    val activeSetBonuses: List<String> = emptyList(),
    val damageTakenMult: Float = 1f,
    val dashCostMult: Float = 1f,
    val breakdown: StatBreakdown = StatBreakdown(),
    val baseDamageBucketPct: Float = 0f,
    val healOnKillPct: Float = 0f,
    val executionStacks: Int = 0,
    val dashLungeStacks: Int = 0,
    val bloodTrailStacks: Int = 0,
    val fencerStacks: Int = 0,
    val butcherStacks: Int = 0,
    val crusherStacks: Int = 0,
    val raggedRhythmStacks: Int = 0,
    val polearmBraceStacks: Int = 0,
    val bigGameHunterStacks: Int = 0,
    val measuredStep: Boolean = false,
    val fieldCraftStacks: Int = 0
)

data class HudSnapshot(
    val floor: Int = 1,
    val biomeTitle: String = Biome.CASEMATE.title,
    val origin: HeroOrigin = HeroOrigin.MAN_AT_ARMS,
    val level: Int = 1,
    val xp: Int = 0,
    val xpToNext: Int = 50,
    val hp: Float = 100f,
    val maxHp: Int = 100,
    val stamina: Float = 100f,
    val maxStamina: Float = 100f,
    val flaskCharges: Int = 3,
    val maxFlasks: Int = 3,
    val runGold: Int = 0,
    val runIron: Int = 0,
    val kills: Int = 0,
    val enemiesRemaining: Int = 0,
    val bagCount: Int = 0,
    val bagCapacity: Int = 8,
    val dashCooldownFrac: Float = 0f,
    val skillCooldownFrac: Float = 0f,
    val cryCooldownFrac: Float = 0f,
    val cryActiveFrac: Float = 0f,
    val canAffordDash: Boolean = true,
    val canAffordSkill: Boolean = true,
    val canAffordAttack: Boolean = true,
    val parryModeActive: Boolean = false,
    val isBlocking: Boolean = false,
    val parryWindowActive: Boolean = false,
    val canAffordParry: Boolean = true,
    val bossName: String? = null,
    val bossHpFrac: Float = 0f,
    val bossMaxHp: Int = 0,
    val bossHp: Int = 0,
    val targetName: String? = null,
    val targetHpFrac: Float = 0f,
    val interactPrompt: InteractPrompt? = null,
    val floatingTexts: List<FloatingTextItem> = emptyList(),
    val enemyBars: List<EnemyBarItem> = emptyList(),
    val damageFlashAlpha: Float = 0f,
    val comboStep: Int = 0,
    val toastMessage: String? = null,
    val hasPendingLevelUp: Boolean = false,
    val heroX: Float = 0f,
    val heroZ: Float = 0f,
    val heroSpeed: Float = 0f,
    val isDashing: Boolean = false,
    val touchingWall: Boolean = false,
    val fps: Int = 0,
    val hasTorch: Boolean = false,
    val torchActive: Boolean = false,
    val torchSwapFrac: Float = 0f,
    val isLevel1PrototypeEnded: Boolean = false,
    val level1FadeAlpha: Float = 0f,
    val level1Debug: Level1DebugSnapshot? = null,
    val perfMetrics: PerfMetricsSnapshot? = null
)

data class LevelUpOffer(
    val newLevel: Int,
    val perkChoices: List<PerkId>
)

data class AnvilState(
    val restUsed: Boolean,
    val sharpenCost: Int,
    val sharpenBonusPct: Float,
    val forgeCost: Int,
    val weaponName: String,
    val weaponDamage: Int,
    val runGold: Int
)

data class InventoryState(
    val origin: HeroOrigin,
    val level: Int,
    val stats: ComputedHeroStats,
    val weapon: GearItem,
    val offhand: GearItem?,
    val armor: GearItem?,
    val helm: GearItem?,
    val bag: List<GearItem>,
    val bagCapacity: Int = 8,
    val perks: Map<PerkId, Int>,
    val runGold: Int,
    val runIron: Int,
    val xp: Int = 0,
    val xpToNext: Int = 50,
    val currentHp: Int = stats.maxHp,
    val currentStamina: Int = stats.maxStamina.roundToInt(),
    val floorNumber: Int = 1,
    val hasTorch: Boolean = false,
    val torchActive: Boolean = false
)

data class RunSummaryData(
    val origin: HeroOrigin,
    val floorReached: Int,
    val kills: Int,
    val totalDamageDealt: Int,
    val goldEarned: Int,
    val ironEarned: Int,
    val causeOfEnd: String,
    val isRetreat: Boolean,
    val bestWeaponName: String
)

sealed interface GameOverlay {
    data object None : GameOverlay
    data object Pause : GameOverlay
    data class Inventory(val state: InventoryState) : GameOverlay
    data class LevelUp(val offer: LevelUpOffer) : GameOverlay
    data class Anvil(val state: AnvilState) : GameOverlay
    data class Summary(val data: RunSummaryData) : GameOverlay
}

enum class AudioEvent {
    SLASH,
    SWING_SWORD,
    SWING_THRUST,
    SWING_SABER,
    SWING_AXE,
    SWING_MACE,
    SWING_HALBERD,
    HIT_FLESH,
    HIT_SWORD,
    HIT_SABER,
    HIT_AXE,
    HIT_MACE,
    HIT_HALBERD,
    HIT_ARMOR,
    HIT_CRIT,
    STEP_BARE,
    STEP_LIGHT,
    STEP_MEDIUM,
    STEP_HEAVY,
    ARMOR_JINGLE_LIGHT,
    ARMOR_JINGLE_CHAIN,
    ARMOR_JINGLE_PLATE,
    SHIELD_BASH,
    WHIRLWIND,
    CROSSBOW,
    WAR_CRY,
    DASH,
    FLASK,
    FLASK_OPEN,
    FLASK_GULP,
    FLASK_EXHALE,
    STAMINA_EMPTY,
    PLAYER_HURT,
    CRATE_BREAK,
    BARREL_BREAK,
    COIN,
    PICKUP_IRON,
    PICKUP_SUPPLY,
    LOOT_GEAR,
    LEVEL_UP,
    ANVIL,
    STAIRS,
    ENEMY_DIE,
    BOSS_SLAM,
    HIT_STONE,
    HIT_METAL_ENV,
    HIT_WOOD_ENV,
    TORCH_CRACKLE,
    WIND_AMBIENT,
    STEP_MUD_LEAVES,
    HOUND_BARK,
    HOUND_LEAP,
    SHOVEL_HIT,
    GATE_BREAK,
    CHEST_OPEN,
    TORCH_EQUIP
}

data class ForgeUpgradeUi(
    val type: ForgeUpgradeType,
    val level: Int,
    val nextGoldCost: Int,
    val nextIronCost: Int,
    val canAfford: Boolean,
    val isMaxed: Boolean
)
