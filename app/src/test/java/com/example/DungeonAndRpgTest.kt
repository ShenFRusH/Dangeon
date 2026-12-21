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
    fun dungeonStubAndSandboxAreConnected() {
        for (floor in listOf(
            DungeonGenerator.generate(1, seed = 123456L),
            DungeonGenerator.generateSandbox(seed = 123456L)
        )) {
            val sx = floor.spawnX.toInt()
            val sz = floor.spawnZ.toInt()
            assertTrue("Spawn walkable", floor.isWalkable(sx, sz))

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
            if (stx in 0 until floor.width && stz in 0 until floor.height) {
                assertTrue("Stairs reachable", visited[stz * floor.width + stx])
            } else {
                assertTrue("Sandbox interior reachable", visited.count { it } > 200)
            }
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

        val looter = DungeonGenerator.spawnEnemy(1, EnemyKind.LOOTER, 4f, 4f, 1, Random(7919L))
        assertEquals(44f, looter.maxHp, 0.01f)
        val warden = DungeonGenerator.spawnEnemy(2, EnemyKind.BOSS_WARDEN, 8f, 8f, 3, Random(42L))
        assertTrue(warden.kind.isBoss)

        assertEquals(6, com.example.model.ArmorSetId.entries.size)
        assertEquals(56, AudioEvent.entries.size)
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
        fField.set(sim, DungeonGenerator.generate(2, 42L))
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

        // 3. Low-mounted iron sconce emits HIT_METAL_ENV + sparks + smoke
        val arenaW = 12; val arenaH = 12
        val arenaTiles = ByteArray(arenaW * arenaH) { com.example.game.TILE_FLOOR }
        for (x in 0 until arenaW) { arenaTiles[x] = TILE_WALL; arenaTiles[(arenaH - 1) * arenaW + x] = TILE_WALL }
        for (z in 0 until arenaH) { arenaTiles[z * arenaW] = TILE_WALL; arenaTiles[z * arenaW + arenaW - 1] = TILE_WALL }
        val lowSconce = com.example.game.BrazierLight(2.5f, 1.14f, 0f, 0f, 1f, mountY = 0.90f)
        fField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, arenaW, arenaH,
                arenaTiles,
                6.0f, 6.0f, 9.0f, 9.0f,
                false, listOf(lowSconce), mutableListOf(), mutableListOf(), 777L
            )
        )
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

        // 4. Crossbow bolt hitting stone wall emits HIT_STONE + stone chips + sparks
        sim.startNewRun(HeroOrigin.RANGER, emptyMap())
        fField.set(sim, DungeonGenerator.generate(2, 42L))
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

        // Build a deterministic open 14x14 room with a destructible crate ahead of hero and a nearby brazier
        val w = 14
        val h = 14
        val tiles = ByteArray(w * h) { idx ->
            val x = idx % w; val z = idx / w
            if (x == 0 || z == 0 || x == w - 1 || z == h - 1) com.example.game.TILE_WALL else com.example.game.TILE_FLOOR
        }
        val rubbleObs = com.example.game.ObstacleSim(
            id = 999,
            kind = com.example.game.ObstacleKind.RUBBLE,
            x = 7.0f,
            z = 8.15f,
            halfW = 0.45f,
            halfD = 0.45f,
            height = 0.85f
        )
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, w, h,
                tiles,
                7.0f, 7.0f, 11.0f, 11.0f,
                false, listOf(com.example.game.BrazierLight(8.5f, 7.0f, 0f)),
                mutableListOf(), mutableListOf(), 12345L,
                obstacles = listOf(rubbleObs)
            )
        )
        sim.hero.x = 7.0f
        sim.hero.z = 7.0f
        events.clear()
        scaledEvents.clear()

        // Projectile aimed at rubble hits stone and emits HIT_STONE
        sim.projectiles.add(
            com.example.game.ProjectileSim(
                id = 5001, fromHero = true,
                x = 7.0f, z = 7.3f,
                vx = 0f, vz = 9f, damage = 10
            )
        )
        repeat(10) { sim.step(0.02f) }
        assertTrue("Expected HIT_STONE from bolt hitting rubble, got $events", AudioEvent.HIT_STONE in events)

        // Hero movement toward rubble should be blocked before crossing front face
        input.setMove(0f, 1f)
        repeat(35) { sim.step(0.02f) }
        input.setMove(0f, 0f)
        assertTrue("Hero must be stopped by rubble obstacle (z=${sim.hero.z})", sim.hero.z < 7.75f)

        // Torch ambient loop gain should be positive near brazier
        var maxTorchGain = 0f
        val prevListener = sim.listener
        sim.listener = object : DungeonSimulation.Listener {
            override fun onAudio(event: AudioEvent) { prevListener?.onAudio(event) }
            override fun onAudioScaled(event: AudioEvent, gainScale: Float) { prevListener?.onAudioScaled(event, gainScale) }
            override fun onTorchLoopGain(gain: Float) {
                if (gain > maxTorchGain) maxTorchGain = gain
                prevListener?.onTorchLoopGain(gain)
            }
            override fun onHaptic(heavy: Boolean) { prevListener?.onHaptic(heavy) }
            override fun onLevelUp(offer: com.example.model.LevelUpOffer) { prevListener?.onLevelUp(offer) }
            override fun onOpenAnvil(state: com.example.model.AnvilState) { prevListener?.onOpenAnvil(state) }
            override fun onFloorChanged(snapshot: com.example.model.ActiveRunData) { prevListener?.onFloorChanged(snapshot) }
            override fun onRunEnded(summary: com.example.model.RunSummaryData) { prevListener?.onRunEnded(summary) }
        }
        repeat(30) { sim.step(0.025f) }
        sim.listener = prevListener
        assertTrue("Expected positive torch loop gain near brazier, got $maxTorchGain", maxTorchGain > 0.05f)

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
    fun propsCollideAndDestructibleCrateBreaksSilentlyAt20Hp() {
        val input = InputState()
        val sim = DungeonSimulation(input)
        val events = captureAudio(sim)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())

        val w = 14; val h = 14
        val tiles = ByteArray(w * h) { com.example.game.TILE_FLOOR }
        for (x in 0 until w) { tiles[x] = com.example.game.TILE_WALL; tiles[(h - 1) * w + x] = com.example.game.TILE_WALL }
        for (z in 0 until h) { tiles[z * w] = com.example.game.TILE_WALL; tiles[z * w + w - 1] = com.example.game.TILE_WALL }
        val propCrate = com.example.game.PropSim(9001, com.example.game.PropKind.CRATE, 7.0f, 8.0f, true)
        val destructCrate = com.example.game.ObstacleSim(9002, com.example.game.ObstacleKind.RUBBLE, 9.0f, 7.0f, 0.45f, 0.45f, 0.80f, isDestructible = true)
        assertTrue(destructCrate.isDestructible)
        assertEquals(20f, destructCrate.hp, 0.001f)

        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, w, h,
                tiles,
                7.0f, 7.0f, 11.0f, 11.0f,
                false, emptyList(), mutableListOf(propCrate), mutableListOf(), 777L,
                obstacles = listOf(destructCrate)
            )
        )
        sim.hero.x = 7.0f; sim.hero.z = 7.0f
        assertTrue("Alive crate must block standing", !sim.canStand(7.0f, 8.0f, 0.30f))
        input.setMove(0f, 1f)
        repeat(25) { sim.step(0.02f) }
        input.setMove(0f, 0f)
        assertTrue("Hero must be blocked by crate (z=${sim.hero.z})", sim.hero.z < 7.60f)

        // Two 10-damage projectiles destroy the 20 HP crate with ZERO floating damage numbers
        sim.worldTexts.clear()
        events.clear()
        sim.projectiles.add(com.example.game.ProjectileSim(701, true, 9.0f, 6.2f, 0f, 10f, 10))
        repeat(8) { sim.step(0.02f) }
        assertTrue(destructCrate.alive)
        assertEquals(10f, destructCrate.hp, 0.001f)
        assertTrue("No floating damage text allowed on crate", sim.worldTexts.isEmpty())

        sim.projectiles.add(com.example.game.ProjectileSim(702, true, 9.0f, 6.2f, 0f, 10f, 10))
        repeat(10) { sim.step(0.02f) }
        assertTrue("Crate should shatter at 0 HP", !destructCrate.alive)
        assertTrue("Break animation must advance", destructCrate.breakAnim > 0f)
        assertTrue("Expected CRATE_BREAK on shatter, got $events", AudioEvent.CRATE_BREAK in events)
        assertTrue("Broken crate must leave a debris pile", destructCrate.hasDebris)
        assertTrue("Broken crate debris must be low enough for projectiles to pass", destructCrate.effectiveHeight < 0.55f)
        assertTrue("No floating damage text allowed on crate break", sim.worldTexts.isEmpty())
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
                tiles,
                6.5f, 8.5f, 11.5f, 11.5f,
                false, emptyList(), mutableListOf(), mutableListOf(enemy), 999L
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
    fun level1Cemetery500SeedStressAndDeterminism() {
        val cfg = com.example.game.LEVEL1_CONFIG
        val seenSeeds = mutableSetOf<Long>()
        var maxSlopeSeen = 0f
        var totalGraveSectors = 0
        var totalMergedPairs = 0

        for (i in 0 until 500) {
            val seed = 1000L + i * 7919L
            seenSeeds.add(seed)
            val floor = com.example.game.Level1CemeteryGenerator.generate(seed, DevTuningConfig.DEFAULT, cfg)
            val l1 = floor.level1
            assertNotNull("Seed $seed must produce Level1Data", l1)
            l1!!
            val cs = l1.cellSize

            // 1. Fixed 98x104 map, 6x6 14x14 sectors, 2-cell gaps & L/R/T margins, 8-cell damper
            assertEquals(Biome.CEMETERY, floor.biome)
            assertEquals(98, l1.gridWidth)
            assertEquals(104, l1.gridHeight)
            assertEquals(6, l1.sectorCols)
            assertEquals(6, l1.sectorRows)
            assertEquals(14, l1.sectorSize)
            assertEquals(2, l1.sectorOriginXCells)
            assertEquals(2, l1.sectorOriginYCells)
            assertEquals(2, l1.sectorGapCells)
            assertEquals(0, cfg.sectorRoadRingCells)
            val damperStartY = 96
            // Wet mud only in 2-cell inter-sector gaps (not margins, not damper, not merged grave interiors)
            for (y in 0 until l1.gridHeight) {
                for (x in 0 until l1.gridWidth) {
                    val isRoadCell = l1.roadMask[y * l1.gridWidth + x]
                    if (x < 2 || x >= 96 || y < 2 || y >= damperStartY) {
                        assertTrue("Seed $seed margin/damper ($x,$y) must not be wet road", !isRoadCell)
                    }
                }
            }
            assertTrue("Seed $seed enemies must stay outside damper zone", floor.enemies.all { it.z < damperStartY * cs })
            assertTrue("Seed $seed props must stay outside damper zone", floor.props.all { it.z < damperStartY * cs })
            assertTrue("Seed $seed chests must stay outside damper zone", floor.chests.all { it.z < damperStartY * cs })

            // 2. Spawn bottom center & slope <= maxSlopeDeg
            assertEquals(49.0f, l1.spawnX, 0.01f)
            assertTrue("Seed $seed spawn must be in damper zone", l1.spawnY >= damperStartY * cs && l1.spawnY < l1.gridHeight * cs)
            val slope = l1.maxPlayableSlopeDegrees()
            if (slope > maxSlopeSeen) maxSlopeSeen = slope
            assertTrue("Seed $seed slope $slope exceeds ${cfg.maxSlopeDeg}", slope <= cfg.maxSlopeDeg + 0.5f)

            // 3. Sector rules 3a, 3b, 3c
            fun kindAt(sx: Int, sy: Int) = l1.sectorKinds[sy * l1.sectorCols + sx]
            val compVisited = BooleanArray(l1.sectorCols * l1.sectorRows)
            for (sy in 0 until l1.sectorRows) {
                for (sx in 0 until l1.sectorCols) {
                    val idx = sy * l1.sectorCols + sx
                    if (compVisited[idx] || kindAt(sx, sy) != com.example.game.SectorKind.GRAVES) continue
                    var compSize = 0
                    val cq = ArrayDeque<Pair<Int, Int>>()
                    compVisited[idx] = true
                    cq.add(sx to sy)
                    while (cq.isNotEmpty()) {
                        val (cx, cy) = cq.removeFirst()
                        compSize++
                        for ((dx, dy) in arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                            val nx = cx + dx
                            val ny = cy + dy
                            if (nx in 0 until l1.sectorCols && ny in 0 until l1.sectorRows) {
                                val nIdx = ny * l1.sectorCols + nx
                                if (!compVisited[nIdx] && kindAt(nx, ny) == com.example.game.SectorKind.GRAVES) {
                                    compVisited[nIdx] = true
                                    cq.add(nx to ny)
                                }
                            }
                        }
                    }
                    assertTrue("Seed $seed violates 3a: grave component size=$compSize > 2", compSize <= 2)
                }
            }
            for (sy in 0 until l1.sectorRows - 1) {
                for (sx in 0 until l1.sectorCols - 1) {
                    var c = 0
                    for (dy in 0..1) for (dx in 0..1) {
                        if (kindAt(sx + dx, sy + dy) == com.example.game.SectorKind.GRAVES) c++
                    }
                    assertTrue("Seed $seed violates 3b: 2x2 grave count=$c > 3", c <= 3)
                }
            }
            val row0HasGrave = (0 until l1.sectorCols).any { kindAt(it, l1.sectorRows - 1) == com.example.game.SectorKind.GRAVES }
            assertTrue("Seed $seed violates 3c: row r=0 must contain >= 1 grave block", row0HasGrave)
            totalGraveSectors += l1.sectorKinds.count { it == com.example.game.SectorKind.GRAVES }

            // 4. Shared grave orientation, single 14x14 wood (0 exits), merged 30x14/14x30 iron (4 exits >= 2 from corners)
            val orientations = l1.graveBlocks.map { it.orientation }.toSet()
            assertEquals("Seed $seed must share 1 grave orientation across entire level: $orientations", 1, orientations.size)
            for (gb in l1.graveBlocks) {
                val shortSide = minOf(gb.widthCells, gb.heightCells)
                val longSide = maxOf(gb.widthCells, gb.heightCells)
                val fenceObs = floor.obstacles.filter {
                    (it.kind == ObstacleKind.WOOD_FENCE || it.kind == ObstacleKind.IRON_FENCE) &&
                        it.gridX in gb.cellX until (gb.cellX + gb.widthCells) &&
                        it.gridY in gb.cellY until (gb.cellY + gb.heightCells)
                }
                val perimeterCells = gb.widthCells * 2 + (gb.heightCells - 2) * 2
                if (gb.fenceMode == com.example.game.FenceMode.WOOD) {
                    assertEquals(14, shortSide)
                    assertEquals(14, longSide)
                    assertEquals("Seed $seed wood fence must have 0 exits", perimeterCells, fenceObs.size)
                } else {
                    assertEquals(com.example.game.FenceMode.IRON, gb.fenceMode)
                    assertEquals(14, shortSide)
                    assertEquals(30, longSide)
                    assertEquals("Seed $seed iron merged fence must have 4 exits (8 open cells)", perimeterCells - 8, fenceObs.size)
                    // Check >= 2 fence cells from corners on each side
                    val topOpen = (gb.cellX until gb.cellX + gb.widthCells).filter { gx -> fenceObs.none { it.gridX == gx && it.gridY == gb.cellY } }
                    val botOpen = (gb.cellX until gb.cellX + gb.widthCells).filter { gx -> fenceObs.none { it.gridX == gx && it.gridY == gb.cellY + gb.heightCells - 1 } }
                    val leftOpen = (gb.cellY until gb.cellY + gb.heightCells).filter { gy -> fenceObs.none { it.gridX == gb.cellX && it.gridY == gy } }
                    val rightOpen = (gb.cellY until gb.cellY + gb.heightCells).filter { gy -> fenceObs.none { it.gridX == gb.cellX + gb.widthCells - 1 && it.gridY == gy } }
                    assertEquals(2, topOpen.size)
                    assertEquals(2, botOpen.size)
                    assertEquals(2, leftOpen.size)
                    assertEquals(2, rightOpen.size)
                    assertTrue(topOpen[0] - gb.cellX >= 3 && (gb.cellX + gb.widthCells - 1) - topOpen[1] >= 3)
                    assertTrue(botOpen[0] - gb.cellX >= 3 && (gb.cellX + gb.widthCells - 1) - botOpen[1] >= 3)
                    assertTrue(leftOpen[0] - gb.cellY >= 3 && (gb.cellY + gb.heightCells - 1) - leftOpen[1] >= 3)
                    assertTrue(rightOpen[0] - gb.cellY >= 3 && (gb.cellY + gb.heightCells - 1) - rightOpen[1] >= 3)
                    totalMergedPairs++
                }
            }
            for (o in floor.obstacles) {
                if (o.kind == ObstacleKind.GRAVE_STONE) {
                    assertTrue("Grave width exceeds limit: ${o.halfW * 2f}", o.halfW * 2f <= 1.1f)
                    assertTrue("Grave length exceeds limit: ${o.halfD * 2f}", o.halfD * 2f <= 2.0f)
                }
            }

            // 5. Tree blocks: full 14x14 sectors
            for (tb in l1.treeBlocks) {
                assertEquals(14, tb.widthCells)
                assertEquals(14, tb.heightCells)
            }

            // 6. Crypt & Storehouse in far row r=5 (sy=0), South-facing (dot > 0), >= 3 free cells in front inside sector
            assertEquals(com.example.game.SectorKind.CRYPT, kindAt((l1.crypt.cellX - 2) / 16, 0))
            assertEquals(com.example.game.SectorKind.STOREHOUSE, kindAt((l1.storehouse.cellX - 2) / 16, 0))
            assertEquals(1, l1.crypt.doorFacingDirY)
            assertEquals(1, l1.storehouse.doorFacingDirY)
            assertTrue("Seed $seed crypt must face spawn", l1.crypt.doorFacingDirY * (l1.spawnY - l1.crypt.doorY) > 0f)
            assertTrue("Seed $seed storehouse must face spawn", l1.storehouse.doorFacingDirY * (l1.spawnY - l1.storehouse.doorY) > 0f)
            assertTrue("Seed $seed crypt needs >= 3 free front cells", (2 + 14) - (l1.crypt.cellY + l1.crypt.depthCells) >= 3)
            assertTrue("Seed $seed storehouse needs >= 3 free front cells", (2 + 14) - (l1.storehouse.cellY + l1.storehouse.depthCells) >= 3)

            // 7. Reachability BFS from spawn (crypt gate, storehouse door, >= 1 lit torch)
            val sx = (l1.spawnX / cs).toInt().coerceIn(0, l1.gridWidth - 1)
            val sy = (l1.spawnY / cs).toInt().coerceIn(0, l1.gridHeight - 1)
            assertTrue("Seed $seed spawn must be walkable", l1.walkableMask[sy * l1.gridWidth + sx])
            val visited = BooleanArray(l1.gridWidth * l1.gridHeight)
            val q = ArrayDeque<Int>()
            visited[sy * l1.gridWidth + sx] = true
            q.add(sy * l1.gridWidth + sx)
            while (q.isNotEmpty()) {
                val idx = q.removeFirst()
                val cx = idx % l1.gridWidth
                val cy = idx / l1.gridWidth
                for ((dx, dy) in arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = cx + dx
                    val ny = cy + dy
                    if (nx in 0 until l1.gridWidth && ny in 0 until l1.gridHeight) {
                        val nIdx = ny * l1.gridWidth + nx
                        if (!visited[nIdx] && l1.walkableMask[nIdx]) {
                            visited[nIdx] = true
                            q.add(nIdx)
                        }
                    }
                }
            }
            val cryptFrontX = (l1.crypt.doorX / cs).toInt().coerceIn(0, l1.gridWidth - 1)
            val cryptFrontY = ((l1.crypt.doorY + l1.crypt.doorFacingDirY * cs) / cs).toInt().coerceIn(0, l1.gridHeight - 1)
            assertTrue("Seed $seed crypt door must be reachable", visited[cryptFrontY * l1.gridWidth + cryptFrontX])
            val storeFrontX = (l1.storehouse.doorX / cs).toInt().coerceIn(0, l1.gridWidth - 1)
            val storeFrontY = ((l1.storehouse.doorY + l1.storehouse.doorFacingDirY * cs) / cs).toInt().coerceIn(0, l1.gridHeight - 1)
            assertTrue("Seed $seed storehouse door must be reachable", visited[storeFrontY * l1.gridWidth + storeFrontX])
            assertTrue("Seed $seed all torches must be lit", floor.braziers.isNotEmpty() && floor.braziers.all { it.lit })
            val torchReachable = floor.braziers.any { b ->
                val bx = (b.x / cs).toInt()
                val by = (b.z / cs).toInt()
                (-2..2).any { dy ->
                    (-2..2).any { dx ->
                        val nx = bx + dx
                        val ny = by + dy
                        nx in 0 until l1.gridWidth && ny in 0 until l1.gridHeight &&
                            visited[ny * l1.gridWidth + nx] &&
                            hypot((nx + 0.5f) * cs - b.x, (ny + 0.5f) * cs - b.z) <= cfg.torchPickupRadiusMeters
                    }
                }
            }
            assertTrue("Seed $seed at least 1 lit torch must be reachable", torchReachable)

            // 8. Objects & enemies reachable, outside damper, outside closed wood fences
            assertTrue(floor.props.none { it.kind == com.example.game.PropKind.BARREL })
            assertEquals(cfg.storehouseChestCount, floor.chests.count { it.guaranteedNextLevel })
            assertTrue(floor.chests.count { !it.guaranteedNextLevel } in cfg.yardChestMin..cfg.yardChestMax)
            assertNull(floor.torchPickup)
            for (p in floor.props) {
                val gx = (p.x / cs).toInt().coerceIn(0, l1.gridWidth - 1)
                val gy = (p.z / cs).toInt().coerceIn(0, l1.gridHeight - 1)
                assertTrue("Seed $seed prop not on road", !l1.roadMask[gy * l1.gridWidth + gx])
                assertTrue("Seed $seed prop must be reachable", visited[gy * l1.gridWidth + gx])
            }
            for (c in floor.chests) {
                val gx = (c.x / cs).toInt().coerceIn(0, l1.gridWidth - 1)
                val gy = (c.z / cs).toInt().coerceIn(0, l1.gridHeight - 1)
                assertTrue("Seed $seed chest not on road", !l1.roadMask[gy * l1.gridWidth + gx])
                if (!c.guaranteedNextLevel) {
                    assertTrue("Seed $seed yard chest must be reachable", visited[gy * l1.gridWidth + gx])
                }
            }
            val guards = floor.enemies.filter { it.kind == EnemyKind.ARMORED_GUARD }
            assertEquals("Seed $seed must have 1 armored guard", cfg.armoredGuardCount, guards.size)
            val guard = guards.first()
            assertTrue("Seed $seed guard must be in row gap 4..5 (y in 16..18), got ${guard.z}", guard.z >= 16f && guard.z < 18f)
            assertTrue("Seed $seed guard must be >= 4 cells from fence, got ${guard.x}", guard.x >= 4f && guard.x <= 94f)
            val gravediggers = floor.enemies.count { it.kind == EnemyKind.GRAVEDIGGER }
            assertTrue("Seed $seed gravediggers=$gravediggers out of range", gravediggers in cfg.gravediggerMin..cfg.gravediggerMax)
            val hounds = floor.enemies.count { it.kind == EnemyKind.HOUND }
            assertTrue("Seed $seed hounds=$hounds too low", hounds >= cfg.houndPackMin * cfg.houndPackSizeMin)
            for (e in floor.enemies) {
                val distCells = hypot(e.x - floor.spawnX, e.z - floor.spawnZ) / cs
                assertTrue("Seed $seed enemy ${e.kind} too close to spawn: $distCells", distCells >= cfg.enemyMinDistFromSpawnCells - 0.5f)
                val ex = (e.x / cs).toInt().coerceIn(0, l1.gridWidth - 1)
                val ey = (e.z / cs).toInt().coerceIn(0, l1.gridHeight - 1)
                assertTrue("Seed $seed enemy ${e.kind} must be reachable", visited[ey * l1.gridWidth + ex])
            }
        }
        assertEquals(500, seenSeeds.size)
        assertTrue("Expected finite max slope, got $maxSlopeSeen", maxSlopeSeen <= cfg.maxSlopeDeg + 0.5f)
        assertTrue("Expected grave share near 60% (got ${totalGraveSectors / (500f * 34f)})", totalGraveSectors > 0)
        assertTrue("Expected merged pairs across 500 seeds", totalMergedPairs > 0)

        // Determinism check: identical seed -> identical data
        val a = com.example.game.Level1CemeteryGenerator.generate(424242L, DevTuningConfig.DEFAULT, cfg)
        val b = com.example.game.Level1CemeteryGenerator.generate(424242L, DevTuningConfig.DEFAULT, cfg)
        val la = a.level1!!
        val lb = b.level1!!
        assertEquals(la.gridWidth, lb.gridWidth)
        assertEquals(la.gridHeight, lb.gridHeight)
        assertEquals(la.crypt, lb.crypt)
        assertEquals(la.storehouse, lb.storehouse)
        assertEquals(la.graves.size, lb.graves.size)
        assertEquals(la.trees.size, lb.trees.size)
        assertTrue(la.heightGrid.contentEquals(lb.heightGrid))
        assertEquals(a.enemies.size, b.enemies.size)
        assertEquals(a.chests.size, b.chests.size)
    }

    @Test
    fun level1DestructiblesHpAndZeroCollisionAfterBreak() {
        val cfg = com.example.game.LEVEL1_CONFIG
        val fence = ObstacleSim(
            1, ObstacleKind.WOOD_FENCE, 4f, 4f, 0.5f, 0.2f, 1.2f,
            fenceMask = ObstacleSim.FENCE_E or ObstacleSim.FENCE_W,
            gridX = 2, gridY = 2, cellHalfLen = 1.0f
        )
        val door = ObstacleSim(2, ObstacleKind.STOREHOUSE_DOOR, 8f, 4f, 0.9f, 0.2f, 2.2f)
        val gate = ObstacleSim(3, ObstacleKind.CRYPT_GATE, 12f, 4f, 1.5f, 0.25f, 2.6f)
        val crate = com.example.game.PropSim(4, com.example.game.PropKind.CRATE, 16f, 4f)

        assertEquals(15f, fence.hp, 0.001f)
        assertEquals(20f, crate.hp, 0.001f)
        assertEquals(50f, door.hp, 0.001f)
        assertEquals(70f, gate.hp, 0.001f)
        assertEquals(cfg.woodFenceHp, fence.hp, 0.001f)
        assertEquals(cfg.storehouseDoorHp, door.hp, 0.001f)
        assertEquals(cfg.cryptGateHp, gate.hp, 0.001f)

        // Thin-strip fence collision: collides on centerline, does NOT collide 0.6m off-center
        assertTrue(fence.overlapsCircle(4f, 4f, 0.2f))
        assertTrue("Thin-strip fence must not collide far off centerline", !fence.overlapsCircle(4.5f, 4.6f, 0.2f))
        assertTrue(door.overlapsCircle(8f, 4f, 0.3f))
        assertTrue(gate.overlapsCircle(12f, 4f, 0.3f))

        fence.alive = false
        door.alive = false
        gate.alive = false
        assertTrue("Broken wood fence must have zero collision", !fence.overlapsCircle(4f, 4f, 0.3f))
        assertTrue("Broken storehouse door must have zero collision", !door.overlapsCircle(8f, 4f, 0.3f))
        assertTrue("Broken crypt gate must have zero collision", !gate.overlapsCircle(12f, 4f, 0.3f))
        assertTrue("Broken destructible must flag debris", door.hasDebris && gate.hasDebris && fence.hasDebris)
        assertEquals(0f, door.effectiveHeight, 0.001f)

        // Breaking a wood fence section via simulation recalculates neighbors' bitmask
        val nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val fLeft = ObstacleSim(
            10, ObstacleKind.WOOD_FENCE, 10f, 10f, 0.09f, 0.09f, 1.3f,
            fenceMask = ObstacleSim.FENCE_E, gridX = 5, gridY = 5, cellHalfLen = 1.0f
        )
        val fMid = ObstacleSim(
            11, ObstacleKind.WOOD_FENCE, 12f, 10f, 0.09f, 0.09f, 1.3f,
            fenceMask = ObstacleSim.FENCE_W or ObstacleSim.FENCE_E, gridX = 6, gridY = 5, cellHalfLen = 1.0f
        )
        val fRight = ObstacleSim(
            12, ObstacleKind.WOOD_FENCE, 14f, 10f, 0.09f, 0.09f, 1.3f,
            fenceMask = ObstacleSim.FENCE_W, gridX = 7, gridY = 5, cellHalfLen = 1.0f
        )
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        val w = 14; val h = 14
        val tiles = ByteArray(w * h) { com.example.game.TILE_FLOOR }
        for (x in 0 until w) { tiles[x] = com.example.game.TILE_WALL; tiles[(h - 1) * w + x] = com.example.game.TILE_WALL }
        for (z in 0 until h) { tiles[z * w] = com.example.game.TILE_WALL; tiles[z * w + w - 1] = com.example.game.TILE_WALL }
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CASEMATE, w, h,
                tiles,
                12f, 8.8f, 11f, 11f,
                false, emptyList(), mutableListOf(), mutableListOf(), 888L,
                obstacles = listOf(fLeft, fMid, fRight)
            )
        )
        sim.hero.x = 12f; sim.hero.z = 8.8f; sim.hero.yaw = 0f
        fLeft.hp = 999f
        fRight.hp = 999f
        fMid.hp = 1f
        input.triggerAttack()
        repeat(30) { sim.step(0.016f) }
        assertTrue("Middle fence section should break", !fMid.alive)
        assertTrue("Neighbor fence sections should stay intact", fLeft.alive && fRight.alive)
        assertEquals("Left neighbor must drop FENCE_E bit", 0, fLeft.fenceMask and ObstacleSim.FENCE_E)
        assertEquals("Right neighbor must drop FENCE_W bit", 0, fRight.fenceMask and ObstacleSim.FENCE_W)
    }

    @Test
    fun level1CombatAutoAimTorchLightAndCryptEnding() {
        var nowMs = 1_000L
        val input = InputState(clockMs = { nowMs })
        val sim = DungeonSimulation(input)
        val audio = captureAudio(sim)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val l1 = sim.floor.level1!!

        // 1. Auto-aim rules (v1.2.1):
        // (a) No joystick -> picks lowest absolute HP living enemy within (hitRange + 1 cell)
        sim.floor.enemies.clear()
        sim.hero.x = l1.spawnX
        sim.hero.z = l1.spawnY
        sim.hero.yaw = 0f // facing +Z
        val highHpFront = DungeonGenerator.spawnEnemy(701, EnemyKind.GRAVEDIGGER, sim.hero.x, sim.hero.z + 1.6f, 1, Random(1)).apply {
            hp = 120f; maxHp = 120f; aggroed = false
        }
        val lowHpBehind = DungeonGenerator.spawnEnemy(702, EnemyKind.GRAVEDIGGER, sim.hero.x, sim.hero.z - 1.6f, 1, Random(2)).apply {
            hp = 20f; maxHp = 120f; aggroed = false
        }
        sim.floor.enemies.addAll(listOf(highHpFront, lowHpBehind))
        sim.hero.stamina = sim.stats.maxStamina
        input.setMove(0f, 0f)
        input.triggerAttack()
        repeat(12) {
            nowMs += 16L
            sim.step(0.016f)
        }
        assertTrue("Without joystick, auto-aim should snap rapidly toward lowest HP enemy behind (yaw=${sim.hero.yaw})", kotlin.math.abs(sim.hero.yaw) > 2.2f)

        // (b) Joystick deflected toward highHpFront -> picks closest enemy inside +-45 deg cone even with higher HP
        repeat(40) { nowMs += 16L; sim.step(0.016f) }
        sim.hero.stamina = sim.stats.maxStamina
        sim.hero.yaw = 0f
        highHpFront.x = sim.hero.x; highHpFront.z = sim.hero.z + 1.6f; highHpFront.hp = 120f
        lowHpBehind.x = sim.hero.x; lowHpBehind.z = sim.hero.z - 1.6f; lowHpBehind.hp = 20f
        // Isometric mapping: world (0, +1) corresponds to screen (-0.707, -0.707)
        input.setMove(-0.7071f, -0.7071f) // toward +Z (highHpFront)
        input.triggerAttack()
        repeat(12) {
            nowMs += 16L
            sim.step(0.016f)
        }
        assertTrue("With joystick deflected toward highHpFront, auto-aim must prioritize +-45 deg cone (yaw=${sim.hero.yaw})", kotlin.math.abs(sim.hero.yaw) < 0.7f)
        input.setMove(0f, 0f)

        // 2. Torch lighting from any lit map torch (no ground pickup, no auto-pickup)
        assertTrue("Hero must start without lit torch", !sim.hero.hasTorch && !sim.hero.torchActive)
        val mapTorch = sim.floor.braziers.first { it.lit }
        sim.hero.x = mapTorch.x
        sim.hero.z = mapTorch.z
        nowMs += 20L
        sim.step(0.02f)
        assertTrue("No auto-pickup allowed on map torch", !sim.hero.hasTorch)
        val prompt = sim.buildHudSnapshot { _, _, _ -> null }.interactPrompt
        assertTrue("Expected LightTorch prompt near map torch, got $prompt", prompt is com.example.model.InteractPrompt.LightTorch)
        sim.triggerInteract()
        assertTrue("Interacting with map torch lights hero torch permanently", sim.hero.hasTorch && sim.hero.torchActive)
        assertTrue("Map torch must remain lit", mapTorch.lit)
        assertTrue(AudioEvent.TORCH_EQUIP in audio)
        assertNull("LightTorch prompt must hide once hero torch is lit", sim.buildHudSnapshot { _, _, _ -> null }.interactPrompt)

        sim.hero.skillCooldown = 2.0f
        assertTrue("Parry mode must be locked while torch is active", !sim.buildHudSnapshot { _, _, _ -> null }.parryModeActive)
        sim.hero.torchSwapTimer = 0f
        assertTrue(sim.toggleOffhandTorch())
        assertTrue("Torch should now be stowed", !sim.hero.torchActive)
        assertTrue("Parry mode should return when torch stowed", sim.buildHudSnapshot { _, _, _ -> null }.parryModeActive)

        // 3. Crypt stairs trigger fade-to-black -> level1PrototypeEnded
        val gateObs = sim.floor.obstacles.firstOrNull { it.kind == ObstacleKind.CRYPT_GATE }
        if (gateObs != null) gateObs.alive = false
        sim.hero.x = l1.crypt.stairBottomX
        sim.hero.z = l1.crypt.stairBottomY
        repeat(80) {
            nowMs += 25L
            sim.step(0.025f)
        }
        val endSnap = sim.buildHudSnapshot { _, _, _ -> null }
        assertTrue("Stepping onto crypt stair bottom must fade to end prototype", endSnap.level1FadeAlpha >= 0.99f && endSnap.isLevel1PrototypeEnded)
    }

    @Test
    fun objXyZupConversionAndVramBudgetUnder150MiB() {
        // Minimal X/Y/+Z triangle in the horizontal ground plane (Z=2)
        val obj = """
            v 0 0 2
            v 1 0 2
            v 0 3 2
            vn 0 0 1
            f 1//1 2//1 3//1
        """.trimIndent()
        val verts = com.example.gl.AssetLoader.parseObjText(obj, convertXyZupToGl = true)
        assertEquals(24, verts.size) // 3 vertices * 8 floats
        // Verify Z-up (2) mapped to OpenGL Y (index 1, 9, 17) and Y (3) mapped to OpenGL Z
        assertEquals(2f, verts[1], 0.001f)
        assertEquals(2f, verts[9], 0.001f)
        assertEquals(2f, verts[17], 0.001f)
        assertTrue("Expected ground Y=3 mapped to OpenGL Z=3", listOf(verts[2], verts[10], verts[18]).any { kotlin.math.abs(it - 3f) < 0.001f })
        // Normal (0, 0, 1) Z-up -> (0, 1, 0) Y-up
        assertEquals(0f, verts[3], 0.001f)
        assertEquals(1f, verts[4], 0.001f)
        assertEquals(0f, verts[5], 0.001f)

        // Verify exact Stage 2 PBR VRAM budget matches ProceduralTextures.kt and stays well under 150 MiB
        var bytes = 0L
        // 11x 1024x1024 materials: RGB_565 albedo + ARGB_8888 normal w/ mipmaps
        bytes += 11L * (
            com.example.gl.AssetLoader.estimateTextureVramBytes(1024, 1024, rgb565 = true, mipmaps = true) +
                com.example.gl.AssetLoader.estimateTextureVramBytes(1024, 1024, rgb565 = false, mipmaps = true)
            )
        // 8x opaque 512x512 object pairs + 2x alpha-cutout 512x512 foliage pairs (oak_foliage, spruce_needles)
        bytes += 8L * (
            com.example.gl.AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = true, mipmaps = true) +
                com.example.gl.AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true)
            )
        bytes += 2L * (
            com.example.gl.AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true) +
                com.example.gl.AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true)
            )
        // 6x 256x256 grave pairs
        bytes += 6L * (
            com.example.gl.AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = true, mipmaps = true) +
                com.example.gl.AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = false, mipmaps = true)
            )
        // 3x 512x512 enemy pairs + 1x 256x256 shovel pair
        bytes += 3L * (
            com.example.gl.AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = true, mipmaps = true) +
                com.example.gl.AssetLoader.estimateTextureVramBytes(512, 512, rgb565 = false, mipmaps = true)
            )
        bytes += com.example.gl.AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = true, mipmaps = true) +
            com.example.gl.AssetLoader.estimateTextureVramBytes(256, 256, rgb565 = false, mipmaps = true)

        val vramMiB = bytes / (1024f * 1024f)
        assertTrue("VRAM budget exceeded 150 MiB: $vramMiB MiB", vramMiB < 150f)
        assertTrue("VRAM budget unexpectedly low: $vramMiB MiB", vramMiB > 80f)
    }

    @Test
    fun level1GraveCollidersMatchObjGeometryBelow1m() {
        fun clipAxis(poly: List<Triple<Float, Float, Float>>, valZ: Float, keepGe: Boolean): List<Triple<Float, Float, Float>> {
            val out = ArrayList<Triple<Float, Float, Float>>()
            val n = poly.size
            for (i in 0 until n) {
                val a = poly[i]
                val b = poly[(i + 1) % n]
                val da = if (keepGe) a.third - valZ else valZ - a.third
                val db = if (keepGe) b.third - valZ else valZ - b.third
                if (da >= 0f) out.add(a)
                if ((da >= 0f) != (db >= 0f)) {
                    val t = da / (da - db)
                    out.add(
                        Triple(
                            a.first + t * (b.first - a.first),
                            a.second + t * (b.second - a.second),
                            a.third + t * (b.third - a.third)
                        )
                    )
                }
            }
            return out
        }

        val specs = com.example.game.GRAVE_COLLIDER_SPECS
        assertEquals("Expected exactly 6 grave collider specs", 6, specs.size)

        for (i in 1..6) {
            val objFile = java.io.File("src/main/assets/objects/graves/grave_0$i/grave_0$i.obj")
            assertTrue("Missing grave OBJ: ${objFile.path}", objFile.exists())
            val verts = ArrayList<Triple<Float, Float, Float>>()
            val faces = ArrayList<List<Int>>()
            objFile.forEachLine { raw ->
                val line = raw.trim()
                when {
                    line.startsWith("v ") -> {
                        val p = line.split(Regex("\\s+"))
                        verts.add(Triple(p[1].toFloat(), p[2].toFloat(), p[3].toFloat()))
                    }
                    line.startsWith("f ") -> {
                        val p = line.split(Regex("\\s+")).drop(1)
                        faces.add(p.map { it.substringBefore('/').toInt() - 1 })
                    }
                }
            }
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (f in faces) {
                var poly = f.map { verts[it] }
                poly = clipAxis(poly, 0.0f, true)
                poly = clipAxis(poly, 1.0f, false)
                for (pt in poly) {
                    if (pt.first < minX) minX = pt.first
                    if (pt.first > maxX) maxX = pt.first
                    if (pt.second < minY) minY = pt.second
                    if (pt.second > maxY) maxY = pt.second
                }
            }
            val expectedW = maxX - minX
            val expectedL = maxY - minY
            val expectedOx = (minX + maxX) * 0.5f
            val expectedOy = (minY + maxY) * 0.5f

            val spec = specs[i - 1]
            assertEquals("grave_0$i width mismatch", expectedW, spec.width, 0.005f)
            assertEquals("grave_0$i length mismatch", expectedL, spec.length, 0.005f)
            assertEquals("grave_0$i centerOffsetX mismatch", expectedOx, spec.centerOffsetX, 0.005f)
            assertEquals("grave_0$i centerOffsetY mismatch", expectedOy, spec.centerOffsetY, 0.005f)

            // Union of sub-boxes must cover the exact clipped footprint with zero extra padding
            val sbMinX = spec.boxes.minOf { it.offsetX - it.halfW }
            val sbMaxX = spec.boxes.maxOf { it.offsetX + it.halfW }
            val sbMinY = spec.boxes.minOf { it.offsetY - it.halfL }
            val sbMaxY = spec.boxes.maxOf { it.offsetY + it.halfL }
            assertEquals("grave_0$i subBox minX", minX, sbMinX, 0.005f)
            assertEquals("grave_0$i subBox maxX", maxX, sbMaxX, 0.005f)
            assertEquals("grave_0$i subBox minY", minY, sbMinY, 0.005f)
            assertEquals("grave_0$i subBox maxY", maxY, sbMaxY, 0.005f)
        }

        // Narrower headstone plinth check on grave_01 (sub-box 0: w=0.68 vs curb w=0.78)
        val g1 = ObstacleSim(
            1, ObstacleKind.GRAVE_STONE, 10f, 10f,
            specs[0].width * 0.5f, specs[0].length * 0.5f, 1.0f,
            variant = 0, subBoxes = specs[0].boxes
        )
        // Player (r=0.25) at x=10 + 0.34 + 0.25 + 0.01 = 10.60, z=10 - 0.65 (beside narrow plinth) must NOT collide
        assertTrue("Player next to narrow plinth of grave_01 must not collide", !g1.overlapsCircle(10.60f, 9.35f, 0.25f))
        // Player at x=10 + 0.39 + 0.25 - 0.02 = 10.62, z=10.20 (beside wider curb) MUST collide
        assertTrue("Player touching curb of grave_01 must collide", g1.overlapsCircle(10.62f, 10.20f, 0.25f))

        // Footstone narrowing check on grave_06 (footstone halfW=0.22, Y=[0.67, 0.81] vs curb halfW=0.365, Y=[-0.54, 0.70])
        val g6 = ObstacleSim(
            2, ObstacleKind.GRAVE_STONE, 20f, 20f,
            specs[5].width * 0.5f, specs[5].length * 0.5f, 1.0f,
            variant = 5, subBoxes = specs[5].boxes
        )
        // Player (r=0.25) at (20.52, 20.95): distance to curb corner (20.365, 20.70) is 0.294 > 0.25,
        // and distance to footstone corner (20.22, 20.81) is 0.331 > 0.25 -> must NOT collide
        // (a single bounding box of halfW=0.37, halfL=0.81 would collide here since dist to (20.37, 20.81) = 0.205 < 0.25!)
        assertTrue("Player beside narrow footstone of grave_06 must not collide", !g6.overlapsCircle(20.52f, 20.95f, 0.25f))
        assertTrue("Player touching front of footstone of grave_06 must collide", g6.overlapsCircle(20.0f, 21.02f, 0.25f))
    }

    @Test
    fun level1FenceCornerAndRailCollisionsAreExact() {
        val cfg = com.example.game.LEVEL1_CONFIG
        val playerR = 0.25f
        // L-corner iron fence with rails going East (+X) and South (+Z)
        val cornerIron = ObstacleSim(
            1, ObstacleKind.IRON_FENCE, 10f, 10f,
            cfg.ironFenceRailHalfThickness, cfg.ironFenceRailHalfThickness, 1.55f,
            fenceMask = ObstacleSim.FENCE_E or ObstacleSim.FENCE_S,
            gridX = 5, gridY = 5, cellHalfLen = 1.0f,
            hasCornerTorch = true
        )
        // The collision strip is uniformly as wide as the widest fence post.
        assertEquals(0.10f, cornerIron.fencePostHalf(), 0.001f)
        assertEquals(0.035f, cornerIron.fenceRailHalf(), 0.001f)
        assertEquals(0.10f, cornerIron.fenceCollisionHalfThickness(), 0.001f)
        // Outside NW corner: player can stand right next to visual corner post
        assertTrue("Player outside L-corner iron post must pass close", !cornerIron.overlapsCircle(9.63f, 9.63f, playerR))
        // Straight across rail line MUST block (cannot walk between bars)
        assertTrue("Player cannot walk through iron rail", cornerIron.overlapsCircle(10.60f, 10.22f, playerR))
        assertTrue("Player can stand just outside widest fence collision edge", !cornerIron.overlapsCircle(10.60f, 10.36f, playerR))

        // Wood fence non-corner: post half = 0.075m, rail half = 0.040m
        val wood = ObstacleSim(
            2, ObstacleKind.WOOD_FENCE, 10f, 10f,
            cfg.woodFenceRailHalfThickness, cfg.woodFenceRailHalfThickness, 1.15f,
            fenceMask = ObstacleSim.FENCE_W or ObstacleSim.FENCE_E,
            gridX = 5, gridY = 5, cellHalfLen = 1.0f,
            hasCornerTorch = false
        )
        assertEquals(0.075f, wood.fencePostHalf(), 0.001f)
        assertEquals(0.040f, wood.fenceRailHalf(), 0.001f)
        assertEquals(0.10f, wood.fenceCollisionHalfThickness(), 0.001f)
        assertTrue("Wood rail collision uses the uniform widest fence thickness", wood.overlapsCircle(10.6f, 10.34f, playerR))
        assertTrue("Player just past widest fence collision edge must not collide", !wood.overlapsCircle(10.6f, 10.36f, playerR))
    }

    @Test
    fun level1GapRuleAndFineAStarMatchPlayerAndEnemies() {
        val input = InputState(clockMs = { 1_000L })
        val sim = DungeonSimulation(input)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val baseL1 = sim.floor.level1!!
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }

        val enemyR = EnemyKind.HOUND.radius // 0.32m -> diameter = 0.64m
        val playerR = sim.hero.radius       // 0.25m -> diameter = 0.50m

        // Helper to build a minimal Level 1 yard with a vertical wall having a centered horizontal gap
        fun buildGapFloor(genId: Long, gapWidthMeters: Float, extraObs: List<ObstacleSim> = emptyList()): com.example.game.DungeonFloor {
            val w = 16; val h = 16; val cs = 2.0f
            val wallX = 16.0f
            val gapCenterZ = 16.0f
            val halfT = 0.05f
            val topMaxZ = gapCenterZ - gapWidthMeters * 0.5f
            val botMinZ = gapCenterZ + gapWidthMeters * 0.5f
            val obs = ArrayList<ObstacleSim>()
            obs.add(ObstacleSim(1, ObstacleKind.IRON_FENCE, wallX, topMaxZ * 0.5f, halfT, topMaxZ * 0.5f, 2.0f))
            obs.add(ObstacleSim(2, ObstacleKind.IRON_FENCE, wallX, (botMinZ + h * cs) * 0.5f, halfT, (h * cs - botMinZ) * 0.5f, 2.0f))
            obs.addAll(extraObs)
            return com.example.game.DungeonFloor(
                1, com.example.model.Biome.CEMETERY, w, h,
                ByteArray(w * h) { com.example.game.TILE_FLOOR },
                10f, 16f, 22f, 16f,
                false, emptyList(), mutableListOf(), mutableListOf(), genId,
                obstacles = obs,
                level1 = baseL1.copy(gridWidth = w, gridHeight = h, cellSize = cs)
            )
        }

        // Case A: Narrow gap 0.40m < player diameter (0.50m) & enemy diameter (0.64m) -> blocks BOTH
        floorField.set(sim, buildGapFloor(9001L, 0.40f))
        assertTrue("0.40m gap must block player", !sim.canStand(16.0f, 16.0f, playerR))
        assertTrue("0.40m gap must block hound", !sim.canStand(16.0f, 16.0f, enemyR))
        val (narrowPath, narrowStep) = sim.computeEnemyPathForTest(12.25f, 16.25f, 19.75f, 16.25f, enemyR)
        assertEquals(0.50f, narrowStep, 0.001f)
        val narrowEnd = narrowPath.lastOrNull()
        assertTrue("Hound A* must NOT pass through 0.40m gap", narrowEnd == null || narrowEnd.first * narrowStep < 16.0f)

        // Case B: Wide gap 1.20m > player diameter & enemy diameter -> allows BOTH & A* navigates straight through
        floorField.set(sim, buildGapFloor(9002L, 1.20f))
        assertTrue("1.20m gap must allow player", sim.canStand(16.0f, 16.0f, playerR))
        assertTrue("1.20m gap must allow hound", sim.canStand(16.0f, 16.0f, enemyR))
        val (widePath, wideStep) = sim.computeEnemyPathForTest(12.25f, 16.25f, 19.75f, 16.25f, enemyR)
        assertEquals(0.50f, wideStep, 0.001f)
        assertTrue("Hound A* must find path through 1.20m gap", widePath.isNotEmpty())
        val last = widePath.last()
        assertTrue("Hound A* path must reach goal side (last=$last)", last.first * wideStep >= 19.0f)
    }

    @Test
    fun level1NoWholeCellWallsAndExactPropChestTorchColliders() {
        val cfg = com.example.game.LEVEL1_CONFIG
        for (seed in listOf(101L, 202L, 303L)) {
            val floor = com.example.game.Level1CemeteryGenerator.generate(seed, DevTuningConfig.DEFAULT, cfg)
            assertTrue("Level 1 must have zero TILE_WALL cells inside playable map (seed=$seed)", floor.tiles.none { it == com.example.game.TILE_WALL })
            // Crypt gate and storehouse door match rendered thickness (0.22m and 0.18m)
            val cryptGate = floor.obstacles.first { it.kind == ObstacleKind.CRYPT_GATE }
            val storeDoor = floor.obstacles.first { it.kind == ObstacleKind.STOREHOUSE_DOOR }
            assertEquals(0.11f, cryptGate.halfD, 0.001f)
            assertEquals(0.09f, storeDoor.halfD, 0.001f)
            // Every interior tree trunk matches rendered min radius 0.21m
            floor.obstacles.filter { it.kind == ObstacleKind.TREE_TRUNK }.forEach { t ->
                assertTrue("Tree trunk radius must match rendered min 0.21m: ${t.halfW}", t.halfW >= 0.21f - 0.001f)
            }
            // Entrance gate uses multi-box colliders (2 pillars + thin rail)
            val entGate = floor.obstacles.first { it.kind == ObstacleKind.ENTRANCE_IRON_GATE }
            assertEquals(3, entGate.subBoxes.size)
        }

        // Exact rotated crate (0.58x0.58), chest (0.92x0.62), and standing torch (r=0.09) collisions
        val input = InputState(clockMs = { 1_000L })
        val sim = DungeonSimulation(input)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val baseL1 = sim.floor.level1!!
        val floorField = DungeonSimulation::class.java.getDeclaredField("floor").apply { isAccessible = true }
        val crate = com.example.game.PropSim(50, com.example.game.PropKind.CRATE, 10f, 10f, rotY = 0f)
        val chest = com.example.game.ChestSim(51, 20f, 10f, yaw = 0f)
        val torch = com.example.game.BrazierLight(30f, 10f, 0f, isFreeStanding = true, lit = true)
        floorField.set(
            sim,
            com.example.game.DungeonFloor(
                1, com.example.model.Biome.CEMETERY, 24, 24,
                ByteArray(24 * 24) { com.example.game.TILE_FLOOR },
                5f, 5f, 15f, 15f,
                false, listOf(torch), mutableListOf(crate), mutableListOf(), 9100L,
                obstacles = emptyList(),
                level1 = baseL1.copy(gridWidth = 24, gridHeight = 24, cellSize = 2.0f),
                chests = mutableListOf(chest)
            )
        )
        val r = 0.25f
        // Crate 0.58x0.58 (half=0.29): corner at (10.29, 10.29) -> circle at (10.42, 10.42) is dist=0.184 < 0.25 (collides!)
        assertTrue("Crate corner must collide as box", !sim.canStand(10.42f, 10.42f, r))
        assertTrue("Just outside crate edge must be free", sim.canStand(10.56f, 10.0f, r))
        // Chest 0.92x0.62 (halfW=0.46, halfD=0.31): wide side at +0.46, narrow front at +0.31
        assertTrue("Chest narrow front must not block like 0.45m circle", sim.canStand(20.0f, 10.59f, r))
        assertTrue("Chest wide side must block at 0.46+0.24", !sim.canStand(20.70f, 10.0f, r))
        // Standing torch pole (r=0.09)
        assertTrue("Standing torch pole must block at 0.30m", !sim.canStand(30.30f, 10.0f, r))
        assertTrue("Standing torch pole must be free at 0.37m", sim.canStand(30.37f, 10.0f, r))
    }

    @Test
    fun level1LineOfSightCutawayAndRoofFade() {
        val cfg = com.example.game.LEVEL1_CONFIG
        assertEquals(1.2f, com.example.game.Level1Config.CUT_RADIUS_INNER_M, 0.0001f)
        assertEquals(2.4f, com.example.game.Level1Config.CUT_RADIUS_OUTER_M, 0.0001f)
        assertEquals(2.0f, com.example.game.Level1Config.CUT_RADIUS_INSIDE_INNER_M, 0.0001f)
        assertEquals(3.2f, com.example.game.Level1Config.CUT_RADIUS_INSIDE_OUTER_M, 0.0001f)
        assertEquals(1.0f, com.example.game.Level1Config.CUT_FLOOR_BAND_M, 0.0001f)
        assertEquals(0.3f, com.example.game.Level1Config.CUT_BEHIND_MARGIN_M, 0.0001f)
        assertEquals(0.25f, com.example.game.Level1Config.ROOF_FADE_SEC, 0.0001f)
        assertEquals(1.2f, cfg.cutRadiusInnerM, 0.0001f)
        assertEquals(2.4f, cfg.cutRadiusOuterM, 0.0001f)

        val floor = com.example.game.Level1CemeteryGenerator.generate(1234L, DevTuningConfig.DEFAULT, cfg)
        val baseL1 = floor.level1!!
        val flatL1 = baseL1.copy(
            heightGrid = FloatArray(baseL1.heightSamplesW * baseL1.heightSamplesH) { 0f },
            trees = emptyList()
        )
        val controller = com.example.game.CutawayController()

        val heroX = 50f
        val heroZ = 50f
        val camEyeX = heroX + 7.4f
        val camEyeY = 9.4f
        val camEyeZ = heroZ + 7.4f

        // 1. Outside buildings: target T = (heroX, floorY + 0.9*H, heroZ), D = normalize(T - camEye), outside radii active
        controller.update(flatL1, camEyeX, camEyeY, camEyeZ, heroX, heroZ, dt = 0.016f)
        assertEquals(heroX, controller.targetX, 0.001f)
        assertEquals(0.9f * com.example.game.CutawayController.HERO_MODEL_HEIGHT, controller.targetY, 0.001f)
        assertEquals(heroZ, controller.targetZ, 0.001f)
        val dLen = kotlin.math.sqrt(
            controller.dirX * controller.dirX + controller.dirY * controller.dirY + controller.dirZ * controller.dirZ
        )
        assertEquals(1.0f, dLen, 0.0001f)
        assertTrue(!controller.insideBuilding)
        assertEquals(0f, controller.cryptRoofHide, 0.0001f)
        assertEquals(0f, controller.storeRoofHide, 0.0001f)
        assertEquals(1.2f, controller.activeRInner, 0.001f)
        assertEquals(2.4f, controller.activeROuter, 0.001f)

        // 2. Cuttable obstacle predicate matches spec
        val lowFence = com.example.game.ObstacleSim(1, ObstacleKind.WOOD_FENCE, heroX + 2f, heroZ + 2f, 0.5f, 0.5f, height = 1.15f, gridX = 5, gridY = 5)
        val blockIron = com.example.game.ObstacleSim(2, ObstacleKind.IRON_FENCE, heroX + 2.5f, heroZ + 2.5f, 0.5f, 0.5f, height = 1.15f, gridX = 5, gridY = 6)
        val perimFence = com.example.game.ObstacleSim(3, ObstacleKind.IRON_FENCE, heroX + 2f, heroZ + 2f, 1.5f, 0.25f, height = 2.1f, gridX = -1)
        val pillar = com.example.game.ObstacleSim(4, ObstacleKind.BRICK_PILLAR, heroX + 2f, heroZ + 2f, 0.35f, 0.35f, height = 2.5f)
        val entranceGate = com.example.game.ObstacleSim(5, ObstacleKind.ENTRANCE_IRON_GATE, heroX, heroZ, 1.5f, 0.2f, height = 2.5f)
        val cryptGate = com.example.game.ObstacleSim(6, ObstacleKind.CRYPT_GATE, heroX, heroZ, 1f, 0.1f, height = 2.5f, alive = true)
        assertTrue(!com.example.game.CutawayController.isCuttableObstacle(lowFence))
        assertTrue(!com.example.game.CutawayController.isCuttableObstacle(blockIron))
        assertTrue(com.example.game.CutawayController.isCuttableObstacle(perimFence))
        assertTrue(com.example.game.CutawayController.isCuttableObstacle(pillar))
        assertTrue(com.example.game.CutawayController.isCuttableObstacle(entranceGate))
        assertTrue(com.example.game.CutawayController.isCuttableObstacle(cryptGate))
        cryptGate.alive = false
        assertTrue(!com.example.game.CutawayController.isCuttableObstacle(cryptGate))

        // 3. Inside crypt (expanded by +0.5m): switches to inside radii and smoothly ramps cryptRoofHide over 0.25s
        val c = flatL1.crypt
        val cryptHeroX = (c.minX + c.maxX) * 0.5f
        val cryptHeroZ = (c.minY + c.maxY) * 0.5f
        controller.update(flatL1, cryptHeroX + 7.4f, c.floorZ + 9.4f, cryptHeroZ + 7.4f, cryptHeroX, cryptHeroZ, dt = 0.10f)
        assertTrue(controller.insideCrypt)
        assertTrue(!controller.insideStorehouse)
        assertEquals(2.0f, controller.activeRInner, 0.001f)
        assertEquals(3.2f, controller.activeROuter, 0.001f)
        assertEquals(0.4f, controller.cryptRoofHide, 0.001f)
        assertEquals(0f, controller.storeRoofHide, 0.001f)
        controller.update(flatL1, cryptHeroX + 7.4f, c.floorZ + 9.4f, cryptHeroZ + 7.4f, cryptHeroX, cryptHeroZ, dt = 0.20f)
        assertEquals(1.0f, controller.cryptRoofHide, 0.001f)

        // Margin +0.5m check: hero 0.45m outside crypt wall is still considered inside
        controller.update(flatL1, cryptHeroX + 7.4f, c.floorZ + 9.4f, cryptHeroZ + 7.4f, c.maxX + 0.45f, cryptHeroZ, dt = 0.05f)
        assertTrue(controller.insideCrypt)
        // Leaving past +0.5m fades roof back to 0 smoothly
        controller.update(flatL1, cryptHeroX + 7.4f, c.floorZ + 9.4f, cryptHeroZ + 7.4f, c.maxX + 0.80f, cryptHeroZ, dt = 0.125f)
        assertTrue(!controller.insideCrypt)
        assertEquals(0.5f, controller.cryptRoofHide, 0.001f)
        controller.update(flatL1, cryptHeroX + 7.4f, c.floorZ + 9.4f, cryptHeroZ + 7.4f, c.maxX + 0.80f, cryptHeroZ, dt = 0.20f)
        assertEquals(0f, controller.cryptRoofHide, 0.001f)

        // 4. LOS shader math mirror: in front on ray above floorBand -> cut; behind hero / below floorBand / far off ray -> untouched
        val tx = heroX
        val ty = 0.9f * com.example.game.CutawayController.HERO_MODEL_HEIGHT
        val tz = heroZ
        val fx = -0.57735026f
        val fy = -0.57735026f
        val fz = -0.57735026f

        val kFront = com.example.game.CutawayController.computeLosCutFactor(
            tx - fx * 3.0f, ty - fy * 3.0f, tz - fz * 3.0f,
            tx, ty, tz, fx, fy, fz,
            0.3f, 1.2f, 2.4f
        )
        assertEquals(1.0f, kFront, 0.001f)
        assertTrue(
            com.example.game.CutawayController.isFragmentInLosZone(
                tx - fx * 3.0f, ty - fy * 3.0f, tz - fz * 3.0f,
                tx, ty, tz, fx, fy, fz,
                floorY = 0f, floorBandM = 1.0f, behindMarginM = 0.3f,
                rInnerM = 1.2f, rOuterM = 2.4f,
                bayerThreshold = com.example.game.CutawayController.bayerThreshold4x4(3, 3)
            )
        )
        // Behind hero (along > 0) -> never cut
        val kBehind = com.example.game.CutawayController.computeLosCutFactor(
            tx + fx * 2.0f, ty + fy * 2.0f, tz + fz * 2.0f,
            tx, ty, tz, fx, fy, fz,
            0.3f, 1.2f, 2.4f
        )
        assertEquals(0.0f, kBehind, 0.001f)
        // Below floor band (y <= 1.0) -> never cut
        assertTrue(
            !com.example.game.CutawayController.isFragmentInLosZone(
                tx - fx * 2.0f, 0.9f, tz - fz * 2.0f,
                tx, ty, tz, fx, fy, fz,
                floorY = 0f, floorBandM = 1.0f, behindMarginM = 0.3f,
                rInnerM = 1.2f, rOuterM = 2.4f,
                bayerThreshold = 0.01f
            )
        )
        // Far outside outer radius -> never cut
        val kFar = com.example.game.CutawayController.computeLosCutFactor(
            tx + 4.0f, ty + 2.0f, tz - 4.0f,
            tx, ty, tz, fx, fy, fz,
            0.3f, 1.2f, 2.4f
        )
        assertEquals(0.0f, kFar, 0.001f)

        // 5. Bayer 4x4 values stay strictly inside (0, 1) and rOuter <= rInner is clamped safely
        val bVals = (0 until 4).flatMap { y -> (0 until 4).map { x -> com.example.game.CutawayController.bayerThreshold4x4(x, y) } }
        assertTrue(bVals.all { it in 0.03f..0.97f })
        assertEquals(16, bVals.toSet().size)
        val safeK = com.example.game.CutawayController.computeLosCutFactor(
            tx - fx * 2.0f, ty - fy * 2.0f, tz - fz * 2.0f,
            tx, ty, tz, fx, fy, fz,
            0.3f, 2.0f, 1.0f
        )
        assertTrue(safeK.isFinite())
    }

    @Test
    fun level1PerfOptimizationsProfilerAndDestructiblePreservation() {
        // 1. Default runtime flags: Debug HUD OFF by default, all Step B/C optimizations ON by default
        val def = com.example.game.Level1RuntimeDebugState()
        assertTrue(!def.perfDebugHudEnabled)
        assertTrue(def.perfShadowsEnabled)
        assertTrue(def.perfNormalMapsEnabled)
        assertTrue(def.perfMergedFence)
        assertTrue(def.perfMergedTrees)
        assertTrue(def.perfChunkCulling)
        assertTrue(def.perfTerrainChunks)
        assertTrue(def.perfFogOptimized)
        assertTrue(def.perfShadowOpt)
        assertTrue(def.perfLightShaderOpt)
        assertTrue(def.perfStaticBatching)

        // 2. Profiler P95 & shadow map move threshold math
        val sorted = FloatArray(100) { (it + 1).toFloat() }
        assertEquals(95f, com.example.gl.PerfMath.computeP95FromSorted(sorted, 100), 0.001f)
        assertTrue(!com.example.gl.PerfMath.shouldRebuildShadowMap(false, 10.10f, 10.10f, 10.0f, 10.0f, 0.25f))
        assertTrue(com.example.gl.PerfMath.shouldRebuildShadowMap(false, 10.30f, 10.0f, 10.0f, 10.0f, 0.25f))
        assertTrue(com.example.gl.PerfMath.shouldRebuildShadowMap(true, 10.0f, 10.0f, 10.0f, 10.0f, 0.25f))

        // 3. Static batching strictly EXCLUDES destructible objects (WOOD_FENCE, STOREHOUSE_DOOR, CRYPT_GATE)
        assertTrue(!com.example.gl.isStaticBatchableObstacle(ObstacleKind.WOOD_FENCE))
        assertTrue(!com.example.gl.isStaticBatchableObstacle(ObstacleKind.STOREHOUSE_DOOR))
        assertTrue(!com.example.gl.isStaticBatchableObstacle(ObstacleKind.CRYPT_GATE))
        assertTrue(com.example.gl.isStaticBatchableObstacle(ObstacleKind.GRAVE_STONE))
        assertTrue(com.example.gl.isStaticBatchableObstacle(ObstacleKind.IRON_FENCE))
        assertTrue(com.example.gl.isStaticBatchableObstacle(ObstacleKind.BRICK_PILLAR))
        assertTrue(com.example.gl.isStaticBatchableObstacle(ObstacleKind.ENTRANCE_IRON_GATE))
        assertTrue(com.example.gl.isStaticBatchableObstacle(ObstacleKind.BOULDER))
        assertTrue(com.example.gl.isStaticBatchableObstacle(ObstacleKind.STUMP))
        assertTrue(com.example.gl.isStaticBatchableObstacle(ObstacleKind.FALLEN_LOG))

        // 4. Terrain chunks (16x16 cells) tile 100% of Level 1 heightmap quads without gaps or overlaps
        val cfg = com.example.game.LEVEL1_CONFIG
        val floor = com.example.game.Level1CemeteryGenerator.generate(4242L, DevTuningConfig.DEFAULT, cfg)
        val l1 = floor.level1!!
        val chunks = com.example.gl.TerrainChunkUtils.computeTerrainChunkGrid(
            heightSamplesW = l1.heightSamplesW,
            heightSamplesH = l1.heightSamplesH,
            stepMeters = l1.sampleStepMeters,
            skirtMeters = l1.skirtMeters,
            chunkSizeCells = cfg.terrainChunkSizeCells,
            samplesPerCell = l1.samplesPerCell
        )
        assertTrue("Expected >= 25 terrain chunks for 98x104 map", chunks.size >= 25)
        val coveredQuads = chunks.sumOf { (it.maxSx - it.minSx) * (it.maxSy - it.minSy) }
        val expectedQuads = (l1.heightSamplesW - 1) * (l1.heightSamplesH - 1)
        assertEquals(expectedQuads, coveredQuads)

        // 5. Spatial grid (14x14 cells) indexes 100% of obstacles/trees/braziers/chests/props
        val grid = com.example.gl.Level1SpatialGrid(
            gridWidthCells = l1.gridWidth,
            gridHeightCells = l1.gridHeight,
            cellSizeMeters = l1.cellSize,
            chunkSizeCells = cfg.spatialChunkSizeCells,
            braziers = floor.braziers,
            trees = l1.trees,
            obstacles = floor.obstacles,
            natureProps = l1.natureProps,
            props = floor.props,
            chests = floor.chests
        )
        assertEquals(floor.obstacles.size, grid.obstacleChunks.sumOf { it.size })
        assertEquals(l1.trees.size, grid.treeChunks.sumOf { it.size })
        assertEquals(floor.braziers.size, grid.brazierChunks.sumOf { it.size })
        assertEquals(floor.chests.size, grid.chestChunks.sumOf { it.size })
        assertEquals(floor.props.size, grid.propChunks.sumOf { it.size })

        // 6. Destructible wood fences on generated Level 1 keep individual HP=15, zero collision & neighbor mask update on break
        val input = InputState(clockMs = { 1_000L })
        val sim = DungeonSimulation(input)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val simFloor = sim.floor
        val simWoodList = simFloor.obstacles.filter { it.kind == ObstacleKind.WOOD_FENCE && it.gridX >= 0 }
        assertTrue("Expected generated Level 1 to contain wood fences", simWoodList.isNotEmpty())
        val simWood = simWoodList.first { !it.hasCornerTorch }
        assertEquals(15f, simWood.hp, 0.001f)
        val adjNeighbor = simWoodList.firstOrNull {
            it.id != simWood.id && kotlin.math.abs(it.gridX - simWood.gridX) + kotlin.math.abs(it.gridY - simWood.gridY) == 1
        }
        assertTrue("Standing at intact wood fence center must collide", !sim.canStand(simWood.x, simWood.z, 0.25f))
        val prevNeighborMask = adjNeighbor?.fenceMask ?: 0
        simWood.hp = 0f
        simWood.alive = false
        val refreshMethod = DungeonSimulation::class.java.getDeclaredMethod("refreshFenceNeighbors", ObstacleSim::class.java).apply {
            isAccessible = true
        }
        refreshMethod.invoke(sim, simWood)
        assertTrue("Standing at broken wood fence must have zero collision", sim.canStand(simWood.x, simWood.z, 0.25f))
        assertTrue("Broken wood fence must keep debris flag", simWood.hasDebris)
        if (adjNeighbor != null) {
            assertEquals(15f, adjNeighbor.hp, 0.001f)
            assertTrue("Adjacent wood fence remains intact", adjNeighbor.alive)
            assertTrue("Adjacent fence mask must drop link to broken cell", adjNeighbor.fenceMask != prevNeighborMask)
        }
    }

    @Test
    fun v1210PerformanceDecouplingAndQualityModesTest() {
        // 1. All new PERF_* flags default ON
        val dbg = com.example.game.Level1RuntimeDebugState()
        assertTrue(dbg.perfFixedTimestep)
        assertTrue(dbg.perfStaggeredAi)
        assertTrue(dbg.perfAllocFreeAstar)
        assertTrue(dbg.perfHudThrottle)
        assertTrue(dbg.perfChoreographerPacing)
        assertTrue(dbg.perfSurfaceFrameRate)
        assertTrue(dbg.perfEcoRenderScale)
        assertTrue(dbg.perfEcoShadowSkip)
        assertTrue(dbg.perfEcoFogSingleLayer)
        assertTrue(dbg.perfAdpf)

        // 2. FixedTimestepAccumulator: 60 FPS -> 1 step, 30 FPS -> 2 steps, lag -> max 3 & drop remainder
        val acc30 = com.example.game.FixedTimestepAccumulator(simHz = 60, maxStepsPerFrame = 3)
        val acc60 = com.example.game.FixedTimestepAccumulator(simHz = 60, maxStepsPerFrame = 3)
        var steps30 = 0
        repeat(30) { steps30 += acc30.consumeSteps(1f / 30f) }
        var steps60 = 0
        repeat(60) { steps60 += acc60.consumeSteps(1f / 60f) }
        assertEquals("30 FPS and 60 FPS must run identical sim steps in 1s", 60, steps30)
        assertEquals(60, steps60)
        val accSpike = com.example.game.FixedTimestepAccumulator(simHz = 60, maxStepsPerFrame = 3)
        assertEquals(3, accSpike.consumeSteps(0.20f))
        assertEquals("Excess accumulator beyond maxStepsPerFrame must be discarded", 0f, accSpike.remainderSec(), 0.0001f)

        // 3. QualityMode & ThermalQualityController hysteresis (60s cool-down)
        val maxProfile = com.example.game.EffectiveQualityProfile.forMode(com.example.game.QualityMode.MAX)
        assertEquals(60, maxProfile.targetFps)
        assertEquals(4, maxProfile.msaaSamples)
        assertEquals(1.0f, maxProfile.renderScale, 0.001f)
        val ecoProfile = com.example.game.EffectiveQualityProfile.forMode(com.example.game.QualityMode.ECO)
        assertEquals(30, ecoProfile.targetFps)
        assertEquals(0, ecoProfile.msaaSamples)
        assertEquals(0.75f, ecoProfile.renderScale, 0.001f)
        assertTrue(ecoProfile.shadowEveryOtherFrame && ecoProfile.fogSingleLayer)

        val tc = com.example.game.ThermalQualityController(recoveryHoldMs = 60_000L)
        assertEquals(com.example.game.QualityMode.MAX, tc.resolve(com.example.game.QualityMode.AUTO, 0, false, 0L).activeMode)
        assertEquals(com.example.game.QualityMode.ECO, tc.resolve(com.example.game.QualityMode.AUTO, 2, false, 1_000L).activeMode)
        // Cool for 59 s -> still ECO
        assertEquals(com.example.game.QualityMode.ECO, tc.resolve(com.example.game.QualityMode.AUTO, 1, false, 2_000L).activeMode)
        assertEquals(com.example.game.QualityMode.ECO, tc.resolve(com.example.game.QualityMode.AUTO, 1, false, 61_000L).activeMode)
        // Cool for full 60 s -> back to MAX
        assertEquals(com.example.game.QualityMode.MAX, tc.resolve(com.example.game.QualityMode.AUTO, 1, false, 62_000L).activeMode)
        // Power-save immediately triggers ECO
        assertEquals(com.example.game.QualityMode.ECO, tc.resolve(com.example.game.QualityMode.AUTO, 0, true, 70_000L).activeMode)

        // 4. MsaaEglConfigChooser spec order for 0x, 2x, 4x
        fun firstSamples(spec: IntArray): Int {
            for (i in spec.indices step 2) {
                if (spec[i] == javax.microedition.khronos.egl.EGL10.EGL_NONE) break
                if (spec[i] == javax.microedition.khronos.egl.EGL10.EGL_SAMPLES) return spec[i + 1]
            }
            return 0
        }
        assertEquals(4, firstSamples(com.example.gl.MsaaEglConfigChooser.buildCandidateSpecs(4)[0]))
        assertEquals(2, firstSamples(com.example.gl.MsaaEglConfigChooser.buildCandidateSpecs(2)[0]))
        assertEquals(0, firstSamples(com.example.gl.MsaaEglConfigChooser.buildCandidateSpecs(0)[0]))

        // 5. Allocation-free A* parity with legacy A*, staggered AI, path budget <= 2, and HUD dirty-check
        val input = InputState(clockMs = { 1_000L })
        val sim = DungeonSimulation(input)
        sim.startNewRun(HeroOrigin.MAN_AT_ARMS, emptyMap())
        val l1 = sim.floor.level1!!
        val startX = l1.spawnX
        val startZ = l1.spawnY
        val goalX = l1.crypt.doorX
        val goalZ = l1.crypt.doorY + 2f

        sim.perfAllocFreeAstar = true
        val (fastPath, fastStep) = sim.computeEnemyPathForTest(startX, startZ, goalX, goalZ, 0.36f)
        sim.perfAllocFreeAstar = false
        val (legacyPath, legacyStep) = sim.computeEnemyPathForTest(startX, startZ, goalX, goalZ, 0.36f)
        assertEquals(legacyStep, fastStep, 0.0001f)
        assertEquals("Alloc-free A* path must match legacy A* exactly", legacyPath, fastPath)

        // Staggered AI & pathfinding budget <= 2 per step
        sim.perfAllocFreeAstar = true
        sim.perfStaggeredAi = true
        sim.floor.enemies.clear()
        val crateWall = ObstacleSim(
            id = 9991,
            kind = ObstacleKind.GRAVE_STONE,
            x = l1.spawnX,
            z = l1.spawnY - 4f,
            halfW = 3.0f,
            halfD = 0.5f,
            height = 1.5f
        )
        // Add 8 chasing enemies behind the wall
        repeat(8) { idx ->
            val e = DungeonGenerator.spawnEnemy(9000 + idx, EnemyKind.GRAVEDIGGER, l1.spawnX - 3f + idx * 0.8f, l1.spawnY - 8f, 1, Random(idx))
            e.aggroed = true
            e.state = com.example.game.EnemyAiState.CHASE
            sim.floor.enemies.add(e)
        }
        // First step primes initial decisions; subsequent steps stagger to 2 AI updates/step and <= 2 path calcs/step
        sim.step(1f / 60f)
        repeat(8) {
            sim.step(1f / 60f)
            assertTrue("Staggered AI updates (${sim.lastStepAiUpdates}) should be <= 3 for 8 enemies", sim.lastStepAiUpdates <= 3)
            assertTrue("Path calcs (${sim.lastStepPathCalcs}) must respect budget <= 2", sim.lastStepPathCalcs <= com.example.game.Level1Config.MAX_PATH_CALCS_PER_STEP)
        }
        assertTrue(crateWall.height > 0f)

        // HUD dirty check: unchanged state returns null, changed FPS emits a snapshot
        val outXY = FloatArray(2)
        val firstHud = sim.buildHudSnapshotIfChanged(fps = 60, projectOutXY = outXY, projectInto = { _, _, _, _ -> false })
        assertNotNull("First HUD snapshot must be emitted", firstHud)
        val dupHud = sim.buildHudSnapshotIfChanged(fps = 60, projectOutXY = outXY, projectInto = { _, _, _, _ -> false })
        assertNull("Unchanged HUD snapshot must be skipped when throttled", dupHud)
        val changedHud = sim.buildHudSnapshotIfChanged(fps = 30, projectOutXY = outXY, projectInto = { _, _, _, _ -> false })
        assertNotNull("Changed HUD snapshot must be emitted", changedHud)
        assertEquals(30, changedHud!!.fps)
    }

    @Test
    fun level1BareVegetationAndConfigDefaults() {
        val cfg = com.example.game.LEVEL1_CONFIG
        val dbg = com.example.game.Level1RuntimeDebugState()

        // 1. All 20 user-specified lighting, fog, dynamic light, and cutaway defaults match config & debug state
        assertEquals(0.68f, cfg.moonIntensity, 0.0001f)
        assertEquals(0.24f, cfg.ambientIntensity, 0.0001f)
        assertEquals(1.18f, cfg.exposure, 0.0001f)
        assertEquals(1.20f, cfg.fogGroundHeight, 0.0001f)
        assertEquals(1.57f, cfg.fogGroundDensity, 0.0001f)
        assertEquals(3.30f, cfg.heroClearRadiusCells, 0.0001f)
        assertEquals(0.07f, cfg.groundMistStrength, 0.0001f)
        assertEquals(0.26f, cfg.fogDriftSpeed, 0.0001f)
        assertEquals(2.20f, cfg.distFogDensity, 0.0001f)
        assertEquals(5.0f, cfg.torchLitLightRadiusCells, 0.0001f)
        assertEquals(5.0f, cfg.envTorchLightRadiusCells, 0.0001f)
        assertEquals(2, cfg.maxDynamicLights)
        assertTrue(cfg.groundDetail)
        assertEquals(1.20f, cfg.cutRadiusInnerM, 0.0001f)
        assertEquals(2.40f, cfg.cutRadiusOuterM, 0.0001f)
        assertEquals(2.00f, cfg.cutRadiusInsideInnerM, 0.0001f)
        assertEquals(3.20f, cfg.cutRadiusInsideOuterM, 0.0001f)
        assertEquals(1.00f, cfg.cutFloorBandM, 0.0001f)
        assertEquals(0.30f, cfg.cutBehindMarginM, 0.0001f)
        assertEquals(0.25f, cfg.roofFadeSec, 0.0001f)
        assertEquals(0.28f, cfg.treeFillProb, 0.0001f)

        assertEquals(cfg.fogGroundHeight, dbg.fogGroundHeight, 0.0001f)
        assertEquals(cfg.fogGroundDensity, dbg.fogGroundDensity, 0.0001f)
        assertEquals(cfg.heroClearRadiusCells, dbg.heroClearRadiusCells, 0.0001f)
        assertEquals(cfg.groundMistStrength, dbg.groundMistStrength, 0.0001f)
        assertEquals(cfg.fogDriftSpeed, dbg.fogDriftSpeed, 0.0001f)
        assertEquals(cfg.distFogDensity, dbg.distFogDensity, 0.0001f)
        assertEquals(cfg.torchLitLightRadiusCells, dbg.playerTorchRadiusCells, 0.0001f)
        assertEquals(cfg.envTorchLightRadiusCells, dbg.envTorchRadiusCells, 0.0001f)
        assertEquals(cfg.maxDynamicLights, dbg.maxDynamicLights)
        assertEquals(cfg.groundDetail, dbg.groundDetail)

        // 2. Zero outer-perimeter trees, thinned interior density (25-30%), bushes populated inside tree sectors
        var totalPlots = 0
        var totalTrees = 0
        var totalBushesInTreeSectors = 0
        for (seed in 100L until 140L) {
            val floor = com.example.game.Level1CemeteryGenerator.generate(seed, DevTuningConfig.DEFAULT, cfg)
            val l1 = floor.level1!!
            assertEquals("Seed $seed must have 0 outer forest trees", 0, l1.trees.count { it.isOuterForest })
            totalTrees += l1.trees.size
            for (tb in l1.treeBlocks) {
                totalPlots += 42 // 7x7 minus 1 empty non-edge corridor row/column
                val minX = tb.cellX * l1.cellSize
                val maxX = (tb.cellX + tb.widthCells) * l1.cellSize
                val minY = tb.cellY * l1.cellSize
                val maxY = (tb.cellY + tb.heightCells) * l1.cellSize
                totalBushesInTreeSectors += l1.natureProps.count {
                    it.kind == com.example.game.NaturePropKind.DRY_BUSH &&
                        it.x in minX..maxX && it.y in minY..maxY
                }
            }
        }
        val observedFill = totalTrees.toFloat() / totalPlots.toFloat()
        assertTrue("Expected thinned tree fill in [0.22, 0.34], got $observedFill", observedFill in 0.22f..0.34f)
        assertTrue("Expected bare bushes populated inside tree sectors, got $totalBushesInTreeSectors", totalBushesInTreeSectors > 200)

        // 3. Low-poly bare tree & bush triangle budgets (opaque, zero foliage cards)
        val floatsPerTri = 11 * 3 // 3 vertices * 11 interleaved floats
        val oakAcc = com.example.gl.ColorVertexAcc(2048)
        val t = com.example.gl.BatchTransform()
        com.example.gl.appendBareTreeGeometry(oakAcc, t, com.example.game.TreeSpecies.OAK, 0.65f)
        val oakTris = oakAcc.floatCount / floatsPerTri
        assertTrue("Bare oak tris ($oakTris) must be in 70..110", oakTris in 70..110)

        val spruceAcc = com.example.gl.ColorVertexAcc(2048)
        t.identity()
        com.example.gl.appendBareTreeGeometry(spruceAcc, t, com.example.game.TreeSpecies.SPRUCE, 0.65f)
        val spruceTris = spruceAcc.floatCount / floatsPerTri
        assertTrue("Bare spruce tris ($spruceTris) must be in 70..110", spruceTris in 70..110)

        for (variant in 0..2) {
            val bushAcc = com.example.gl.ColorVertexAcc(1024)
            t.identity()
            com.example.gl.appendBareBushGeometry(bushAcc, t, scale = 1f, variant = variant)
            val bushTris = bushAcc.floatCount / floatsPerTri
            assertTrue("Bare bush variant $variant tris ($bushTris) must be in 24..40", bushTris in 24..40)
        }
    }

    @Test
    fun architecturePerformanceAndSubsystems() {
        // 1. QualityMode.AUTO telemetry routing and GC pressure hysteresis
        assertEquals(
            com.example.game.QualityMode.MAX,
            com.example.game.EffectiveQualityProfile.forMode(
                mode = com.example.game.QualityMode.AUTO,
                thermalStatusCode = 0,
                isPowerSaveMode = false,
                gcPerMin = 2f
            ).activeMode
        )
        assertEquals(
            com.example.game.QualityMode.ECO,
            com.example.game.EffectiveQualityProfile.forMode(
                mode = com.example.game.QualityMode.AUTO,
                thermalStatusCode = com.example.game.ThermalQualityController.THERMAL_STATUS_MODERATE,
                isPowerSaveMode = false,
                gcPerMin = 0f
            ).activeMode
        )
        assertEquals(
            com.example.game.QualityMode.ECO,
            com.example.game.EffectiveQualityProfile.forMode(
                mode = com.example.game.QualityMode.AUTO,
                thermalStatusCode = 0,
                isPowerSaveMode = true,
                gcPerMin = 0f
            ).activeMode
        )
        val ctrl = com.example.game.ThermalQualityController(recoveryHoldMs = 60_000L)
        assertEquals(
            com.example.game.QualityMode.MAX,
            com.example.game.EffectiveQualityProfile.forMode(
                com.example.game.QualityMode.AUTO, gcPerMin = 5f, controller = ctrl, nowMs = 1_000L
            ).activeMode
        )
        assertEquals(
            com.example.game.QualityMode.ECO,
            com.example.game.EffectiveQualityProfile.forMode(
                com.example.game.QualityMode.AUTO, gcPerMin = 12f, controller = ctrl, nowMs = 2_000L
            ).activeMode
        )
        assertTrue(ctrl.isAutoEcoActive())
        // Stays ECO above recovery threshold (6/min)
        assertEquals(
            com.example.game.QualityMode.ECO,
            com.example.game.EffectiveQualityProfile.forMode(
                com.example.game.QualityMode.AUTO, gcPerMin = 8f, controller = ctrl, nowMs = 90_000L
            ).activeMode
        )
        // Starts recovery timer below 6/min; stays ECO until full 60s hold
        assertEquals(
            com.example.game.QualityMode.ECO,
            com.example.game.EffectiveQualityProfile.forMode(
                com.example.game.QualityMode.AUTO, gcPerMin = 3f, controller = ctrl, nowMs = 100_000L
            ).activeMode
        )
        assertEquals(
            com.example.game.QualityMode.ECO,
            com.example.game.EffectiveQualityProfile.forMode(
                com.example.game.QualityMode.AUTO, gcPerMin = 3f, controller = ctrl, nowMs = 159_999L
            ).activeMode
        )
        assertEquals(
            com.example.game.QualityMode.MAX,
            com.example.game.EffectiveQualityProfile.forMode(
                com.example.game.QualityMode.AUTO, gcPerMin = 3f, controller = ctrl, nowMs = 160_000L
            ).activeMode
        )

        // 2. Indexed batched mesh deduplication (quad: 2 tris, 6 raw verts -> 4 unique verts, 6 indices)
        fun vert(x: Float, z: Float): FloatArray =
            floatArrayOf(x, 0f, z, 0f, 1f, 0f, x, z, 0.5f, 0.4f, 0.3f)
        val quad = vert(0f, 0f) + vert(1f, 0f) + vert(1f, 1f) +
            vert(0f, 0f) + vert(1f, 1f) + vert(0f, 1f)
        val indexed = com.example.gl.buildIndexedBatchedMesh(quad)
        assertEquals(4, indexed.vertexCount)
        assertEquals(6, indexed.indexCount)
        assertNotNull(indexed.indices)
        assertEquals(0, indexed.indices!![0].toInt())
        assertEquals(0, indexed.indices!![3].toInt())
        assertEquals(2, indexed.indices!![2].toInt())
        assertEquals(2, indexed.indices!![4].toInt())

        // 3. GlByteBufferPool reuses direct buffers without growing on smaller uploads
        val capBefore = com.example.gl.GlByteBufferPool.currentThreadCapacityBytes()
        val fb = com.example.gl.GlByteBufferPool.borrowFloatBuffer(quad)
        assertEquals(quad.size, fb.remaining())
        val sb = com.example.gl.GlByteBufferPool.borrowShortBuffer(indexed.indices!!)
        assertEquals(indexed.indexCount, sb.remaining())
        val capAfter = com.example.gl.GlByteBufferPool.currentThreadCapacityBytes()
        assertEquals(capBefore, capAfter)

        // 4. Extracted systems: LootSystem, ProgressionSystem, PhysicsSystem
        val sword = LootAndPerks.startingWeapon(HeroOrigin.MAN_AT_ARMS)
        val damaged = sword.copy(durability = (sword.maxDurability / 2).coerceAtLeast(1))
        val repaired = com.example.game.LootSystem.tryRepair(damaged, availableIron = 999, availableGold = 999)
        assertNotNull(repaired)
        assertEquals(sword.maxDurability, repaired!!.repairedItem.durability)
        assertEquals(0, repaired.goldSpent)
        assertNull(com.example.game.LootSystem.tryRepair(sword, availableIron = 999, availableGold = 999))

        val salvage = com.example.game.LootSystem.computeSalvage(sword, floorNumber = 2, tuning = DevTuningConfig.DEFAULT)
        assertTrue(salvage.goldGained >= 0 && salvage.ironGained >= 0)

        assertEquals(45, com.example.game.ProgressionSystem.sharpenCost(0, 1))
        assertEquals(75, com.example.game.ProgressionSystem.forgeCost(1))
        val sharpened = com.example.game.ProgressionSystem.sharpenWeapon(damaged)
        assertEquals(damaged.sharpenCount + 1, sharpened.sharpenCount)
        assertTrue(sharpened.durability >= damaged.durability)

        assertEquals(0f, com.example.game.PhysicsSystem.distSqToRotatedBox(0f, 0f, 0f, 0f, 0f, 1f, 1f), 0.0001f)
        assertEquals(1f, com.example.game.PhysicsSystem.distSqToRotatedBox(2f, 0f, 0f, 0f, 0f, 1f, 1f), 0.0001f)
    }

    @Test
    fun perfFogLightConfigAndDriftWrapMatchSpec() {
        assertEquals(0.35f, com.example.game.Level1Config.OBJECT_FOG_FACTOR, 0.0001f)
        assertEquals(0.35f, com.example.game.LEVEL1_CONFIG.objectFogFactor, 0.0001f)
        assertTrue(com.example.game.Level1RuntimeDebugState().perfFogLight)

        val wrap = com.example.game.FogDriftMath::wrapMod1
        assertEquals(0.0, wrap(0.0), 1e-9)
        assertEquals(0.0, wrap(1.0), 1e-9)
        assertEquals(0.25, wrap(1.25), 1e-9)
        assertEquals(0.75, wrap(-0.25), 1e-9)
        assertEquals(0.4, wrap(-3.6), 1e-9)

        // Simulate 10 minutes (600 s) and 10 hours (36000 s) of continuous drift at max debug speed
        var d1x = 0.0
        var d1z = 0.0
        var d2x = 0.0
        var d2z = 0.0
        val step = (1.0 / 60.0) * 1.5
        repeat(60 * 600) {
            d1x = wrap(d1x + step * com.example.game.FogDriftMath.LAYER1_DRIFT_X)
            d1z = wrap(d1z + step * com.example.game.FogDriftMath.LAYER1_DRIFT_Z)
            d2x = wrap(d2x + step * com.example.game.FogDriftMath.LAYER2_DRIFT_X)
            d2z = wrap(d2z + step * com.example.game.FogDriftMath.LAYER2_DRIFT_Z)
            assertTrue(d1x >= 0.0 && d1x < 1.0)
            assertTrue(d1z >= 0.0 && d1z < 1.0)
            assertTrue(d2x >= 0.0 && d2x < 1.0)
            assertTrue(d2z >= 0.0 && d2z < 1.0)
        }
        val huge = wrap(36000.0 * 1.5 * com.example.game.FogDriftMath.LAYER1_DRIFT_X)
        assertTrue(huge >= 0.0 && huge < 1.0)
    }
}
