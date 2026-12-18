package com.example

import com.example.game.DungeonGenerator
import com.example.game.DungeonSimulation
import com.example.game.InputState
import com.example.game.LootAndPerks
import com.example.model.DevTuningCategory
import com.example.model.DevTuningConfig
import com.example.model.ForgeUpgradeType
import com.example.model.HeroOrigin
import com.example.model.ItemRarity
import com.example.model.PerkId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class DungeonAndRpgTest {
    @Test
    fun dungeonIsConnectedAndSafeAcrossFloors() {
        for (floorNum in 1..9) {
            val floor = DungeonGenerator.generate(floorNum, seed = 123456L)
            val sx = floor.spawnX.toInt()
            val sz = floor.spawnZ.toInt()
            assertTrue("Spawn walkable on floor $floorNum", floor.isWalkable(sx, sz))

            // BFS reachability from spawn
            val visited = BooleanArray(floor.width * floor.height)
            val queue = ArrayDeque<Pair<Int, Int>>()
            visited[sz * floor.width + sx] = true
            queue.add(sx to sz)
            while (queue.isNotEmpty()) {
                val (cx, cz) = queue.removeFirst()
                for ((dx, dz) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = cx + dx
                    val nz = cz + dz
                    if (nx in 0 until floor.width && nz in 0 until floor.height) {
                        val idx = nz * floor.width + nx
                        if (!visited[idx] && floor.isWalkable(nx, nz)) {
                            visited[idx] = true
                            queue.add(nx to nz)
                        }
                    }
                }
            }

            val stx = floor.stairsX.toInt()
            val stz = floor.stairsZ.toInt()
            assertTrue("Stairs reachable on floor $floorNum", visited[stz * floor.width + stx])

            floor.anvil?.let { anvil ->
                assertTrue("Anvil reachable on floor $floorNum", visited[anvil.z.toInt() * floor.width + anvil.x.toInt()])
            }

            // Spawn room safe radius
            for (e in floor.enemies) {
                assertTrue(
                    "Enemy not on top of spawn on floor $floorNum",
                    hypot(e.x - floor.spawnX, e.z - floor.spawnZ) > 3.2f
                )
            }

            // Boss present every 3rd floor
            val hasBoss = floor.enemies.any { it.kind.isBoss }
            assertEquals("Boss flag matches floor $floorNum", floorNum % 3 == 0, hasBoss)
        }
    }

    @Test
    fun heroStatsScaleWithForgeAndPerks() {
        for (origin in HeroOrigin.entries) {
            val wpn = LootAndPerks.startingWeapon(origin)
            val off = LootAndPerks.startingOffhand(origin)
            val base = LootAndPerks.computeHeroStats(
                origin.baseStr, origin.baseAgi, origin.baseVit, origin.baseEnd,
                wpn, off, null, null, emptyList(), emptyMap()
            )
            val upgraded = LootAndPerks.computeHeroStats(
                origin.baseStr + 2, origin.baseAgi + 1, origin.baseVit + 2, origin.baseEnd + 1,
                wpn, off, null, null,
                listOf(PerkId.KEEN_EDGE, PerkId.IRON_RESOLVE, PerkId.SPARE_FLASK),
                mapOf(ForgeUpgradeType.TEMPER_STEEL to 4, ForgeUpgradeType.FIT_ARMOR to 3)
            )
            assertTrue(upgraded.maxHp > base.maxHp)
            assertTrue(upgraded.damageMax > base.damageMax)
            assertTrue(upgraded.armor > base.armor)
            assertTrue(upgraded.maxFlasks > base.maxFlasks)
        }
    }

    @Test
    fun lootGeneratorRespectsMinRarity() {
        val rng = Random(99)
        repeat(40) {
            val item = LootAndPerks.generateLoot(floor = 4, qualityBonus = 0.1f, rng = rng, minRarity = ItemRarity.MASTERWORK)
            assertTrue(item.rarity.ordinal >= ItemRarity.MASTERWORK.ordinal)
            assertTrue(item.name.isNotBlank())
        }
    }

    @Test
    fun sandboxArenaIsEnclosedAndEnemyFree() {
        val arena = DungeonGenerator.generateSandbox()
        assertEquals(18, arena.width)
        assertEquals(18, arena.height)
        assertTrue(arena.enemies.isEmpty())
        assertTrue(arena.braziers.isEmpty())
        assertTrue(arena.props.isEmpty())
        assertTrue(arena.isWalkable(arena.spawnX.toInt(), arena.spawnZ.toInt()))
        // Outer perimeter fully sealed
        for (i in 0 until arena.width) {
            assertTrue(!arena.isWalkable(i, 0))
            assertTrue(!arena.isWalkable(i, arena.height - 1))
            assertTrue(!arena.isWalkable(0, i))
            assertTrue(!arena.isWalkable(arena.width - 1, i))
        }
        // Central pillar and 2-tile passage exist
        assertTrue(!arena.isWalkable(8, 8))
        assertTrue(!arena.isWalkable(12, 7))
        assertTrue(arena.isWalkable(13, 7))
        assertTrue(arena.isWalkable(14, 7))
        assertTrue(!arena.isWalkable(15, 7))
    }

    @Test
    fun fixedStickSpeedAcceleratesAndHasStoppingInertia() {
        val input = InputState()
        val sim = DungeonSimulation(input)
        val cfg = DevTuningConfig.DEFAULT.copy(
            fixedStickSpeed = true,
            moveSpeed = 2.2f,
            moveSpeedPerAgi = 0f,
            moveAccel = 5.0f,
            moveDecel = 5.0f,
            joystickDeadzone = 0.20f
        )
        sim.updateTuning(cfg)
        sim.startSandbox()
        fun speed(): Float = sim.buildHudSnapshot { _, _, _ -> null }.heroSpeed

        // Inside deadzone: stays completely still
        input.setMove(0f, -0.10f)
        repeat(5) { sim.step(0.016f) }
        assertEquals(0f, speed(), 0.001f)

        // Slight deflection past deadzone ramps up linearly (5.0 * 0.016 = 0.08 кл/с after 1 step)
        input.setMove(0f, -0.25f)
        sim.step(0.016f)
        val afterOneStep = speed()
        assertTrue("Expected gradual acceleration, got $afterOneStep", afterOneStep > 0.05f && afterOneStep < cfg.moveSpeed * 0.2f)

        repeat(50) { sim.step(0.016f) }
        val cruiseSpeed = speed()
        assertEquals(
            "Slight deflection should reach full fixed move speed",
            cfg.moveSpeed,
            cruiseSpeed,
            0.1f
        )

        // Releasing stick keeps stopping inertia, then settles cleanly to 0
        input.setMove(0f, 0f)
        repeat(2) { sim.step(0.016f) }
        val afterRelease = speed()
        assertTrue("Expected stopping inertia after release, got $afterRelease", afterRelease > 1.5f && afterRelease < cruiseSpeed)

        repeat(50) { sim.step(0.016f) }
        assertEquals(0f, speed(), 0.001f)
    }

    @Test
    fun devTuningSanitizesAndAppliesUnits() {
        val dirty = DevTuningConfig.DEFAULT.copy(
            moveSpeed = Float.NaN,
            moveAccel = 999f,
            moveDecel = -5f,
            heroRadius = 2.0f,
            cameraZoomUnits = 200,
            enemyHpUnits = 0
        )
        val clean = dirty.sanitized()
        assertEquals(DevTuningConfig.DEFAULT.moveSpeed, clean.moveSpeed, 0.001f)
        assertEquals(60f, clean.moveAccel, 0.001f)
        assertEquals(0.5f, clean.moveDecel, 0.001f)
        assertEquals(0.48f, clean.heroRadius, 0.001f)
        assertEquals(40, clean.cameraZoomUnits)
        assertEquals(2, clean.enemyHpUnits)
        assertEquals(8, DungeonSimulation.BAG_CAPACITY)

        val edited = DevTuningConfig.DEFAULT.copy(moveSpeed = 6.0f, baseHp = 30)
        assertEquals(2, edited.diffCount())
        assertEquals(1, edited.diffCount(DevTuningCategory.MOVEMENT))
        val resetMove = edited.resetCategory(DevTuningCategory.MOVEMENT)
        assertEquals(DevTuningConfig.DEFAULT.moveSpeed, resetMove.moveSpeed, 0.001f)
        assertEquals(30, resetMove.baseHp)
        assertEquals(1, resetMove.diffCount())

        // Verify Level-1 MAN_AT_ARMS exact stats from spec
        val origin = HeroOrigin.MAN_AT_ARMS
        val wpn = LootAndPerks.startingWeapon(origin)
        val off = LootAndPerks.startingOffhand(origin)
        val baseStats = LootAndPerks.computeHeroStats(
            origin.baseStr, origin.baseAgi, origin.baseVit, origin.baseEnd,
            wpn, off, null, null, emptyList(), emptyMap(), DevTuningConfig.DEFAULT
        )
        assertEquals(31, baseStats.maxHp) // 15 + 4*2 + 8 shield bonus HP
        assertEquals(45f, baseStats.maxStamina, 0.01f) // 20 + 5*5
        assertEquals(12.5f, baseStats.staminaRegen, 0.01f) // 5 + 5*1.5
        assertEquals(4, baseStats.armor) // Shield only, no armor from END
        assertEquals(13, baseStats.damageMin) // (7 + 4*2) * 0.85 rounded = 13
        assertEquals(15, baseStats.damageMax) // 7 + 4*2 = 15
        assertEquals(20f, baseStats.critChancePct, 0.01f) // 5 + 6*2.5
        assertEquals(1.5f, baseStats.critMult, 0.01f)
        assertEquals(2.24f, baseStats.moveSpeed, 0.01f) // 2.2 + (6-4)*0.02
        assertEquals(1.10f, baseStats.attackSpeedMult, 0.01f) // 1.0 * (1 + (6-4)*0.05)
        assertEquals(3, baseStats.maxFlasks)
        assertEquals(8, baseStats.flaskHealAmount) // 25% of 31 rounded = 8

        // Verify EXECUTIONER has 0 armor (no armor from END)
        val exec = HeroOrigin.EXECUTIONER
        val execStats = LootAndPerks.computeHeroStats(
            exec.baseStr, exec.baseAgi, exec.baseVit, exec.baseEnd,
            LootAndPerks.startingWeapon(exec), LootAndPerks.startingOffhand(exec),
            null, null, emptyList(), emptyMap(), DevTuningConfig.DEFAULT
        )
        assertEquals(0, execStats.armor)
    }

    @Test
    fun dashDirectionStandingBackAndWalkingFacing() {
        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        sim.startSandbox()

        // Default hero yaw faces (-X, -Z) up-screen
        val startYaw = sim.hero.yaw
        val fx = kotlin.math.sin(startYaw)
        val fz = kotlin.math.cos(startYaw)
        val startX = sim.hero.x
        val startZ = sim.hero.z

        // Standing dash goes BACKWARD while keeping facing direction
        input.triggerDash()
        repeat(5) { sim.step(0.016f) }
        val backDx = sim.hero.x - startX
        val backDz = sim.hero.z - startZ
        assertTrue("Expected backward dash, got dot=${backDx * fx + backDz * fz}", backDx * fx + backDz * fz < -0.1f)
        assertEquals("Hero should keep facing forward during backstep", startYaw, sim.hero.yaw, 0.001f)

        // Reset and walk with stick pointing screen-right; dash should follow hero.yaw, NOT stick direction
        sim.resetSandbox()
        val walkYaw = sim.hero.yaw
        val wfx = kotlin.math.sin(walkYaw)
        val wfz = kotlin.math.cos(walkYaw)
        input.setMove(1f, 0f)
        sim.step(0.016f) // tiny turn at 40°/s
        val yawBeforeDash = sim.hero.yaw
        val bx = sim.hero.x
        val bz = sim.hero.z
        input.triggerDash()
        repeat(4) { sim.step(0.016f) }
        val moveDx = sim.hero.x - bx
        val moveDz = sim.hero.z - bz
        val len = hypot(moveDx, moveDz)
        assertTrue("Expected forward movement on dash", len > 0.1f)
        val alignedDot = (moveDx / len) * kotlin.math.sin(yawBeforeDash) + (moveDz / len) * kotlin.math.cos(yawBeforeDash)
        assertTrue("Walking dash should follow facing yaw, got dot=$alignedDot (orig dot=${wfx * kotlin.math.sin(yawBeforeDash) + wfz * kotlin.math.cos(yawBeforeDash)})", alignedDot > 0.96f)
    }

    @Test
    fun hardcoreItemBalanceApplied() {
        assertEquals(1.00f, ItemRarity.WORN.statMult, 0.001f)
        assertEquals(1.22f, ItemRarity.FORGED.statMult, 0.001f)
        assertEquals(1.48f, ItemRarity.MASTERWORK.statMult, 0.001f)
        assertEquals(1.80f, ItemRarity.RELIC.statMult, 0.001f)
        assertEquals(8, ItemRarity.WORN.salvageGold)
        assertEquals(1, ItemRarity.WORN.salvageIron)

        val sharpened = LootAndPerks.startingWeapon(HeroOrigin.MAN_AT_ARMS).copy(sharpenCount = 2)
        assertEquals(7f * 1.03f, sharpened.rawTotalDamage, 0.001f)
        assertEquals(1.2f, com.example.model.WeaponKind.SWORD.range, 0.001f)
        assertEquals(0.50f, DevTuningConfig.DEFAULT.attackDurStep12Sec, 0.001f)
        assertEquals(0.85f, DevTuningConfig.DEFAULT.attackDurStep3Sec, 0.001f)
    }

    @Test
    fun armorClassesSetsDurabilityAndBreakdownWork() {
        val origin = HeroOrigin.MAN_AT_ARMS
        val wpn = LootAndPerks.startingWeapon(origin)
        val off = LootAndPerks.startingOffhand(origin)
        val unarmored = LootAndPerks.computeHeroStats(
            origin.baseStr, origin.baseAgi, origin.baseVit, origin.baseEnd,
            wpn, off, null, null, emptyList(), emptyMap()
        )
        assertEquals(null, unarmored.dominantArmorClass)
        assertEquals(1.0f, unarmored.damageTakenMult, 0.001f)

        // All 6 base armor sets cover 2 Light, 2 Medium, 2 Heavy
        val sets = com.example.model.ArmorSetId.entries
        assertEquals(6, sets.size)
        assertEquals(2, sets.count { it.armorClass == com.example.model.ArmorClass.LIGHT })
        assertEquals(2, sets.count { it.armorClass == com.example.model.ArmorClass.MEDIUM })
        assertEquals(2, sets.count { it.armorClass == com.example.model.ArmorClass.HEAVY })

        // Light armor buffs speed/regen/crit but increases damage taken
        val lightChest = LootAndPerks.createSetItem(com.example.model.ArmorSetId.SCOUT_LEATHER, com.example.model.EquipSlot.ARMOR)
        val lightStats = LootAndPerks.computeHeroStats(
            origin.baseStr, origin.baseAgi, origin.baseVit, origin.baseEnd,
            wpn, off, lightChest, null, emptyList(), emptyMap()
        )
        assertEquals(com.example.model.ArmorClass.LIGHT, lightStats.dominantArmorClass)
        assertTrue(lightStats.moveSpeed > unarmored.moveSpeed)
        assertTrue(lightStats.staminaRegen > unarmored.staminaRegen)
        assertTrue(lightStats.critChancePct > unarmored.critChancePct)
        assertTrue(lightStats.damageTakenMult > 1.0f)

        // Heavy armor + matching helm triggers set bonus, raises armor/HP, slows movement & attack speed
        val heavyChest = LootAndPerks.createSetItem(com.example.model.ArmorSetId.IRON_VOW_PLATE, com.example.model.EquipSlot.ARMOR)
        val heavyHelm = LootAndPerks.createSetItem(com.example.model.ArmorSetId.IRON_VOW_PLATE, com.example.model.EquipSlot.HELM)
        val heavyStats = LootAndPerks.computeHeroStats(
            origin.baseStr, origin.baseAgi, origin.baseVit, origin.baseEnd,
            wpn, off, heavyChest, heavyHelm, emptyList(), emptyMap()
        )
        assertEquals(com.example.model.ArmorClass.HEAVY, heavyStats.dominantArmorClass)
        assertTrue(heavyStats.activeSetBonuses.isNotEmpty())
        assertTrue(heavyStats.armor > unarmored.armor)
        assertTrue(heavyStats.maxHp > unarmored.maxHp)
        assertTrue(heavyStats.moveSpeed < unarmored.moveSpeed)
        assertTrue(heavyStats.attackSpeedMult < unarmored.attackSpeedMult)
        assertTrue(heavyStats.damageTakenMult < 1.0f)
        assertTrue(heavyStats.dashCost > unarmored.dashCost)

        // StatBreakdown invariant: base + gear == total
        val b = heavyStats.breakdown
        assertEquals(heavyStats.maxHp, b.baseHp + b.gearHp)
        assertEquals(heavyStats.armor, b.baseArmor + b.gearArmor)
        assertEquals(heavyStats.maxStamina, b.baseStamina + b.gearStamina, 0.01f)
        assertEquals(heavyStats.moveSpeed, b.baseMoveSpeed + b.gearMoveSpeed, 0.01f)
        assertEquals(heavyStats.attackSpeedMult, b.baseAttackSpeed + b.gearAttackSpeed, 0.01f)
        assertEquals(heavyStats.critChancePct, b.baseCritChancePct + b.gearCritChancePct, 0.01f)
        assertEquals((heavyStats.critMult * 100f).toInt(), b.baseCritDmgPct + b.gearCritDmgPct)

        // Durability degradation lowers weapon damage & armor cleanly
        val halfDurWpn = wpn.copy(durability = wpn.maxDurability / 2)
        val brokenWpn = wpn.copy(durability = 0)
        assertTrue(halfDurWpn.rawTotalDamage < wpn.rawTotalDamage)
        assertTrue(brokenWpn.rawTotalDamage < halfDurWpn.rawTotalDamage)
        assertEquals(0.35f, brokenWpn.durabilityMult, 0.001f)

        val brokenChest = heavyChest.copy(durability = 0)
        val brokenHeavyStats = LootAndPerks.computeHeroStats(
            origin.baseStr, origin.baseAgi, origin.baseVit, origin.baseEnd,
            wpn, off, brokenChest, heavyHelm, emptyList(), emptyMap()
        )
        assertTrue(brokenHeavyStats.armor < heavyStats.armor)
        assertTrue(brokenHeavyStats.maxHp < heavyStats.maxHp)

        // Simulation unequip returns armor to bag & updates state
        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        assertTrue(sim.getInventoryState().bag.size >= 4) // starter samples present
        sim.equipItem("starter_heavy_armor")
        assertEquals(com.example.model.ArmorClass.HEAVY, sim.stats.dominantArmorClass)
        sim.unequipSlot(com.example.model.EquipSlot.ARMOR)
        assertEquals(null, sim.equippedArmor)
        assertEquals(null, sim.stats.dominantArmorClass)
    }

    private fun captureAudio(sim: DungeonSimulation): MutableList<com.example.model.AudioEvent> {
        val events = mutableListOf<com.example.model.AudioEvent>()
        sim.listener = object : DungeonSimulation.Listener {
            override fun onAudio(event: com.example.model.AudioEvent) { events.add(event) }
            override fun onHaptic(heavy: Boolean) = Unit
            override fun onLevelUp(offer: com.example.model.LevelUpOffer) = Unit
            override fun onOpenAnvil(state: com.example.model.AnvilState) = Unit
            override fun onFloorChanged(snapshot: com.example.model.ActiveRunData) = Unit
            override fun onRunEnded(summary: com.example.model.RunSummaryData) = Unit
        }
        return events
    }

    @Test
    fun attackStaminaCostConfigAndBlocking() {
        assertEquals(8.0f, DevTuningConfig.DEFAULT.attackStaminaCost, 0.001f)
        assertEquals(0f, DevTuningConfig.DEFAULT.copy(attackStaminaCost = -5f).sanitized().attackStaminaCost, 0.001f)
        assertEquals(60f, DevTuningConfig.DEFAULT.copy(attackStaminaCost = 999f).sanitized().attackStaminaCost, 0.001f)

        val edited = DevTuningConfig.DEFAULT.copy(attackStaminaCost = 14.5f)
        assertEquals(1, edited.diffCount())
        assertEquals(8.0f, edited.resetCategory(DevTuningCategory.COMBAT).attackStaminaCost, 0.001f)

        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        val audio = captureAudio(sim)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())

        assertEquals(8.0f, sim.attackStaminaCostFor(0), 0.001f)
        assertEquals(8.0f, sim.attackStaminaCostFor(1), 0.001f)
        assertEquals(10.0f, sim.attackStaminaCostFor(2), 0.001f)

        // Attack consumes stamina on step 1
        val staminaBefore = sim.hero.stamina
        input.triggerAttack()
        nowMs += 16L
        sim.step(0.016f)
        assertTrue("Expected attack to start", sim.hero.attackTimer > 0f)
        assertTrue("Expected stamina to drop on attack", sim.hero.stamina < staminaBefore - 5f)

        // Let attack settle, then drain stamina and hold attack across many ticks: blocked & no hold-spam
        repeat(60) {
            nowMs += 16L
            sim.step(0.016f)
        }
        assertEquals(0f, sim.hero.attackTimer, 0.001f)
        audio.clear()
        input.attackHeld = true
        repeat(10) {
            sim.hero.stamina = 0f
            nowMs += 16L
            sim.step(0.016f)
        }
        assertEquals(0f, sim.hero.attackTimer, 0.001f)
        val emptyCount = audio.count { it == com.example.model.AudioEvent.STAMINA_EMPTY }
        assertEquals("STAMINA_EMPTY should fire once while holding attack", 1, emptyCount)
        assertTrue(!sim.buildHudSnapshot { _, _, _ -> null }.canAffordAttack)
    }

    @Test
    fun flaskDrinkAnimationAndDashCancelRefund() {
        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        val audio = captureAudio(sim)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())

        sim.hero.hp = 10f
        val initialCharges = sim.hero.flaskCharges
        val healAmt = sim.stats.flaskHealAmount
        assertTrue(initialCharges >= 1)
        assertTrue(healAmt > 0)

        // Start drinking: delayed heal, FLASK_OPEN immediately
        input.triggerFlask()
        nowMs += 16L
        sim.step(0.016f)
        assertTrue("Flask animation should be active", sim.hero.flaskAnimTimer > 0f)
        assertTrue("Heal should still be pending", sim.hero.flaskHealPending)
        assertEquals(initialCharges - 1, sim.hero.flaskCharges)
        assertEquals(10f, sim.hero.hp, 0.001f)
        assertTrue(audio.contains(com.example.model.AudioEvent.FLASK_OPEN))
        assertTrue(!sim.buildHudSnapshot { _, _, _ -> null }.canAffordAttack)

        // Dash immediately cancels drink & refunds charge
        input.triggerDash()
        nowMs += 16L
        sim.step(0.016f)
        assertEquals(0f, sim.hero.flaskAnimTimer, 0.001f)
        assertTrue(!sim.hero.flaskHealPending)
        assertEquals(initialCharges, sim.hero.flaskCharges)
        assertEquals(10f, sim.hero.hp, 0.001f)
        assertTrue(audio.contains(com.example.model.AudioEvent.DASH))

        // Wait for dash to finish, then drink to completion
        repeat(15) {
            nowMs += 16L
            sim.step(0.016f)
        }
        audio.clear()
        input.triggerFlask()
        // Advance ~0.40s past first gulp (0.22s) and heal (0.32s)
        repeat(26) {
            nowMs += 16L
            sim.step(0.016f)
        }
        assertEquals((10f + healAmt).coerceAtMost(sim.stats.maxHp.toFloat()), sim.hero.hp, 0.01f)
        assertTrue(!sim.hero.flaskHealPending)
        assertEquals(initialCharges - 1, sim.hero.flaskCharges)
        assertTrue(audio.contains(com.example.model.AudioEvent.FLASK_GULP))

        // Advance past second gulp (0.44s), exhale (0.62s), and end (0.75s)
        repeat(30) {
            nowMs += 16L
            sim.step(0.016f)
        }
        assertEquals(0f, sim.hero.flaskAnimTimer, 0.001f)
        assertEquals(2, audio.count { it == com.example.model.AudioEvent.FLASK_GULP })
        assertTrue(audio.contains(com.example.model.AudioEvent.FLASK_EXHALE))
    }

    @Test
    fun rebalancedEnemiesAndAudioCatalog() {
        assertEquals(62, com.example.model.EnemyKind.LOOTER.baseHp)
        assertEquals(198, com.example.model.EnemyKind.EXECUTIONER.baseHp)
        assertEquals(505, com.example.model.EnemyKind.BOSS_WARDEN.baseHp)
        assertEquals(820, com.example.model.EnemyKind.BOSS_INQUISITOR.baseHp)

        val counts = (1..10).map { seed ->
            DungeonGenerator.generate(floorNumber = 1, seed = seed * 7919L).enemies.size
        }
        val avg = counts.average()
        assertTrue("Expected positive enemy count, got $counts", counts.all { it > 0 })
        assertTrue("Expected fewer enemies on floor 1 (avg < 18), got $avg ($counts)", avg < 18.0)

        assertTrue(DungeonGenerator.generate(3, seed = 42L).enemies.any { it.kind.isBoss })
        assertTrue(DungeonGenerator.generate(6, seed = 42L).enemies.any { it.kind.isBoss })

        assertEquals(6, com.example.model.ArmorSetId.entries.size)
        assertEquals(39, com.example.model.AudioEvent.entries.size)
    }
}
