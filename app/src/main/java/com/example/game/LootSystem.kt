package com.example.game

import com.example.model.DevTuningConfig
import com.example.model.GearItem
import kotlin.math.roundToInt

/**
 * Pure result of attempting to repair a single [GearItem].
 */
data class RepairOutcome(
    val repairedItem: GearItem,
    val ironSpent: Int,
    val goldSpent: Int
)

/**
 * Pure result of salvaging a [GearItem].
 */
data class SalvageOutcome(
    val goldGained: Int,
    val ironGained: Int
)

/**
 * Stateless inventory, repair, and salvage helper system extracted from [DungeonSimulation].
 *
 * Contract: Pure calculations on explicit inputs; mutates no external simulation fields.
 * Thread-safety: @ThreadSafe (stateless object).
 */
object LootSystem {
    /**
     * Attempts to repair [item] preferring run iron over run gold.
     * Returns null if undamaged or insufficient currency.
     */
    fun tryRepair(item: GearItem, availableIron: Int, availableGold: Int): RepairOutcome? {
        if (!item.isDamaged) return null
        val ironCost = item.repairIronCost
        val goldCost = item.repairGoldCost
        return when {
            availableIron >= ironCost -> RepairOutcome(
                repairedItem = item.copy(durability = item.maxDurability),
                ironSpent = ironCost,
                goldSpent = 0
            )
            availableGold >= goldCost -> RepairOutcome(
                repairedItem = item.copy(durability = item.maxDurability),
                ironSpent = 0,
                goldSpent = goldCost
            )
            else -> null
        }
    }

    /**
     * Computes gold and iron salvage yields for [item] at [floorNumber] with [tuning].
     */
    fun computeSalvage(item: GearItem, floorNumber: Int, tuning: DevTuningConfig): SalvageOutcome {
        val gold = (item.rarity.salvageGold * (1f + (floorNumber - 1) * 0.08f) * tuning.goldFactor)
            .roundToInt()
            .coerceAtLeast(0)
        val iron = (item.rarity.salvageIron * tuning.ironFactor)
            .roundToInt()
            .coerceAtLeast(0)
        return SalvageOutcome(goldGained = gold, ironGained = iron)
    }
}
