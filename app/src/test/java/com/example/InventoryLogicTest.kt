package com.example

import com.example.game.DungeonSimulation
import com.example.game.InputState
import com.example.game.LootAndPerks
import com.example.game.LootKind
import com.example.gl.HeroPreviewController
import com.example.model.EquipSlot
import com.example.model.GearItem
import com.example.model.HeroOrigin
import com.example.model.HudSnapshot
import com.example.model.InventoryState
import com.example.model.ItemRarity
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class InventoryLogicTest {

    @Test
    fun bagCapacityDefaultsToEightAndInventoryStateIncludesVitalsAndXp() {
        assertEquals(8, DungeonSimulation.BAG_CAPACITY)
        assertEquals(8, HudSnapshot().bagCapacity)

        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val inv = sim.getInventoryState()

        assertEquals(8, inv.bagCapacity)
        assertEquals(1, inv.level)
        assertTrue("xpToNext should be positive", inv.xpToNext > 0)
        assertEquals(0, inv.xp)
        assertEquals(inv.stats.maxHp, inv.currentHp)
        assertEquals(1, inv.floorNumber)

        val defaultInv = InventoryState(
            origin = inv.origin,
            level = 1,
            stats = inv.stats,
            weapon = inv.weapon,
            offhand = inv.offhand,
            armor = inv.armor,
            helm = inv.helm,
            bag = emptyList(),
            perks = emptyMap(),
            runGold = 0,
            runIron = 0
        )
        assertEquals(8, defaultInv.bagCapacity)
    }

    @Test
    fun generatedLootPopulatesItemLevelFromFloor() {
        val rng = Random(42)
        for (origin in HeroOrigin.entries) {
            assertEquals(1, LootAndPerks.startingWeapon(origin).itemLevel)
            assertEquals(1, LootAndPerks.startingArmor(origin).itemLevel)
            assertEquals(1, LootAndPerks.startingHelm(origin).itemLevel)
            LootAndPerks.startingOffhand(origin)?.let { assertEquals(1, it.itemLevel) }
        }
        repeat(24) {
            val floor = (it % 7) + 1
            val item = LootAndPerks.generateLoot(floor = floor, qualityBonus = 0.2f, rng = rng)
            assertEquals("Loot on floor $floor should have itemLevel $floor", floor, item.itemLevel)
        }
    }

    @Test
    fun legacyGearItemJsonWithoutItemLevelDefaultsToOne() {
        val moshi = Moshi.Builder().build()
        val adapter = moshi.adapter(GearItem::class.java)
        val legacyJson = """
            {
              "id": "legacy_1",
              "name": "Старый клинок",
              "slot": "WEAPON",
              "rarity": "WORN",
              "damage": 10
            }
        """.trimIndent()
        val decoded = adapter.fromJson(legacyJson)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.itemLevel)
    }

    @Test
    fun dropItemMovesBagItemToFloorWithinPickupRange() {
        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        sim.lootDrops.clear()

        // Unequip helm into bag, then drop it
        val helmId = sim.equippedHelm!!.id
        val afterUnequip = sim.unequipSlot(EquipSlot.HELM)
        assertNull(afterUnequip.helm)
        assertEquals(1, afterUnequip.bag.size)

        val afterDrop = sim.dropItem(helmId)
        assertTrue(afterDrop.bag.isEmpty())
        val dropped = sim.lootDrops.firstOrNull { it.kind == LootKind.GEAR && it.item?.id == helmId }
        assertNotNull("Dropped item should spawn on dungeon floor", dropped)
        val dist = hypot(dropped!!.x - sim.hero.x, dropped.z - sim.hero.z)
        assertTrue("Dropped item must be within pickup range, was $dist", dist <= 1.2f)
    }

    @Test
    fun dropItemSupportsEquippedArmorButProtectsPrimaryWeapon() {
        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        sim.lootDrops.clear()

        val weaponId = sim.equippedWeapon.id
        val afterWeaponDrop = sim.dropItem(weaponId)
        assertEquals("Primary weapon must never be dropped", weaponId, afterWeaponDrop.weapon.id)
        assertTrue(sim.lootDrops.none { it.item?.id == weaponId })

        val armorId = sim.equippedArmor!!.id
        val afterArmorDrop = sim.dropItem(armorId)
        assertNull("Equipped armor should be removable via drop", afterArmorDrop.armor)
        assertTrue(sim.lootDrops.any { it.kind == LootKind.GEAR && it.item?.id == armorId })
    }

    @Test
    fun heroPreviewControllerClampsStageRectAndResetsYaw() {
        val ctrl = HeroPreviewController()
        ctrl.updateStageRect(0.30f, 0.14f, 0.70f, 0.56f)
        assertEquals(0.50f, ctrl.centerNormX, 0.001f)
        assertEquals(0.35f, ctrl.centerNormY, 0.001f)
        assertEquals(0.40f, ctrl.widthNorm, 0.001f)
        assertEquals(0.42f, ctrl.heightNorm, 0.001f)

        ctrl.yawDeg = 145f
        ctrl.resetYaw()
        assertEquals(HeroPreviewController.DEFAULT_YAW_DEG, ctrl.yawDeg, 0.001f)
    }
}
