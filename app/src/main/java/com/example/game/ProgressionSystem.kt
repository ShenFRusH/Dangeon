package com.example.game

import com.example.model.AnvilState
import com.example.model.ComputedHeroStats
import com.example.model.DevTuningConfig
import com.example.model.ForgeUpgradeType
import com.example.model.GearItem
import com.example.model.LevelUpOffer
import com.example.model.PerkId
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Stateless progression, stat-recalculation, level-up offer, and anvil pricing system
 * extracted from [DungeonSimulation].
 *
 * Contract: Pure deterministic functions with explicit parameters and return values.
 * Thread-safety: @ThreadSafe (stateless object, zero shared mutable state).
 */
object ProgressionSystem {
    /** Computes hero stats from explicit inputs without accessing simulation state. */
    fun computeStats(
        baseStr: Int,
        baseAgi: Int,
        baseVit: Int,
        baseEnd: Int,
        weapon: GearItem,
        offhand: GearItem?,
        armor: GearItem?,
        helm: GearItem?,
        perks: List<PerkId>,
        forgeLevels: Map<ForgeUpgradeType, Int>,
        tuning: DevTuningConfig,
        currentLevel: Int,
        pendingLevelUps: Int
    ): ComputedHeroStats = LootAndPerks.computeHeroStats(
        str = baseStr,
        agi = baseAgi,
        vit = baseVit,
        end = baseEnd,
        weapon = weapon,
        offhand = offhand,
        armor = armor,
        helm = helm,
        perks = perks,
        forgeLevels = forgeLevels,
        tuning = tuning,
        level = (currentLevel - pendingLevelUps).coerceAtLeast(1)
    )

    /** Builds the level-up UI offer with perk choices every 3rd level. */
    fun buildLevelUpOffer(
        targetLevel: Int,
        equippedWeapon: GearItem,
        bag: List<GearItem>,
        perks: List<PerkId>,
        rng: Random
    ): LevelUpOffer {
        val ownedWeapons = buildSet {
            equippedWeapon.weaponKind?.let(::add)
            for (item in bag) item.weaponKind?.let(::add)
        }
        return LevelUpOffer(
            newLevel = targetLevel,
            perkChoices = if (targetLevel % 3 == 0) {
                LootAndPerks.rollPerkChoices(perks, rng, ownedWeaponKinds = ownedWeapons, enemyBleedEnabled = false)
            } else {
                emptyList()
            }
        )
    }

    /** Computes current anvil sharpen cost in run gold. */
    fun sharpenCost(sharpenPurchases: Int, floorNumber: Int): Int =
        45 + sharpenPurchases * 35 + (floorNumber - 1) * 18

    /** Computes current anvil forge cost in run gold. */
    fun forgeCost(floorNumber: Int): Int =
        75 + (floorNumber - 1) * 28

    /** Builds an immutable [AnvilState] snapshot from explicit values. */
    fun buildAnvilState(
        restUsed: Boolean,
        sharpenPurchases: Int,
        floorNumber: Int,
        equippedWeapon: GearItem,
        runGold: Int
    ): AnvilState = AnvilState(
        restUsed = restUsed,
        sharpenCost = sharpenCost(sharpenPurchases, floorNumber),
        sharpenBonusPct = 1.5f,
        forgeCost = forgeCost(floorNumber),
        weaponName = equippedWeapon.displayName,
        weaponDamage = equippedWeapon.totalDamage,
        runGold = runGold
    )

    /** Returns a sharpened weapon copy restoring 30% durability capped at max durability. */
    fun sharpenWeapon(weapon: GearItem): GearItem {
        val restoredDur = (weapon.durability + (weapon.maxDurability * 0.30f).roundToInt())
            .coerceAtMost(weapon.maxDurability)
        return weapon.copy(
            sharpenCount = weapon.sharpenCount + 1,
            durability = restoredDur
        )
    }
}
