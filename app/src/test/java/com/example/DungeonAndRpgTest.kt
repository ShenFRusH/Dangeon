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
import com.example.game.ParticleKind
import com.example.game.TILE_WALL
import com.example.model.AudioEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.model.Biome
import com.example.model.EnemyKind
import com.example.game.ObstacleKind
import com.example.game.ObstacleSim
import kotlin.math.atan2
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
        assertEquals(44, baseStats.maxHp) // 20 + 4*4 + 8 shield bonus HP
        assertEquals(65f, baseStats.maxStamina, 0.01f) // 40 + 5*5
        assertEquals(9.0f, baseStats.staminaRegen, 0.01f) // 4 + 5*1.0
        assertEquals(4, baseStats.armor) // Shield only, no armor from END
        assertEquals(13, baseStats.damageMin) // (7 + 4*2) * 0.85 rounded = 13
        assertEquals(15, baseStats.damageMax) // 7 + 4*2 = 15
        assertEquals(17f, baseStats.critChancePct, 0.01f) // 5 + 6*2.0
        assertEquals(1.5f, baseStats.critMult, 0.01f)
        assertEquals(2.24f, baseStats.moveSpeed, 0.01f) // 2.2 + (6-4)*0.02
        assertEquals(1.10f, baseStats.attackSpeedMult, 0.01f) // 1.0 * (1 + (6-4)*0.05)
        assertEquals(3, baseStats.maxFlasks)
        assertEquals(15, baseStats.flaskHealAmount) // 35% of 44 rounded = 15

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
        assertEquals(1.45f, com.example.model.WeaponKind.SWORD.range, 0.001f)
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

        // Simulation starts with class-matched armor & helm equipped and an empty bag
        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        assertTrue(sim.getInventoryState().bag.isEmpty())
        assertEquals(com.example.model.ArmorClass.MEDIUM, sim.stats.dominantArmorClass)
        sim.unequipSlot(com.example.model.EquipSlot.ARMOR)
        assertEquals(null, sim.equippedArmor)
        assertEquals(1, sim.getInventoryState().bag.size)
        sim.unequipSlot(com.example.model.EquipSlot.HELM)
        assertEquals(null, sim.equippedHelm)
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
        assertEquals(44, com.example.model.EnemyKind.LOOTER.baseHp)
        assertEquals(220, com.example.model.EnemyKind.EXECUTIONER.baseHp)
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
        assertEquals(48, AudioEvent.entries.size)
    }

    @Test
    fun balanceV2PerksCapsAndDecisionsRespected() {
        val allWeapons = com.example.model.WeaponKind.entries.toSet()
        assertEquals(24, PerkId.entries.size)

        val rng = Random(2026)
        repeat(150) {
            val offer = LootAndPerks.rollPerkChoices(
                currentPerks = emptyList(),
                rng = rng,
                ownedWeaponKinds = allWeapons,
                enemyBleedEnabled = false
            )
            assertEquals(3, offer.size)
            assertTrue("TIGHT_BANDAGE must stay excluded when enemy bleed is off", PerkId.TIGHT_BANDAGE !in offer)
            assertTrue("At most 1 weapon perk per offer: $offer", offer.count { it.weaponKind != null } <= 1)
        }

        val taken = listOf(PerkId.KEEN_EDGE, PerkId.TEMPERED_PLATE)
        val takenArchetypes = taken.map { it.archetype }.toSet()
        repeat(100) {
            val offer = LootAndPerks.rollPerkChoices(
                currentPerks = taken,
                rng = rng,
                ownedWeaponKinds = setOf(com.example.model.WeaponKind.SWORD),
                enemyBleedEnabled = false
            )
            assertTrue(offer.none { it.weaponKind != null && it.weaponKind != com.example.model.WeaponKind.SWORD })
            assertTrue(
                "Offer must include at least one untaken archetype: $offer",
                offer.any { it.archetype !in takenArchetypes }
            )
        }

        val sword = LootAndPerks.startingWeapon(HeroOrigin.MAN_AT_ARMS)
        val saber = LootAndPerks.startingWeapon(HeroOrigin.RANGER)
        val lvl1 = LootAndPerks.computeHeroStats(4, 6, 4, 5, sword, null, null, null, emptyList(), emptyMap(), level = 1)
        val lvl5 = LootAndPerks.computeHeroStats(4, 6, 4, 5, sword, null, null, null, emptyList(), emptyMap(), level = 5)
        assertEquals(lvl1.maxHp + 12, lvl5.maxHp) // +3 HP per level above 1

        // Caps: crit 50%, crit mult 2.5x, attack speed 2.5x
        val capped = LootAndPerks.computeHeroStats(
            str = 10, agi = 80, vit = 5, end = 5,
            weapon = saber, offhand = null, armor = null, helm = null,
            perks = listOf(
                PerkId.COLD_NERVE, PerkId.COLD_NERVE,
                PerkId.MORTAL_THRUST, PerkId.MORTAL_THRUST,
                PerkId.RAGGED_RHYTHM, PerkId.RAGGED_RHYTHM
            ),
            forgeLevels = emptyMap(),
            tuning = DevTuningConfig.DEFAULT.copy(baseCritDamagePct = 230f)
        )
        assertEquals(50f, capped.critChancePct, 0.001f)
        assertEquals(2.5f, capped.critMult, 0.001f)
        assertEquals(2.5f, capped.attackSpeedMult, 0.001f)

        // TIRELESS_MARCH: dash cost 15 -> 13 (ceil(12.75)) and +10% move speed
        assertEquals(15f, DevTuningConfig.DEFAULT.dashStaminaCost, 0.001f)
        assertEquals(20f, DevTuningConfig.DEFAULT.warCryDamageBonusPct, 0.001f)
        val tireless = LootAndPerks.computeHeroStats(
            4, 6, 4, 5, sword, null, null, null,
            listOf(PerkId.TIRELESS_MARCH), emptyMap()
        )
        assertEquals(13f, tireless.dashCost, 0.001f)
        assertEquals(lvl1.moveSpeed * 1.10f, tireless.moveSpeed, 0.001f)

        // TEMPERED_PLATE (+9 armor, +5 HP/stack) and additive KEEN_EDGE (+7%) + TEMPER_STEEL (+8%)
        val plateAndEdge = LootAndPerks.computeHeroStats(
            4, 6, 4, 5, sword, null, null, null,
            listOf(PerkId.TEMPERED_PLATE, PerkId.TEMPERED_PLATE, PerkId.KEEN_EDGE),
            mapOf(ForgeUpgradeType.TEMPER_STEEL to 1)
        )
        assertEquals(lvl1.armor + 18, plateAndEdge.armor)
        assertEquals(lvl1.maxHp + 10, plateAndEdge.maxHp)
        assertEquals(0.15f, plateAndEdge.baseDamageBucketPct, 0.0001f)

        // WAR_VETERAN: cooldownMult 0.80, must NOT reduce dash cooldown
        val veteranStats = LootAndPerks.computeHeroStats(
            4, 6, 4, 5, sword, null, null, null,
            listOf(PerkId.WAR_VETERAN), emptyMap()
        )
        assertEquals(0.80f, veteranStats.cooldownMult, 0.001f)
        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        val cfg = DevTuningConfig.DEFAULT
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val snapshot = sim.exportSnapshot().copy(perks = listOf(PerkId.WAR_VETERAN))
        sim.restoreRun(snapshot, emptyMap())
        assertEquals(0.80f, sim.stats.cooldownMult, 0.001f)
        sim.hero.dashCooldown = 0f
        input.triggerDash()
        nowMs += 16L
        sim.step(0.016f)
        assertTrue(
            "WAR_VETERAN must not reduce dashCooldown (expected ~${cfg.dashCooldown}, got ${sim.hero.dashCooldown})",
            sim.hero.dashCooldown >= cfg.dashCooldown - 0.02f && sim.hero.dashCooldown <= cfg.dashCooldown + 0.001f
        )

        // Rejected Section 5 items stay intact
        assertEquals(9, HeroOrigin.RANGER.baseAgi)
        assertEquals(12, HeroOrigin.RANGER.startingWeaponDmg)
        val testBlade = com.example.model.GearItem(
            id = "t", name = "Клинок", slot = com.example.model.EquipSlot.WEAPON,
            rarity = ItemRarity.WORN, weaponKind = com.example.model.WeaponKind.SWORD,
            damage = 100, sharpenCount = 2
        )
        assertEquals(103f, testBlade.rawTotalDamage, 0.001f)
        assertEquals(1.15f, cfg.comboDmgStep3, 0.001f)
        assertTrue(ForgeUpgradeType.FIELD_SATCHEL.perLevelSummary(2).contains("+12%"))
        assertTrue(ForgeUpgradeType.MASTER_HEARTH.perLevelSummary(2).contains("+18%"))

        // Split floor scaling on floor 3 (delta = 2, armor +3)
        val looterF3 = DungeonGenerator.spawnEnemy(1, com.example.model.EnemyKind.LOOTER, 5f, 5f, 3, Random(1))
        assertEquals(14, looterF3.damage) // round(9 * 1.52)
        assertEquals(5, looterF3.armor)   // 2 + 3
        val wardenF3 = DungeonGenerator.spawnEnemy(2, com.example.model.EnemyKind.BOSS_WARDEN, 8f, 8f, 3, Random(1))
        assertEquals(687f, wardenF3.maxHp, 0.01f) // round(505 * 1.36)
        assertEquals(27, wardenF3.damage)         // round(21 * 1.28)
        assertEquals(17, wardenF3.armor)          // 14 + 3
    }

    @Test
    fun swordComboVariationsAndEnvCollisionsSynced() {
        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        val audio = captureAudio(sim)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        sim.floor.enemies.clear()

        // 1. All 3 sword combo variations rotate randomly with no back-to-back repeats
        val seenVariants = mutableSetOf<Int>()
        var prevVariant = -1
        repeat(24) { idx ->
            sim.hero.stamina = sim.stats.maxStamina
            sim.hero.attackTimer = 0f
            sim.hero.comboResetTimer = 0f
            sim.hero.comboStep = 0
            input.triggerAttack()
            nowMs += 16L
            sim.step(0.016f)
            val v = sim.hero.swordComboVariant
            assertTrue("Variant out of range: $v", v in 0..2)
            if (idx > 0) {
                assertNotEquals("Sword combo variation must not repeat back-to-back", prevVariant, v)
            }
            prevVariant = v
            seenVariants.add(v)
        }
        assertEquals("Expected all 3 sword combo variations to appear", setOf(0, 1, 2), seenVariants)

        val seenParticles = mutableSetOf<ParticleKind>()
        fun stepFramesRecording(count: Int, stopOnAudio: AudioEvent? = null): Int {
            for (frame in 1..count) {
                nowMs += 16L
                sim.step(0.016f)
                for (p in sim.particles) seenParticles.add(p.kind)
                if (stopOnAudio != null && stopOnAudio in audio) return frame
            }
            return -1
        }

        // Start a fresh run so pending delayedVfx from the variant loop are cleared
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val fField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        val genFloor = DungeonGenerator.generate(2, 42L)
        val anvilField = com.example.game.DungeonFloor::class.java.getDeclaredField("anvil").apply { isAccessible = true }
        if (genFloor.anvil == null) {
            anvilField.set(genFloor, com.example.game.AnvilProp(genFloor.spawnX, genFloor.spawnZ + 2f))
        }
        fField.set(sim, genFloor)
        sim.floor.enemies.clear()

        // 2. Find an interior walkable tile adjacent to a stone wall and verify delayed hit sync
        val f = sim.floor
        var wallTx = -1; var wallTz = -1; var floorTx = -1; var floorTz = -1
        outer@ for (z in 1 until f.height - 1) {
            for (x in 1 until f.width - 1) {
                if (!f.isWalkable(x, z)) continue
                for ((dx, dz) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    if (f.tileAt(x + dx, z + dz) == TILE_WALL) {
                        floorTx = x; floorTz = z
                        wallTx = x + dx; wallTz = z + dz
                        break@outer
                    }
                }
            }
        }
        assertTrue("Expected a walkable tile next to a wall", floorTx >= 0)
        sim.hero.x = floorTx + 0.5f
        sim.hero.z = floorTz + 0.5f
        sim.hero.yaw = atan2((wallTx + 0.5f) - sim.hero.x, (wallTz + 0.5f) - sim.hero.z)
        sim.hero.stamina = sim.stats.maxStamina
        sim.hero.attackTimer = 0f
        sim.hero.comboResetTimer = 0f
        sim.hero.comboStep = 0
        audio.clear()
        sim.particles.clear()
        seenParticles.clear()

        input.triggerAttack()
        nowMs += 16L
        sim.step(0.016f)
        assertTrue("HIT_STONE must wait for contact frame, not fire during windup", AudioEvent.HIT_STONE !in audio)

        val wallFrame = stepFramesRecording(35, AudioEvent.HIT_STONE)
        assertTrue("Expected HIT_STONE at contact frame, got $audio", wallFrame > 0)
        assertTrue("Expected stone chip particles on contact frame", ParticleKind.STONE in seenParticles)
        assertTrue("Expected sparks on steel-vs-stone contact frame", ParticleKind.SPARK in seenParticles)

        // 3. Anvil collision emits ANVIL + sparks
        val anvil = f.anvil
        assertTrue("Floor must contain an anvil", anvil != null)
        if (anvil != null) {
            stepFramesRecording(30) // drain remaining frames
            sim.hero.x = anvil.x - 0.95f
            sim.hero.z = anvil.z
            sim.hero.yaw = atan2(anvil.x - sim.hero.x, anvil.z - sim.hero.z)
            sim.hero.stamina = sim.stats.maxStamina
            sim.hero.attackTimer = 0f
            sim.hero.comboResetTimer = 0f
            sim.hero.comboStep = 0
            audio.clear()
            sim.particles.clear()
            seenParticles.clear()
            input.triggerAttack()
            val anvilFrame = stepFramesRecording(36, AudioEvent.ANVIL)
            assertTrue("Expected ANVIL audio on steel-vs-anvil hit, got $audio", anvilFrame > 0)
            assertTrue("Expected sparks on anvil hit", ParticleKind.SPARK in seenParticles)
        }

        // 4. Generated torches sit high on walls (above mid-torso swings); weapon racks and
        // low-mounted sconces emit HIT_METAL_ENV + sparks (and smoke for sconces).
        val wallTorch = f.braziers.firstOrNull { b ->
            f.obstacles.none { o ->
                o.kind == com.example.game.ObstacleKind.WEAPON_RACK && hypot(o.x - b.x, o.z - b.z) < 2.2f
            }
        } ?: f.braziers.firstOrNull()
        assertTrue("Floor 1 must contain a wall torch", wallTorch != null)
        if (wallTorch != null) {
            assertTrue("Generated wall torch must be mounted high, got ${wallTorch.mountY}", wallTorch.mountY >= 1.5f)
            stepFramesRecording(30)
            sim.hero.x = wallTorch.x + wallTorch.wallNormalX * 0.85f
            sim.hero.z = wallTorch.z + wallTorch.wallNormalZ * 0.85f
            sim.hero.yaw = atan2(wallTorch.x - sim.hero.x, wallTorch.z - sim.hero.z)
            sim.hero.stamina = sim.stats.maxStamina
            sim.hero.attackTimer = 0f
            sim.hero.comboResetTimer = 0f
            sim.hero.comboStep = 0
            audio.clear()
            sim.particles.clear()
            seenParticles.clear()
            input.triggerAttack()
            val torchFrame = stepFramesRecording(36, AudioEvent.HIT_METAL_ENV)
            assertEquals("Mid-torso swing must pass beneath high wall torch without HIT_METAL_ENV", -1, torchFrame)
        }
        // Verify metal-env hit sync on both a weapon rack and a low-mounted iron sconce
        val arenaW = 12; val arenaH = 12
        val arenaTiles = ByteArray(arenaW * arenaH) { com.example.game.TILE_FLOOR }
        for (x in 0 until arenaW) { arenaTiles[x] = TILE_WALL; arenaTiles[(arenaH - 1) * arenaW + x] = TILE_WALL }
        for (z in 0 until arenaH) { arenaTiles[z * arenaW] = TILE_WALL; arenaTiles[z * arenaW + arenaW - 1] = TILE_WALL }
        val testRack = com.example.game.ObstacleSim(9201, com.example.game.ObstacleKind.WEAPON_RACK, 6.0f, 1.40f, 0.66f, 0.26f, 1.32f)
        val lowSconce = com.example.game.BrazierLight(2.5f, 1.14f, 0f, 0f, 1f, mountY = 0.90f)
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, arenaW, arenaH,
                arenaTiles, ByteArray(arenaW * arenaH) { 1 },
                listOf(com.example.game.DungeonRoom(1, 1, arenaW - 2, arenaH - 2, com.example.game.RoomRole.START)),
                6.0f, 6.0f, 9.0f, 9.0f,
                false, listOf(lowSconce), null, mutableListOf(), mutableListOf(), 777L,
                obstacles = listOf(testRack)
            )
        )
        stepFramesRecording(30)
        sim.hero.x = 6.0f; sim.hero.z = 2.30f
        sim.hero.yaw = atan2(0f, -1f)
        sim.hero.stamina = sim.stats.maxStamina; sim.hero.attackTimer = 0f; sim.hero.comboResetTimer = 0f; sim.hero.comboStep = 0
        audio.clear(); sim.particles.clear(); seenParticles.clear()
        input.triggerAttack()
        val rackFrame = stepFramesRecording(36, AudioEvent.HIT_METAL_ENV)
        assertTrue("Expected HIT_METAL_ENV on weapon rack hit, got $audio", rackFrame > 0)
        assertTrue("Expected sparks on weapon rack hit", ParticleKind.SPARK in seenParticles)

        stepFramesRecording(30)
        sim.hero.x = 2.5f; sim.hero.z = 1.95f
        sim.hero.yaw = atan2(0f, -1f)
        sim.hero.stamina = sim.stats.maxStamina; sim.hero.attackTimer = 0f; sim.hero.comboResetTimer = 0f; sim.hero.comboStep = 0
        audio.clear(); sim.particles.clear(); seenParticles.clear()
        input.triggerAttack()
        val sconceFrame = stepFramesRecording(36, AudioEvent.HIT_METAL_ENV)
        assertTrue("Expected HIT_METAL_ENV on low sconce hit, got $audio", sconceFrame > 0)
        assertTrue("Expected sparks on low sconce hit", ParticleKind.SPARK in seenParticles)
        assertTrue("Expected smoke on low sconce hit", ParticleKind.SMOKE in seenParticles)

        // 5. Crossbow bolt hitting stone wall emits HIT_STONE + stone chips + sparks
        sim.startNewRun(HeroOrigin.RANGER, emptyMap())
        sim.floor.enemies.clear()
        val rf = sim.floor
        var rwTx = -1; var rwTz = -1; var rfTx = -1; var rfTz = -1
        outer2@ for (z in 1 until rf.height - 1) {
            for (x in 1 until rf.width - 1) {
                if (!rf.isWalkable(x, z)) continue
                for ((dx, dz) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    if (rf.tileAt(x + dx, z + dz) == TILE_WALL) {
                        rfTx = x; rfTz = z
                        rwTx = x + dx; rwTz = z + dz
                        break@outer2
                    }
                }
            }
        }
        assertTrue("Expected a walkable tile next to a wall for bolt test", rfTx >= 0)
        sim.hero.x = rfTx + 0.5f
        sim.hero.z = rfTz + 0.5f
        sim.hero.yaw = atan2((rwTx + 0.5f) - sim.hero.x, (rwTz + 0.5f) - sim.hero.z)
        sim.hero.skillCooldown = 0f
        sim.hero.stamina = sim.stats.maxStamina
        audio.clear()
        sim.particles.clear()
        seenParticles.clear()
        input.triggerSkill()
        val boltFrame = stepFramesRecording(30, AudioEvent.HIT_STONE)
        assertTrue("Expected HIT_STONE when bolt hits wall, got $audio", boltFrame > 0)
        assertTrue("Expected stone chips when bolt hits wall", ParticleKind.STONE in seenParticles)
        assertTrue("Expected sparks when bolt hits wall", ParticleKind.SPARK in seenParticles)
    }

    @Test
    fun enemyAttackShapesAndDirectionalHitboxes() {
        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        sim.floor.enemies.clear()

        // 1. LOOTER & ZEALOT never pick CIRCLE; HOUND/SPEARMAN use LINE; EXECUTIONER has rare CIRCLE; Boss SWEEP is CONE
        val looterShapes = mutableSetOf<com.example.game.EnemyAttackShape>()
        val eliteShapes = mutableSetOf<com.example.game.EnemyAttackShape>()
        val bossSweepShapes = mutableSetOf<com.example.game.EnemyAttackShape>()

        fun triggerWindupFor(kind: com.example.model.EnemyKind, count: Int, out: MutableSet<com.example.game.EnemyAttackShape>, onlyBossSweep: Boolean = false) {
            repeat(count) { i ->
                sim.floor.enemies.clear()
                val e = DungeonGenerator.spawnEnemy(i + 1, kind, sim.hero.x, sim.hero.z + 1.0f, 1, Random(i + 100))
                e.aggroed = true
                e.attackCooldown = 0f
                e.state = com.example.game.EnemyAiState.CHASE
                sim.floor.enemies.add(e)
                sim.hero.hp = sim.stats.maxHp.toFloat()
                sim.hero.invulnTimer = 0f
                nowMs += 16L
                sim.step(0.016f)
                if (e.telegraphActive) {
                    if (!onlyBossSweep || e.bossPattern == com.example.game.BossAttackPattern.SWEEP) {
                        out.add(e.attackShape)
                    }
                }
            }
        }

        triggerWindupFor(com.example.model.EnemyKind.LOOTER, 40, looterShapes)
        assertTrue("LOOTER must never use circular AoE: $looterShapes", com.example.game.EnemyAttackShape.CIRCLE !in looterShapes)
        assertTrue("LOOTER should have both CONE and LINE attacks: $looterShapes", com.example.game.EnemyAttackShape.CONE in looterShapes && com.example.game.EnemyAttackShape.LINE in looterShapes)

        val houndShapes = mutableSetOf<com.example.game.EnemyAttackShape>()
        triggerWindupFor(com.example.model.EnemyKind.HOUND, 12, houndShapes)
        assertEquals(setOf(com.example.game.EnemyAttackShape.LINE), houndShapes)

        triggerWindupFor(com.example.model.EnemyKind.EXECUTIONER, 80, eliteShapes)
        assertTrue("EXECUTIONER should include CIRCLE as unique attack: $eliteShapes", com.example.game.EnemyAttackShape.CIRCLE in eliteShapes)
        assertTrue("EXECUTIONER should include LINE and CONE: $eliteShapes", com.example.game.EnemyAttackShape.LINE in eliteShapes && com.example.game.EnemyAttackShape.CONE in eliteShapes)

        triggerWindupFor(com.example.model.EnemyKind.BOSS_WARDEN, 40, bossSweepShapes, onlyBossSweep = true)
        assertTrue("Boss SWEEP must be a frontal CONE, not CIRCLE: $bossSweepShapes", bossSweepShapes.all { it == com.example.game.EnemyAttackShape.CONE })

        // 2. Standing behind a LOOTER's frontal CONE attack takes 0 damage
        sim.floor.enemies.clear()
        val looter = DungeonGenerator.spawnEnemy(99, com.example.model.EnemyKind.LOOTER, sim.hero.x, sim.hero.z + 1.1f, 1, Random(7))
        looter.aggroed = true
        looter.state = com.example.game.EnemyAiState.WINDUP
        looter.stateTimer = 0.01f
        looter.aimDirX = 0f
        looter.aimDirZ = 1f // Facing AWAY from hero (+Z while hero is at -Z)
        looter.attackShape = com.example.game.EnemyAttackShape.CONE
        looter.telegraphIsCone = true
        looter.telegraphRadius = 1.6f
        looter.telegraphArcDeg = 105f
        looter.telegraphActive = true
        sim.floor.enemies.add(looter)
        val hpBeforeBehind = sim.hero.hp
        sim.hero.invulnTimer = 0f
        nowMs += 30L
        sim.step(0.03f)
        assertEquals("Hero behind enemy cone must take no damage", hpBeforeBehind, sim.hero.hp, 0.01f)
    }

    @Test
    fun shieldParryAndBlockDuringCooldown() {
        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        val audio = captureAudio(sim)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        sim.floor.enemies.clear()

        // Measure unblocked baseline hit damage
        val baseHp = sim.stats.maxHp.toFloat()
        fun spawnStrikeAtHero(id: Int): com.example.game.EnemySim {
            sim.floor.enemies.clear()
            val e = DungeonGenerator.spawnEnemy(id, com.example.model.EnemyKind.LOOTER, sim.hero.x, sim.hero.z + 0.9f, 1, Random(id))
            e.aggroed = true
            e.state = com.example.game.EnemyAiState.WINDUP
            e.stateTimer = 0.02f
            e.aimDirX = 0f
            e.aimDirZ = -1f
            e.attackShape = com.example.game.EnemyAttackShape.CONE
            e.telegraphIsCone = true
            e.telegraphRadius = 1.6f
            e.telegraphArcDeg = 105f
            e.telegraphActive = true
            sim.floor.enemies.add(e)
            return e
        }

        // Trigger Shield Bash to put skill on cooldown so Parry replaces it
        sim.hero.stamina = sim.stats.maxStamina
        input.triggerSkill()
        nowMs += 16L
        sim.step(0.016f)
        assertTrue("Skill must be on cooldown after Shield Bash", sim.hero.skillCooldown > 1f)
        assertTrue("Parry mode must replace Shield Bash while on cooldown", sim.buildHudSnapshot { _, _, _ -> null }.parryModeActive)

        // Wait for bash animation to finish
        repeat(25) {
            nowMs += 16L
            sim.step(0.016f)
        }

        // Unblocked hit baseline
        sim.hero.hp = baseHp
        sim.hero.invulnTimer = 0f
        sim.hero.stamina = sim.stats.maxStamina
        spawnStrikeAtHero(1)
        nowMs += 30L
        sim.step(0.03f)
        val unblockedLoss = baseHp - sim.hero.hp
        assertTrue("Expected positive unblocked damage, got $unblockedLoss", unblockedLoss >= 4f)

        // Perfect Parry (within 0.2s window): blocks ~80% damage & refunds 10 stamina & staggers attacker
        sim.hero.hp = baseHp
        sim.hero.invulnTimer = 0f
        val stamBeforeParry = 50f
        sim.hero.stamina = stamBeforeParry
        audio.clear()
        val parryEnemy = spawnStrikeAtHero(2)
        input.setSkillHeld(true)
        nowMs += 16L
        sim.step(0.016f)
        assertTrue("Hero must enter blocking stance", sim.hero.isBlocking)
        assertTrue("Parry window (0.2s) must be active", sim.hero.parryWindowTimer > 0.1f)
        // Next frame enemy strikes inside the 0.2s window
        nowMs += 16L
        sim.step(0.016f)
        val parryLoss = baseHp - sim.hero.hp
        assertTrue("Perfect parry must block ~80% (loss=$parryLoss vs unblocked=$unblockedLoss)", parryLoss <= unblockedLoss * 0.30f + 0.5f)
        assertTrue("Perfect parry must refund the 10 stamina cost (stamina=${sim.hero.stamina})", sim.hero.stamina >= stamBeforeParry - 0.5f)
        assertTrue("Expected ANVIL clang on perfect parry, got $audio", AudioEvent.ANVIL in audio)
        assertEquals("Perfect parry should stagger normal melee attacker", com.example.game.EnemyAiState.STUNNED, parryEnemy.state)

        // Regular Block (held past 0.2s window): blocks ~30% damage, does NOT refund 10 stamina
        input.setSkillHeld(false)
        nowMs += 16L
        sim.step(0.016f)
        sim.hero.hp = baseHp
        sim.hero.invulnTimer = 0f
        sim.hero.stamina = stamBeforeParry
        audio.clear()
        input.setSkillHeld(true)
        // Hold past 0.2s parry window (0.30s)
        repeat(19) {
            nowMs += 16L
            sim.step(0.016f)
        }
        assertTrue("Hero must still be blocking", sim.hero.isBlocking)
        assertEquals("Parry window must have expired", 0f, sim.hero.parryWindowTimer, 0.001f)
        val stamRightBeforeBlockHit = sim.hero.stamina
        spawnStrikeAtHero(3)
        nowMs += 30L
        sim.step(0.03f)
        val blockLoss = baseHp - sim.hero.hp
        assertTrue("Regular block must reduce damage (~30%, loss=$blockLoss vs unblocked=$unblockedLoss)", blockLoss < unblockedLoss && blockLoss >= unblockedLoss * 0.55f - 1f)
        assertTrue("Regular block must NOT refund 10 stamina", sim.hero.stamina <= stamRightBeforeBlockHit + 1.5f)
        assertTrue("Expected HIT_ARMOR sound on regular block, got $audio", AudioEvent.HIT_ARMOR in audio)
    }

    @Test
    fun dungeonObstaclesNeverBlockSpawnToStairsPath() {
        for (seed in 1L..8L) {
            val floor = DungeonGenerator.generate(floorNumber = 2 + (seed % 3).toInt(), seed = seed * 1337L)
            assertTrue("Expected obstacles (rubble/furniture) on seed $seed", floor.obstacles.isNotEmpty())
            val w = floor.width
            val h = floor.height
            val startTx = floor.spawnX.toInt()
            val startTz = floor.spawnZ.toInt()
            val goalTx = floor.stairsX.toInt()
            val goalTz = floor.stairsZ.toInt()

            // Fine 2x-resolution grid BFS verifying hero (radius 0.25) can squeeze around all rubble/furniture
            val subW = w * 2
            val subH = h * 2
            val visited = BooleanArray(subW * subH)
            val queue = ArrayDeque<Int>()
            fun subClear(sx: Int, sz: Int): Boolean {
                val wx = sx * 0.5f + 0.25f
                val wz = sz * 0.5f + 0.25f
                if (!floor.isWalkable(wx.toInt(), wz.toInt())) return false
                return floor.obstacles.none { it.overlapsAabb(wx, wz, 0.22f) }
            }
            val s0 = startTz * 2 * subW + startTx * 2
            visited[s0] = true
            queue.addLast(s0)
            var reached = false
            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                val sx = cur % subW
                val sz = cur / subW
                if (sx / 2 == goalTx && sz / 2 == goalTz) {
                    reached = true
                    break
                }
                val dirs = intArrayOf(1, 0, -1, 0, 0, 1, 0, -1)
                for (i in 0 until 4) {
                    val nx = sx + dirs[i * 2]
                    val nz = sz + dirs[i * 2 + 1]
                    if (nx !in 0 until subW || nz !in 0 until subH) continue
                    val idx = nz * subW + nx
                    if (visited[idx]) continue
                    if (subClear(nx, nz)) {
                        visited[idx] = true
                        queue.addLast(idx)
                    }
                }
            }
            assertTrue("Path from spawn to stairs must stay traversable around obstacles on seed $seed", reached)
        }
    }

    @Test
    fun obstacleCollisionsArmorJinglesTorchCrackleAndPickups() {
        val input = com.example.game.InputState()
        val sim = DungeonSimulation(input)
        val events = mutableListOf<AudioEvent>()
        val scaledEvents = mutableListOf<Pair<AudioEvent, Float>>()
        sim.listener = object : DungeonSimulation.Listener {
            override fun onAudio(event: AudioEvent) { events.add(event) }
            override fun onAudioScaled(event: AudioEvent, gainScale: Float) { scaledEvents.add(event to gainScale) }
            override fun onHaptic(heavy: Boolean) {}
            override fun onLevelUp(offer: com.example.model.LevelUpOffer) {}
            override fun onOpenAnvil(state: com.example.model.AnvilState) {}
            override fun onFloorChanged(snapshot: com.example.model.ActiveRunData) {}
            override fun onRunEnded(summary: com.example.model.RunSummaryData) {}
        }
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        sim.floor.enemies.clear()

        // Build a deterministic open 12x12 room with a wooden shelf ahead of hero and a nearby brazier
        val w = 14
        val h = 14
        val tiles = ByteArray(w * h) { idx ->
            val x = idx % w; val z = idx / w
            if (x == 0 || z == 0 || x == w - 1 || z == h - 1) com.example.game.TILE_WALL else com.example.game.TILE_FLOOR
        }
        val shelf = com.example.game.ObstacleSim(
            id = 999,
            kind = com.example.game.ObstacleKind.SHELF,
            x = 7.0f,
            z = 8.15f,
            halfW = 0.7f,
            halfD = 0.28f,
            height = 1.5f
        )
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, w, h,
                tiles, ByteArray(w * h) { 1 },
                listOf(com.example.game.DungeonRoom(1, 1, w - 2, h - 2, com.example.game.RoomRole.START)),
                7.0f, 7.0f, 11.0f, 11.0f,
                false, listOf(com.example.game.BrazierLight(8.5f, 7.0f, 0f)),
                null, mutableListOf(), mutableListOf(), 12345L,
                obstacles = listOf(shelf)
            )
        )
        sim.hero.x = 7.0f
        sim.hero.z = 7.0f
        events.clear()
        scaledEvents.clear()

        // Projectile aimed at shelf hits wood and emits HIT_WOOD_ENV
        sim.projectiles.add(
            com.example.game.ProjectileSim(
                id = 5001, fromHero = true,
                x = 7.0f, z = 7.3f,
                vx = 0f, vz = 9f, damage = 10
            )
        )
        repeat(10) { sim.step(0.02f) }
        assertTrue("Expected HIT_WOOD_ENV from bolt hitting wooden shelf, got $events", AudioEvent.HIT_WOOD_ENV in events)

        // Hero movement toward shelf should be blocked before crossing shelf front face (z = 8.15 - 0.28 - radius)
        input.setMove(0f, 1f)
        repeat(35) { sim.step(0.02f) }
        input.setMove(0f, 0f)
        assertTrue("Hero must be stopped by wooden shelf obstacle (z=${sim.hero.z})", sim.hero.z < 7.87f)

        // Torch crackle should emit with scaled gain near brazier over ~2.5s
        repeat(100) { sim.step(0.025f) }
        val crackles = scaledEvents.filter { it.first == AudioEvent.TORCH_CRACKLE }
        assertTrue("Expected TORCH_CRACKLE near brazier", crackles.isNotEmpty())
        assertTrue("Expected scaled torch crackle gain in (0, 1], got $crackles", crackles.all { it.second in 0.1f..1.0f })

        // Footsteps with equipped armor/shield should emit armor jingles
        scaledEvents.clear()
        sim.hero.x = 3.0f
        sim.hero.z = 5.0f
        input.setMove(1f, 0f)
        repeat(60) { sim.step(0.02f) }
        input.setMove(0f, 0f)
        assertTrue(
            "Expected armor jingle on footsteps, got $scaledEvents",
            scaledEvents.any { (ev, _) ->
                ev == AudioEvent.ARMOR_JINGLE_LIGHT || ev == AudioEvent.ARMOR_JINGLE_CHAIN || ev == AudioEvent.ARMOR_JINGLE_PLATE
            }
        )

        // Mature pickup audio events: IRON -> PICKUP_IRON, BANDAGE -> PICKUP_SUPPLY
        events.clear()
        sim.lootDrops.add(com.example.game.LootDropSim(6001, com.example.game.LootKind.IRON, sim.hero.x, sim.hero.z, y = 0.14f, vy = 0f, amount = 2))
        sim.lootDrops.add(com.example.game.LootDropSim(6002, com.example.game.LootKind.BANDAGE, sim.hero.x, sim.hero.z, y = 0.14f, vy = 0f, amount = 1))
        sim.step(0.02f)
        assertTrue("Expected PICKUP_IRON on ore pickup, got $events", AudioEvent.PICKUP_IRON in events)
        assertTrue("Expected PICKUP_SUPPLY on bandage/flask pickup, got $events", AudioEvent.PICKUP_SUPPLY in events)
    }

    @Test
    fun startingArmorMatchesMenuOrderAndBagStartsEmpty() {
        val sim = DungeonSimulation(InputState())
        val expected = listOf(
            HeroOrigin.MAN_AT_ARMS to com.example.model.ArmorClass.MEDIUM,
            HeroOrigin.EXECUTIONER to com.example.model.ArmorClass.HEAVY,
            HeroOrigin.RANGER to com.example.model.ArmorClass.LIGHT
        )
        for ((origin, expectedClass) in expected) {
            sim.startNewRun(origin, emptyMap())
            assertEquals("Wrong armor class for $origin", expectedClass, sim.equippedArmor?.armorClass)
            assertEquals("Wrong helm class for $origin", expectedClass, sim.equippedHelm?.armorClass)
            assertEquals("Wrong dominant class for $origin", expectedClass, sim.stats.dominantArmorClass)
            assertTrue("Expected empty bag on run start for $origin", sim.getInventoryState().bag.isEmpty())
        }
    }

    @Test
    fun weaponRacksSpawnWeaponsAndAllowPickup() {
        var foundRackWeapon = false
        for (seed in 1L..20L) {
            val floor = DungeonGenerator.generate(floorNumber = 2, seed = seed)
            val racks = floor.obstacles.filter { it.kind == com.example.game.ObstacleKind.WEAPON_RACK }
            if (racks.any { it.storedWeapon != null }) {
                foundRackWeapon = true
                assertTrue(
                    "Stored rack item must be a weapon",
                    racks.mapNotNull { it.storedWeapon }.all { it.slot == com.example.model.EquipSlot.WEAPON }
                )
            }
        }
        assertTrue("Expected weapon racks to occasionally spawn weapons across seeds 1..20", foundRackWeapon)

        // Verify triggerInteract picks up storedWeapon into empty bag
        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val sampleWeapon = LootAndPerks.generateLoot(1, 0f, kotlin.random.Random(7), forcedSlot = com.example.model.EquipSlot.WEAPON)
        val rack = com.example.game.ObstacleSim(
            id = 888, kind = com.example.game.ObstacleKind.WEAPON_RACK,
            x = sim.hero.x, z = sim.hero.z + 1.0f,
            halfW = 0.66f, halfD = 0.26f, height = 1.32f,
            storedWeapon = sampleWeapon
        )
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        val base = floorField.get(sim) as com.example.game.DungeonFloor
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                base.floorNumber, base.biome, base.width, base.height,
                base.tiles, base.explored, base.rooms,
                base.spawnX, base.spawnZ, base.stairsX, base.stairsZ,
                base.isBossFloor, base.braziers, base.anvil,
                base.props, base.enemies, base.generationId,
                obstacles = listOf(rack)
            )
        )
        val prompt = sim.buildHudSnapshot { _, _, _ -> 0f to 0f }.interactPrompt
        assertTrue("Expected TakeRackWeapon prompt, got $prompt", prompt is com.example.model.InteractPrompt.TakeRackWeapon)
        sim.triggerInteract()
        assertEquals(null, rack.storedWeapon)
        assertEquals(1, sim.getInventoryState().bag.size)
        assertEquals(sampleWeapon.id, sim.getInventoryState().bag.first().id)
    }

    @Test
    fun propsCollideAndDestructibleFurnitureBreaksSilentlyAt20Hp() {
        val input = InputState()
        val sim = DungeonSimulation(input)
        val events = captureAudio(sim)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())

        val w = 14; val h = 14
        val tiles = ByteArray(w * h) { com.example.game.TILE_FLOOR }
        for (x in 0 until w) { tiles[x] = com.example.game.TILE_WALL; tiles[(h - 1) * w + x] = com.example.game.TILE_WALL }
        for (z in 0 until h) { tiles[z * w] = com.example.game.TILE_WALL; tiles[z * w + w - 1] = com.example.game.TILE_WALL }
        val crate = com.example.game.PropSim(9001, com.example.game.PropKind.CRATE, 7.0f, 8.0f, true)
        val table = com.example.game.ObstacleSim(9002, com.example.game.ObstacleKind.TABLE, 9.0f, 7.0f, 0.72f, 0.38f, 0.66f)
        assertTrue(table.isDestructible)
        assertEquals(20f, table.hp, 0.001f)

        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, w, h,
                tiles, ByteArray(w * h) { 1 },
                listOf(com.example.game.DungeonRoom(1, 1, w - 2, h - 2, com.example.game.RoomRole.START)),
                7.0f, 7.0f, 11.0f, 11.0f,
                false, emptyList(), null, mutableListOf(crate), mutableListOf(), 777L,
                obstacles = listOf(table)
            )
        )
        sim.hero.x = 7.0f; sim.hero.z = 7.0f
        assertTrue("Alive crate must block standing", !sim.canStand(7.0f, 8.0f, 0.30f))
        input.setMove(0f, 1f)
        repeat(25) { sim.step(0.02f) }
        input.setMove(0f, 0f)
        assertTrue("Hero must be blocked by crate (z=${sim.hero.z})", sim.hero.z < 7.60f)

        // Two 10-damage projectiles destroy the 20 HP wooden table with ZERO floating damage numbers
        sim.worldTexts.clear()
        events.clear()
        sim.projectiles.add(com.example.game.ProjectileSim(701, true, 9.0f, 6.2f, 0f, 10f, 10))
        repeat(8) { sim.step(0.02f) }
        assertTrue(table.alive)
        assertEquals(10f, table.hp, 0.001f)
        assertTrue("No floating damage text allowed on furniture", sim.worldTexts.isEmpty())

        sim.projectiles.add(com.example.game.ProjectileSim(702, true, 9.0f, 6.2f, 0f, 10f, 10))
        repeat(10) { sim.step(0.02f) }
        assertTrue("Table should shatter at 0 HP", !table.alive)
        assertTrue("Break animation must advance", table.breakAnim > 0f)
        assertTrue("Expected CRATE_BREAK on shatter, got $events", AudioEvent.CRATE_BREAK in events)
        assertTrue("Broken table must leave a debris pile", table.hasDebris)
        assertTrue("Broken table debris must be low enough for projectiles to pass", table.effectiveHeight < 0.55f)
        assertTrue("Broken table debris must remain a solid low obstacle at its center", !sim.canStand(9.0f, 7.0f, 0.30f))
        // Bolt flying over the low debris pile passes right through without hitting it
        sim.projectiles.add(com.example.game.ProjectileSim(703, true, 9.0f, 6.2f, 0f, 12f, 10))
        repeat(10) { sim.step(0.02f) }
        val bolt = sim.projectiles.firstOrNull { it.id == 703 }
        assertTrue("Bolt must fly over low broken debris pile (bolt=$bolt)", bolt != null && bolt.z > 7.8f)
        assertTrue("No floating damage text allowed on furniture break", sim.worldTexts.isEmpty())
    }

    @Test
    fun spawnZoneRemainsSafeOutsideEnemyAggro() {
        for (seed in 1L..12L) {
            val floor = DungeonGenerator.generate(floorNumber = 2, seed = seed)
            val startRoom = floor.rooms.first { it.role == com.example.game.RoomRole.START }
            for (e in floor.enemies) {
                val inStart = e.x >= startRoom.x && e.x <= startRoom.x + startRoom.w &&
                    e.z >= startRoom.z && e.z <= startRoom.z + startRoom.h
                assertTrue("Enemy spawned inside START room (seed=$seed)", !inStart)
                val dist = kotlin.math.hypot(e.x - floor.spawnX, e.z - floor.spawnZ)
                assertTrue("Enemy too close to spawn (seed=$seed, dist=$dist)", dist >= 11.5f)
            }
        }
    }

    @Test
    fun enemyPathfindsAroundWallObstacle() {
        val input = InputState()
        val sim = DungeonSimulation(input)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())

        val w = 14; val h = 14
        val tiles = ByteArray(w * h) { com.example.game.TILE_FLOOR }
        for (x in 0 until w) { tiles[x] = com.example.game.TILE_WALL; tiles[(h - 1) * w + x] = com.example.game.TILE_WALL }
        for (z in 0 until h) { tiles[z * w] = com.example.game.TILE_WALL; tiles[z * w + w - 1] = com.example.game.TILE_WALL }
        // Build a wall divider between enemy (6.5, 4.5) and hero (6.5, 8.5), with doorway gap at x=9..11
        for (x in 3..8) tiles[6 * w + x] = com.example.game.TILE_WALL

        val enemy = DungeonGenerator.spawnEnemy(9901, com.example.model.EnemyKind.LOOTER, 6.5f, 4.5f, 1, kotlin.random.Random(1)).apply {
            aggroed = true
            state = com.example.game.EnemyAiState.CHASE
        }
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, w, h,
                tiles, ByteArray(w * h) { 1 },
                listOf(com.example.game.DungeonRoom(1, 1, w - 2, h - 2, com.example.game.RoomRole.COMBAT)),
                6.5f, 8.5f, 11.5f, 11.5f,
                false, emptyList(), null, mutableListOf(), mutableListOf(enemy), 999L
            )
        )
        sim.hero.x = 6.5f; sim.hero.z = 8.5f
        sim.hero.invulnTimer = 999f

        val startDist = kotlin.math.hypot(enemy.x - sim.hero.x, enemy.z - sim.hero.z)
        repeat(220) { sim.step(0.025f) }
        val endDist = kotlin.math.hypot(enemy.x - sim.hero.x, enemy.z - sim.hero.z)
        assertTrue("Enemy should route around wall toward hero (x=${enemy.x}, z=${enemy.z}, start=$startDist, end=$endDist)", endDist < startDist - 1.0f || enemy.x > 8.2f)
    }

    @Test
    fun allTorchesMountOnFullWallsAndMoonWindowsOpenToVoid() {
        for (seed in 1L..10L) {
            val floor = DungeonGenerator.generate(floorNumber = 2, seed = seed)
            assertTrue("Expected at least one wall torch (seed=$seed)", floor.braziers.isNotEmpty())
            for (b in floor.braziers) {
                val nx = kotlin.math.round(b.wallNormalX).toInt()
                val nz = kotlin.math.round(b.wallNormalZ).toInt()
                assertTrue("Torch normal must be cardinal axis (seed=$seed, nx=$nx, nz=$nz)", kotlin.math.abs(nx) + kotlin.math.abs(nz) == 1)
                val walkTx = b.x.toInt()
                val walkTz = b.z.toInt()
                val wallTx = walkTx - nx
                val wallTz = walkTz - nz
                assertTrue("Torch must sit inside a walkable tile (seed=$seed, $walkTx,$walkTz)", floor.isWalkable(walkTx, walkTz))
                assertEquals("Torch must be mounted against a WALL tile (seed=$seed, $wallTx,$wallTz)", com.example.game.TILE_WALL, floor.tileAt(wallTx, wallTz))
                assertTrue("Torch must be mounted on a full-height (non-cutaway) wall (seed=$seed, $wallTx,$wallTz)", !floor.isCutawayWall(wallTx, wallTz))
            }
            assertTrue("Expected at least one moonlit window (seed=$seed)", floor.windows.isNotEmpty())
            for (w in floor.windows) {
                val nx = kotlin.math.round(w.normalX).toInt()
                val nz = kotlin.math.round(w.normalZ).toInt()
                val walkTx = w.x.toInt()
                val walkTz = w.z.toInt()
                val wallTx = walkTx - nx
                val wallTz = walkTz - nz
                assertEquals("Window must sit on a WALL tile (seed=$seed)", com.example.game.TILE_WALL, floor.tileAt(wallTx, wallTz))
                assertTrue("Window must sit on a full-height wall (seed=$seed)", !floor.isCutawayWall(wallTx, wallTz))
                assertEquals("Window must open out to TILE_VOID (seed=$seed)", com.example.game.TILE_VOID, floor.tileAt(wallTx - nx, wallTz - nz))
            }
        }
    }

    @Test
    fun furniturePreGeneratesFloorLootAndWeaponRackIsDestructible() {
        var foundCabinetArmor = false
        var foundShelfGold = false
        var foundRack = false
        for (seed in 1L..15L) {
            val floor = DungeonGenerator.generate(floorNumber = 3, seed = seed)
            for (o in floor.obstacles) {
                when (o.kind) {
                    com.example.game.ObstacleKind.WEAPON_RACK -> {
                        foundRack = true
                        assertTrue("Weapon rack must be destructible", o.isDestructible)
                        assertEquals(20f, o.hp, 0.001f)
                    }
                    com.example.game.ObstacleKind.CABINET -> {
                        val g = o.storedGear
                        if (g != null) {
                            foundCabinetArmor = true
                            assertTrue(
                                "Cabinet gear must be armor or helm, got ${g.slot}",
                                g.slot == com.example.model.EquipSlot.ARMOR || g.slot == com.example.model.EquipSlot.HELM
                            )
                        }
                    }
                    com.example.game.ObstacleKind.SHELF -> {
                        if (o.storedGold > 0) foundShelfGold = true
                    }
                    else -> Unit
                }
            }
        }
        assertTrue("Expected weapon racks across seeds 1..15", foundRack)
        assertTrue("Expected cabinets to pre-generate armor/helm across seeds 1..15", foundCabinetArmor)
        assertTrue("Expected shelves to pre-generate gold across seeds 1..15", foundShelfGold)
    }

    @Test
    fun breakingFurnitureDropsExactPreGeneratedLootAtReachableSpot() {
        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val w = 16; val h = 16
        val tiles = ByteArray(w * h) { com.example.game.TILE_FLOOR }
        for (x in 0 until w) { tiles[x] = com.example.game.TILE_WALL; tiles[(h - 1) * w + x] = com.example.game.TILE_WALL }
        for (z in 0 until h) { tiles[z * w] = com.example.game.TILE_WALL; tiles[z * w + w - 1] = com.example.game.TILE_WALL }

        val armor = LootAndPerks.generateLoot(3, 0f, kotlin.random.Random(11), forcedSlot = com.example.model.EquipSlot.ARMOR)
        val weapon = LootAndPerks.generateLoot(3, 0f, kotlin.random.Random(22), forcedSlot = com.example.model.EquipSlot.WEAPON)

        val cabinet = com.example.game.ObstacleSim(9101, com.example.game.ObstacleKind.CABINET, 4.0f, 1.42f, 0.62f, 0.30f, 1.62f, rotY = 0f, storedGear = armor)
        val shelf = com.example.game.ObstacleSim(9102, com.example.game.ObstacleKind.SHELF, 7.5f, 1.42f, 0.72f, 0.28f, 1.52f, rotY = 0f, storedGold = 37, storedIron = 3)
        val rack = com.example.game.ObstacleSim(9103, com.example.game.ObstacleKind.WEAPON_RACK, 11.0f, 1.42f, 0.66f, 0.26f, 1.32f, rotY = 0f, storedWeapon = weapon)

        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                3, com.example.model.Biome.CASEMATE, w, h,
                tiles, ByteArray(w * h) { 1 },
                listOf(com.example.game.DungeonRoom(1, 1, w - 2, h - 2, com.example.game.RoomRole.START)),
                7.5f, 12.0f, 13.0f, 13.0f,
                false, emptyList(), null, mutableListOf(), mutableListOf(), 888L,
                obstacles = listOf(cabinet, shelf, rack)
            )
        )
        // Park hero far away so magnet does not auto-collect gold/iron before we verify exact drop coordinates
        sim.hero.x = 7.5f; sim.hero.z = 12.5f
        sim.lootDrops.clear()
        sim.worldTexts.clear()

        sim.projectiles.add(com.example.game.ProjectileSim(801, true, 4.0f, 2.3f, 0f, -12f, 25))
        sim.projectiles.add(com.example.game.ProjectileSim(802, true, 7.5f, 2.3f, 0f, -12f, 25))
        sim.projectiles.add(com.example.game.ProjectileSim(803, true, 11.0f, 2.3f, 0f, -12f, 25))
        repeat(15) { sim.step(0.02f) }

        assertTrue("Cabinet must break", !cabinet.alive && cabinet.hasDebris)
        assertTrue("Shelf must break", !shelf.alive && shelf.hasDebris)
        assertTrue("Weapon rack must break", !rack.alive && rack.hasDebris)
        assertEquals(null, cabinet.storedGear)
        assertEquals(0, shelf.storedGold)
        assertEquals(0, shelf.storedIron)
        assertEquals(null, rack.storedWeapon)
        assertTrue("Zero floating damage text on furniture break", sim.worldTexts.isEmpty())

        assertTrue("Cabinet armor dropped", sim.lootDrops.any { it.kind == com.example.game.LootKind.GEAR && it.item?.id == armor.id })
        assertTrue("Rack weapon dropped", sim.lootDrops.any { it.kind == com.example.game.LootKind.GEAR && it.item?.id == weapon.id })
        assertTrue("Shelf exact gold dropped", sim.lootDrops.any { it.kind == com.example.game.LootKind.GOLD && it.amount == 37 })
        assertTrue("Shelf exact iron dropped", sim.lootDrops.any { it.kind == com.example.game.LootKind.IRON && it.amount == 3 })
        for (d in sim.lootDrops) {
            assertTrue("Dropped loot ${d.kind} at (${d.x},${d.z}) must be reachable/standable", sim.canStand(d.x, d.z, 0.20f))
        }
    }

    @Test
    fun weaponSwingTimingAndAnimatorTrailSync() {
        // Halberd thrust whoosh peaks quickly (23ms) so it must NOT trigger before windup ends
        val halberdDur = 0.48f
        val halberdDelay = DungeonSimulation.computeSwingAudioDelay(halberdDur, 0.28f, 0.39f, AudioEvent.SWING_THRUST)
        assertTrue("Halberd thrust SFX ($halberdDelay) fired before windup ended (${halberdDur * 0.28f})", halberdDelay > halberdDur * 0.28f)
        assertTrue("Halberd thrust SFX ($halberdDelay) fired after contact (${halberdDur * 0.39f})", halberdDelay <= halberdDur * 0.39f)

        // Sword whoosh peaks at ~82ms; peak must land close to contactFrac
        val swordDur = 0.42f
        val swordDelay = DungeonSimulation.computeSwingAudioDelay(swordDur, 0.26f, 0.36f, AudioEvent.SWING_SWORD)
        assertEquals(swordDur * 0.36f, swordDelay + 0.082f, 0.02f)

        // Shield Bash fires SFX & compact arc right around slam peak (~0.12s), not on frame 0
        val nowMs = 1000L
        val input = InputState { nowMs }
        val sim = DungeonSimulation(input)
        val events = mutableListOf<AudioEvent>()
        sim.listener = object : DungeonSimulation.Listener {
            override fun onAudio(event: AudioEvent) { events.add(event) }
            override fun onHaptic(heavy: Boolean) {}
            override fun onLevelUp(offer: com.example.model.LevelUpOffer) {}
            override fun onOpenAnvil(state: com.example.model.AnvilState) {}
            override fun onFloorChanged(snapshot: com.example.model.ActiveRunData) {}
            override fun onRunEnded(summary: com.example.model.RunSummaryData) {}
        }
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        sim.floor.enemies.clear()
        sim.slashEffects.clear()
        events.clear()

        // Basic hero melee attack uses WeaponTrailRenderer (no detached static slashEffects)
        input.triggerAttack()
        sim.step(0.02f)
        assertTrue("Hero basic melee must not spawn detached slashEffects", sim.slashEffects.isEmpty())
        repeat(40) { sim.step(0.02f) }
        sim.hero.stamina = sim.stats.maxStamina
        events.clear()
        sim.slashEffects.clear()

        input.triggerSkill()
        repeat(3) { sim.step(0.02f) } // 0.06s (still before 0.12s slam peak)
        assertTrue("SHIELD_BASH fired too early at 0.06s: $events", AudioEvent.SHIELD_BASH !in events)
        assertTrue("Shield bash arc spawned too early at 0.06s", sim.slashEffects.isEmpty())

        repeat(5) { sim.step(0.02f) } // 0.16s (past 0.12s slam peak)
        assertTrue("Expected SHIELD_BASH by 0.16s, got $events", AudioEvent.SHIELD_BASH in events)
        val bashArc = sim.slashEffects.firstOrNull()
        assertTrue("Expected compact shield bash arc, got $bashArc", bashArc != null && bashArc.radius <= 1.6f * sim.tuning.meleeRangeFactor)

        // Whirlwind spawns a low floor dust swirl (blade arc is traced by WeaponTrailRenderer)
        val exInput = InputState { nowMs }
        val exSim = DungeonSimulation(exInput)
        exSim.startNewRun(HeroOrigin.EXECUTIONER, emptyMap())
        exSim.floor.enemies.clear()
        exSim.slashEffects.clear()
        exInput.triggerSkill()
        exSim.step(0.02f)
        val whRing = exSim.slashEffects.firstOrNull()
        assertTrue("Expected low full-circle floor dust ring for Whirlwind, got $whRing", whRing != null && whRing.fullCircle && whRing.height <= 0.2f && !whRing.reverse)

        // HeroAnimator toggles swingActive strictly inside strike windows, increments swingId, and hides trail on dash
        val animator = com.example.gl.HeroAnimator()
        val wpnField = DungeonSimulation::class.java.getDeclaredField("equippedWeapon").apply { isAccessible = true }
        var prevSwingId = -1
        for (kind in com.example.model.WeaponKind.entries) {
            wpnField.set(sim, sim.equippedWeapon.copy(weaponKind = kind))
            sim.hero.skillAnimTimer = 0f
            sim.hero.dashTimer = 0f
            sim.hero.flaskAnimTimer = 0f
            sim.hero.isBlocking = false
            sim.hero.swordComboVariant = 0
            sim.hero.comboStep = 1 // activeStep = (1 + 2) % 3 = 0
            sim.hero.attackDuration = 1.0f

            // Reset between weapons
            sim.hero.attackTimer = 0f
            animator.update(sim, 0.016f)

            // Windup (p = 0.08)
            sim.hero.attackTimer = 0.92f
            val windPose = animator.update(sim, 0.016f)
            assertTrue("$kind must not be active during windup", !windPose.swingActive)

            // Active strike (p = 0.40)
            sim.hero.attackTimer = 0.60f
            val hitPose = animator.update(sim, 0.016f)
            assertTrue("$kind must be active at mid-strike", hitPose.swingActive)
            assertEquals("$kind swingIsThrust mismatch", kind == com.example.model.WeaponKind.HALBERD, hitPose.swingIsThrust)
            assertTrue("swingId must increment for $kind ($prevSwingId -> ${hitPose.swingId})", hitPose.swingId > prevSwingId)
            prevSwingId = hitPose.swingId

            // Dash interrupts active trail
            sim.hero.dashTimer = 0.10f
            val dashPose = animator.update(sim, 0.016f)
            assertTrue("$kind trail must suppress during dash", !dashPose.swingActive)
            sim.hero.dashTimer = 0f

            // Recovery (p = 0.90)
            sim.hero.attackTimer = 0.10f
            val recPose = animator.update(sim, 0.016f)
            assertTrue("$kind must not be active during recovery", !recPose.swingActive)
        }
    }

    @Test
    fun garrisonStartingMediumArmorMeshesAndSelectionValid() {
        val startArmor = LootAndPerks.startingArmor(HeroOrigin.MAN_AT_ARMS)
        val startHelm = LootAndPerks.startingHelm(HeroOrigin.MAN_AT_ARMS)
        assertEquals(com.example.model.ArmorSetId.GARRISON_MAIL, startArmor.armorSet)
        assertEquals(com.example.model.ArmorSetId.GARRISON_MAIL, startHelm.armorSet)
        assertTrue(com.example.gl.HeroRenderer.usesGarrisonBrigandine(startArmor))
        assertTrue(com.example.gl.HeroRenderer.usesGarrisonBrigandine(startHelm))
        assertTrue(com.example.gl.HeroRenderer.usesGarrisonBrigandine(startArmor.copy(armorSet = null)))

        assertTrue(!com.example.gl.HeroRenderer.usesGarrisonBrigandine(null))
        assertTrue(
            !com.example.gl.HeroRenderer.usesGarrisonBrigandine(
                LootAndPerks.createSetItem(
                    com.example.model.ArmorSetId.MERCENARY_SCALE,
                    com.example.model.EquipSlot.ARMOR
                )
            )
        )
        assertTrue(!com.example.gl.HeroRenderer.usesGarrisonBrigandine(LootAndPerks.startingArmor(HeroOrigin.EXECUTIONER)))
        assertTrue(!com.example.gl.HeroRenderer.usesGarrisonBrigandine(LootAndPerks.startingArmor(HeroOrigin.RANGER)))
        assertTrue(!com.example.gl.HeroRenderer.usesGarrisonBrigandine(LootAndPerks.startingHelm(HeroOrigin.EXECUTIONER)))

        val expectedNames = setOf(
            "helmSallet", "neckCollar", "brigandineTorso", "brigandineFauld", "gambesonHipTab",
            "waistBelt", "beltStraps", "chainmailSkirt", "pauldronLeft", "pauldronRight",
            "gambesonSleeveCap", "couterLeft", "couterRight", "gauntlet", "cuisse",
            "poleynLeft", "poleynRight", "greave", "sabaton"
        )
        val raw = com.example.gl.GarrisonArmorMeshSet.buildRawMeshData()
        assertEquals(expectedNames, raw.keys)

        fun avgNormalAtExtreme(verts: FloatArray, axis: Int, maxSide: Boolean, eps: Float = 0.002f): Float {
            var extreme = if (maxSide) Float.NEGATIVE_INFINITY else Float.POSITIVE_INFINITY
            var i = 0
            while (i < verts.size) {
                val v = verts[i + axis]
                if (if (maxSide) v > extreme else v < extreme) extreme = v
                i += 8
            }
            var sum = 0f
            var count = 0
            i = 0
            while (i < verts.size) {
                val v = verts[i + axis]
                if (kotlin.math.abs(v - extreme) <= eps) {
                    sum += verts[i + 3 + axis]
                    count++
                }
                i += 8
            }
            assertTrue("Expected vertices near extreme $extreme on axis $axis", count > 0)
            return sum / count
        }

        for ((name, verts) in raw) {
            assertTrue("$name must be non-empty", verts.isNotEmpty())
            assertEquals("$name must contain complete triangles (8 floats * 3 verts)", 0, verts.size % 24)
            var i = 0
            while (i < verts.size) {
                for (k in 0 until 8) {
                    assertTrue("$name[$i+$k] must be finite", verts[i + k].isFinite())
                }
                val nx = verts[i + 3]
                val ny = verts[i + 4]
                val nz = verts[i + 5]
                val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
                assertTrue("$name normal at $i not unit length: $len", kotlin.math.abs(len - 1f) < 0.02f)
                i += 8
            }
        }

        // Sabaton grounded cleanly at SABATON_SOLE_Y with outward normals
        val sabaton = raw.getValue("sabaton")
        var sabMinY = Float.POSITIVE_INFINITY
        for (i in sabaton.indices step 8) {
            if (sabaton[i + 1] < sabMinY) sabMinY = sabaton[i + 1]
        }
        assertTrue(
            "sabaton minY=$sabMinY expected ${com.example.gl.GarrisonArmorMeshSet.SABATON_SOLE_Y}",
            kotlin.math.abs(sabMinY - com.example.gl.GarrisonArmorMeshSet.SABATON_SOLE_Y) < 0.002f
        )
        var instepSumNy = 0f
        var instepCount = 0
        for (i in sabaton.indices step 8) {
            if (sabaton[i + 2] > 0.08f && sabaton[i + 1] > com.example.gl.GarrisonArmorMeshSet.SABATON_SOLE_Y + 0.03f) {
                instepSumNy += sabaton[i + 4]
                instepCount++
            }
        }
        assertTrue("Expected sabaton instep vertices", instepCount > 0)
        assertTrue("sabaton instep normal must point up, got ${instepSumNy / instepCount}", instepSumNy / instepCount > 0f)
        val sabSoleNy = avgNormalAtExtreme(sabaton, axis = 1, maxSide = false)
        assertTrue("sabaton sole normal must point down, got $sabSoleNy", sabSoleNy < 0f)
        val sabToeNz = avgNormalAtExtreme(sabaton, axis = 2, maxSide = true)
        assertTrue("sabaton toe normal must point forward, got $sabToeNz", sabToeNz > 0f)

        // Sallet outward front/rear normals and lower rear lobster-tail than front visor rim
        val sallet = raw.getValue("helmSallet")
        val salFrontNz = avgNormalAtExtreme(sallet, axis = 2, maxSide = true)
        val salRearNz = avgNormalAtExtreme(sallet, axis = 2, maxSide = false)
        assertTrue("helmSallet front normal must point +Z, got $salFrontNz", salFrontNz > 0f)
        assertTrue("helmSallet rear normal must point -Z, got $salRearNz", salRearNz < 0f)
        var frontMinY = Float.POSITIVE_INFINITY
        var rearMinY = Float.POSITIVE_INFINITY
        for (i in sallet.indices step 8) {
            val y = sallet[i + 1]
            val z = sallet[i + 2]
            if (z > 0.08f && y < frontMinY) frontMinY = y
            if (z < -0.10f && y < rearMinY) rearMinY = y
        }
        assertTrue("helmSallet rear tail ($rearMinY) should drop below front rim ($frontMinY)", rearMinY < frontMinY)

        // Core closed/tubular armor pieces face outward along Z
        for (name in listOf("brigandineTorso", "cuisse", "greave")) {
            val v = raw.getValue(name)
            val fNz = avgNormalAtExtreme(v, axis = 2, maxSide = true)
            val rNz = avgNormalAtExtreme(v, axis = 2, maxSide = false)
            assertTrue("$name front normal must point +Z, got $fNz", fNz > 0f)
            assertTrue("$name rear normal must point -Z, got $rNz", rNz < 0f)
        }

        // Mirrored left (-X) and right (+X) plate pairs have outward normals
        for ((left, right) in listOf(
            "pauldronLeft" to "pauldronRight",
            "couterLeft" to "couterRight",
            "poleynLeft" to "poleynRight"
        )) {
            val lNx = avgNormalAtExtreme(raw.getValue(left), axis = 0, maxSide = false)
            val rNx = avgNormalAtExtreme(raw.getValue(right), axis = 0, maxSide = true)
            assertTrue("$left outer normal should point -X, got $lNx", lNx < 0f)
            assertTrue("$right outer normal should point +X, got $rNx", rNx > 0f)
        }
    }

    @Test
    fun cemeteryLevel1FloorPropertiesAndEnemies() {
        val floor = DungeonGenerator.generate(1, seed = 777L)
        assertEquals("Floor 1 must use CEMETERY_DUSK biome", Biome.CEMETERY_DUSK, floor.biome)
        assertNull("Floor 1 must NOT contain an anvil", floor.anvil)

        // Storehouse wooden door with 50 HP
        val storeDoor = floor.obstacles.firstOrNull { it.kind == ObstacleKind.DOOR_STOREHOUSE }
        assertNotNull("Must contain DOOR_STOREHOUSE", storeDoor)
        assertEquals("Storehouse door must have 50 HP", 50f, storeDoor!!.hp)

        // Descent wooden gates with 70 HP
        val cryptGate = floor.obstacles.firstOrNull { it.kind == ObstacleKind.GATE_STAIRS }
        assertNotNull("Must contain GATE_STAIRS", cryptGate)
        assertEquals("Crypt gates must have 70 HP", 70f, cryptGate!!.hp)

        // 2 storehouse chests guaranteed next level (floor 2) items
        val storehouseChests = floor.obstacles.filter { it.kind == ObstacleKind.CHEST && it.storedGear?.itemLevel == 2 }
        assertEquals("Must contain exactly 2 chests with level 2 items in secret storehouse", 2, storehouseChests.size)

        // 6 grave varieties
        val allGraveKinds = listOf(
            ObstacleKind.GRAVE_CROSS,
            ObstacleKind.GRAVE_SLAB,
            ObstacleKind.GRAVE_OBELISK,
            ObstacleKind.GRAVE_MOUND,
            ObstacleKind.GRAVE_SARCOPHAGUS,
            ObstacleKind.GRAVE_HEADSTONE
        )
        val presentGraveKinds = floor.obstacles.map { it.kind }.filter { it in allGraveKinds }.toSet()
        assertTrue("Must generate diverse grave variants (at least 4 types)", presentGraveKinds.size >= 4)

        // Enemies: Hounds, Gravediggers, exactly 1 Armored Guard
        val hounds = floor.enemies.filter { it.kind == EnemyKind.HOUND }
        val gravediggers = floor.enemies.filter { it.kind == EnemyKind.GRAVEDIGGER }
        val armoredGuards = floor.enemies.filter { it.kind == EnemyKind.ARMORED_GUARD }

        assertTrue("Must have pack of hounds", hounds.size in 5..9)
        assertTrue("Must have solitary gravediggers", gravediggers.size in 3..6)
        assertEquals("Must have EXACTLY 1 armored guard in plate", 1, armoredGuards.size)
    }

    @Test
    fun brokenDoorsAndGatesHaveZeroCollision() {
        val door = ObstacleSim(1, ObstacleKind.DOOR_STOREHOUSE, 10f, 10f, 0.5f, 0.5f, 2.0f, hp = 50f)
        assertTrue("Alive door must have collision", door.overlapsCircle(10f, 10f, 0.2f))
        assertTrue("Alive door AABB must overlap", door.overlapsAabb(10f, 10f, 0.2f))

        // When destroyed, collision MUST be zero so player is never blocked
        door.alive = false
        door.hp = 0f
        assertEquals("Broken door overlapsCircle must be false", false, door.overlapsCircle(10f, 10f, 0.2f))
        assertEquals("Broken door overlapsAabb must be false", false, door.overlapsAabb(10f, 10f, 0.2f))

        val gate = ObstacleSim(2, ObstacleKind.GATE_STAIRS, 20f, 20f, 0.65f, 0.5f, 2.2f, hp = 70f)
        assertTrue("Alive gate must collide", gate.overlapsCircle(20f, 20f, 0.2f))
        gate.alive = false
        assertEquals("Broken gate overlapsCircle must be false", false, gate.overlapsCircle(20f, 20f, 0.2f))
        assertEquals("Broken gate overlapsAabb must be false", false, gate.overlapsAabb(20f, 20f, 0.2f))
    }

    @Test
    fun minimapIsHiddenOnFloor1() {
        val sim = DungeonSimulation(InputState())
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val hud = sim.buildHudSnapshot { _, _, _ -> null }
        assertNull("Minimap snapshot must be null on floor 1", hud.minimap)
    }
}
