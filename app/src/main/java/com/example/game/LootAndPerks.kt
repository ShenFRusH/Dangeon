package com.example.game

import com.example.model.ArmorClass
import com.example.model.ArmorSetId
import com.example.model.ComputedHeroStats
import com.example.model.DevTuningConfig
import com.example.model.EquipSlot
import com.example.model.ForgeUpgradeType
import com.example.model.GearItem
import com.example.model.HeroOrigin
import com.example.model.ItemRarity
import com.example.model.LoadTier
import com.example.model.PerkId
import com.example.model.StatBreakdown
import com.example.model.WeaponKind
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

object LootAndPerks {
    private val prefixes = mapOf(
        ItemRarity.WORN to listOf("Ржавый", "Побитый", "Старый", "Тусклый", "Ополченский"),
        ItemRarity.FORGED to listOf("Кованый", "Закалённый", "Добротный", "Крепостной", "Строевой"),
        ItemRarity.MASTERWORK to listOf("Мастерский", "Воронёный", "Отборный", "Рыцарский", "Дамасский"),
        ItemRarity.RELIC to listOf("Именной", "Капитанский", "Княжеский", "Чёрный", "Багровый")
    )

    private val suffixes = mapOf(
        ItemRarity.MASTERWORK to listOf("стражи", "ветерана", "наёмника", "гвардии", "севера"),
        ItemRarity.RELIC to listOf("Чёрного Удела", "Железного Обета", "Корвуса", "Осады", "Старого Ордена")
    )

    private val weaponBaseNames = mapOf(
        WeaponKind.SWORD to listOf("меч", "палаш", "полуторник", "клинок"),
        WeaponKind.AXE to listOf("топор", "бердыш", "секира", "колун"),
        WeaponKind.MACE to listOf("булава", "пернач", "шестопёр", "моргенштерн"),
        WeaponKind.SABER to listOf("тесак", "фальшион", "кортелас"),
        WeaponKind.HALBERD to listOf("алебарда", "протазан", "глефа")
    )

    fun startingWeapon(origin: HeroOrigin): GearItem {
        val kind = origin.startingWeaponKind
        val (weight, maxDur) = weaponWeightAndDur(kind, ItemRarity.WORN)
        return GearItem(
            id = "start_wpn_${origin.name}",
            name = origin.startingWeaponName,
            slot = EquipSlot.WEAPON,
            rarity = ItemRarity.WORN,
            weaponKind = kind,
            damage = origin.startingWeaponDmg,
            critBonusPct = if (origin == HeroOrigin.RANGER) 6 else 0,
            weight = weight,
            durability = maxDur,
            maxDurability = maxDur
        )
    }

    fun startingOffhand(origin: HeroOrigin): GearItem? {
        if (!origin.hasStartingShield) return null
        val cls = if (origin == HeroOrigin.RANGER) ArmorClass.LIGHT else ArmorClass.MEDIUM
        val set = if (origin == HeroOrigin.RANGER) ArmorSetId.SCOUT_LEATHER else ArmorSetId.GARRISON_MAIL
        val (weight, maxDur) = slotWeightAndDur(EquipSlot.OFFHAND, cls, ItemRarity.WORN)
        return GearItem(
            id = "start_off_${origin.name}",
            name = origin.startingShieldName,
            slot = EquipSlot.OFFHAND,
            rarity = ItemRarity.WORN,
            armor = origin.startingShieldArmor,
            bonusHp = origin.startingShieldBonusHp,
            armorClass = cls,
            armorSet = set,
            weight = weight,
            durability = maxDur,
            maxDurability = maxDur
        )
    }

    /**
     * Provides one starter piece of each armor class (Light, Medium, Heavy) plus a matching helm
     * in the run bag so the player can test all classes, sets, visuals, and drag-and-drop immediately.
     */
    fun starterBagArmorSamples(origin: HeroOrigin): List<GearItem> {
        val light = createSetItem(
            set = ArmorSetId.SCOUT_LEATHER,
            slot = EquipSlot.ARMOR,
            floor = 1,
            rarity = ItemRarity.WORN,
            idOverride = "starter_light_armor"
        )
        val medium = createSetItem(
            set = ArmorSetId.GARRISON_MAIL,
            slot = EquipSlot.ARMOR,
            floor = 1,
            rarity = ItemRarity.WORN,
            idOverride = "starter_medium_armor"
        )
        val heavy = createSetItem(
            set = ArmorSetId.IRON_VOW_PLATE,
            slot = EquipSlot.ARMOR,
            floor = 1,
            rarity = ItemRarity.WORN,
            idOverride = "starter_heavy_armor"
        )
        val helmSet = when (origin) {
            HeroOrigin.RANGER -> ArmorSetId.SCOUT_LEATHER
            HeroOrigin.EXECUTIONER -> ArmorSetId.EXECUTIONER_PLATE
            HeroOrigin.MAN_AT_ARMS -> ArmorSetId.GARRISON_MAIL
        }
        val helm = createSetItem(
            set = helmSet,
            slot = EquipSlot.HELM,
            floor = 1,
            rarity = ItemRarity.WORN,
            idOverride = "starter_helm"
        )
        return listOf(light, medium, heavy, helm)
    }

    fun weaponWeightAndDur(kind: WeaponKind, rarity: ItemRarity): Pair<Float, Int> {
        val baseW = when (kind) {
            WeaponKind.SWORD -> 2.1f
            WeaponKind.AXE -> 3.4f
            WeaponKind.MACE -> 2.9f
            WeaponKind.SABER -> 1.6f
            WeaponKind.HALBERD -> 4.2f
        }
        val baseDur = when (kind) {
            WeaponKind.SWORD -> 75
            WeaponKind.AXE -> 82
            WeaponKind.MACE -> 92
            WeaponKind.SABER -> 68
            WeaponKind.HALBERD -> 88
        }
        val dur = (baseDur * (1f + rarity.ordinal * 0.16f)).roundToInt()
        return baseW to dur
    }

    fun slotWeightAndDur(slot: EquipSlot, cls: ArmorClass, rarity: ItemRarity): Pair<Float, Int> {
        val baseW = when (slot) {
            EquipSlot.ARMOR -> when (cls) {
                ArmorClass.LIGHT -> 3.8f
                ArmorClass.MEDIUM -> 8.2f
                ArmorClass.HEAVY -> 15.0f
            }
            EquipSlot.HELM -> when (cls) {
                ArmorClass.LIGHT -> 1.1f
                ArmorClass.MEDIUM -> 2.4f
                ArmorClass.HEAVY -> 4.1f
            }
            EquipSlot.OFFHAND -> when (cls) {
                ArmorClass.LIGHT -> 1.6f
                ArmorClass.MEDIUM -> 3.2f
                ArmorClass.HEAVY -> 5.4f
            }
            EquipSlot.WEAPON -> 2.0f
        }
        val baseDur = when (slot) {
            EquipSlot.ARMOR -> when (cls) {
                ArmorClass.LIGHT -> 56
                ArmorClass.MEDIUM -> 85
                ArmorClass.HEAVY -> 125
            }
            EquipSlot.HELM -> when (cls) {
                ArmorClass.LIGHT -> 48
                ArmorClass.MEDIUM -> 72
                ArmorClass.HEAVY -> 105
            }
            EquipSlot.OFFHAND -> when (cls) {
                ArmorClass.LIGHT -> 50
                ArmorClass.MEDIUM -> 78
                ArmorClass.HEAVY -> 115
            }
            EquipSlot.WEAPON -> 75
        }
        val dur = (baseDur * (1f + rarity.ordinal * 0.18f)).roundToInt()
        return baseW to dur
    }

    fun createSetItem(
        set: ArmorSetId,
        slot: EquipSlot,
        floor: Int = 1,
        rarity: ItemRarity = ItemRarity.WORN,
        rng: Random? = null,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT,
        idOverride: String? = null
    ): GearItem {
        require(slot != EquipSlot.WEAPON) { "Use generateLoot for weapons" }
        val cls = set.armorClass
        val floorScale = 1f + (floor - 1) * 0.10f
        val jitter = if (rng != null) 0.90f + rng.nextFloat() * 0.18f else 1.0f
        val mult = floorScale * rarity.statMult * tuning.itemStatFactor * jitter
        val (weight, maxDur) = slotWeightAndDur(slot, cls, rarity)

        val baseArmor = when (slot) {
            EquipSlot.ARMOR -> when (cls) {
                ArmorClass.LIGHT -> 3f
                ArmorClass.MEDIUM -> 8f
                ArmorClass.HEAVY -> 13f
            }
            EquipSlot.HELM -> when (cls) {
                ArmorClass.LIGHT -> 2f
                ArmorClass.MEDIUM -> 4f
                ArmorClass.HEAVY -> 6f
            }
            EquipSlot.OFFHAND -> when (cls) {
                ArmorClass.LIGHT -> 2f
                ArmorClass.MEDIUM -> 5f
                ArmorClass.HEAVY -> 8f
            }
            EquipSlot.WEAPON -> 0f
        }
        val baseHp = when (slot) {
            EquipSlot.ARMOR -> when (cls) {
                ArmorClass.LIGHT -> 4f
                ArmorClass.MEDIUM -> 8f
                ArmorClass.HEAVY -> 14f
            }
            EquipSlot.HELM -> when (cls) {
                ArmorClass.LIGHT -> 2f
                ArmorClass.MEDIUM -> 4f
                ArmorClass.HEAVY -> 7f
            }
            EquipSlot.OFFHAND -> when (cls) {
                ArmorClass.LIGHT -> 2f
                ArmorClass.MEDIUM -> 5f
                ArmorClass.HEAVY -> 8f
            }
            EquipSlot.WEAPON -> 0f
        }
        val bonusStam = when {
            slot == EquipSlot.ARMOR && cls == ArmorClass.LIGHT -> 8 + rarity.ordinal * 4
            slot == EquipSlot.ARMOR && cls == ArmorClass.MEDIUM -> 4 + rarity.ordinal * 3
            slot == EquipSlot.HELM && cls == ArmorClass.LIGHT -> 4 + rarity.ordinal * 2
            else -> 0
        }
        val critPct = when {
            slot == EquipSlot.ARMOR && cls == ArmorClass.LIGHT -> 2 + rarity.ordinal * 2
            slot == EquipSlot.HELM && cls == ArmorClass.LIGHT -> 3 + rarity.ordinal * 2
            slot == EquipSlot.HELM && rarity.ordinal >= 2 -> 3 + (rarity.ordinal - 2) * 2
            else -> 0
        }

        val pieceName = when (set) {
            ArmorSetId.SCOUT_LEATHER -> when (slot) {
                EquipSlot.ARMOR -> "Куртка егеря"
                EquipSlot.HELM -> "Капюшон егеря"
                else -> "Баклер егеря"
            }
            ArmorSetId.REAVER_GAMBESON -> when (slot) {
                EquipSlot.ARMOR -> "Стёганка наёмника"
                EquipSlot.HELM -> "Кожаный койф наёмника"
                else -> "Малый тарч наёмника"
            }
            ArmorSetId.GARRISON_MAIL -> when (slot) {
                EquipSlot.ARMOR -> "Кольчуга стражи"
                EquipSlot.HELM -> "Капеллина стражи"
                else -> "Каплевидный щит стражи"
            }
            ArmorSetId.MERCENARY_SCALE -> when (slot) {
                EquipSlot.ARMOR -> "Чешуйчатый доспех ветерана"
                EquipSlot.HELM -> "Цервельер ветерана"
                else -> "Кованый щит ветерана"
            }
            ArmorSetId.IRON_VOW_PLATE -> when (slot) {
                EquipSlot.ARMOR -> "Кираса Обета"
                EquipSlot.HELM -> "Барбют Обета"
                else -> "Ростовой щит Обета"
            }
            ArmorSetId.EXECUTIONER_PLATE -> when (slot) {
                EquipSlot.ARMOR -> "Бригантина палача"
                EquipSlot.HELM -> "Топфхельм палача"
                else -> "Тяжёлый экю палача"
            }
        }
        val prefix = if (rarity == ItemRarity.WORN) "" else "${prefixes[rarity]!!.let { list -> if (rng != null) list.random(rng) else list.first() }} "

        var bonusStr = 0
        var bonusAgi = 0
        var bonusVit = 0
        var bonusEnd = 0
        if (rng != null && rarity.ordinal > 0) {
            val statAmt = (1 + floor / 3).coerceAtLeast(1)
            repeat(rarity.ordinal) {
                when (rng.nextInt(4)) {
                    0 -> bonusStr += statAmt
                    1 -> bonusAgi += statAmt
                    2 -> bonusVit += statAmt
                    else -> bonusEnd += statAmt
                }
            }
        }

        return GearItem(
            id = idOverride ?: UUID.randomUUID().toString(),
            name = "$prefix$pieceName".trim(),
            slot = slot,
            rarity = rarity,
            armor = (baseArmor * mult).roundToInt().coerceAtLeast(1),
            bonusHp = (baseHp * mult).roundToInt(),
            bonusStamina = bonusStam,
            critBonusPct = critPct,
            bonusStr = bonusStr,
            bonusAgi = bonusAgi,
            bonusVit = bonusVit,
            bonusEnd = bonusEnd,
            armorClass = cls,
            armorSet = set,
            weight = weight,
            durability = maxDur,
            maxDurability = maxDur
        )
    }

    fun generateLoot(
        floor: Int,
        qualityBonus: Float,
        rng: Random,
        minRarity: ItemRarity = ItemRarity.WORN,
        forcedSlot: EquipSlot? = null,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT
    ): GearItem {
        val rarity = rollRarity(floor, qualityBonus + tuning.itemQualityDelta, rng, minRarity)
        val slot = forcedSlot ?: EquipSlot.entries[rng.nextInt(EquipSlot.entries.size)]
        val floorScale = 1f + (floor - 1) * 0.10f
        val mult = floorScale * rarity.statMult * tuning.itemStatFactor * (0.88f + rng.nextFloat() * 0.20f)

        if (slot != EquipSlot.WEAPON) {
            val chosenSet = ArmorSetId.entries[rng.nextInt(ArmorSetId.entries.size)]
            return createSetItem(chosenSet, slot, floor, rarity, rng, tuning)
        }

        val prefix = prefixes[rarity]!!.random(rng)
        val suffix = suffixes[rarity]?.let { if (rng.nextFloat() < 0.7f) " ${it.random(rng)}" else "" } ?: ""

        var bonusStr = 0
        var bonusAgi = 0
        var bonusVit = 0
        var bonusEnd = 0
        val statRolls = rarity.ordinal
        val statAmt = (1 + floor / 3).coerceAtLeast(1)
        repeat(statRolls) {
            when (rng.nextInt(4)) {
                0 -> bonusStr += statAmt
                1 -> bonusAgi += statAmt
                2 -> bonusVit += statAmt
                else -> bonusEnd += statAmt
            }
        }

        val kind = WeaponKind.entries.random(rng)
        val base = weaponBaseNames[kind]!!.random(rng)
        val baseDmg = when (kind) {
            WeaponKind.SWORD -> 9f
            WeaponKind.AXE -> 11f
            WeaponKind.MACE -> 10f
            WeaponKind.SABER -> 8f
            WeaponKind.HALBERD -> 11f
        }
        val crit = when (kind) {
            WeaponKind.SABER -> 4 + rarity.ordinal * 2
            WeaponKind.HALBERD -> 3 + rarity.ordinal * 2
            else -> when (rarity) {
                ItemRarity.MASTERWORK -> 4
                ItemRarity.RELIC -> 7
                else -> 0
            }
        }
        val (weight, maxDur) = weaponWeightAndDur(kind, rarity)
        return GearItem(
            id = UUID.randomUUID().toString(),
            name = "$prefix $base$suffix",
            slot = slot,
            rarity = rarity,
            weaponKind = kind,
            damage = (baseDmg * mult).roundToInt().coerceAtLeast(6),
            critBonusPct = crit,
            bonusStr = bonusStr,
            bonusAgi = bonusAgi,
            bonusVit = bonusVit,
            bonusEnd = bonusEnd,
            weight = weight,
            durability = maxDur,
            maxDurability = maxDur
        )
    }

    private fun rollRarity(floor: Int, qualityBonus: Float, rng: Random, minRarity: ItemRarity): ItemRarity {
        val roll = rng.nextFloat() + qualityBonus + (floor - 1) * 0.035f
        val chosen = when {
            roll > 1.42f -> ItemRarity.RELIC
            roll > 1.08f -> ItemRarity.MASTERWORK
            roll > 0.68f -> ItemRarity.FORGED
            else -> ItemRarity.WORN
        }
        return if (chosen.ordinal < minRarity.ordinal) minRarity else chosen
    }

    fun computeHeroStats(
        str: Int,
        agi: Int,
        vit: Int,
        end: Int,
        weapon: GearItem,
        offhand: GearItem?,
        armor: GearItem?,
        helm: GearItem?,
        perks: List<PerkId>,
        forgeLevels: Map<ForgeUpgradeType, Int>,
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT,
        level: Int = 1
    ): ComputedHeroStats {
        fun stacks(p: PerkId) = perks.count { it == p }.coerceAtMost(p.maxStacks)
        fun forge(f: ForgeUpgradeType) = forgeLevels[f] ?: 0

        val gear = listOfNotNull(weapon, offhand, armor, helm)
        val tStr = str + gear.sumOf { it.bonusStr }
        val tAgi = agi + gear.sumOf { it.bonusAgi }
        val tVit = vit + gear.sumOf { it.bonusVit }
        val tEnd = end + gear.sumOf { it.bonusEnd }

        // Armor class: determined by worn chest armor, falling back to worn helm.
        // Unarmored (no chest armor and no helm) stays null so base stats stay unmodified.
        val dominantArmorClass = armor?.armorClass ?: helm?.armorClass
        val totalWeight = gear.sumOf { it.weight.toDouble() }.toFloat()
        val loadTier = LoadTier.forWeight(totalWeight)

        // Set bonuses: 2+ matching pieces (armor, helm, offhand)
        val setCounts = mutableMapOf<ArmorSetId, Int>()
        for (item in gear) {
            item.armorSet?.let { setCounts[it] = (setCounts[it] ?: 0) + 1 }
        }
        var setArmor = 0
        var setHp = 0
        var setStamina = 0
        var setCritPct = 0
        var setCritDmgPct = 0
        var setMoveSpeed = 0f
        var setAttackSpeed = 0f
        val activeSetBonuses = mutableListOf<String>()
        for ((setId, count) in setCounts) {
            if (count >= 2) {
                setArmor += setId.bonusArmor
                setHp += setId.bonusHp
                setStamina += setId.bonusStamina
                setCritPct += setId.bonusCritPct
                setCritDmgPct += setId.bonusCritDmgPct
                setMoveSpeed += setId.bonusMoveSpeed
                setAttackSpeed += setId.bonusAttackSpeed
                activeSetBonuses.add("«${setId.title}» ($count): ${setId.bonusSummary}")
            }
        }

        val levelHpBonus = (level - 1).coerceAtLeast(0) * 3
        val plateStacks = stacks(PerkId.TEMPERED_PLATE)
        val plateHpBonus = plateStacks * 5
        val ironResolveMult = 1f + stacks(PerkId.IRON_RESOLVE) * 0.12f
        // Additive "Урон%" bucket (forge TEMPER_STEEL kept at +8%/lvl per rejected decision 5.5)
        val baseDamageBucketPct = forge(ForgeUpgradeType.TEMPER_STEEL) * 0.08f + stacks(PerkId.KEEN_EDGE) * 0.07f
        val dmgMult = 1f + baseDamageBucketPct
        val dmgMinFrac = tuning.damageSpreadMinPct / 100f
        val dmgMaxFrac = tuning.damageSpreadMaxPct / 100f
        val tireless = stacks(PerkId.TIRELESS_MARCH) > 0
        val heavyImpact = stacks(PerkId.HEAVY_IMPACT) > 0
        val heavyAtkSpeedMult = if (heavyImpact) 0.92f else 1f
        val fencerActive = if (weapon.weaponKind == WeaponKind.SWORD) stacks(PerkId.FENCER) else 0
        val butcherActive = if (weapon.weaponKind == WeaponKind.AXE) stacks(PerkId.BUTCHER) else 0
        val crusherActive = if (weapon.weaponKind == WeaponKind.MACE) stacks(PerkId.CRUSHER) else 0
        val raggedActive = if (weapon.weaponKind == WeaponKind.SABER) stacks(PerkId.RAGGED_RHYTHM) else 0
        val polearmActive = if (weapon.weaponKind == WeaponKind.HALBERD) stacks(PerkId.POLEARM_BRACE) else 0

        // --- Pure BASE stats (level + attributes + perks + permanent forge, NO gear/weight/class) ---
        val baseMaxHpRaw = tuning.baseHp + vit * tuning.hpPerVit + levelHpBonus + plateHpBonus +
            forge(ForgeUpgradeType.FIT_ARMOR) * 15
        val baseMaxHp = (baseMaxHpRaw * ironResolveMult).roundToInt().coerceAtLeast(1)
        val baseMaxStamina = (tuning.baseStamina.toFloat() + end * tuning.staminaPerEnd +
            forge(ForgeUpgradeType.DRILL_STAMINA) * 12f).coerceAtLeast(5f)
        val baseArmor = (forge(ForgeUpgradeType.FIT_ARMOR) * 3 + plateStacks * 9).coerceAtLeast(0)
        val baseRawDmg = str * tuning.damagePerStr
        val baseDmgMin = (baseRawDmg * dmgMult * dmgMinFrac).roundToInt().coerceAtLeast(0)
        val baseDmgMax = (baseRawDmg * dmgMult * dmgMaxFrac).roundToInt().coerceAtLeast(baseDmgMin)
        val baseDmgAvg = ((baseDmgMin + baseDmgMax) * 0.5f).roundToInt()
        val baseCritChance = (tuning.baseCritChancePct + agi * tuning.critPerAgiPct +
            stacks(PerkId.COLD_NERVE) * 8f).coerceIn(0f, 50f)
        val baseCritDmgPct = (tuning.baseCritDamagePct + stacks(PerkId.MORTAL_THRUST) * 25f)
            .roundToInt().coerceIn(100, 250)
        val baseAttackSpeed = ((1f + (agi - 4) * (tuning.attackSpeedPerAgiPct / 100f)).coerceIn(0.5f, 2.5f) *
            heavyAtkSpeedMult).coerceIn(0.3f, 2.5f)
        val baseMoveSpeed = ((tuning.moveSpeed + (agi - 4) * tuning.moveSpeedPerAgi) *
            (if (tireless) 1.10f else 1f)).coerceIn(1.0f, 14.0f)

        // --- FULL stats (with gear, durability scaling, armor class buffs/debuffs, set bonuses & weight) ---
        val gearArmorRaw = gear.sumOf { it.effectiveArmor } + setArmor
        val classArmorMult = dominantArmorClass?.armorMult ?: 1.0f
        val totalArmor = (baseArmor + (gearArmorRaw * classArmorMult).roundToInt()).coerceAtLeast(0)

        val gearHpRaw = gear.sumOf { it.effectiveBonusHp } + setHp
        val classHpMult = dominantArmorClass?.hpMult ?: 1.0f
        val totalHpPreMult = tuning.baseHp + tVit * tuning.hpPerVit + levelHpBonus + plateHpBonus +
            gearHpRaw + forge(ForgeUpgradeType.FIT_ARMOR) * 15
        val maxHp = (totalHpPreMult * ironResolveMult * classHpMult).roundToInt().coerceAtLeast(1)

        val maxStamina = (tuning.baseStamina.toFloat() + tEnd * tuning.staminaPerEnd +
            gear.sumOf { it.effectiveBonusStamina } + setStamina +
            forge(ForgeUpgradeType.DRILL_STAMINA) * 12f).coerceAtLeast(5f)

        val classRegenMult = dominantArmorClass?.staminaRegenMult ?: 1.0f
        val staminaRegen = (tuning.baseStaminaRegen + tEnd * tuning.staminaRegenPerEnd) *
            (1f + forge(ForgeUpgradeType.DRILL_STAMINA) * 0.08f) * classRegenMult

        val rawDmg = weapon.rawTotalDamage + tStr * tuning.damagePerStr
        val dmgMin = (rawDmg * dmgMult * dmgMinFrac).roundToInt().coerceAtLeast(1)
        val dmgMax = (rawDmg * dmgMult * dmgMaxFrac).roundToInt().coerceAtLeast(dmgMin)
        val totalDmgAvg = ((dmgMin + dmgMax) * 0.5f).roundToInt()

        val classCritBonus = dominantArmorClass?.critBonusPct ?: 0
        val critChance = (tuning.baseCritChancePct + tAgi * tuning.critPerAgiPct +
            gear.sumOf { it.effectiveCritBonusPct } + setCritPct + classCritBonus +
            stacks(PerkId.COLD_NERVE) * 8f).coerceIn(0f, 50f)
        val critDmgPct = (baseCritDmgPct + setCritDmgPct).coerceIn(100, 250)
        val critMult = critDmgPct / 100f

        val wpnSpeed = weapon.weaponKind?.speedMult ?: 1f
        val classAtkSpeedMult = dominantArmorClass?.attackSpeedMult ?: 1.0f
        val wpnPerkAtkSpeedMult = (if (crusherActive > 0) 0.92f else 1f) * (1f + raggedActive * 0.06f)
        val attackSpeedMult = (wpnSpeed * classAtkSpeedMult * heavyAtkSpeedMult * wpnPerkAtkSpeedMult *
            (1f + (tAgi - 4) * (tuning.attackSpeedPerAgiPct / 100f)).coerceIn(0.5f, 2.5f) + setAttackSpeed)
            .coerceIn(0.3f, 2.5f)

        val classMoveMult = dominantArmorClass?.moveSpeedMult ?: 1.0f
        val excessKg = when (loadTier) {
            LoadTier.HEAVY -> (totalWeight - LoadTier.MEDIUM_LIMIT_KG).coerceAtLeast(0f)
            LoadTier.OVERLOAD -> (totalWeight - LoadTier.HEAVY_LIMIT_KG).coerceAtLeast(0f)
            else -> 0f
        }
        val weightPenalty = excessKg * loadTier.speedPenaltyPerKg
        val moveSpeed = (((tuning.moveSpeed + (tAgi - 4) * tuning.moveSpeedPerAgi) *
            (if (tireless) 1.10f else 1f) * classMoveMult) + setMoveSpeed - weightPenalty)
            .coerceIn(1.0f, 14.0f)

        val satchel = forge(ForgeUpgradeType.FIELD_SATCHEL)
        val extraFlask = if (satchel > 0) satchel / 2 + 1 else 0
        val maxFlasks = (tuning.baseFlasks + extraFlask + stacks(PerkId.SPARE_FLASK)).coerceIn(0, 15)
        val flaskHealAmount = (maxHp * (tuning.flaskHealPct / 100f + satchel * 0.06f)).roundToInt().coerceAtLeast(1)

        // Cooldown reduction applies only to skill & war cry (never dash); perk floor is 50% of base.
        val perkCdMult = (if (stacks(PerkId.WAR_VETERAN) > 0) 0.80f else 1f).coerceAtLeast(0.5f)
        val cooldownMult = (perkCdMult * tuning.cooldownFactor).coerceIn(0.05f, 5.0f)
        val classDashMult = dominantArmorClass?.dashCostMult ?: 1.0f
        val rawDashCost = tuning.dashStaminaCost * (if (tireless) 0.85f else 1f) * classDashMult
        val dashCost = (if (tireless) ceil(rawDashCost) else rawDashCost).coerceAtLeast(0f)
        val lootMult = 1f + forge(ForgeUpgradeType.KEEN_EYE) * 0.15f
        val qualityBonus = forge(ForgeUpgradeType.MASTER_HEARTH) * 0.09f
        val healOnKillPct = stacks(PerkId.BLOOD_FERVOR) * 0.02f
        val healOnKill = if (healOnKillPct > 0f) (maxHp * healOnKillPct).roundToInt().coerceAtLeast(1) else 0

        val breakdown = StatBreakdown(
            baseHp = baseMaxHp,
            gearHp = maxHp - baseMaxHp,
            baseArmor = baseArmor,
            gearArmor = totalArmor - baseArmor,
            baseStamina = baseMaxStamina,
            gearStamina = maxStamina - baseMaxStamina,
            baseMoveSpeed = baseMoveSpeed,
            gearMoveSpeed = moveSpeed - baseMoveSpeed,
            baseDamageAvg = baseDmgAvg,
            gearDamageAvg = totalDmgAvg - baseDmgAvg,
            baseAttackSpeed = baseAttackSpeed,
            gearAttackSpeed = attackSpeedMult - baseAttackSpeed,
            baseCritChancePct = baseCritChance,
            gearCritChancePct = critChance - baseCritChance,
            baseCritDmgPct = baseCritDmgPct,
            gearCritDmgPct = critDmgPct - baseCritDmgPct,
            totalWeight = totalWeight,
            loadTier = loadTier
        )

        return ComputedHeroStats(
            maxHp = maxHp,
            maxStamina = maxStamina,
            staminaRegen = staminaRegen,
            damageMin = dmgMin,
            damageMax = dmgMax,
            armor = totalArmor,
            critChancePct = critChance,
            critMult = critMult,
            attackSpeedMult = attackSpeedMult,
            moveSpeed = moveSpeed,
            maxFlasks = maxFlasks,
            flaskHealAmount = flaskHealAmount,
            cooldownMult = cooldownMult,
            dashCost = dashCost,
            lootMult = lootMult,
            qualityBonus = qualityBonus,
            bleedOnHit = stacks(PerkId.DEEP_WOUND),
            healOnKill = healOnKill,
            heavyImpact = heavyImpact,
            secondWind = stacks(PerkId.SECOND_WIND) > 0,
            str = tStr,
            agi = tAgi,
            vit = tVit,
            end = tEnd,
            totalWeight = totalWeight,
            loadTier = loadTier,
            dominantArmorClass = dominantArmorClass,
            activeSetBonuses = activeSetBonuses,
            damageTakenMult = dominantArmorClass?.damageTakenMult ?: 1.0f,
            dashCostMult = classDashMult,
            breakdown = breakdown,
            baseDamageBucketPct = baseDamageBucketPct,
            healOnKillPct = healOnKillPct,
            executionStacks = stacks(PerkId.EXECUTION),
            dashLungeStacks = stacks(PerkId.DASH_LUNGE),
            bloodTrailStacks = stacks(PerkId.BLOOD_TRAIL),
            fencerStacks = fencerActive,
            butcherStacks = butcherActive,
            crusherStacks = crusherActive,
            raggedRhythmStacks = raggedActive,
            polearmBraceStacks = polearmActive,
            bigGameHunterStacks = stacks(PerkId.BIG_GAME_HUNTER),
            measuredStep = stacks(PerkId.MEASURED_STEP) > 0,
            fieldCraftStacks = stacks(PerkId.FIELD_CRAFT)
        )
    }

    fun rollPerkChoices(
        currentPerks: List<PerkId>,
        rng: Random,
        ownedWeaponKinds: Set<WeaponKind> = emptySet(),
        enemyBleedEnabled: Boolean = false
    ): List<PerkId> {
        val available = PerkId.entries.filter { perk ->
            currentPerks.count { it == perk } < perk.maxStacks &&
                (!perk.requiresEnemyBleed || enemyBleedEnabled) &&
                (perk.weaponKind == null || perk.weaponKind in ownedWeaponKinds)
        }.shuffled(rng)
        if (available.isEmpty()) return emptyList()

        val result = ArrayList<PerkId>(3)
        val takenArchetypes = currentPerks.map { it.archetype }.toSet()

        // Guarantee at least one perk from an archetype the player has not picked yet, if available
        val unseen = available.firstOrNull { it.archetype !in takenArchetypes }
        if (unseen != null) {
            result.add(unseen)
        }

        // Fill up to 3 with at most one weapon-specific perk per offer
        for (perk in available) {
            if (result.size >= 3) break
            if (perk in result) continue
            if (perk.weaponKind != null && result.any { it.weaponKind != null }) continue
            result.add(perk)
        }

        // Relax the single-weapon-perk cap only if fewer than 3 choices remain
        if (result.size < 3) {
            for (perk in available) {
                if (result.size >= 3) break
                if (perk !in result) result.add(perk)
            }
        }
        return result
    }
}
