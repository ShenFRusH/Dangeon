package com.example.game

import com.example.model.ComputedHeroStats
import com.example.model.DevTuningConfig
import com.example.model.EquipSlot
import com.example.model.ForgeUpgradeType
import com.example.model.GearItem
import com.example.model.HeroOrigin
import com.example.model.ItemRarity
import com.example.model.PerkId
import com.example.model.WeaponKind
import java.util.UUID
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

    private val shieldBaseNames = listOf("щит", "баклер", "тарч", "павеза", "экю")
    private val armorBaseNames = listOf("гамбезон", "бригантина", "кольчуга", "кираса", "доспех", "ламелляр")
    private val helmBaseNames = listOf("шлем", "бацинет", "салад", "капеллина", "барбют", "топфхельм")

    fun startingWeapon(origin: HeroOrigin): GearItem = GearItem(
        id = "start_wpn_${origin.name}",
        name = origin.startingWeaponName,
        slot = EquipSlot.WEAPON,
        rarity = ItemRarity.WORN,
        weaponKind = origin.startingWeaponKind,
        damage = origin.startingWeaponDmg,
        critBonusPct = if (origin == HeroOrigin.RANGER) 6 else 0
    )

    fun startingOffhand(origin: HeroOrigin): GearItem? =
        if (origin.hasStartingShield) {
            GearItem(
                id = "start_off_${origin.name}",
                name = origin.startingShieldName,
                slot = EquipSlot.OFFHAND,
                rarity = ItemRarity.WORN,
                armor = origin.startingShieldArmor,
                bonusHp = origin.startingShieldBonusHp
            )
        } else null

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
        val floorScale = 1f + (floor - 1) * 0.16f
        val mult = floorScale * rarity.statMult * tuning.itemStatFactor * (0.88f + rng.nextFloat() * 0.20f)

        val prefix = prefixes[rarity]!!.random(rng)
        val suffix = suffixes[rarity]?.let { if (rng.nextFloat() < 0.7f) " ${it.random(rng)}" else "" } ?: ""

        var bonusStr = 0
        var bonusAgi = 0
        var bonusVit = 0
        var bonusEnd = 0
        val statRolls = when (rarity) {
            ItemRarity.WORN -> 0
            ItemRarity.FORGED -> 1
            ItemRarity.MASTERWORK -> 2
            ItemRarity.RELIC -> 3
        }
        val statAmt = (1 + floor / 3).coerceAtLeast(1)
        repeat(statRolls) {
            when (rng.nextInt(4)) {
                0 -> bonusStr += statAmt
                1 -> bonusAgi += statAmt
                2 -> bonusVit += statAmt
                else -> bonusEnd += statAmt
            }
        }

        val id = UUID.randomUUID().toString()
        return when (slot) {
            EquipSlot.WEAPON -> {
                val kind = WeaponKind.entries.random(rng)
                val base = weaponBaseNames[kind]!!.random(rng)
                val baseDmg = when (kind) {
                    WeaponKind.SWORD -> 8f
                    WeaponKind.AXE -> 11f
                    WeaponKind.MACE -> 10f
                    WeaponKind.SABER -> 9f
                    WeaponKind.HALBERD -> 11f
                }
                val crit = when (kind) {
                    WeaponKind.SABER -> 5 + rarity.ordinal * 3
                    WeaponKind.HALBERD -> 3 + rarity.ordinal * 2
                    else -> when (rarity) {
                        ItemRarity.MASTERWORK -> 4
                        ItemRarity.RELIC -> 7
                        else -> 0
                    }
                }
                GearItem(
                    id = id,
                    name = "$prefix $base$suffix",
                    slot = slot,
                    rarity = rarity,
                    weaponKind = kind,
                    damage = (baseDmg * mult).roundToInt().coerceAtLeast(6),
                    critBonusPct = crit,
                    bonusStr = bonusStr,
                    bonusAgi = bonusAgi,
                    bonusVit = bonusVit,
                    bonusEnd = bonusEnd
                )
            }
            EquipSlot.OFFHAND -> {
                val base = shieldBaseNames.random(rng)
                GearItem(
                    id = id,
                    name = "$prefix $base$suffix",
                    slot = slot,
                    rarity = rarity,
                    armor = (5f * mult).roundToInt().coerceAtLeast(3),
                    bonusHp = (7f * mult).roundToInt(),
                    bonusStr = bonusStr,
                    bonusAgi = bonusAgi,
                    bonusVit = bonusVit,
                    bonusEnd = bonusEnd
                )
            }
            EquipSlot.ARMOR -> {
                val base = armorBaseNames.random(rng)
                GearItem(
                    id = id,
                    name = "$prefix $base$suffix",
                    slot = slot,
                    rarity = rarity,
                    armor = (8f * mult).roundToInt().coerceAtLeast(4),
                    bonusHp = (12f * mult).roundToInt(),
                    bonusStamina = if (rarity.ordinal >= 1) 4 * rarity.ordinal else 0,
                    bonusStr = bonusStr,
                    bonusAgi = bonusAgi,
                    bonusVit = bonusVit,
                    bonusEnd = bonusEnd
                )
            }
            EquipSlot.HELM -> {
                val base = helmBaseNames.random(rng)
                GearItem(
                    id = id,
                    name = "$prefix $base$suffix",
                    slot = slot,
                    rarity = rarity,
                    armor = (4f * mult).roundToInt().coerceAtLeast(2),
                    bonusHp = (6f * mult).roundToInt(),
                    critBonusPct = when (rarity) {
                        ItemRarity.MASTERWORK -> 4
                        ItemRarity.RELIC -> 6
                        else -> 0
                    },
                    bonusStr = bonusStr,
                    bonusAgi = bonusAgi,
                    bonusVit = bonusVit,
                    bonusEnd = bonusEnd
                )
            }
        }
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
        tuning: DevTuningConfig = DevTuningConfig.DEFAULT
    ): ComputedHeroStats {
        val gear = listOfNotNull(weapon, offhand, armor, helm)
        val tStr = str + gear.sumOf { it.bonusStr }
        val tAgi = agi + gear.sumOf { it.bonusAgi }
        val tVit = vit + gear.sumOf { it.bonusVit }
        val tEnd = end + gear.sumOf { it.bonusEnd }

        fun stacks(p: PerkId) = perks.count { it == p }
        fun forge(f: ForgeUpgradeType) = forgeLevels[f] ?: 0

        val baseHp = tuning.baseHp + tVit * tuning.hpPerVit + gear.sumOf { it.bonusHp } + forge(ForgeUpgradeType.FIT_ARMOR) * 15
        val hpMult = 1f + stacks(PerkId.IRON_RESOLVE) * 0.25f
        val maxHp = (baseHp * hpMult).roundToInt().coerceAtLeast(1)

        val maxStamina = (tuning.baseStamina.toFloat() + tEnd * tuning.staminaPerEnd +
            gear.sumOf { it.bonusStamina } + forge(ForgeUpgradeType.DRILL_STAMINA) * 12f)
            .coerceAtLeast(5f)
        val staminaRegen = (tuning.baseStaminaRegen + tEnd * tuning.staminaRegenPerEnd) *
            (1f + forge(ForgeUpgradeType.DRILL_STAMINA) * 0.08f)

        val rawDmg = (weapon.totalDamage + tStr * tuning.damagePerStr).toFloat()
        val dmgMult = (1f + stacks(PerkId.KEEN_EDGE) * 0.18f) *
            (1f + forge(ForgeUpgradeType.TEMPER_STEEL) * 0.08f)
        val dmgMin = (rawDmg * dmgMult * (tuning.damageSpreadMinPct / 100f)).roundToInt().coerceAtLeast(1)
        val dmgMax = (rawDmg * dmgMult * (tuning.damageSpreadMaxPct / 100f)).roundToInt().coerceAtLeast(dmgMin)

        // Armor from END removed per user specification
        val totalArmor = (gear.sumOf { it.armor } +
            forge(ForgeUpgradeType.FIT_ARMOR) * 3 +
            stacks(PerkId.TEMPERED_PLATE) * 14).coerceAtLeast(0)

        val critChance = (tuning.baseCritChancePct + tAgi * tuning.critPerAgiPct +
            gear.sumOf { it.critBonusPct } + stacks(PerkId.COLD_NERVE) * 12f).coerceIn(0f, 100f)
        val critMult = (tuning.baseCritDamagePct / 100f + stacks(PerkId.MORTAL_THRUST) * 0.40f).coerceAtLeast(1f)

        val wpnSpeed = weapon.weaponKind?.speedMult ?: 1f
        val attackSpeedMult = (wpnSpeed * (1f + (tAgi - 4) * (tuning.attackSpeedPerAgiPct / 100f))
            .coerceIn(0.5f, 2.5f)).coerceIn(0.3f, 4.0f)

        val moveSpeed = (tuning.moveSpeed + (tAgi - 4) * tuning.moveSpeedPerAgi) *
            (if (stacks(PerkId.TIRELESS_MARCH) > 0) 1.14f else 1f)

        val satchel = forge(ForgeUpgradeType.FIELD_SATCHEL)
        val extraFlask = if (satchel > 0) satchel / 2 + 1 else 0
        val maxFlasks = (tuning.baseFlasks + extraFlask + stacks(PerkId.SPARE_FLASK)).coerceIn(0, 15)
        val flaskHealAmount = (maxHp * (tuning.flaskHealPct / 100f + satchel * 0.06f)).roundToInt().coerceAtLeast(1)

        val cooldownMult = ((if (stacks(PerkId.WAR_VETERAN) > 0) 0.75f else 1f) * tuning.cooldownFactor)
            .coerceIn(0.05f, 5.0f)
        val dashCost = (tuning.dashStaminaCost * (if (stacks(PerkId.TIRELESS_MARCH) > 0) 0.8f else 1f))
            .coerceAtLeast(0f)
        val lootMult = 1f + forge(ForgeUpgradeType.KEEN_EYE) * 0.15f
        val qualityBonus = forge(ForgeUpgradeType.MASTER_HEARTH) * 0.09f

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
            moveSpeed = moveSpeed.coerceIn(1.0f, 14.0f),
            maxFlasks = maxFlasks,
            flaskHealAmount = flaskHealAmount,
            cooldownMult = cooldownMult,
            dashCost = dashCost,
            lootMult = lootMult,
            qualityBonus = qualityBonus,
            bleedOnHit = stacks(PerkId.DEEP_WOUND),
            healOnKill = stacks(PerkId.BLOOD_FERVOR) * 8,
            heavyImpact = stacks(PerkId.HEAVY_IMPACT) > 0,
            secondWind = stacks(PerkId.SECOND_WIND) > 0,
            str = tStr,
            agi = tAgi,
            vit = tVit,
            end = tEnd
        )
    }

    fun rollPerkChoices(currentPerks: List<PerkId>, rng: Random): List<PerkId> {
        val available = PerkId.entries.filter { perk ->
            currentPerks.count { it == perk } < perk.maxStacks
        }.shuffled(rng)
        if (available.size >= 3) return available.take(3)
        return (available + PerkId.entries.shuffled(rng)).distinct().take(3)
    }
}
