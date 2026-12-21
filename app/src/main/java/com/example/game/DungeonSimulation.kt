package com.example.game

import com.example.model.ActiveRunData
import com.example.model.AnvilState
import com.example.model.ArmorClass
import com.example.model.AudioEvent
import com.example.model.ComputedHeroStats
import com.example.model.DevTuningConfig
import com.example.model.EnemyBarItem
import com.example.model.EnemyKind
import com.example.model.EquipSlot
import com.example.model.FloatingTextItem
import com.example.model.FloatingTextKind
import com.example.model.ForgeUpgradeType
import com.example.model.GearItem
import com.example.model.HeroOrigin
import com.example.model.HudSnapshot
import com.example.model.InteractPrompt
import com.example.model.InventoryState
import com.example.model.ItemRarity
import com.example.model.LevelUpOffer
import com.example.model.PerkId
import com.example.model.RunSummaryData
import com.example.model.StatAttribute
import com.example.model.WeaponKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class DungeonSimulation(
    val input: InputState
) {
    interface Listener {
        fun onAudio(event: AudioEvent)
        fun onAudioScaled(event: AudioEvent, gainScale: Float) {
            onAudio(event)
        }
        fun onTorchLoopGain(gain: Float) {}
        fun onHaptic(heavy: Boolean)
        fun onLevelUp(offer: LevelUpOffer)
        fun onOpenAnvil(state: AnvilState)
        fun onFloorChanged(snapshot: ActiveRunData)
        fun onRunEnded(summary: RunSummaryData)
    }

    companion object {
        const val BAG_CAPACITY = 8
        const val PARRY_STAMINA_COST = 10f
        const val PARRY_WINDOW_SEC = 0.2f
        const val BASE_MOVE_SPEED = 2.2f
        const val MOVE_ACCEL = 10.0f
        const val MOVE_DECEL = 9.0f
        const val TURN_SPEED = 298.0f
        const val JOYSTICK_DEADZONE = 0.11f
        const val DASH_SPEED = 7.5f
        const val DASH_DURATION = 0.17f
        const val DASH_COOLDOWN = 1.19f
        const val DASH_STAMINA_COST = 15f
        const val PROP_COLLISION_RADIUS = 0.27f
        private const val INV_SQRT2 = 0.70710677f
        private const val WAR_CRY_COOLDOWN = 15.0f
        private const val WAR_CRY_DURATION = 4.0f

        internal fun computeSwingAudioDelay(
            dur: Float,
            delayFrac: Float,
            contactFrac: Float,
            swingAudio: AudioEvent
        ): Float {
            val peakOffset = when (swingAudio) {
                AudioEvent.SWING_SWORD, AudioEvent.SLASH -> 0.082f
                AudioEvent.SWING_SABER -> 0.071f
                AudioEvent.SWING_THRUST -> 0.023f
                AudioEvent.SWING_AXE -> 0.135f
                AudioEvent.SWING_MACE -> 0.131f
                AudioEvent.SWING_HALBERD -> 0.143f
                else -> 0.06f
            }
            val minDelay = (dur * delayFrac * 0.58f).coerceAtLeast(0f)
            val maxDelay = (dur * contactFrac).coerceAtLeast(minDelay)
            return (maxDelay - peakOffset).coerceIn(minDelay, maxDelay)
        }
    }

    val lock = Any()

    @Volatile
    var tuning: DevTuningConfig = DevTuningConfig.DEFAULT
        private set

    @Volatile
    var paused: Boolean = false

    @Volatile
    var sandboxMode: Boolean = false
        private set

    private var sandboxResetCounter: Long = 1L

    @Volatile
    var listener: Listener? = null

    // Runtime performance feature flags (v1.2.10, all ON by default)
    @Volatile var perfStaggeredAi: Boolean = true
    @Volatile var perfAllocFreeAstar: Boolean = true
    @Volatile var perfHudThrottle: Boolean = true

    internal var enemySimTick: Int = 0
        private set
    internal var lastStepPathCalcs: Int = 0
        private set
    internal var lastStepAiUpdates: Int = 0
        private set

    private val rng = Random(System.currentTimeMillis())
    private var nextId = 1000
    private var runEnded = false

    var origin: HeroOrigin = HeroOrigin.MAN_AT_ARMS
        private set
    private var runSeed: Long = 1L
    private var forgeLevels: Map<ForgeUpgradeType, Int> = emptyMap()

    var level: Int = 1; private set
    var xp: Int = 0; private set
    var xpToNext: Int = 50; private set
    private var baseStr = 4
    private var baseAgi = 6
    private var baseVit = 4
    private var baseEnd = 5

    var runGold: Int = 0; private set
    var runIron: Int = 0; private set
    var kills: Int = 0; private set
    var totalDamageDealt: Int = 0; private set

    private val perks = mutableListOf<PerkId>()
    var equippedWeapon: GearItem = LootAndPerks.startingWeapon(HeroOrigin.MAN_AT_ARMS); private set
    var equippedOffhand: GearItem? = LootAndPerks.startingOffhand(HeroOrigin.MAN_AT_ARMS); private set
    var equippedArmor: GearItem? = null; private set
    var equippedHelm: GearItem? = null; private set
    private val bag = mutableListOf<GearItem>()
    private val audioQueueBuffer = ArrayList<AudioEvent>(8)
    private val scaledAudioQueueBuffer = ArrayList<Pair<AudioEvent, Float>>(8)
    private val deadEnemiesBuffer = ArrayList<EnemySim>(8)
    private val summonsBuffer = ArrayList<EnemySim>(4)
    private val meleeHitsBuffer = ArrayList<EnemySim>(8)
        private var torchCrackleTimer = 0.7f
        private var currentTorchLoopGain = 0f
        private var windAmbientTimer = 2.5f
        private var ambientEmberTimer = 0.12f
        private var weaponWearCounter = 0
        private var armorWearCounter = 0
        private var lowDurWarnedIds = HashSet<String>()
        private var attackBlockedOnHold = false
        private var lastHitArmored = false
        private var lastHitCrit = false
        private var cachedPassableGenId: Long = Long.MIN_VALUE
        private var cachedAliveDestructibles: Int = -1
        private var cachedPassableMask: BooleanArray = BooleanArray(0)
        // Fine 0.25-cell A* nav grid cache for Level 1 (keyed by enemy radius in mm)
        private var cachedNavGenId: Long = Long.MIN_VALUE
        private var cachedNavAliveDestructibles: Int = -1
        private var cachedNavAliveProps: Int = -1
        private var cachedNavW: Int = 0
        private var cachedNavH: Int = 0
        private var cachedNavStep: Float = 0.5f
        private val cachedNavPassableByRadiusMm = HashMap<Int, BooleanArray>(4)

        // Pre-allocated zero-allocation A* buffers (v1.2.10)
        private var astarGScore: IntArray = IntArray(0)
        private var astarGStamp: IntArray = IntArray(0)
        private var astarParent: IntArray = IntArray(0)
        private var astarClosedStamp: IntArray = IntArray(0)
        private var astarHeapNodes: IntArray = IntArray(0)
        private var astarHeapF: IntArray = IntArray(0)
        private var astarRevPath: IntArray = IntArray(4096)
        private var astarStamp: Int = 1

        // Reusable pathfinding request budget scratch buffers (max 2 calcs/step)
        private var pathReqEnemyIdx: IntArray = IntArray(64)
        private var pathReqDistSq: FloatArray = FloatArray(64)

        // Double-buffered HUD snapshot lists to reuse memory safely across GL->UI thread
        private val projectedTextsPool = arrayOf(ArrayList<FloatingTextItem>(16), ArrayList<FloatingTextItem>(16))
        private val enemyBarsPool = arrayOf(ArrayList<EnemyBarItem>(16), ArrayList<EnemyBarItem>(16))
        private var hudPoolSlot = 0
        private var lastHudSignature: Long = Long.MIN_VALUE
        private var hasLastHudSignature: Boolean = false

        private val astarDxDirs = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
        private val astarDzDirs = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)
        private val astarStepCosts = intArrayOf(10, 10, 10, 10, 14, 14, 14, 14)
        private val whiskerOffsets = floatArrayOf(0.62f, -0.62f, 1.15f, -1.15f, 1.65f, -1.65f)

    private var anvilRestUsed = false
    private var anvilSharpenPurchases = 0
    private val pendingLevelQueue = ArrayDeque<Int>()
    private var lastHitEnemyId: Int? = null
    private var lastHitTimer: Float = 0f
    private var toastMessage: String? = null
    private var toastTimer: Float = 0f

    var stats: ComputedHeroStats = recalcStatsInternal(); private set
    val hero = HeroSim()
    var floor: DungeonFloor = DungeonGenerator.generate(1, 1L); private set

    val lootDrops = mutableListOf<LootDropSim>()
    val projectiles = mutableListOf<ProjectileSim>()
    val particles = mutableListOf<ParticleSim>()
    val slashEffects = mutableListOf<SlashEffectSim>()
    val groundDecals = mutableListOf<GroundDecalSim>()
    private val delayedVfx = mutableListOf<DelayedVfx>()
    val worldTexts = mutableListOf<FloatingWorldText>()

    var elapsedTime: Float = 0f; private set
    var shakeIntensity: Float = 0f; private set
    var damageFlashAlpha: Float = 0f; private set

    fun attackStaminaCostFor(step: Int, cfg: DevTuningConfig = tuning): Float =
        cfg.attackStaminaCost * (if (step == 2) 1.25f else 1.0f)

    fun updateTuning(newConfig: DevTuningConfig) {
        val clean = newConfig.sanitized()
        synchronized(lock) {
            val old = tuning
            tuning = clean
            input.bufferWindowMs = clean.inputBufferMs.toLong()
            hero.radius = clean.heroRadius
            if (!canStand(hero.x, hero.z, hero.radius)) {
                nudgeHeroToSafeSpot()
            }

            val oldMaxHp = stats.maxHp
            val oldMaxStam = stats.maxStamina
            val oldMaxFlasks = stats.maxFlasks
            stats = recalcStatsInternal()

            if (hero.hp > 0f) {
                hero.hp = if (oldMaxHp > 0) {
                    (hero.hp * (stats.maxHp.toFloat() / oldMaxHp)).coerceIn(1f, stats.maxHp.toFloat())
                } else {
                    stats.maxHp.toFloat()
                }
            }
            hero.stamina = if (oldMaxStam > 0f) {
                (hero.stamina * (stats.maxStamina / oldMaxStam)).coerceIn(0f, stats.maxStamina)
            } else {
                stats.maxStamina
            }
            val flaskDelta = stats.maxFlasks - oldMaxFlasks
            if (flaskDelta > 0) hero.flaskCharges += flaskDelta
            hero.flaskCharges = hero.flaskCharges.coerceIn(0, stats.maxFlasks)

            if (old.enemyHpUnits > 0 && clean.enemyHpUnits != old.enemyHpUnits) {
                val ratio = clean.enemyHpFactor / old.enemyHpFactor
                for (e in floor.enemies) {
                    e.maxHp = (e.maxHp * ratio).coerceAtLeast(1f)
                    if (e.hp > 0f) {
                        e.hp = (e.hp * ratio).coerceIn(1f, e.maxHp)
                    }
                }
            }
        }
    }

    private fun nudgeHeroToSafeSpot() {
        val r = hero.radius
        for (step in 1..10) {
            val d = step * 0.06f
            val candidates = arrayOf(
                d to 0f, -d to 0f, 0f to d, 0f to -d,
                d to d, -d to d, d to -d, -d to -d
            )
            for ((ox, oz) in candidates) {
                if (canStand(hero.x + ox, hero.z + oz, r)) {
                    hero.x += ox
                    hero.z += oz
                    return
                }
            }
        }
        hero.x = floor.spawnX
        hero.z = floor.spawnZ
    }

    fun startSandbox() {
        synchronized(lock) {
            sandboxMode = true
            origin = HeroOrigin.MAN_AT_ARMS
            forgeLevels = emptyMap()
            runEnded = false
            paused = false
            level = 1
            xp = 0
            xpToNext = 50
            baseStr = HeroOrigin.MAN_AT_ARMS.baseStr
            baseAgi = HeroOrigin.MAN_AT_ARMS.baseAgi
            baseVit = HeroOrigin.MAN_AT_ARMS.baseVit
            baseEnd = HeroOrigin.MAN_AT_ARMS.baseEnd
            runGold = 0
            runIron = 0
            kills = 0
            totalDamageDealt = 0
            perks.clear()
            equippedWeapon = LootAndPerks.startingWeapon(HeroOrigin.MAN_AT_ARMS)
            equippedOffhand = LootAndPerks.startingOffhand(HeroOrigin.MAN_AT_ARMS)
            equippedArmor = null
            equippedHelm = null
            bag.clear()
            weaponWearCounter = 0
            armorWearCounter = 0
            lowDurWarnedIds.clear()
            pendingLevelQueue.clear()
            lastHitEnemyId = null
            toastMessage = null
            toastTimer = 0f
            stats = recalcStatsInternal()
            floor = DungeonGenerator.generateSandbox(sandboxResetCounter++)
            lootDrops.clear()
            projectiles.clear()
            particles.clear()
            slashEffects.clear()
            groundDecals.clear()
            delayedVfx.clear()
            worldTexts.clear()
            resetHeroSandboxTransform()
            input.clearAll()
        }
    }

    fun resetSandbox() {
        synchronized(lock) {
            if (!sandboxMode) {
                startSandbox()
                return
            }
            particles.clear()
            slashEffects.clear()
            groundDecals.clear()
            delayedVfx.clear()
            resetHeroSandboxTransform()
            input.clearAll()
        }
    }

    private fun resetHeroSandboxTransform() {
        hero.x = floor.spawnX
        hero.z = floor.spawnZ
        // Face directly up-screen in isometric view (-X, -Z) toward the obstacles
        hero.yaw = kotlin.math.PI.toFloat()
        hero.vx = 0f
        hero.vz = 0f
        hero.currentSpeed = 0f
        hero.touchingWall = false
        hero.hp = stats.maxHp.toFloat()
        hero.stamina = stats.maxStamina
        hero.flaskCharges = stats.maxFlasks
        hero.attackTimer = 0f
        hero.lungeTimer = 0f
        hero.dashTimer = 0f
        hero.dashCooldown = 0f
        hero.invulnTimer = 0f
        hero.secondWindTimer = 0f
        hero.skillCooldown = 0f
        hero.cryCooldown = 0f
        hero.cryActiveTimer = 0f
        hero.hitFlash = 0f
        hero.lastStepSin = 0f
        hero.lastStepCos = 1f
        hero.flaskAnimTimer = 0f
        hero.flaskAnimDuration = 0.75f
        hero.flaskHealPending = false
        hero.flaskGulpStage = 0
        hero.staminaEmptySfxCooldown = 0f
        hero.dashInvulnTimer = 0f
        hero.postDashTimer = 0f
        hero.evasiveBuffTimer = 0f
        hero.evasiveCooldown = 0f
        hero.swordComboVariant = 0
        hero.isBlocking = false
        hero.parryWindowTimer = 0f
        hero.parryRefundReady = false
        hero.parryFlashTimer = 0f
        attackBlockedOnHold = false
        hero.wasDashing = false
        hero.dashDustTimer = 0f
        shakeIntensity = 0f
        damageFlashAlpha = 0f
    }

    fun startNewRun(chosenOrigin: HeroOrigin, upgrades: Map<ForgeUpgradeType, Int>) {
        synchronized(lock) {
            sandboxMode = false
            origin = chosenOrigin
            forgeLevels = upgrades
            runSeed = Random.nextLong()
            runEnded = false
            paused = false
            level = 1
            xp = 0
            xpToNext = 50
            baseStr = chosenOrigin.baseStr
            baseAgi = chosenOrigin.baseAgi
            baseVit = chosenOrigin.baseVit
            baseEnd = chosenOrigin.baseEnd
            runGold = 0
            runIron = 0
            kills = 0
            totalDamageDealt = 0
            perks.clear()
            equippedWeapon = LootAndPerks.startingWeapon(chosenOrigin)
            equippedOffhand = LootAndPerks.startingOffhand(chosenOrigin)
            equippedArmor = LootAndPerks.startingArmor(chosenOrigin)
            equippedHelm = LootAndPerks.startingHelm(chosenOrigin)
            bag.clear()
            weaponWearCounter = 0
            armorWearCounter = 0
            lowDurWarnedIds.clear()
            anvilRestUsed = false
            anvilSharpenPurchases = 0
            pendingLevelQueue.clear()
            lastHitEnemyId = null
            toastMessage = "Спуск начат: ${chosenOrigin.title}"
            toastTimer = 2.6f
            stats = recalcStatsInternal()
            hero.hp = stats.maxHp.toFloat()
            hero.stamina = stats.maxStamina
            hero.flaskCharges = stats.maxFlasks
            loadFloorInternal(1)
            input.clearAll()
        }
    }

    fun restoreRun(data: ActiveRunData, upgrades: Map<ForgeUpgradeType, Int>) {
        synchronized(lock) {
            sandboxMode = false
            origin = data.origin
            forgeLevels = upgrades
            runSeed = data.seed
            runEnded = false
            paused = false
            level = data.level
            xp = data.xp
            xpToNext = data.xpToNext
            baseStr = data.str
            baseAgi = data.agi
            baseVit = data.vit
            baseEnd = data.end
            runGold = data.runGold
            runIron = data.runIron
            kills = data.kills
            totalDamageDealt = data.totalDamageDealt
            perks.clear()
            perks.addAll(data.perks)
            equippedWeapon = data.equippedWeapon
            equippedOffhand = data.equippedOffhand
            equippedArmor = data.equippedArmor
            equippedHelm = data.equippedHelm
            bag.clear()
            bag.addAll(data.bag.take(BAG_CAPACITY))
            weaponWearCounter = 0
            armorWearCounter = 0
            lowDurWarnedIds.clear()
            anvilRestUsed = data.anvilRestUsed
            anvilSharpenPurchases = 0
            pendingLevelQueue.clear()
            stats = recalcStatsInternal()
            hero.hp = data.currentHp.coerceIn(1f, stats.maxHp.toFloat())
            hero.stamina = stats.maxStamina
            hero.flaskCharges = data.flaskCharges.coerceIn(0, stats.maxFlasks)
            loadFloorInternal(data.floor)
            toastMessage = "Возвращение на этаж ${data.floor}"
            toastTimer = 2.2f
            input.clearAll()
        }
    }

    private fun loadFloorInternal(floorNum: Int) {
        floor = DungeonGenerator.generate(floorNum, runSeed, tuning)
        lootDrops.clear()
        projectiles.clear()
        particles.clear()
        slashEffects.clear()
        groundDecals.clear()
        delayedVfx.clear()
        worldTexts.clear()
        hero.x = floor.spawnX
        hero.z = floor.spawnZ
        hero.vx = 0f
        hero.vz = 0f
        hero.attackTimer = 0f
        hero.lungeTimer = 0f
        hero.dashTimer = 0f
        hero.invulnTimer = 0.6f
        hero.hitFlash = 0f
        hero.lastStepSin = 0f
        hero.lastStepCos = 1f
        hero.flaskAnimTimer = 0f
        hero.flaskAnimDuration = 0.75f
        hero.flaskHealPending = false
        hero.flaskGulpStage = 0
        hero.staminaEmptySfxCooldown = 0f
        hero.dashInvulnTimer = 0f
        hero.postDashTimer = 0f
        hero.evasiveBuffTimer = 0f
        hero.evasiveCooldown = 0f
        hero.swordComboVariant = 0
        hero.isBlocking = false
        hero.parryWindowTimer = 0f
        hero.parryRefundReady = false
        hero.parryFlashTimer = 0f
        hero.hasTorch = false
        hero.torchActive = false
        hero.torchSwapTimer = 0f
        hero.level1StairsTriggered = false
        hero.level1FadeAlpha = 0f
        hero.level1PrototypeEnded = false
        hero.level1ElapsedSec = 0f
        cachedPassableGenId = Long.MIN_VALUE
        cachedAliveDestructibles = -1
        cachedNavGenId = Long.MIN_VALUE
        cachedNavAliveDestructibles = -1
        cachedNavAliveProps = -1
        cachedNavPassableByRadiusMm.clear()
        attackBlockedOnHold = false
        hero.wasDashing = false
        hero.dashDustTimer = 0f
        shakeIntensity = 0f
        damageFlashAlpha = 0f
        lastHitEnemyId = null
        anvilRestUsed = false
        anvilSharpenPurchases = 0
    }

    private fun recalcStatsInternal(): ComputedHeroStats = LootAndPerks.computeHeroStats(
        str = baseStr,
        agi = baseAgi,
        vit = baseVit,
        end = baseEnd,
        weapon = equippedWeapon,
        offhand = equippedOffhand,
        armor = equippedArmor,
        helm = equippedHelm,
        perks = perks,
        forgeLevels = forgeLevels,
        tuning = tuning,
        level = (level - pendingLevelQueue.size).coerceAtLeast(1)
    )

    fun exportSnapshot(): ActiveRunData = synchronized(lock) {
        ActiveRunData(
            floor = floor.floorNumber,
            seed = runSeed,
            origin = origin,
            level = level,
            xp = xp,
            xpToNext = xpToNext,
            currentHp = hero.hp,
            flaskCharges = hero.flaskCharges,
            str = baseStr,
            agi = baseAgi,
            vit = baseVit,
            end = baseEnd,
            runGold = runGold,
            runIron = runIron,
            kills = kills,
            totalDamageDealt = totalDamageDealt,
            perks = perks.toList(),
            equippedWeapon = equippedWeapon,
            equippedOffhand = equippedOffhand,
            equippedArmor = equippedArmor,
            equippedHelm = equippedHelm,
            bag = bag.toList(),
            anvilRestUsed = anvilRestUsed
        )
    }

    fun getInventoryState(): InventoryState = synchronized(lock) {
        InventoryState(
            origin = origin,
            level = level,
            stats = stats,
            weapon = equippedWeapon,
            offhand = equippedOffhand,
            armor = equippedArmor,
            helm = equippedHelm,
            bag = bag.toList(),
            bagCapacity = BAG_CAPACITY,
            perks = perks.groupingBy { it }.eachCount(),
            runGold = runGold,
            runIron = runIron,
            xp = xp,
            xpToNext = xpToNext,
            currentHp = hero.hp.roundToInt().coerceIn(0, stats.maxHp),
            currentStamina = hero.stamina.roundToInt().coerceIn(0, stats.maxStamina.roundToInt()),
            floorNumber = floor.floorNumber,
            hasTorch = hero.hasTorch,
            torchActive = hero.torchActive
        )
    }

    fun equipItem(itemId: String): InventoryState = synchronized(lock) {
        val idx = bag.indexOfFirst { it.id == itemId }
        if (idx >= 0) {
            val item = bag.removeAt(idx)
            when (item.slot) {
                EquipSlot.WEAPON -> {
                    bag.add(equippedWeapon)
                    equippedWeapon = item
                }
                EquipSlot.OFFHAND -> {
                    equippedOffhand?.let { bag.add(it) }
                    equippedOffhand = item
                }
                EquipSlot.ARMOR -> {
                    equippedArmor?.let { bag.add(it) }
                    equippedArmor = item
                }
                EquipSlot.HELM -> {
                    equippedHelm?.let { bag.add(it) }
                    equippedHelm = item
                }
            }
            applyStatsChangePreserveRatios()
            listener?.onAudio(AudioEvent.LOOT_GEAR)
        }
        getInventoryState()
    }

    fun unequipSlot(slot: EquipSlot): InventoryState = synchronized(lock) {
        if (slot == EquipSlot.WEAPON) return@synchronized getInventoryState()
        if (bag.size >= BAG_CAPACITY) {
            toastMessage = "Сумка полна — освободите место"
            toastTimer = 2.0f
            return@synchronized getInventoryState()
        }
        val removed = when (slot) {
            EquipSlot.OFFHAND -> equippedOffhand.also { equippedOffhand = null }
            EquipSlot.ARMOR -> equippedArmor.also { equippedArmor = null }
            EquipSlot.HELM -> equippedHelm.also { equippedHelm = null }
            EquipSlot.WEAPON -> null
        }
        if (removed != null) {
            bag.add(removed)
            applyStatsChangePreserveRatios()
            listener?.onAudio(AudioEvent.LOOT_GEAR)
        }
        getInventoryState()
    }

    fun repairItem(itemId: String): InventoryState = synchronized(lock) {
        val repaired = when {
            equippedWeapon.id == itemId -> tryRepairItem(equippedWeapon)?.also { equippedWeapon = it } != null
            equippedOffhand?.id == itemId -> equippedOffhand?.let { tryRepairItem(it) }?.also { equippedOffhand = it } != null
            equippedArmor?.id == itemId -> equippedArmor?.let { tryRepairItem(it) }?.also { equippedArmor = it } != null
            equippedHelm?.id == itemId -> equippedHelm?.let { tryRepairItem(it) }?.also { equippedHelm = it } != null
            else -> {
                val idx = bag.indexOfFirst { it.id == itemId }
                if (idx >= 0) {
                    val fixed = tryRepairItem(bag[idx])
                    if (fixed != null) {
                        bag[idx] = fixed
                        true
                    } else false
                } else false
            }
        }
        if (repaired) {
            lowDurWarnedIds.remove(itemId)
            applyStatsChangePreserveRatios()
            listener?.onAudio(AudioEvent.ANVIL)
        }
        getInventoryState()
    }

    fun repairAllEquipped(): InventoryState = synchronized(lock) {
        var any = false
        tryRepairItem(equippedWeapon)?.let { equippedWeapon = it; lowDurWarnedIds.remove(it.id); any = true }
        equippedOffhand?.let { tryRepairItem(it) }?.let { equippedOffhand = it; lowDurWarnedIds.remove(it.id); any = true }
        equippedArmor?.let { tryRepairItem(it) }?.let { equippedArmor = it; lowDurWarnedIds.remove(it.id); any = true }
        equippedHelm?.let { tryRepairItem(it) }?.let { equippedHelm = it; lowDurWarnedIds.remove(it.id); any = true }
        if (any) {
            applyStatsChangePreserveRatios()
            listener?.onAudio(AudioEvent.ANVIL)
        }
        getInventoryState()
    }

    private fun tryRepairItem(item: GearItem): GearItem? {
        if (!item.isDamaged) return null
        val ironCost = item.repairIronCost
        val goldCost = item.repairGoldCost
        return when {
            runIron >= ironCost -> {
                runIron -= ironCost
                item.copy(durability = item.maxDurability)
            }
            runGold >= goldCost -> {
                runGold -= goldCost
                item.copy(durability = item.maxDurability)
            }
            else -> null
        }
    }

    private fun applyStatsChangePreserveRatios() {
        val oldMax = stats.maxHp
        stats = recalcStatsInternal()
        val hpDiff = stats.maxHp - oldMax
        if (hpDiff > 0) hero.hp += hpDiff
        hero.hp = hero.hp.coerceAtMost(stats.maxHp.toFloat())
        hero.stamina = hero.stamina.coerceAtMost(stats.maxStamina)
    }

    fun salvageItem(itemId: String): InventoryState = synchronized(lock) {
        val idx = bag.indexOfFirst { it.id == itemId }
        if (idx >= 0) {
            val item = bag.removeAt(idx)
            lowDurWarnedIds.remove(item.id)
            val gold = (item.rarity.salvageGold * (1f + (floor.floorNumber - 1) * 0.08f) * tuning.goldFactor).roundToInt().coerceAtLeast(0)
            val iron = (item.rarity.salvageIron * tuning.ironFactor).roundToInt().coerceAtLeast(0)
            runGold += gold
            runIron += iron
            listener?.onAudio(AudioEvent.COIN)
        }
        getInventoryState()
    }

    fun dropItem(itemId: String): InventoryState = synchronized(lock) {
        val idx = bag.indexOfFirst { it.id == itemId }
        val removed: GearItem? = if (idx >= 0) {
            bag.removeAt(idx)
        } else when {
            equippedOffhand?.id == itemId -> equippedOffhand.also { equippedOffhand = null }
            equippedArmor?.id == itemId -> equippedArmor.also { equippedArmor = null }
            equippedHelm?.id == itemId -> equippedHelm.also { equippedHelm = null }
            else -> null
        }
        if (removed != null) {
            lowDurWarnedIds.remove(removed.id)
            val dirX = sin(hero.yaw)
            val dirZ = cos(hero.yaw)
            val probeX = hero.x + dirX * 0.42f
            val probeZ = hero.z + dirZ * 0.42f
            val (dx, dz) = if (canStand(probeX, probeZ, 0.20f)) {
                probeX to probeZ
            } else {
                findDropSpotNear(hero.x, hero.z, dirX, dirZ, lootDrops.size, minDist = 0.0f)
            }
            lootDrops.add(
                LootDropSim(
                    id = nextId++,
                    kind = LootKind.GEAR,
                    x = dx,
                    z = dz,
                    y = 0.16f,
                    vy = 1.6f,
                    item = removed
                )
            )
            if (idx < 0) applyStatsChangePreserveRatios()
            listener?.onAudio(AudioEvent.LOOT_GEAR)
        }
        getInventoryState()
    }

    fun applyLevelUp(attr: StatAttribute, perk: PerkId?) {
        var nextOffer: LevelUpOffer? = null
        synchronized(lock) {
            if (pendingLevelQueue.isNotEmpty()) pendingLevelQueue.removeFirst()
            when (attr) {
                StatAttribute.STR -> baseStr++
                StatAttribute.AGI -> baseAgi++
                StatAttribute.VIT -> baseVit++
                StatAttribute.END -> baseEnd++
            }
            if (perk != null) {
                perks.add(perk)
            }
            val oldMax = stats.maxHp
            stats = recalcStatsInternal()
            val gain = (stats.maxHp - oldMax).coerceAtLeast(0)
            hero.hp = (hero.hp + gain + stats.maxHp * 0.20f).coerceAtMost(stats.maxHp.toFloat())
            if (perk == PerkId.SPARE_FLASK) {
                hero.flaskCharges = (hero.flaskCharges + 1).coerceAtMost(stats.maxFlasks)
            }
            if (perk == PerkId.IRON_RESOLVE) {
                hero.hp = (hero.hp + stats.maxHp * 0.15f).coerceAtMost(stats.maxHp.toFloat())
            }
            hero.stamina = stats.maxStamina
            if (pendingLevelQueue.isNotEmpty()) {
                nextOffer = buildLevelUpOffer(pendingLevelQueue.first())
            } else {
                paused = false
            }
            listener?.onAudio(AudioEvent.ANVIL)
        }
        nextOffer?.let { listener?.onLevelUp(it) }
    }

    private fun buildLevelUpOffer(targetLevel: Int): LevelUpOffer {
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

    fun getAnvilState(): AnvilState = synchronized(lock) {
        AnvilState(
            restUsed = anvilRestUsed,
            sharpenCost = 45 + anvilSharpenPurchases * 35 + (floor.floorNumber - 1) * 18,
            sharpenBonusPct = 1.5f,
            forgeCost = 75 + (floor.floorNumber - 1) * 28,
            weaponName = equippedWeapon.displayName,
            weaponDamage = equippedWeapon.totalDamage,
            runGold = runGold
        )
    }

    fun useAnvilRest(): AnvilState = synchronized(lock) {
        if (!anvilRestUsed) {
            anvilRestUsed = true
            hero.hp = (hero.hp + stats.maxHp * 0.40f).coerceAtMost(stats.maxHp.toFloat())
            hero.flaskCharges = (hero.flaskCharges + 1).coerceAtMost(stats.maxFlasks)
            hero.stamina = stats.maxStamina
            listener?.onAudio(AudioEvent.FLASK)
        }
        getAnvilState()
    }

    fun useAnvilSharpen(): AnvilState = synchronized(lock) {
        val cost = 45 + anvilSharpenPurchases * 35 + (floor.floorNumber - 1) * 18
        if (runGold >= cost) {
            runGold -= cost
            anvilSharpenPurchases++
            val restoredDur = (equippedWeapon.durability + (equippedWeapon.maxDurability * 0.30f).roundToInt())
                .coerceAtMost(equippedWeapon.maxDurability)
            equippedWeapon = equippedWeapon.copy(
                sharpenCount = equippedWeapon.sharpenCount + 1,
                durability = restoredDur
            )
            lowDurWarnedIds.remove(equippedWeapon.id)
            stats = recalcStatsInternal()
            listener?.onAudio(AudioEvent.ANVIL)
            listener?.onHaptic(true)
        }
        getAnvilState()
    }

    fun useAnvilForge(): Pair<AnvilState, String?> = synchronized(lock) {
        val cost = 75 + (floor.floorNumber - 1) * 28
        var msg: String? = null
        if (bag.size >= BAG_CAPACITY) {
            msg = "Сумка полна — переплавьте лишнее"
        } else if (runGold >= cost) {
            runGold -= cost
            val item = LootAndPerks.generateLoot(
                floor = floor.floorNumber,
                qualityBonus = stats.qualityBonus + 0.10f,
                rng = rng,
                minRarity = ItemRarity.FORGED,
                tuning = tuning
            )
            bag.add(item)
            msg = "Выковано: ${item.displayName}"
            listener?.onAudio(AudioEvent.ANVIL)
        }
        getAnvilState() to msg
    }

    fun toggleOffhandTorch(): Boolean {
        var changed = false
        synchronized(lock) {
            if (paused || runEnded || !hero.hasTorch || hero.torchSwapTimer > 0f || hero.level1StairsTriggered) {
                return false
            }
            hero.torchActive = !hero.torchActive
            hero.torchSwapTimer = LEVEL1_CONFIG.torchSwapDurationSec
            if (hero.torchActive) {
                hero.isBlocking = false
                hero.parryWindowTimer = 0f
            }
            changed = true
        }
        if (changed) {
            listener?.onAudio(AudioEvent.TORCH_EQUIP)
        }
        return changed
    }

    fun regenerateLevel1(newSeed: Long? = null) {
        synchronized(lock) {
            sandboxMode = false
            runSeed = newSeed ?: Random(runSeed xor System.nanoTime() xor 0x517CC1B727220A95L).nextLong()
            runEnded = false
            paused = false
            hero.hp = stats.maxHp.toFloat()
            hero.stamina = stats.maxStamina
            hero.flaskCharges = stats.maxFlasks
            loadFloorInternal(1)
            toastMessage = "Кладбище перегенерировано"
            toastTimer = 2.0f
            input.clearAll()
        }
    }

    fun triggerInteract() {
        var descendedSnapshot: ActiveRunData? = null
        synchronized(lock) {
            if (paused || runEnded || hero.level1StairsTriggered) return
            when (val prompt = computeInteractPromptInternal()) {
                is InteractPrompt.PickupGear -> {
                    if (bag.size >= BAG_CAPACITY) {
                        toastMessage = "Сумка полна — переплавьте лишнее"
                        toastTimer = 2.2f
                    } else {
                        val idx = lootDrops.indexOfFirst { it.id == prompt.dropId }
                        if (idx >= 0) {
                            val drop = lootDrops.removeAt(idx)
                            drop.item?.let { item ->
                                bag.add(item)
                                spawnText(hero.x, 1.5f, hero.z, "+ ${item.name}", FloatingTextKind.STATUS, 0.95f)
                                listener?.onAudio(AudioEvent.LOOT_GEAR)
                            }
                        }
                    }
                }
                is InteractPrompt.LightTorch -> {
                    if (!hero.hasTorch) {
                        hero.hasTorch = true
                        hero.torchActive = true
                        hero.torchSwapTimer = LEVEL1_CONFIG.torchSwapDurationSec
                        hero.isBlocking = false
                        hero.parryWindowTimer = 0f
                        spawnText(hero.x, 1.55f, hero.z, "Факел зажжён", FloatingTextKind.STATUS, 1.05f)
                        listener?.onAudio(AudioEvent.TORCH_EQUIP)
                    }
                }
                is InteractPrompt.OpenChest -> {
                    val chest = floor.chests.firstOrNull { it.id == prompt.chestId && !it.opened }
                    if (chest != null) {
                        chest.opened = true
                        chest.openAnim = 0.01f
                        val lootFloor = if (chest.guaranteedNextLevel) floor.floorNumber + 1 else floor.floorNumber
                        val item = LootAndPerks.generateLoot(
                            floor = lootFloor,
                            qualityBonus = stats.qualityBonus + (if (chest.guaranteedNextLevel) 0.12f else 0f),
                            rng = rng,
                            minRarity = if (chest.guaranteedNextLevel) ItemRarity.FORGED else ItemRarity.WORN,
                            tuning = tuning
                        )
                        val dirX = sin(chest.yaw)
                        val dirZ = cos(chest.yaw)
                        val (gx, gz) = findDropSpotNear(chest.x, chest.z, dirX, dirZ, 0, minDist = 0.68f)
                        lootDrops.add(LootDropSim(nextId++, LootKind.GEAR, gx, gz, y = 0.40f, vy = 2.6f, item = item))
                        val goldAmt = rng.nextInt(14, 28) * lootFloor
                        val (ox, oz) = findDropSpotNear(chest.x, chest.z, dirX, dirZ, 1, minDist = 0.64f)
                        lootDrops.add(LootDropSim(nextId++, LootKind.GOLD, ox, oz, y = 0.34f, vy = 2.5f, amount = goldAmt))
                        val (ix, iz) = findDropSpotNear(chest.x, chest.z, dirX, dirZ, 2, minDist = 0.64f)
                        lootDrops.add(LootDropSim(nextId++, LootKind.IRON, ix, iz, y = 0.34f, vy = 2.4f, amount = rng.nextInt(2, 5)))
                        spawnSparks(chest.x, 0.52f, chest.z, dirX, dirZ, 7, 3.6f)
                        spawnDustPuff(chest.x, 0.34f, chest.z, 4, 0.25f, 1.0f, 0.62f, 0.54f, 0.42f, 0.30f, 0.26f)
                        listener?.onAudio(AudioEvent.CHEST_OPEN)
                        listener?.onHaptic(false)
                    }
                }
                is InteractPrompt.DescendStairs -> {
                    if (floor.level1 != null) return
                    if (prompt.lockedByBoss) {
                        toastMessage = "Сначала повергните стража этажа"
                        toastTimer = 2.0f
                    } else {
                        val ironBonus = ((3 + floor.floorNumber) * stats.lootMult * tuning.ironFactor).roundToInt().coerceAtLeast(0)
                        runIron += ironBonus
                        val nextFloor = floor.floorNumber + 1
                        hero.hp = (hero.hp + stats.maxHp * 0.15f).coerceAtMost(stats.maxHp.toFloat())
                        loadFloorInternal(nextFloor)
                        toastMessage = "Этаж $nextFloor · ${floor.biome.title} (+$ironBonus руды)"
                        toastTimer = 2.8f
                        listener?.onAudio(AudioEvent.STAIRS)
                        listener?.onHaptic(true)
                        descendedSnapshot = exportSnapshot()
                    }
                }
                null -> Unit
            }
        }
        descendedSnapshot?.let { listener?.onFloorChanged(it) }
    }

    fun abandonRun(): RunSummaryData = synchronized(lock) {
        runEnded = true
        paused = true
        RunSummaryData(
            origin = origin,
            floorReached = floor.floorNumber,
            kills = kills,
            totalDamageDealt = totalDamageDealt,
            goldEarned = runGold,
            ironEarned = runIron,
            causeOfEnd = "Отступление в лагерь",
            isRetreat = true,
            bestWeaponName = equippedWeapon.displayName
        )
    }

    fun step(rawDt: Float) {
        val dt = rawDt.coerceIn(0f, 0.04f)
        var pendingOffer: LevelUpOffer? = null
        var deathSummary: RunSummaryData? = null
        val audioQueue = audioQueueBuffer
        audioQueue.clear()
        scaledAudioQueueBuffer.clear()
        var hapticLight = false
        var hapticHeavy = false

        synchronized(lock) {
            elapsedTime += dt
            if (paused || runEnded) return

            if (toastTimer > 0f) {
                toastTimer -= dt
                if (toastTimer <= 0f) toastMessage = null
            }
            if (shakeIntensity > 0f) shakeIntensity = (shakeIntensity - dt * 3.2f).coerceAtLeast(0f)
            if (damageFlashAlpha > 0f) damageFlashAlpha = (damageFlashAlpha - dt * 2.6f).coerceAtLeast(0f)
            if (lastHitTimer > 0f) {
                lastHitTimer -= dt
                if (lastHitTimer <= 0f) lastHitEnemyId = null
            }

            // Hero timers
            hero.attackTimer = (hero.attackTimer - dt).coerceAtLeast(0f)
            hero.comboResetTimer = (hero.comboResetTimer - dt).coerceAtLeast(0f)
            if (hero.comboResetTimer <= 0f) hero.comboStep = 0
            hero.dashCooldown = (hero.dashCooldown - dt).coerceAtLeast(0f)
            hero.invulnTimer = (hero.invulnTimer - dt).coerceAtLeast(0f)
            hero.dashInvulnTimer = (hero.dashInvulnTimer - dt).coerceAtLeast(0f)
            hero.postDashTimer = (hero.postDashTimer - dt).coerceAtLeast(0f)
            hero.evasiveBuffTimer = (hero.evasiveBuffTimer - dt).coerceAtLeast(0f)
            hero.evasiveCooldown = (hero.evasiveCooldown - dt).coerceAtLeast(0f)
            hero.secondWindTimer = (hero.secondWindTimer - dt).coerceAtLeast(0f)
            hero.skillCooldown = (hero.skillCooldown - dt).coerceAtLeast(0f)
            hero.skillAnimTimer = (hero.skillAnimTimer - dt).coerceAtLeast(0f)
            hero.cryCooldown = (hero.cryCooldown - dt).coerceAtLeast(0f)
            hero.cryActiveTimer = (hero.cryActiveTimer - dt).coerceAtLeast(0f)
            hero.hitFlash = (hero.hitFlash - dt * 5f).coerceAtLeast(0f)
            hero.staminaEmptySfxCooldown = (hero.staminaEmptySfxCooldown - dt).coerceAtLeast(0f)
            hero.parryWindowTimer = (hero.parryWindowTimer - dt).coerceAtLeast(0f)
            hero.parryFlashTimer = (hero.parryFlashTimer - dt).coerceAtLeast(0f)
            hero.torchSwapTimer = (hero.torchSwapTimer - dt).coerceAtLeast(0f)
            if (!input.attackHeld) attackBlockedOnHold = false

            // Update chest lid open animation
            for (ci in floor.chests.indices) {
                val c = floor.chests[ci]
                if (c.opened && c.openAnim < 1f) {
                    c.openAnim = (c.openAnim + dt * 3.2f).coerceAtMost(1f)
                }
            }

            // Level 1 Cemetery torch toggle & Crypt descent fade-to-black (no ground torch auto-pickup in v1.2.1)
            val level1Data = floor.level1
            if (level1Data != null) {
                if (input.consumeTorch() && hero.hasTorch && hero.torchSwapTimer <= 0f && !hero.level1StairsTriggered) {
                    hero.torchActive = !hero.torchActive
                    hero.torchSwapTimer = LEVEL1_CONFIG.torchSwapDurationSec
                    if (hero.torchActive) {
                        hero.isBlocking = false
                        hero.parryWindowTimer = 0f
                    }
                    audioQueue.add(AudioEvent.TORCH_EQUIP)
                }
                if (!hero.level1StairsTriggered) {
                    hero.level1ElapsedSec += dt
                    val cryptGateBroken = floor.obstacles.none { it.kind == ObstacleKind.CRYPT_GATE && it.alive }
                    if (cryptGateBroken && hypot(hero.x - level1Data.crypt.stairBottomX, hero.z - level1Data.crypt.stairBottomY) <= 1.25f) {
                        hero.level1StairsTriggered = true
                        hero.vx = 0f
                        hero.vz = 0f
                        input.clearAll()
                        audioQueue.add(AudioEvent.STAIRS)
                        hapticHeavy = true
                    }
                }
                if (hero.level1StairsTriggered) {
                    hero.level1FadeAlpha = (hero.level1FadeAlpha + dt / 0.85f).coerceAtMost(1f)
                    if (hero.level1FadeAlpha >= 1f && !hero.level1PrototypeEnded) {
                        hero.level1PrototypeEnded = true
                        paused = true
                        input.clearAll()
                    }
                }
            } else {
                input.consumeTorch()
            }

            // Regenerate stamina
            val regenMult = (if (hero.secondWindTimer > 0f) 2.0f else 1.0f) *
                (when {
                    hero.attackTimer > 0f || hero.dashTimer > 0f -> 0.25f
                    hero.isBlocking -> 0.35f
                    else -> 1.0f
                })
            hero.stamina = (hero.stamina + stats.staminaRegen * regenMult * dt).coerceAtMost(stats.maxStamina)

            // Isometric move mapping: camera at (+X, +Y, +Z) -> screen right = (+X, -Z), screen up = (-X, -Z)
            val cfg = tuning
            val deadzone = cfg.joystickDeadzone
            val jx = if (hero.level1StairsTriggered) 0f else input.moveScreenX
            val jy = if (hero.level1StairsTriggered) 0f else input.moveScreenY
            var worldMoveX = (jx - jy) * INV_SQRT2
            var worldMoveZ = (-jx - jy) * INV_SQRT2
            val rawMoveLen = hypot(worldMoveX, worldMoveZ)
            val isMovingInput = rawMoveLen > deadzone
            val dirX: Float
            val dirZ: Float
            if (isMovingInput) {
                dirX = worldMoveX / rawMoveLen
                dirZ = worldMoveZ / rawMoveLen
                val strength = if (cfg.fixedStickSpeed) {
                    1f
                } else {
                    ((rawMoveLen - deadzone) / (1f - deadzone).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
                }
                worldMoveX = dirX * strength
                worldMoveZ = dirZ * strength
            } else {
                dirX = 0f
                dirZ = 0f
                worldMoveX = 0f
                worldMoveZ = 0f
            }

            if (hero.level1StairsTriggered) {
                input.consumeFlask()
                input.consumeCry()
                input.consumeDash()
                input.consumeSkill()
                input.consumeBlockStart()
                input.consumeAttack()
            }

            // Stage 1 sandbox: movement, dash, stamina & collisions only
            if (sandboxMode) {
                input.consumeFlask()
                input.consumeCry()
                input.consumeSkill()
                input.consumeAttack()
                if (hero.dashTimer <= 0f && input.consumeDash() && hero.dashCooldown <= 0f && hero.stamina >= stats.dashCost) {
                    hero.stamina -= stats.dashCost
                    hero.dashTimer = cfg.dashDuration
                    hero.dashCooldown = cfg.dashCooldown
                    val dashSign = if (isMovingInput) 1f else -1f
                    hero.dashDirX = sin(hero.yaw) * dashSign
                    hero.dashDirZ = cos(hero.yaw) * dashSign
                    hero.dashDustTimer = 0.055f
                    spawnDustPuff(hero.x - hero.dashDirX * 0.18f, 0.10f, hero.z - hero.dashDirZ * 0.18f, 6, 0.22f, 1.35f, 0.56f, 0.54f, 0.50f, 0.34f, 0.26f)
                    audioQueue.add(AudioEvent.DASH)
                    emitArmorJingles(1.1f)
                    hapticLight = true
                }
                val prevX = hero.x
                val prevZ = hero.z
                if (hero.dashTimer > 0f) {
                    hero.lungeTimer = 0f
                    hero.dashTimer -= dt
                    moveWithCollision(hero.dashDirX * cfg.dashSpeed * dt, hero.dashDirZ * cfg.dashSpeed * dt)
                } else {
                    val targetVx = worldMoveX * stats.moveSpeed
                    val targetVz = worldMoveZ * stats.moveSpeed
                    val rate = if (isMovingInput) cfg.moveAccel else cfg.moveDecel
                    moveVelocityToward(targetVx, targetVz, rate * dt)
                    if (!isMovingInput && hypot(hero.vx, hero.vz) < 0.02f) {
                        hero.vx = 0f
                        hero.vz = 0f
                    }
                    moveWithCollision(hero.vx * dt, hero.vz * dt)
                    if (isMovingInput) {
                        val targetYaw = atan2(dirX, dirZ)
                        hero.yaw = stepAngleToward(hero.yaw, targetYaw, cfg.turnSpeedRadPerSec * dt)
                    }
                }
                hero.currentSpeed = if (dt > 0.0001f) hypot(hero.x - prevX, hero.z - prevZ) / dt else 0f
                if (hero.currentSpeed > 0.35f) hero.walkCycle += dt * hero.currentSpeed * 2.5f
                updateHeroLocomotionVfx(dt, audioQueue)
                updateDelayedVfx(dt)
                updateParticles(dt)
                updateGroundDecals(dt)
                return@synchronized
            }

            // Healing Flask (0.75s animated drink with synced cork/gulp/exhale SFX)
            if (hero.flaskAnimTimer > 0f) {
                input.consumeFlask() // prevent accidental double-drink while mid-gulp
                hero.flaskAnimTimer -= dt
                val elapsed = hero.flaskAnimDuration - hero.flaskAnimTimer
                if (hero.flaskGulpStage == 0 && elapsed >= 0.22f) {
                    hero.flaskGulpStage = 1
                    audioQueue.add(AudioEvent.FLASK_GULP)
                }
                if (hero.flaskHealPending && elapsed >= 0.32f) {
                    val heal = stats.flaskHealAmount
                    hero.hp = (hero.hp + heal).coerceAtMost(stats.maxHp.toFloat())
                    spawnText(hero.x, 1.55f, hero.z, "+$heal ОЗ", FloatingTextKind.HEAL, 1.15f)
                    spawnHealMist(hero.x, 0.85f, hero.z, 7)
                    hero.flaskHealPending = false
                }
                if (hero.flaskGulpStage == 1 && elapsed >= 0.44f) {
                    hero.flaskGulpStage = 2
                    audioQueue.add(AudioEvent.FLASK_GULP)
                }
                if (hero.flaskGulpStage == 2 && elapsed >= 0.62f) {
                    hero.flaskGulpStage = 3
                    audioQueue.add(AudioEvent.FLASK_EXHALE)
                }
                if (hero.flaskAnimTimer <= 0f) {
                    hero.flaskAnimTimer = 0f
                    hero.flaskGulpStage = 0
                }
            } else if (hero.dashTimer <= 0f && hero.attackTimer <= 0.08f &&
                input.consumeFlask() && hero.flaskCharges > 0 && hero.hp < stats.maxHp - 1f
            ) {
                hero.flaskCharges--
                hero.flaskAnimDuration = 0.75f
                hero.flaskAnimTimer = 0.75f
                hero.flaskHealPending = true
                hero.flaskGulpStage = 0
                audioQueue.add(AudioEvent.FLASK_OPEN)
                hapticLight = true
            }

            // War Cry (dust shockwave ring synced to chest-roar peak)
            if (input.consumeCry() && hero.cryCooldown <= 0f) {
                hero.cryCooldown = cfg.warCryCooldownSec * stats.cooldownMult
                hero.cryActiveTimer = cfg.warCryDurationSec
                shakeIntensity = maxOf(shakeIntensity, 0.14f)
                val cx = hero.x; val cz = hero.z
                slashEffects.add(
                    SlashEffectSim(
                        x = cx, z = cz, yaw = 0f, radius = 3.1f, fullCircle = true,
                        r = 0.72f, g = 0.62f, b = 0.46f,
                        life = 0.36f, maxLife = 0.36f, delay = 0.08f,
                        height = 0.09f, alpha = 0.34f, additive = false
                    )
                )
                delayedVfx.add(DelayedVfx(0.08f) {
                    spawnDustPuff(cx, 0.14f, cz, 9, 0.65f, 2.2f, 0.56f, 0.50f, 0.42f, 0.28f, 0.34f)
                })
                spawnText(hero.x, 1.7f, hero.z, "КЛИЧ!", FloatingTextKind.STATUS, 1.2f)
                for (e in floor.enemies) {
                    val dx = e.x - hero.x
                    val dz = e.z - hero.z
                    val d = hypot(dx, dz)
                    if (d in 0.01f..3.4f) {
                        val push = if (e.kind.isBoss) 2.0f else 5.2f
                        e.vx += (dx / d) * push
                        e.vz += (dz / d) * push
                        if (!e.kind.isBoss && e.state == EnemyAiState.WINDUP && !e.kind.isElite) {
                            e.state = EnemyAiState.STUNNED
                            e.stateTimer = 0.7f
                            e.telegraphActive = false
                        }
                    }
                }
                audioQueue.add(AudioEvent.WAR_CRY)
                hapticHeavy = true
            }

            // Dash (cancels active flask drink; refunds charge if heal hasn't landed yet)
            if (hero.dashTimer <= 0f && input.consumeDash() && hero.dashCooldown <= 0f && hero.stamina >= stats.dashCost) {
                if (hero.flaskAnimTimer > 0f) {
                    hero.flaskAnimTimer = 0f
                    hero.flaskGulpStage = 0
                    if (hero.flaskHealPending) {
                        hero.flaskCharges = (hero.flaskCharges + 1).coerceAtMost(stats.maxFlasks)
                        hero.flaskHealPending = false
                    }
                }
                hero.stamina -= stats.dashCost
                hero.dashTimer = cfg.dashDuration
                hero.dashCooldown = cfg.dashCooldown
                val dashInvuln = cfg.dashDuration + cfg.dashInvulnBonusSec
                hero.invulnTimer = maxOf(hero.invulnTimer, dashInvuln)
                hero.dashInvulnTimer = dashInvuln
                if (stats.secondWind) hero.secondWindTimer = 2.5f
                val dashSign = if (isMovingInput) 1f else -1f
                hero.dashDirX = sin(hero.yaw) * dashSign
                hero.dashDirZ = cos(hero.yaw) * dashSign
                hero.dashDustTimer = 0.055f
                spawnDustPuff(hero.x - hero.dashDirX * 0.20f, 0.12f, hero.z - hero.dashDirZ * 0.20f, 6, 0.22f, 1.45f, 0.56f, 0.50f, 0.42f, 0.32f, 0.28f)
                audioQueue.add(AudioEvent.DASH)
                emitArmorJingles(1.1f)
                hapticLight = true
            }

            // Class Martial Skill
            val skillCost = origin.skillStaminaCost
            if (hero.dashTimer <= 0f && hero.attackTimer <= 0.05f && hero.flaskAnimTimer <= 0f &&
                input.consumeSkill() && hero.skillCooldown <= 0f && hero.stamina >= skillCost
            ) {
                hero.stamina -= skillCost
                hero.skillCooldown = origin.skillCooldown * stats.cooldownMult
                hero.skillAnimTimer = 0.34f
                hero.attackTimer = 0.28f
                val fx = sin(hero.yaw)
                val fz = cos(hero.yaw)
                val oneShotCond = consumeOneShotCondBonusPct()
                when (origin) {
                    HeroOrigin.MAN_AT_ARMS -> {
                        // Shield Bash: stun, knockback, prop break & env collision synced to shield thrust peak (0.12s)
                        startLunge(fx, fz, cfg.lungeDistStep3)
                        val genId = floor.generationId
                        val bashRange = 2.6f * cfg.meleeRangeFactor
                        val bashYaw = hero.yaw
                        delayedVfx.add(DelayedVfx(0.12f) {
                            if (floor.generationId != genId || runEnded || hero.dashTimer > 0f) return@DelayedVfx
                            audioQueueBuffer.add(AudioEvent.SHIELD_BASH)
                            slashEffects.add(
                                SlashEffectSim(
                                    x = hero.x + fx * 0.42f, z = hero.z + fz * 0.42f,
                                    yaw = bashYaw, radius = 1.45f * cfg.meleeRangeFactor, fullCircle = false,
                                    r = 0.76f, g = 0.70f, b = 0.60f,
                                    life = 0.16f, maxLife = 0.16f, delay = 0f,
                                    height = 0.90f, tiltDeg = 0f, alpha = 0.36f, additive = false
                                )
                            )
                            spawnDustPuff(hero.x + fx * 0.80f, 0.16f, hero.z + fz * 0.80f, 7, 0.35f, 2.0f, 0.58f, 0.52f, 0.44f, 0.32f, 0.30f)
                            spawnSparks(hero.x + fx * 0.85f, 0.95f, hero.z + fz * 0.85f, fx, fz, 4, 4.2f)
                            performMeleeHit(
                                range = bashRange,
                                arcDeg = 125f,
                                dmgMult = 1.55f,
                                knockback = cfg.knockbackDistStep3 * 2.5f * 8.0f,
                                stunSec = origin.skillStunSec,
                                forceBleed = false,
                                oneShotCondPct = oneShotCond,
                                isComboAttack = false
                            )
                            val propDmg = rng.nextInt(stats.damageMin, stats.damageMax + 1).toFloat().coerceAtLeast(1f)
                            smashPropsInRange(2.4f * cfg.meleeRangeFactor, audioQueueBuffer, bashYaw, 130f, propDmg)
                            resolveWeaponEnvCollisions(bashRange * 0.85f, bashYaw, 110f, 0.90f, false, audioQueueBuffer)
                            shakeIntensity = maxOf(shakeIntensity, 0.20f)
                        })
                        hapticHeavy = true
                    }
                    HeroOrigin.EXECUTIONER -> {
                        // Whirlwind Cleave: 360° blade ribbon is drawn by WeaponTrailRenderer; add low floor dust swirl
                        val genId = floor.generationId
                        val whRange = 3.05f * cfg.meleeRangeFactor
                        val whYaw = hero.yaw
                        slashEffects.add(
                            SlashEffectSim(
                                x = hero.x, z = hero.z, yaw = whYaw,
                                radius = 1.80f * cfg.meleeRangeFactor, fullCircle = true,
                                r = 0.62f, g = 0.58f, b = 0.52f,
                                life = 0.28f, maxLife = 0.28f, delay = 0.04f,
                                height = 0.12f, reverse = false, alpha = 0.24f, additive = false
                            )
                        )
                        audioQueue.add(AudioEvent.WHIRLWIND)
                        delayedVfx.add(DelayedVfx(0.14f) {
                            if (floor.generationId != genId || runEnded || hero.dashTimer > 0f) return@DelayedVfx
                            spawnDustPuff(hero.x, 0.14f, hero.z, 8, 0.85f, 1.9f, 0.52f, 0.46f, 0.40f, 0.26f, 0.30f)
                            performMeleeHit(
                                range = whRange,
                                arcDeg = 360f,
                                dmgMult = 1.75f,
                                knockback = cfg.knockbackDistStep3 * 1.5f * 8.0f,
                                stunSec = origin.skillStunSec,
                                forceBleed = true,
                                oneShotCondPct = oneShotCond,
                                isComboAttack = false
                            )
                            val propDmg = rng.nextInt(stats.damageMin, stats.damageMax + 1).toFloat().coerceAtLeast(1f)
                            smashPropsInRange(2.9f * cfg.meleeRangeFactor, audioQueueBuffer, whYaw, 360f, propDmg)
                            resolveWeaponEnvCollisions(whRange * 0.85f, whYaw, 360f, 0.94f, true, audioQueueBuffer)
                            shakeIntensity = maxOf(shakeIntensity, 0.18f)
                        })
                        hapticHeavy = true
                    }
                    HeroOrigin.RANGER -> {
                        // Heavy Piercing Crossbow Bolt: target-specific buckets apply on each enemy hit
                        val baseRoll = rng.nextInt(stats.damageMin, stats.damageMax + 1).toFloat() * 1.85f
                        val isCrit = rng.nextFloat() * 100f < stats.critChancePct.coerceIn(0f, 50f)
                        val boltDmg = (baseRoll * (if (isCrit) stats.critMult else 1f)).roundToInt().coerceAtLeast(1)
                        val bx = hero.x + fx * 0.55f; val bz = hero.z + fz * 0.55f
                        projectiles.add(
                            ProjectileSim(
                                id = nextId++,
                                fromHero = true,
                                x = bx,
                                z = bz,
                                vx = fx * 16.5f,
                                vz = fz * 16.5f,
                                damage = boltDmg,
                                armorPierce = 0.5f,
                                pierceLeft = 3,
                                life = 1.3f,
                                bonusCondPct = oneShotCond,
                                cryActive = hero.cryActiveTimer > 0f,
                                isCrit = isCrit
                            )
                        )
                        spawnSmokePuff(bx, 1.02f, bz, fx, fz, 4)
                        spawnSparks(bx, 1.02f, bz, fx, fz, 3, 4.5f)
                        audioQueue.add(AudioEvent.CROSSBOW)
                        hapticLight = true
                    }
                }
            }

            // Shield Parry / Block during Shield Bash cooldown (MAN_AT_ARMS with equipped shield, disabled while torch active)
            val canParry = origin == HeroOrigin.MAN_AT_ARMS && hero.skillCooldown > 0f && equippedOffhand != null && !hero.torchActive
            if (!canParry || hero.dashTimer > 0f || hero.flaskAnimTimer > 0f || hero.skillAnimTimer > 0f) {
                hero.isBlocking = false
            } else {
                if (input.consumeBlockStart()) {
                    if (hero.stamina >= PARRY_STAMINA_COST - 0.001f) {
                        hero.stamina = (hero.stamina - PARRY_STAMINA_COST).coerceAtLeast(0f)
                        hero.isBlocking = true
                        hero.parryWindowTimer = PARRY_WINDOW_SEC
                        hero.parryRefundReady = true
                    } else {
                        hero.isBlocking = false
                        if (hero.staminaEmptySfxCooldown <= 0f) {
                            audioQueue.add(AudioEvent.STAMINA_EMPTY)
                            hero.staminaEmptySfxCooldown = 0.6f
                        }
                    }
                } else if (!input.blockHeld) {
                    hero.isBlocking = false
                }
            }

            // Stamina-gated 3-hit Melee Combo with per-weapon choreography, VFX & synced audio
            if (hero.dashTimer <= 0f && hero.attackTimer <= 0f && hero.flaskAnimTimer <= 0f && !hero.isBlocking && input.consumeAttack()) {
                val step = hero.comboStep
                val stamCost = attackStaminaCostFor(step, cfg)
                if (hero.stamina < stamCost - 0.001f) {
                    if (!attackBlockedOnHold && hero.staminaEmptySfxCooldown <= 0f) {
                        audioQueue.add(AudioEvent.STAMINA_EMPTY)
                        hero.staminaEmptySfxCooldown = 0.6f
                    }
                    if (input.attackHeld) attackBlockedOnHold = true
                } else {
                    hero.stamina = (hero.stamina - stamCost).coerceAtLeast(0f)
                    val crySpeed = if (hero.cryActiveTimer > 0f) 1f + cfg.warCryAttackSpeedBonusPct / 100f else 1.0f
                    hero.comboStep = (step + 1) % 3
                    hero.comboResetTimer = cfg.comboResetSec + stats.fencerStacks * 0.15f
                    val wpn = equippedWeapon.weaponKind ?: WeaponKind.SWORD
                    if (wpn == WeaponKind.SWORD && step == 0) {
                        // Rotate through 3 sword combo variations randomly without repeating the previous one back-to-back
                        hero.swordComboVariant = (hero.swordComboVariant + 1 + rng.nextInt(2)) % 3
                    }
                    val spec = comboSpecFor(wpn, step, hero.swordComboVariant)
                    val baseDur = (if (step == 2) cfg.attackDurStep3Sec else cfg.attackDurStep12Sec) * spec.durMult
                    hero.attackDuration = (baseDur / (stats.attackSpeedMult * crySpeed)).coerceIn(0.09f, 2.2f)
                    hero.attackTimer = hero.attackDuration
                    val effRange = (wpn.range + stats.polearmBraceStacks * 0.25f) * cfg.meleeRangeFactor * spec.rangeMult
                    val hitRange = effRange + (if (step == 2) 0.18f * cfg.meleeRangeFactor else 0f)
                    val autoAimTarget = findAutoAimTarget(hitRange, isMovingInput, dirX, dirZ)
                    val attackYaw = if (autoAimTarget != null) {
                        val tYaw = atan2(autoAimTarget.x - hero.x, autoAimTarget.z - hero.z)
                        val diff = abs(normalizeAngle(tYaw - hero.yaw))
                        val turnTime = minOf(
                            LEVEL1_CONFIG.autoAimTurnSec,
                            maxOf(0.03f, hero.attackDuration * spec.contactFrac)
                        )
                        hero.autoAimTargetYaw = tYaw
                        hero.autoAimTurnTimer = turnTime
                        hero.autoAimTurnSpeed = (diff / turnTime).coerceAtLeast(18f)
                        tYaw
                    } else {
                        hero.autoAimTargetYaw = null
                        hero.autoAimTurnTimer = 0f
                        hero.yaw
                    }
                    val fx = sin(attackYaw)
                    val fz = cos(attackYaw)
                    val lungeDist = (if (step == 2) cfg.lungeDistStep3 else cfg.lungeDistStep12) * spec.lungeMult
                    startLunge(fx, fz, lungeDist)

                    val rawStepMult = when (step) {
                        2 -> cfg.comboDmgStep3 + stats.fencerStacks * 0.10f
                        1 -> cfg.comboDmgStep2
                        else -> cfg.comboDmgStep1
                    }
                    val dmgMult = if (step < 2 && stats.raggedRhythmStacks > 0) rawStepMult * 0.95f else rawStepMult
                    val kb = (if (step == 2) cfg.knockbackDistStep3 else cfg.knockbackDistStep12) *
                        (if (wpn == WeaponKind.MACE) 1.2f else 1.0f) *
                        8.0f * (if (stats.heavyImpact) 1.25f else 1.0f)
                    val dur = hero.attackDuration
                    val genId = floor.generationId
                    // Hero slash/thrust visuals are traced directly from the animated 3D weapon by WeaponTrailRenderer.
                    // Delay each swing whoosh by its clip peak offset so peak loudness lands on the exact contact frame.
                    val swingDelay = computeSwingAudioDelay(dur, spec.delayFrac, spec.contactFrac, spec.swingAudio)
                    if (swingDelay <= 0.02f) {
                        audioQueue.add(spec.swingAudio)
                    } else {
                        val swingEv = spec.swingAudio
                        delayedVfx.add(DelayedVfx(swingDelay) {
                            if (floor.generationId != genId || runEnded || hero.dashTimer > 0f) return@DelayedVfx
                            audioQueueBuffer.add(swingEv)
                        })
                    }
                    val oneShotCond = consumeOneShotCondBonusPct()
                    val comboStun = if (step == 2) {
                        maxOf(
                            if (stats.heavyImpact) 0.40f else 0f,
                            if (stats.crusherStacks > 0) 0.20f else 0f
                        )
                    } else 0f
                    val bonusCrit = if (step == 2) stats.raggedRhythmStacks * 20f else 0f
                    val armorPierce = (stats.crusherStacks * 0.18f).coerceAtMost(1f)
                    val hitEv = spec.hitAudio
                    val isFinisher = step == 2
                    val contactDelay = (dur * spec.contactFrac).coerceAtLeast(0f)
                    // Synchronize enemy damage, blood/sparks, prop breaks, env collisions, and impact audio
                    // to the exact blade-contact frame of the animation.
                    delayedVfx.add(DelayedVfx(contactDelay) {
                        if (floor.generationId != genId || runEnded || hero.dashTimer > 0f) return@DelayedVfx
                        val hits = performMeleeHit(
                            range = hitRange,
                            arcDeg = spec.arcDeg,
                            dmgMult = dmgMult,
                            knockback = kb,
                            stunSec = comboStun,
                            forceBleed = false,
                            stunNormalOnly = true,
                            oneShotCondPct = oneShotCond,
                            bonusCritPct = bonusCrit,
                            baseArmorPierce = armorPierce,
                            isComboAttack = true
                        )
                        val propDmg = rng.nextInt(stats.damageMin, stats.damageMax + 1).toFloat().coerceAtLeast(1f)
                        val smashed = smashPropsInRange(effRange, audioQueueBuffer, attackYaw, spec.arcDeg + 20f, propDmg)
                        resolveWeaponEnvCollisions(effRange * 0.92f, attackYaw, spec.arcDeg, spec.height, spec.fullCircle, audioQueueBuffer)
                        if (hits > 0) {
                            audioQueueBuffer.add(hitEv)
                            if (lastHitArmored) audioQueueBuffer.add(AudioEvent.HIT_ARMOR)
                            if (isFinisher || lastHitCrit) audioQueueBuffer.add(AudioEvent.HIT_CRIT)
                            shakeIntensity = maxOf(shakeIntensity, if (isFinisher) 0.14f else 0.06f)
                            wearEquippedWeapon(if (isFinisher) 2 else 1)
                        } else if (smashed > 0) {
                            wearEquippedWeapon(1)
                        }
                    })
                    if (isFinisher) hapticHeavy = true else hapticLight = true
                    if (spec.slamFrac > 0f) {
                        val slamReach = effRange * 0.76f
                        delayedVfx.add(DelayedVfx(dur * spec.slamFrac) {
                            if (floor.generationId != genId || runEnded || hero.dashTimer > 0f) return@DelayedVfx
                            val impactX = hero.x + fx * slamReach
                            val impactZ = hero.z + fz * slamReach
                            spawnDustPuff(impactX, 0.12f, impactZ, 8, 0.36f, 2.0f, 0.56f, 0.50f, 0.44f, 0.34f, 0.32f)
                            spawnStoneChips(impactX, 0.12f, impactZ, -fx, -fz, 6)
                            spawnGroundDecal(impactX, impactZ, 0.48f, 0.12f, 0.10f, 0.09f, 0.26f, 4.5f)
                            spawnSparks(impactX, 0.18f, impactZ, fx, fz, 5, 3.8f)
                            audioQueueBuffer.add(AudioEvent.HIT_STONE)
                            shakeIntensity = maxOf(shakeIntensity, 0.16f)
                        })
                    }
                }
            }

            // Integrate hero movement
            val prevX = hero.x
            val prevZ = hero.z
            if (hero.dashTimer > 0f) {
                hero.lungeTimer = 0f
                hero.dashTimer -= dt
                moveWithCollision(hero.dashDirX * cfg.dashSpeed * dt, hero.dashDirZ * cfg.dashSpeed * dt)
                if (hero.dashTimer <= 0f) {
                    hero.dashTimer = 0f
                    if (stats.dashLungeStacks > 0) hero.postDashTimer = 1.0f
                }
            } else {
                if (hero.lungeTimer > 0f) {
                    val stepDur = minOf(dt, hero.lungeTimer)
                    hero.lungeTimer = (hero.lungeTimer - dt).coerceAtLeast(0f)
                    moveWithCollision(hero.lungeDirX * hero.lungeSpeed * stepDur, hero.lungeDirZ * hero.lungeSpeed * stepDur)
                }
                val cryMove = if (hero.cryActiveTimer > 0f) 1f + cfg.warCryMoveBonusPct / 100f else 1.0f
                val slow = when {
                    hero.attackTimer > 0f -> cfg.attackMoveSpeedRatio
                    hero.isBlocking -> 0.48f
                    hero.flaskAnimTimer > 0f -> 0.60f
                    else -> 1.0f
                }
                val targetVx = worldMoveX * stats.moveSpeed * cryMove * slow
                val targetVz = worldMoveZ * stats.moveSpeed * cryMove * slow
                val rate = if (isMovingInput) cfg.moveAccel else cfg.moveDecel
                moveVelocityToward(targetVx, targetVz, rate * dt)
                if (!isMovingInput && hypot(hero.vx, hero.vz) < 0.02f) {
                    hero.vx = 0f
                    hero.vz = 0f
                }
                moveWithCollision(hero.vx * dt, hero.vz * dt)
                if (hero.autoAimTurnTimer > 0f && hero.autoAimTargetYaw != null) {
                    hero.autoAimTurnTimer = (hero.autoAimTurnTimer - dt).coerceAtLeast(0f)
                    hero.yaw = stepAngleToward(hero.yaw, hero.autoAimTargetYaw!!, hero.autoAimTurnSpeed * dt)
                    if (hero.autoAimTurnTimer <= 0f) {
                        hero.yaw = hero.autoAimTargetYaw!!
                        hero.autoAimTargetYaw = null
                    }
                } else if (isMovingInput && hero.attackTimer <= 0.04f) {
                    val targetYaw = atan2(dirX, dirZ)
                    hero.yaw = stepAngleToward(hero.yaw, targetYaw, cfg.turnSpeedRadPerSec * dt)
                }
            }
            hero.currentSpeed = if (dt > 0.0001f) hypot(hero.x - prevX, hero.z - prevZ) / dt else 0f
            if (hero.currentSpeed > 0.35f) hero.walkCycle += dt * hero.currentSpeed * 2.5f
            updateHeroLocomotionVfx(dt, audioQueue)
            updateTorchAmbience(dt)

            // Update enemies & check player damage
            val killerName = updateEnemies(dt, audioQueue)
            updateProjectiles(dt, audioQueue)
            updateLootDrops(dt, audioQueue)
            updateDelayedVfx(dt)
            updateObstacles(dt)
            updateParticles(dt)
            updateSlashEffects(dt)
            updateGroundDecals(dt)
            updateWorldTexts(dt)

            // Check enemy deaths without per-frame allocation
            deadEnemiesBuffer.clear()
            for (i in floor.enemies.indices) {
                val e = floor.enemies[i]
                if (e.hp <= 0f) deadEnemiesBuffer.add(e)
            }
            if (deadEnemiesBuffer.isNotEmpty()) {
                for (i in deadEnemiesBuffer.indices) {
                    val dead = deadEnemiesBuffer[i]
                    floor.enemies.remove(dead)
                    onEnemyKilled(dead, audioQueue)
                }
            }

            // Check level up trigger
            if (pendingLevelQueue.isNotEmpty() && !runEnded) {
                paused = true
                input.clearAll()
                pendingOffer = buildLevelUpOffer(pendingLevelQueue.first())
            }

            // Check hero death
            if (hero.hp <= 0f && !runEnded) {
                runEnded = true
                paused = true
                input.clearAll()
                deathSummary = RunSummaryData(
                    origin = origin,
                    floorReached = floor.floorNumber,
                    kills = kills,
                    totalDamageDealt = totalDamageDealt,
                    goldEarned = runGold,
                    ironEarned = runIron,
                    causeOfEnd = "Пал от руки: ${killerName ?: "врага"}",
                    isRetreat = false,
                    bestWeaponName = equippedWeapon.displayName
                )
            }
        }

        val torchGainToEmit = currentTorchLoopGain
        val l = listener ?: return
        for (a in audioQueue) l.onAudio(a)
        for (i in scaledAudioQueueBuffer.indices) {
            val pair = scaledAudioQueueBuffer[i]
            l.onAudioScaled(pair.first, pair.second)
        }
        l.onTorchLoopGain(torchGainToEmit)
        if (hapticHeavy) l.onHaptic(true) else if (hapticLight) l.onHaptic(false)
        pendingOffer?.let { l.onLevelUp(it) }
        deathSummary?.let { l.onRunEnded(it) }
    }

    private fun consumeOneShotCondBonusPct(): Float {
        var bonus = 0f
        if (hero.postDashTimer > 0f && stats.dashLungeStacks > 0) {
            bonus += stats.dashLungeStacks * 0.20f
            hero.postDashTimer = 0f
        }
        if (hero.evasiveBuffTimer > 0f && stats.measuredStep) {
            bonus += 0.40f
            hero.evasiveBuffTimer = 0f
        }
        return bonus
    }

    private fun applyTargetDamageModifiers(
        rawDmg: Float,
        target: EnemySim,
        cryActive: Boolean,
        extraCondPct: Float,
        distancePenaltyMult: Float = 1f
    ): Int {
        val baseBucket = stats.baseDamageBucketPct
        val cryPct = if (cryActive) tuning.warCryDamageBonusPct / 100f else 0f
        val execPct = if (stats.executionStacks > 0 && target.maxHp > 0f && target.hp / target.maxHp < 0.35f) {
            stats.executionStacks * 0.20f
        } else 0f
        val hunterPct = when {
            stats.bigGameHunterStacks <= 0 -> 0f
            target.kind.isElite || target.kind.isBoss -> stats.bigGameHunterStacks * 0.10f
            else -> -0.05f
        }
        val bucketRatio = ((1f + baseBucket + cryPct + execPct + hunterPct) / (1f + baseBucket)).coerceAtLeast(0.1f)
        val bleedPct = if (target.bleedTimer > 0f) stats.bloodTrailStacks * 0.12f else 0f
        val condPct = (bleedPct + extraCondPct).coerceIn(-0.50f, 0.50f)
        return (rawDmg * bucketRatio * (1f + condPct) * distancePenaltyMult).roundToInt().coerceAtLeast(1)
    }

    private fun rollBaseHeroHit(mult: Float, bonusCritPct: Float = 0f): Pair<Float, Boolean> {
        val base = rng.nextInt(stats.damageMin, stats.damageMax + 1).toFloat()
        val effCrit = (stats.critChancePct + bonusCritPct).coerceIn(0f, 50f)
        val isCrit = rng.nextFloat() * 100f < effCrit
        val total = base * mult * (if (isCrit) stats.critMult else 1f)
        return total to isCrit
    }

    private fun performMeleeHit(
        range: Float,
        arcDeg: Float,
        dmgMult: Float,
        knockback: Float,
        stunSec: Float,
        forceBleed: Boolean,
        stunNormalOnly: Boolean = false,
        oneShotCondPct: Float = 0f,
        bonusCritPct: Float = 0f,
        baseArmorPierce: Float = 0f,
        isComboAttack: Boolean = false
    ): Int {
        val halfArc = (arcDeg * 0.5f) * (PI.toFloat() / 180f)
        lastHitArmored = false
        lastHitCrit = false
        val hitList = meleeHitsBuffer
        hitList.clear()
        for (i in floor.enemies.indices) {
            val e = floor.enemies[i]
            val dx = e.x - hero.x
            val dz = e.z - hero.z
            val dist = hypot(dx, dz)
            if (dist <= range + e.kind.radius) {
                val angleTo = atan2(dx, dz)
                val diff = abs(normalizeAngle(angleTo - hero.yaw))
                if (arcDeg >= 359f || diff <= halfArc || dist < 0.9f) {
                    hitList.add(e)
                }
            }
        }
        if (hitList.isEmpty()) return 0

        val butcherPct = when {
            stats.butcherStacks <= 0 -> 0f
            hitList.size <= 1 -> -0.05f
            else -> stats.butcherStacks * 0.06f * (hitList.size - 1).coerceAtMost(3)
        }
        val cryActive = hero.cryActiveTimer > 0f
        var hits = 0
        var closestTarget: EnemySim? = null
        var closestDist = Float.MAX_VALUE
        for (i in hitList.indices) {
            val e = hitList[i]
            val dx = e.x - hero.x
            val dz = e.z - hero.z
            val dist = hypot(dx, dz)
            if (dist < closestDist) {
                closestDist = dist
                closestTarget = e
            }
            val distPenalty = if (stats.polearmBraceStacks > 0 && dist < 1.0f) 0.85f else 1.0f
            val (baseHit, isCrit) = rollBaseHeroHit(dmgMult, bonusCritPct)
            val raw = applyTargetDamageModifiers(baseHit, e, cryActive, oneShotCondPct + butcherPct, distPenalty)
            if (e.armor >= 6) lastHitArmored = true
            if (isCrit) lastHitCrit = true
            damageEnemy(
                e = e,
                rawDamage = raw,
                isCrit = isCrit,
                armorPierce = baseArmorPierce,
                knockX = if (dist > 0.01f) dx / dist else 0f,
                knockZ = if (dist > 0.01f) dz / dist else 1f,
                knockback = knockback,
                stunSec = stunSec,
                applyBleed = forceBleed || stats.bleedOnHit > 0,
                stunNormalOnly = stunNormalOnly
            )
            hits++
        }

        // Halberd "Упор древка": pierce a second enemy on the line behind the primary target
        if (isComboAttack && stats.polearmBraceStacks > 0 && closestTarget != null) {
            val first = closestTarget
            val fx = first.x - hero.x
            val fz = first.z - hero.z
            val flen = hypot(fx, fz)
            val lx = if (flen > 0.01f) fx / flen else sin(hero.yaw)
            val lz = if (flen > 0.01f) fz / flen else cos(hero.yaw)
            val pierceReach = 2.4f
            val endX = first.x + lx * pierceReach
            val endZ = first.z + lz * pierceReach
            var second: EnemySim? = null
            var secondProj = Float.MAX_VALUE
            for (i in floor.enemies.indices) {
                val cand = floor.enemies[i]
                if (cand.hp <= 0f || cand in hitList) continue
                val rx = cand.x - first.x
                val rz = cand.z - first.z
                val proj = rx * lx + rz * lz
                if (proj in 0.1f..pierceReach && proj < secondProj) {
                    val segDist = pointNearSegment(cand.x, cand.z, first.x, first.z, endX, endZ)
                    if (segDist <= 0.65f + cand.kind.radius) {
                        secondProj = proj
                        second = cand
                    }
                }
            }
            if (second != null) {
                val pierceMult = if (stats.polearmBraceStacks >= 2) 0.75f else 0.50f
                val (baseHit, isCrit) = rollBaseHeroHit(dmgMult * pierceMult, bonusCritPct)
                val raw = applyTargetDamageModifiers(baseHit, second, cryActive, oneShotCondPct)
                if (second.armor >= 6) lastHitArmored = true
                if (isCrit) lastHitCrit = true
                damageEnemy(
                    e = second,
                    rawDamage = raw,
                    isCrit = isCrit,
                    armorPierce = baseArmorPierce,
                    knockX = lx,
                    knockZ = lz,
                    knockback = knockback * 0.6f,
                    stunSec = 0f,
                    applyBleed = forceBleed || stats.bleedOnHit > 0
                )
                hits++
            }
        }
        return hits
    }

    private fun damageEnemy(
        e: EnemySim,
        rawDamage: Int,
        isCrit: Boolean,
        armorPierce: Float,
        knockX: Float,
        knockZ: Float,
        knockback: Float,
        stunSec: Float,
        applyBleed: Boolean,
        stunNormalOnly: Boolean = false
    ) {
        val effArmor = e.armor * (1f - armorPierce)
        val mitigation = 100f / (100f + effArmor * 2.2f)
        val finalDmg = (rawDamage * mitigation).roundToInt().coerceAtLeast(1)
        val hpBefore = e.hp
        e.hp -= finalDmg
        e.hitFlash = 1f
        e.aggroed = true
        totalDamageDealt += finalDmg
        lastHitEnemyId = e.id
        lastHitTimer = 3.5f

        val kbResist = when {
            e.kind.isBoss -> 0.15f
            e.kind.isElite -> 0.40f
            else -> 1.0f
        }
        e.vx += knockX * knockback * kbResist
        e.vz += knockZ * knockback * kbResist

        val interruptThreshold = when {
            e.kind.isElite -> if (stats.heavyImpact) 0.10f else 0.15f
            else -> if (stats.heavyImpact) 0.20f else 0.30f
        }
        val interruptChance = if (stats.heavyImpact) 0.75f else 0.50f
        val heavyHitInterrupt = e.hp > 0f && !e.kind.isBoss && e.state == EnemyAiState.WINDUP &&
            hpBefore > 0f && finalDmg > hpBefore * interruptThreshold && rng.nextFloat() < interruptChance

        val canStun = stunSec > 0f && if (stunNormalOnly) {
            !e.kind.isBoss && !e.kind.isElite
        } else {
            !e.kind.isBoss || stunSec > 1.2f
        }
        if (canStun) {
            val dur = if (e.kind.isBoss) stunSec * 0.4f else stunSec
            e.state = EnemyAiState.STUNNED
            e.stateTimer = maxOf(e.stateTimer, dur)
            e.telegraphActive = false
            spawnText(e.x, 1.55f * e.kind.scale, e.z, "ОГЛУШЁН!", FloatingTextKind.STATUS, 0.95f)
        } else if (heavyHitInterrupt) {
            e.state = EnemyAiState.RECOVER
            e.stateTimer = 0.45f
            e.telegraphActive = false
            spawnSparks(e.x, 1.05f * e.kind.scale, e.z, knockX, knockZ, 7, 5.0f)
            spawnText(e.x, 1.55f * e.kind.scale, e.z, "СБИТ!", FloatingTextKind.STATUS, 0.95f)
        }

        if (applyBleed) {
            val stacks = stats.bleedOnHit.coerceAtLeast(1)
            val bossMult = if (e.kind.isBoss) 0.5f else 1.0f
            val dps = (finalDmg * 0.20f * stacks).coerceAtLeast(3f) * bossMult
            e.bleedDps = if (e.bleedTimer > 0f) maxOf(e.bleedDps, dps) else dps
            e.bleedTimer = 3.0f
        }

        spawnText(
            e.x + (rng.nextFloat() - 0.5f) * 0.35f,
            1.2f * e.kind.scale,
            e.z,
            if (isCrit) "$finalDmg!" else "$finalDmg",
            if (isCrit) FloatingTextKind.CRIT else FloatingTextKind.DAMAGE,
            if (isCrit) 1.32f else 1.0f
        )
        spawnBloodSpray(e.x, 0.82f * e.kind.scale, e.z, knockX, knockZ, if (isCrit) 7 else 4, if (isCrit) 4.2f else 3.0f)
        if (isCrit || e.armor >= 6) {
            spawnSparks(e.x, 0.92f * e.kind.scale, e.z, -knockX, -knockZ, if (isCrit) 6 else 3, 5.2f)
        }
        if (isCrit || rng.nextFloat() < 0.45f) {
            spawnGroundDecal(e.x + knockX * 0.25f, e.z + knockZ * 0.25f, if (isCrit) 0.34f else 0.22f, 0.32f, 0.06f, 0.05f, 0.36f, 10.0f)
        }
    }

    private fun smashPropsInRange(
        range: Float,
        audioQueue: MutableList<AudioEvent>,
        aimYaw: Float = hero.yaw,
        arcDeg: Float = 360f,
        dmg: Float = ((stats.damageMin + stats.damageMax) * 0.5f).coerceAtLeast(1f)
    ): Int {
        var count = 0
        var hitCrate = false
        var hitBarrel = false
        var damagedCrate = false
        val halfArc = (arcDeg * 0.5f) * (PI.toFloat() / 180f)
        for (p in floor.props) {
            if (!p.alive) continue
            val dx = p.x - hero.x
            val dz = p.z - hero.z
            val dist = hypot(dx, dz)
            if (dist <= range + 0.35f) {
                val angleDiff = abs(normalizeAngle(atan2(dx, dz) - aimYaw))
                if (arcDeg < 359f && dist > 0.85f && angleDiff > halfArc) continue
                p.hp -= dmg
                if (p.hp > 0f) {
                    damagedCrate = true
                    spawnSplinters(p.x, 0.38f, p.z, 4)
                    spawnDustPuff(p.x, 0.22f, p.z, 2, 0.18f, 0.8f, 0.52f, 0.44f, 0.34f, 0.26f, 0.24f)
                    continue
                }
                p.hp = 0f
                p.alive = false
                count++
                if (p.kind == PropKind.BARREL) {
                    hitBarrel = true
                    val len = dist.coerceAtLeast(0.01f)
                    spawnSparks(p.x, 0.44f, p.z, -dx / len, -dz / len, 4, 3.8f)
                } else {
                    hitCrate = true
                }
                spawnSplinters(p.x, 0.42f, p.z, 7)
                spawnDustPuff(p.x, 0.25f, p.z, 4, 0.25f, 1.1f, 0.50f, 0.44f, 0.36f, 0.30f, 0.32f)
                val kind = p.lootKind
                if (kind != null) {
                    val (dxDrop, dzDrop) = findDropSpotNear(p.x, p.z, 0f, 0f, 0)
                    when (kind) {
                        LootKind.GEAR -> p.lootItem?.let { item ->
                            lootDrops.add(LootDropSim(nextId++, LootKind.GEAR, dxDrop, dzDrop, item = item))
                        }
                        LootKind.GOLD -> if (p.lootAmount > 0) {
                            lootDrops.add(LootDropSim(nextId++, LootKind.GOLD, dxDrop, dzDrop, amount = p.lootAmount))
                        }
                        LootKind.IRON -> if (p.lootAmount > 0) {
                            lootDrops.add(LootDropSim(nextId++, LootKind.IRON, dxDrop, dzDrop, amount = p.lootAmount))
                        }
                        LootKind.BANDAGE -> if (p.lootAmount > 0) {
                            lootDrops.add(LootDropSim(nextId++, LootKind.BANDAGE, dxDrop, dzDrop, amount = p.lootAmount))
                        }
                    }
                    p.lootKind = null
                    p.lootAmount = 0
                    p.lootItem = null
                }
            }
        }
        if (hitCrate) audioQueue.add(AudioEvent.CRATE_BREAK)
        else if (damagedCrate) audioQueue.add(AudioEvent.HIT_WOOD_ENV)
        if (hitBarrel) audioQueue.add(AudioEvent.BARREL_BREAK)
        return count
    }

    /**
     * Sweeps the active weapon arc against dungeon environment objects (stone walls/pillars,
     * wrought-iron braziers, and the field anvil), emitting material-accurate particles and SFX.
     */
    private fun resolveWeaponEnvCollisions(
        reach: Float,
        yaw: Float,
        arcDeg: Float,
        height: Float,
        fullCircle: Boolean,
        audioQueue: MutableList<AudioEvent>
    ) {
        val halfArc = if (fullCircle) PI.toFloat() else (arcDeg * 0.5f).coerceAtLeast(24f) * (PI.toFloat() / 180f)
        val angSteps = if (fullCircle) 16 else 7
        val radStart = (reach * 0.52f).coerceAtLeast(0.45f)
        val radSteps = 3

        var hitStone = false
        var stoneX = 0f; var stoneZ = 0f; var stoneNx = 0f; var stoneNz = 0f
        var hitWood = false
        var woodX = 0f; var woodZ = 0f; var woodNx = 0f; var woodNz = 0f
        var hitBrazier = false
        var brX = 0f; var brZ = 0f; var brNx = 0f; var brNz = 0f
        val hitDestructibles = mutableListOf<ObstacleSim>()

        for (ai in 0..angSteps) {
            val f = if (angSteps == 0) 0.5f else ai.toFloat() / angSteps
            val ang = yaw - halfArc + halfArc * 2f * f
            val dx = sin(ang)
            val dz = cos(ang)
            for (ri in 0..radSteps) {
                val rf = if (radSteps == 0) 1f else ri.toFloat() / radSteps
                val r = radStart + (reach - radStart) * rf
                val px = hero.x + dx * r
                val pz = hero.z + dz * r

                if (!hitStone) {
                    val cs = floor.cellSizeMeters
                    val tx = kotlin.math.floor(px / cs).toInt()
                    val tz = kotlin.math.floor(pz / cs).toInt()
                    val tile = floor.tileAt(tx, tz)
                    if (tile == TILE_WALL) {
                        hitStone = true
                        stoneX = px - dx * 0.08f
                        stoneZ = pz - dz * 0.08f
                        stoneNx = -dx
                        stoneNz = -dz
                    }
                }
                if (floor.obstacles.isNotEmpty()) {
                    for (oi in floor.obstacles.indices) {
                        val o = floor.obstacles[oi]
                        if (!o.alive) continue
                        if (o.overlapsCircle(px, pz, 0.14f)) {
                            if (o.isDestructible) {
                                if (hitDestructibles.none { it.id == o.id }) {
                                    hitDestructibles.add(o)
                                }
                            } else when (o.kind.material) {
                                ObstacleMaterial.STONE -> if (!hitStone) {
                                    hitStone = true
                                    stoneX = px - dx * 0.08f
                                    stoneZ = pz - dz * 0.08f
                                    stoneNx = -dx
                                    stoneNz = -dz
                                }
                                ObstacleMaterial.WOOD -> if (!hitWood) {
                                    hitWood = true
                                    woodX = px - dx * 0.06f
                                    woodZ = pz - dz * 0.06f
                                    woodNx = -dx
                                    woodNz = -dz
                                }
                                ObstacleMaterial.METAL -> if (!hitBrazier) {
                                    hitBrazier = true
                                    brX = px
                                    brZ = pz
                                    brNx = -dx
                                    brNz = -dz
                                }
                            }
                        }
                    }
                }
                if (!hitBrazier) {
                    for (bi in floor.braziers.indices) {
                        val b = floor.braziers[bi]
                        val hitR = if (b.isFreeStanding) 0.14f else 0.28f
                        if (height >= b.mountY - 0.25f && hypot(px - b.x, pz - b.z) <= hitR) {
                            hitBrazier = true
                            brX = px
                            brZ = pz
                            brNx = -dx
                            brNz = -dz
                            break
                        }
                    }
                }
            }
        }

        if (hitDestructibles.isNotEmpty()) {
            val rolledDmg = rng.nextInt(stats.damageMin, stats.damageMax + 1).toFloat().coerceAtLeast(1f)
            for (o in hitDestructibles) {
                damageObstacle(o, rolledDmg, height, audioQueue, playerAttack = true)
            }
        }
        if (hitBrazier) {
            spawnSparks(brX, 0.68f, brZ, brNx, brNz, 8, 5.2f)
            spawnSmokePuff(brX, 0.78f, brZ, brNx, brNz, 3)
            audioQueue.add(AudioEvent.HIT_METAL_ENV)
            shakeIntensity = maxOf(shakeIntensity, 0.055f)
        }
        if (hitWood) {
            spawnSplinters(woodX, height.coerceIn(0.45f, 1.25f), woodZ, 6)
            spawnDustPuff(woodX, height.coerceIn(0.35f, 1.15f), woodZ, 3, 0.16f, 0.9f, 0.56f, 0.46f, 0.34f, 0.28f, 0.24f)
            audioQueue.add(AudioEvent.HIT_WOOD_ENV)
            shakeIntensity = maxOf(shakeIntensity, 0.045f)
        }
        if (hitStone) {
            spawnSparks(stoneX, height.coerceIn(0.45f, 1.35f), stoneZ, stoneNx, stoneNz, 6, 4.8f)
            spawnStoneChips(stoneX, height.coerceIn(0.45f, 1.35f), stoneZ, stoneNx, stoneNz, 5)
            spawnDustPuff(stoneX, (height - 0.12f).coerceAtLeast(0.25f), stoneZ, 4, 0.22f, 1.3f, 0.54f, 0.52f, 0.48f, 0.32f, 0.26f)
            audioQueue.add(AudioEvent.HIT_STONE)
            shakeIntensity = maxOf(shakeIntensity, 0.055f)
        }
    }

    private fun damageObstacle(
        o: ObstacleSim,
        dmg: Float,
        hitHeight: Float,
        audioQueue: MutableList<AudioEvent>,
        playerAttack: Boolean = true
    ) {
        if (!o.isDestructible || !o.alive) return
        if (o.playerOnlyDamage && !playerAttack) return
        o.hp -= dmg
        o.hitShake = 0.16f
        val effHeight = if ((o.kind == ObstacleKind.WOOD_FENCE || o.kind == ObstacleKind.IRON_FENCE) && o.gridX >= 0) {
            LEVEL1_CONFIG.fenceHeight
        } else {
            o.height
        }
        val y = hitHeight.coerceIn(0.45f, effHeight.coerceAtLeast(0.55f))
        // Deliberately NO floating damage text and NO HP bar for destructible furniture.
        if (o.hp <= 0f) {
            o.hp = 0f
            o.alive = false
            o.breakAnim = 0.01f
            if (o.kind == ObstacleKind.WOOD_FENCE && o.gridX >= 0) {
                refreshFenceNeighbors(o)
            }
            spawnSplinters(o.x, (effHeight * 0.48f).coerceAtLeast(0.45f), o.z, 15)
            spawnDustPuff(o.x, 0.34f, o.z, 7, 0.45f, 1.5f, 0.52f, 0.44f, 0.34f, 0.32f, 0.36f)
            val breakEv = if (o.kind == ObstacleKind.STOREHOUSE_DOOR || o.kind == ObstacleKind.CRYPT_GATE) {
                AudioEvent.GATE_BREAK
            } else {
                AudioEvent.CRATE_BREAK
            }
            audioQueue.add(breakEv)
            shakeIntensity = maxOf(shakeIntensity, 0.085f)
            releaseObstacleContents(o)
        } else {
            spawnSplinters(o.x, y, o.z, 6)
            spawnDustPuff(o.x, (y - 0.12f).coerceAtLeast(0.28f), o.z, 3, 0.22f, 0.9f, 0.56f, 0.46f, 0.34f, 0.26f, 0.24f)
            audioQueue.add(AudioEvent.HIT_WOOD_ENV)
            shakeIntensity = maxOf(shakeIntensity, 0.045f)
        }
    }

    private fun releaseObstacleContents(o: ObstacleSim) {
        val frontX = sin(o.rotY)
        val frontZ = cos(o.rotY)
        var slot = 0
        fun nextSpot(): Pair<Float, Float> {
            val baseDist = maxOf(o.halfW, o.halfD) * 0.72f + 0.42f
            return findDropSpotNear(o.x, o.z, frontX, frontZ, slot++, minDist = baseDist)
        }
        o.storedWeapon?.let { weapon ->
            val (dx, dz) = nextSpot()
            lootDrops.add(LootDropSim(nextId++, LootKind.GEAR, dx, dz, y = 0.42f, vy = 2.8f, item = weapon))
            o.storedWeapon = null
        }
        o.storedGear?.let { gear ->
            val (dx, dz) = nextSpot()
            lootDrops.add(LootDropSim(nextId++, LootKind.GEAR, dx, dz, y = 0.42f, vy = 2.8f, item = gear))
            o.storedGear = null
        }
        if (o.storedGold > 0) {
            val (dx, dz) = nextSpot()
            lootDrops.add(LootDropSim(nextId++, LootKind.GOLD, dx, dz, y = 0.36f, vy = 2.9f, amount = o.storedGold))
            o.storedGold = 0
        }
        if (o.storedIron > 0) {
            val (dx, dz) = nextSpot()
            lootDrops.add(LootDropSim(nextId++, LootKind.IRON, dx, dz, y = 0.36f, vy = 2.6f, amount = o.storedIron))
            o.storedIron = 0
        }
        if (o.storedBandages > 0) {
            val (dx, dz) = nextSpot()
            lootDrops.add(LootDropSim(nextId++, LootKind.BANDAGE, dx, dz, y = 0.36f, vy = 2.6f, amount = o.storedBandages))
            o.storedBandages = 0
        }
    }

    private fun findDropSpotNear(
        ox: Float,
        oz: Float,
        frontX: Float,
        frontZ: Float,
        slotIndex: Int,
        minDist: Float = 0.0f
    ): Pair<Float, Float> {
        val probeR = 0.20f
        if (minDist <= 0.01f && canStand(ox, oz, probeR)) return ox to oz

        val sideOffset = when (slotIndex % 5) {
            0 -> 0f
            1 -> 0.36f
            2 -> -0.36f
            3 -> 0.68f
            else -> -0.68f
        }
        val toHeroX = hero.x - ox
        val toHeroZ = hero.z - oz
        val toHeroLen = hypot(toHeroX, toHeroZ).coerceAtLeast(0.001f)
        val hx = toHeroX / toHeroLen
        val hz = toHeroZ / toHeroLen

        val frontLen = hypot(frontX, frontZ)
        if (frontLen > 0.1f) {
            val fx = frontX / frontLen
            val fz = frontZ / frontLen
            val px = -fz
            val pz = fx
            val distances = floatArrayOf(minDist, minDist + 0.28f, minDist + 0.56f, minDist + 0.85f)
            for (d in distances) {
                val cx = ox + fx * d + px * sideOffset
                val cz = oz + fz * d + pz * sideOffset
                if (canStand(cx, cz, probeR)) return cx to cz
            }
        }
        val heroDists = floatArrayOf(minDist.coerceAtLeast(0.45f), minDist + 0.30f, minDist + 0.60f, minDist + 0.90f)
        val hpx = -hz
        val hpz = hx
        for (d in heroDists) {
            val cx = ox + hx * d + hpx * sideOffset * 0.6f
            val cz = oz + hz * d + hpz * sideOffset * 0.6f
            if (canStand(cx, cz, probeR)) return cx to cz
        }
        val ringDists = floatArrayOf(minDist.coerceAtLeast(0.55f), minDist + 0.35f, minDist + 0.70f, minDist + 1.05f)
        for (d in ringDists) {
            for (k in 0 until 12) {
                val ang = ((k + slotIndex * 2) % 12) * (PI.toFloat() / 6f)
                val cx = ox + sin(ang) * d
                val cz = oz + cos(ang) * d
                if (canStand(cx, cz, probeR)) return cx to cz
            }
        }
        return hero.x to hero.z
    }

    private fun updateObstacles(dt: Float) {
        val obs = floor.obstacles
        for (i in obs.indices) {
            val o = obs[i]
            if (o.hitShake > 0f) o.hitShake = (o.hitShake - dt).coerceAtLeast(0f)
            if (!o.alive && o.breakAnim > 0f && o.breakAnim < 1f) {
                o.breakAnim = (o.breakAnim + dt * 2.8f).coerceAtMost(1f)
            }
        }
    }

    private fun onEnemyKilled(e: EnemySim, audioQueue: MutableList<AudioEvent>) {
        kills++
        audioQueue.add(AudioEvent.ENEMY_DIE)
        spawnBloodSpray(e.x, 0.72f * e.kind.scale, e.z, 0f, 0f, if (e.kind.isBoss) 14 else 7, 3.6f)
        spawnDustPuff(e.x, 0.20f, e.z, if (e.kind.isBoss) 10 else 4, 0.35f, 1.3f, 0.46f, 0.42f, 0.38f, 0.28f, 0.36f)
        spawnGroundDecal(e.x, e.z, if (e.kind.isBoss) 0.75f else 0.42f, 0.26f, 0.05f, 0.05f, 0.42f, 14.0f)

        if (stats.healOnKillPct > 0f) {
            val eliteMult = if (e.kind.isElite) 3f else 1f
            val heal = (stats.maxHp * stats.healOnKillPct * eliteMult).roundToInt().coerceAtLeast(1)
            hero.hp = (hero.hp + heal).coerceAtMost(stats.maxHp.toFloat())
            spawnText(hero.x, 1.4f, hero.z, "+$heal", FloatingTextKind.HEAL, 0.88f)
        }

        // XP (+8% per floor)
        xp += (e.kind.xpReward * (1f + (floor.floorNumber - 1) * 0.08f) * tuning.xpFactor).roundToInt().coerceAtLeast(1)
        while (xp >= xpToNext) {
            xp -= xpToNext
            level++
            xpToNext = (xpToNext * 1.2f + 20f).roundToInt()
            pendingLevelQueue.addLast(level)
            audioQueue.add(AudioEvent.LEVEL_UP)
        }

        // Gold & Iron (balance v2 section 2.5 + FIELD_CRAFT bonus)
        val goldBase = when {
            e.kind.isBoss -> 70 + floor.floorNumber * 22
            e.kind.isElite -> 25 + floor.floorNumber * 8
            else -> 5 + floor.floorNumber * 3
        }
        val goldMult = stats.lootMult + stats.fieldCraftStacks * 0.20f
        val gold = (goldBase * (0.85f + rng.nextFloat() * 0.30f) * goldMult * tuning.goldFactor).roundToInt().coerceAtLeast(0)
        if (gold > 0) lootDrops.add(LootDropSim(nextId++, LootKind.GOLD, e.x, e.z, amount = gold))

        if (e.kind.isBoss || e.kind.isElite || rng.nextFloat() < (0.25f * tuning.itemDropChanceFactor).coerceAtMost(1f)) {
            val ironBase = when {
                e.kind.isBoss -> 12 + floor.floorNumber * 2
                e.kind.isElite -> 4 + floor.floorNumber / 2
                else -> 1 + (floor.floorNumber / 4)
            }
            val craftBonus = if (e.kind.isBoss || e.kind.isElite) stats.fieldCraftStacks else 0
            val ironAmt = (ironBase * stats.lootMult * tuning.ironFactor).roundToInt().coerceAtLeast(0) + craftBonus
            if (ironAmt > 0) {
                lootDrops.add(LootDropSim(nextId++, LootKind.IRON, e.x + 0.25f, e.z - 0.15f, amount = ironAmt))
            }
        }

        val bandageChance = (if (e.kind.isBoss) 1.0f else if (e.kind.isElite) 0.40f else 0.06f) * tuning.itemDropChanceFactor
        if (rng.nextFloat() < bandageChance.coerceAtMost(1f)) {
            lootDrops.add(LootDropSim(nextId++, LootKind.BANDAGE, e.x - 0.25f, e.z + 0.2f, amount = 1))
        }

        val baseGearChance = when {
            e.kind.isBoss -> 1.0f
            e.kind.isElite -> 0.60f
            else -> 0.08f
        }
        if (rng.nextFloat() < (baseGearChance * tuning.itemDropChanceFactor).coerceAtMost(1f)) {
            val minR = when {
                e.kind.isBoss -> if (rng.nextFloat() < 0.15f) ItemRarity.RELIC else ItemRarity.MASTERWORK
                e.kind.isElite -> ItemRarity.FORGED
                else -> ItemRarity.WORN
            }
            val item = LootAndPerks.generateLoot(floor.floorNumber, stats.qualityBonus, rng, minRarity = minR, tuning = tuning)
            lootDrops.add(LootDropSim(nextId++, LootKind.GEAR, e.x + 0.18f, e.z + 0.22f, item = item))
        }

        if (e.kind.isBoss) {
            toastMessage = "Страж повержен! Спуск вниз открыт."
            toastTimer = 3.5f
            shakeIntensity = 0.28f
        }
    }

    private fun updateEnemies(dt: Float, audioQueue: MutableList<AudioEvent>): String? {
        var lastKiller: String? = null
        val summons = summonsBuffer
        summons.clear()

        val tick = enemySimTick++
        lastStepAiUpdates = 0
        lastStepPathCalcs = 0
        val useStagger = perfStaggeredAi
        val useAllocFree = perfAllocFreeAstar
        val aiInterval = Level1Config.AI_UPDATE_INTERVAL_STEPS

        val enemyCount = floor.enemies.size
        var pathReqCount = 0
        if (pathReqEnemyIdx.size < enemyCount) {
            pathReqEnemyIdx = IntArray(enemyCount + 16)
            pathReqDistSq = FloatArray(enemyCount + 16)
        }

        // First pass: timers, staggered AI decisions, pathfinding requests (budgeted below)
        for (i in 0 until enemyCount) {
            val e = floor.enemies[i]
            e.hitFlash = (e.hitFlash - dt * 5.5f).coerceAtLeast(0f)
            e.swingAnim = (e.swingAnim - dt * 4.5f).coerceAtLeast(0f)
            e.attackCooldown = (e.attackCooldown - dt).coerceAtLeast(0f)

            // Bleed DoT
            if (e.bleedTimer > 0f) {
                e.bleedTimer -= dt
                e.bleedTickTimer += dt
                if (e.bleedTickTimer >= 0.6f) {
                    e.bleedTickTimer -= 0.6f
                    val dmg = (e.bleedDps * 0.6f).roundToInt().coerceAtLeast(1)
                    e.hp -= dmg
                    totalDamageDealt += dmg
                    spawnText(e.x, 1.35f * e.kind.scale, e.z, "-$dmg", FloatingTextKind.BLEED, 0.82f)
                }
            }

            // Boss phase summon at 50% HP
            if (e.kind == EnemyKind.BOSS_WARDEN && !e.bossSummoned && e.hp <= e.maxHp * 0.5f) {
                e.bossSummoned = true
                toastMessage = "Корвус зовёт стражников!"
                toastTimer = 2.4f
                summons.add(DungeonGenerator.spawnEnemy(nextId++, EnemyKind.LOOTER, e.x + 2.0f, e.z + 1.0f, floor.floorNumber, rng, tuning).also { it.aggroed = true })
                summons.add(DungeonGenerator.spawnEnemy(nextId++, EnemyKind.LOOTER, e.x - 2.0f, e.z + 1.0f, floor.floorNumber, rng, tuning).also { it.aggroed = true })
            }

            val dx = hero.x - e.x
            val dz = hero.z - e.z
            val distSq = dx * dx + dz * dz
            val dist = kotlin.math.sqrt(distSq).coerceAtLeast(0.001f)
            val baseAggro = if (floor.level1 != null) {
                e.aggroRadius
            } else if (e.kind.isBoss) 11.5f else 8.6f
            val aggroRange = (baseAggro * tuning.enemyAggroFactor)
                .coerceAtMost(LEVEL1_CONFIG.enemyMaxAggroRadiusCells * floor.cellSizeMeters)

            val runAiThisStep = !useStagger || !e.aiHasDecision || ((tick + i) % aiInterval == 0)

            when (e.state) {
                EnemyAiState.STUNNED -> {
                    e.telegraphActive = false
                    e.stateTimer -= dt
                    e.vx *= (1f - 9f * dt).coerceAtLeast(0f)
                    e.vz *= (1f - 9f * dt).coerceAtLeast(0f)
                    if (e.stateTimer <= 0f) e.state = EnemyAiState.CHASE
                }
                EnemyAiState.IDLE -> {
                    e.vx *= (1f - 8f * dt).coerceAtLeast(0f)
                    e.vz *= (1f - 8f * dt).coerceAtLeast(0f)
                    if (runAiThisStep) {
                        lastStepAiUpdates++
                        e.aiHasDecision = true
                        if (e.aggroed || dist <= aggroRange) {
                            val newlyAggroed = !e.aggroed
                            e.aggroed = true
                            e.state = EnemyAiState.CHASE
                            if (newlyAggroed && e.kind == EnemyKind.HOUND) {
                                audioQueue.add(AudioEvent.HOUND_BARK)
                                if (e.packId > 0) {
                                    for (pi in floor.enemies.indices) {
                                        val mate = floor.enemies[pi]
                                        if (mate.packId == e.packId && !mate.aggroed) {
                                            mate.aggroed = true
                                            if (mate.state == EnemyAiState.IDLE) {
                                                mate.state = EnemyAiState.CHASE
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                EnemyAiState.CHASE -> {
                    e.telegraphActive = false
                    val desiredRange = e.kind.attackRange
                    val dirX = dx / dist
                    val dirZ = dz / dist
                    e.pathTimer -= dt
                    if (runAiThisStep) {
                        lastStepAiUpdates++
                        e.aiHasDecision = true
                        val clearLine = dist <= 1.15f || hasLineClear(e.x, e.z, hero.x, hero.z, e.kind.radius)
                        e.aiHasClearLine = clearLine
                        if (!clearLine && useAllocFree) {
                            val step = if (floor.level1 != null) floor.cellSizeMeters / LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else floor.cellSizeMeters
                            val stx = kotlin.math.floor(e.x / step).toInt()
                            val stz = kotlin.math.floor(e.z / step).toInt()
                            val gtx = kotlin.math.floor(hero.x / step).toInt()
                            val gtz = kotlin.math.floor(hero.z / step).toInt()
                            val startGoalChanged = e.pathStartTx != stx || e.pathStartTz != stz || e.pathGoalTx != gtx || e.pathGoalTz != gtz
                            val exhausted = e.pathLength == 0 || e.pathIndex >= e.pathLength
                            if (startGoalChanged && (e.pathTimer <= 0f || e.pathGoalTx != gtx || e.pathGoalTz != gtz || e.pathStepMeters != step || exhausted)) {
                                e.pathNeedsRecompute = true
                            } else if (exhausted && e.pathTimer <= 0f) {
                                e.pathNeedsRecompute = true
                            }
                            if (e.pathNeedsRecompute) {
                                pathReqEnemyIdx[pathReqCount] = i
                                pathReqDistSq[pathReqCount] = distSq
                                pathReqCount++
                            }
                        } else if (!clearLine && !useAllocFree) {
                            computeEnemySteeringDir(e, hero.x, hero.z, dirX, dirZ, dist, dt, allowPathCalc = true, useAllocFree = false)
                        } else {
                            e.pathNeedsRecompute = false
                            e.pathLength = 0
                            e.pathTiles = emptyList()
                            e.pathIndex = 0
                            e.pathTimer = 0f
                        }
                    }

                    // Follow cached path / clear line & local whisker avoidance every step
                    if (e.aiHasClearLine || !useAllocFree) {
                        if (e.aiHasClearLine) {
                            e.aiSteerX = dirX
                            e.aiSteerZ = dirZ
                        }
                    }
                    // Queue any still-pending path computation if not already queued
                    if (!useAllocFree && !e.aiHasClearLine && runAiThisStep) {
                        // already updated above
                    }
                }
                EnemyAiState.WINDUP -> {
                    e.vx *= (1f - 10f * dt).coerceAtLeast(0f)
                    e.vz *= (1f - 10f * dt).coerceAtLeast(0f)
                    val total = (e.kind.windupSec * tuning.enemyWindupFactor).coerceAtLeast(0.08f)
                    e.stateTimer -= dt
                    e.telegraphProgress = (1f - e.stateTimer / total).coerceIn(0f, 1f)
                    if (e.stateTimer <= 0f) {
                        e.telegraphActive = false
                        e.swingAnim = 1f
                        val hit = executeEnemyAttack(e, audioQueue)
                        if (hit) lastKiller = e.displayName
                        if (e.state == EnemyAiState.WINDUP) {
                            e.state = EnemyAiState.RECOVER
                            e.stateTimer = 0.32f
                        }
                        e.attackCooldown = e.kind.cooldownSec * tuning.enemyCooldownFactor * (0.85f + rng.nextFloat() * 0.3f)
                    }
                }
                EnemyAiState.RECOVER -> {
                    e.telegraphActive = false
                    e.vx *= (1f - 8f * dt).coerceAtLeast(0f)
                    e.vz *= (1f - 8f * dt).coerceAtLeast(0f)
                    e.stateTimer -= dt
                    if (e.stateTimer <= 0f) e.state = EnemyAiState.CHASE
                }
            }
        }

        // Budgeted pathfinding pass: sort requests by distance to hero (insertion sort, zero alloc)
        if (useAllocFree && pathReqCount > 0) {
            for (a in 1 until pathReqCount) {
                val keyIdx = pathReqEnemyIdx[a]
                val keyDist = pathReqDistSq[a]
                var b = a - 1
                while (b >= 0 && pathReqDistSq[b] > keyDist) {
                    pathReqEnemyIdx[b + 1] = pathReqEnemyIdx[b]
                    pathReqDistSq[b + 1] = pathReqDistSq[b]
                    b--
                }
                pathReqEnemyIdx[b + 1] = keyIdx
                pathReqDistSq[b + 1] = keyDist
            }
            val budget = minOf(pathReqCount, Level1Config.MAX_PATH_CALCS_PER_STEP)
            val useFine = floor.level1 != null
            val step = if (useFine) floor.cellSizeMeters / LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else floor.cellSizeMeters
            for (k in 0 until budget) {
                val e = floor.enemies[pathReqEnemyIdx[k]]
                computeEnemyPathInto(e, e.x, e.z, hero.x, hero.z, e.kind.radius, step)
                e.pathNeedsRecompute = false
                e.pathTimer = 0.35f
                lastStepPathCalcs++
            }
        }

        // Second pass: movement, physics, separation, collision (ALWAYS every sim step)
        for (i in 0 until enemyCount) {
            val e = floor.enemies[i]
            if (e.state == EnemyAiState.CHASE) {
                val dx = hero.x - e.x
                val dz = hero.z - e.z
                val dist = hypot(dx, dz).coerceAtLeast(0.001f)
                val dirX = dx / dist
                val dirZ = dz / dist
                val desiredRange = e.kind.attackRange

                val moveX: Float
                val moveZ: Float
                if (useAllocFree) {
                    computeEnemySteeringInto(e, dirX, dirZ)
                    moveX = e.aiSteerX
                    moveZ = e.aiSteerZ
                } else {
                    moveX = e.aiSteerX
                    moveZ = e.aiSteerZ
                }
                e.yaw = lerpAngle(
                    e.yaw,
                    if (dist <= desiredRange * 1.15f) atan2(dirX, dirZ) else atan2(moveX, moveZ),
                    (9f * dt).coerceAtMost(1f)
                )

                if (dist <= desiredRange && e.attackCooldown <= 0f) {
                    beginEnemyWindup(e, dirX, dirZ)
                } else if (e.kind.isRanged && dist < 3.4f) {
                    val spd = e.kind.moveSpeed * tuning.enemySpeedFactor
                    val tx = -dirX * spd * 0.7f
                    val tz = -dirZ * spd * 0.7f
                    e.vx += (tx - e.vx) * (8f * dt).coerceAtMost(1f)
                    e.vz += (tz - e.vz) * (8f * dt).coerceAtMost(1f)
                } else if (dist > desiredRange * 0.82f) {
                    val spd = e.kind.moveSpeed * tuning.enemySpeedFactor
                    val tx = moveX * spd
                    val tz = moveZ * spd
                    e.vx += (tx - e.vx) * (8f * dt).coerceAtMost(1f)
                    e.vz += (tz - e.vz) * (8f * dt).coerceAtMost(1f)
                } else {
                    e.vx *= (1f - 8f * dt).coerceAtLeast(0f)
                    e.vz *= (1f - 8f * dt).coerceAtLeast(0f)
                }
            }

            // Soft separation from other enemies
            for (j in 0 until enemyCount) {
                if (i == j) continue
                val other = floor.enemies[j]
                val sx = e.x - other.x
                val sz = e.z - other.z
                val sd = hypot(sx, sz)
                val minD = e.kind.radius + other.kind.radius + 0.08f
                if (sd in 0.001f..minD) {
                    val push = (minD - sd) * 5.5f * dt
                    e.vx += (sx / sd) * push * 6f
                    e.vz += (sz / sd) * push * 6f
                }
            }

            moveEnemyWithCollision(e, e.vx * dt, e.vz * dt)
            val spd = hypot(e.vx, e.vz)
            if (spd > 0.3f) e.walkCycle += dt * spd * 2.4f
        }

        if (summons.isNotEmpty()) floor.enemies.addAll(summons)
        return lastKiller
    }

    private fun beginEnemyWindup(e: EnemySim, dirX: Float, dirZ: Float) {
        e.state = EnemyAiState.WINDUP
        val baseWindup = (e.kind.windupSec * tuning.enemyWindupFactor).coerceAtLeast(0.08f)
        e.stateTimer = baseWindup
        e.aimDirX = dirX
        e.aimDirZ = dirZ
        e.yaw = atan2(dirX, dirZ)
        e.telegraphActive = true
        e.telegraphProgress = 0f
        e.telegraphIsCircle = false
        e.telegraphIsLine = false
        e.telegraphIsCone = false
        e.telegraphIsOverhead = false

        when {
            e.kind.isBoss -> {
                e.bossPattern = when (rng.nextInt(3)) {
                    0 -> BossAttackPattern.SLAM
                    1 -> BossAttackPattern.LUNGE
                    else -> BossAttackPattern.SWEEP
                }
                when (e.bossPattern) {
                    BossAttackPattern.SLAM -> {
                        // Unique circular heavy slam AoE
                        e.attackShape = EnemyAttackShape.CIRCLE
                        e.telegraphIsCircle = true
                        e.telegraphRadius = 3.1f
                        e.stateTimer = baseWindup * 1.15f
                    }
                    BossAttackPattern.LUNGE -> {
                        e.attackShape = EnemyAttackShape.LINE
                        e.telegraphIsLine = true
                        e.telegraphLength = 4.5f
                        e.telegraphRadius = 0.95f
                    }
                    BossAttackPattern.SWEEP -> {
                        // Frontal wide cone cleave (not full 360 circle)
                        e.attackShape = EnemyAttackShape.CONE
                        e.telegraphIsCone = true
                        e.telegraphRadius = e.kind.attackRange + 0.55f
                        e.telegraphArcDeg = 135f
                    }
                }
            }
            e.kind.isRanged -> {
                e.attackShape = EnemyAttackShape.LINE
                e.telegraphIsLine = true
                e.telegraphLength = 7.2f
                e.telegraphRadius = 0.22f
            }
            e.kind == EnemyKind.SPEARMAN -> {
                e.attackShape = EnemyAttackShape.LINE
                e.telegraphIsLine = true
                e.telegraphLength = e.kind.attackRange + 0.45f
                e.telegraphRadius = 0.52f
            }
            e.kind == EnemyKind.HOUND -> {
                e.attackShape = EnemyAttackShape.LINE
                e.telegraphIsLine = true
                e.telegraphLength = e.kind.attackRange + 0.45f
                e.telegraphRadius = 0.42f
            }
            e.kind == EnemyKind.GRAVEDIGGER -> {
                if (rng.nextFloat() < 0.48f) {
                    e.attackShape = EnemyAttackShape.LINE
                    e.telegraphIsLine = true
                    e.telegraphIsOverhead = true
                    e.telegraphLength = e.kind.attackRange + 0.40f
                    e.telegraphRadius = 0.50f
                } else {
                    e.attackShape = EnemyAttackShape.CONE
                    e.telegraphIsCone = true
                    e.telegraphRadius = e.kind.attackRange + 0.30f
                    e.telegraphArcDeg = 110f
                }
            }
            e.kind.isElite -> {
                val roll = rng.nextFloat()
                when {
                    roll < 0.25f -> {
                        // Unique heavy circular slam for elites (Executioner & Armored Guard)
                        e.attackShape = EnemyAttackShape.CIRCLE
                        e.telegraphIsCircle = true
                        e.telegraphRadius = e.kind.attackRange + 0.55f
                        e.stateTimer = baseWindup * 1.18f
                    }
                    roll < 0.65f -> {
                        // Heavy overhead chop (narrow forward strip)
                        e.attackShape = EnemyAttackShape.LINE
                        e.telegraphIsLine = true
                        e.telegraphIsOverhead = true
                        e.telegraphLength = e.kind.attackRange + 0.60f
                        e.telegraphRadius = 0.62f
                    }
                    else -> {
                        // Wide frontal cleave (cone)
                        e.attackShape = EnemyAttackShape.CONE
                        e.telegraphIsCone = true
                        e.telegraphRadius = e.kind.attackRange + 0.45f
                        e.telegraphArcDeg = 140f
                    }
                }
            }
            else -> {
                // Normal melee mobs (LOOTER, ZEALOT): alternate overhead chop (line) and frontal sweep (cone)
                val overheadChance = if (e.kind == EnemyKind.ZEALOT) 0.45f else 0.50f
                if (rng.nextFloat() < overheadChance) {
                    e.attackShape = EnemyAttackShape.LINE
                    e.telegraphIsLine = true
                    e.telegraphIsOverhead = true
                    e.telegraphLength = e.kind.attackRange + (if (e.kind == EnemyKind.ZEALOT) 0.40f else 0.35f)
                    e.telegraphRadius = if (e.kind == EnemyKind.ZEALOT) 0.50f else 0.48f
                } else {
                    e.attackShape = EnemyAttackShape.CONE
                    e.telegraphIsCone = true
                    e.telegraphRadius = e.kind.attackRange + (if (e.kind == EnemyKind.ZEALOT) 0.30f else 0.25f)
                    e.telegraphArcDeg = if (e.kind == EnemyKind.ZEALOT) 115f else 105f
                }
            }
        }
    }

    private fun executeEnemyAttack(e: EnemySim, audioQueue: MutableList<AudioEvent>): Boolean {
        if (e.kind.isRanged) {
            projectiles.add(
                ProjectileSim(
                    id = nextId++,
                    fromHero = false,
                    x = e.x + e.aimDirX * 0.45f,
                    z = e.z + e.aimDirZ * 0.45f,
                    vx = e.aimDirX * 9.8f,
                    vz = e.aimDirZ * 9.8f,
                    damage = e.damage,
                    life = 1.6f
                )
            )
            audioQueue.add(AudioEvent.CROSSBOW)
            return false
        }

        val aimYaw = atan2(e.aimDirX, e.aimDirZ)
        val hitByShape = when (e.attackShape) {
            EnemyAttackShape.CIRCLE -> hypot(hero.x - e.x, hero.z - e.z) <= e.telegraphRadius + 0.10f
            EnemyAttackShape.LINE -> pointNearSegment(
                hero.x, hero.z,
                e.x, e.z,
                e.x + e.aimDirX * e.telegraphLength,
                e.z + e.aimDirZ * e.telegraphLength
            ) <= e.telegraphRadius + 0.12f
            EnemyAttackShape.CONE -> {
                val dist = hypot(hero.x - e.x, hero.z - e.z)
                if (dist > e.telegraphRadius + 0.10f) {
                    false
                } else {
                    val toHero = atan2(hero.x - e.x, hero.z - e.z)
                    val delta = abs(normalizeAngle(toHero - aimYaw))
                    delta <= (e.telegraphArcDeg * 0.5f + 5f) * (PI.toFloat() / 180f)
                }
            }
        }

        if (e.kind.isBoss) {
            when (e.bossPattern) {
                BossAttackPattern.SLAM -> {
                    shakeIntensity = maxOf(shakeIntensity, 0.28f)
                    slashEffects.add(
                        SlashEffectSim(
                            e.x, e.z, 0f, e.telegraphRadius - 0.1f, true,
                            0.62f, 0.52f, 0.42f,
                            0.30f, 0.30f, height = 0.12f, alpha = 0.38f, additive = false
                        )
                    )
                    spawnDustPuff(e.x, 0.16f, e.z, 12, 0.85f, 2.8f, 0.52f, 0.46f, 0.38f, 0.36f, 0.42f)
                    spawnGroundDecal(e.x, e.z, 0.92f, 0.10f, 0.09f, 0.08f, 0.28f, 7.0f)
                    audioQueue.add(AudioEvent.BOSS_SLAM)
                    return if (hitByShape) damageHero((e.damage * 1.25f).roundToInt(), e.x, e.z, audioQueue, e) else false
                }
                BossAttackPattern.LUNGE -> {
                    e.vx += e.aimDirX * 11.5f
                    e.vz += e.aimDirZ * 11.5f
                    audioQueue.add(AudioEvent.SHIELD_BASH)
                    spawnDustPuff(e.x, 0.16f, e.z, 6, 0.30f, 1.8f, 0.52f, 0.46f, 0.40f, 0.30f, 0.30f)
                    slashEffects.add(
                        SlashEffectSim(
                            e.x, e.z, aimYaw, e.telegraphLength * 0.85f, false,
                            0.80f, 0.42f, 0.32f,
                            0.18f, 0.18f, height = 0.90f, alpha = 0.36f, additive = false, isThrust = true
                        )
                    )
                    return if (hitByShape) damageHero(e.damage, e.x, e.z, audioQueue, e) else false
                }
                BossAttackPattern.SWEEP -> {
                    slashEffects.add(
                        SlashEffectSim(
                            e.x, e.z, aimYaw, e.telegraphRadius - 0.15f, false,
                            0.78f, 0.34f, 0.26f,
                            0.22f, 0.22f, height = 1.02f, tiltDeg = 8f, alpha = 0.44f, additive = false
                        )
                    )
                    audioQueue.add(AudioEvent.SLASH)
                    return if (hitByShape) damageHero(e.damage, e.x, e.z, audioQueue, e) else false
                }
            }
        }

        // Hound forward lunge hop
        if (e.kind == EnemyKind.HOUND) {
            e.vx += e.aimDirX * 7.2f
            e.vz += e.aimDirZ * 7.2f
            slashEffects.add(
                SlashEffectSim(
                    e.x, e.z, aimYaw, e.telegraphLength * 0.85f, false,
                    0.82f, 0.72f, 0.64f,
                    0.14f, 0.14f, height = 0.50f, alpha = 0.32f, additive = false, isThrust = true
                )
            )
            audioQueue.add(AudioEvent.HOUND_LEAP)
            return if (hitByShape) damageHero(e.damage, e.x, e.z, audioQueue, e) else false
        }

        // Gravedigger heavy iron shovel strike
        if (e.kind == EnemyKind.GRAVEDIGGER) {
            slashEffects.add(
                SlashEffectSim(
                    e.x, e.z, aimYaw,
                    if (e.attackShape == EnemyAttackShape.LINE) e.telegraphLength * 0.88f else e.telegraphRadius - 0.12f,
                    false,
                    0.76f, 0.68f, 0.58f,
                    0.18f, 0.18f,
                    height = if (e.attackShape == EnemyAttackShape.LINE) 0.96f else 0.86f,
                    tiltDeg = if (e.attackShape == EnemyAttackShape.LINE) 78f else -10f,
                    reverse = (e.attackShape == EnemyAttackShape.LINE),
                    alpha = 0.36f,
                    additive = false
                )
            )
            audioQueue.add(AudioEvent.SHOVEL_HIT)
            return if (hitByShape) damageHero(e.damage, e.x, e.z, audioQueue, e) else false
        }

        // Spearman thrust
        if (e.kind == EnemyKind.SPEARMAN) {
            slashEffects.add(
                SlashEffectSim(
                    e.x, e.z, aimYaw, e.telegraphLength * 0.92f, false,
                    0.84f, 0.82f, 0.78f,
                    0.16f, 0.16f, height = 0.92f, alpha = 0.38f, additive = false, isThrust = true
                )
            )
            audioQueue.add(AudioEvent.SWING_THRUST)
            return if (hitByShape) damageHero(e.damage, e.x, e.z, audioQueue, e) else false
        }

        // Elite Executioner & standard melee mobs
        val dmgMult: Float
        when (e.attackShape) {
            EnemyAttackShape.CIRCLE -> {
                dmgMult = 1.25f
                shakeIntensity = maxOf(shakeIntensity, 0.18f)
                slashEffects.add(
                    SlashEffectSim(
                        e.x, e.z, aimYaw, e.telegraphRadius, true,
                        0.70f, 0.48f, 0.38f,
                        0.24f, 0.24f, height = 0.18f, alpha = 0.36f, additive = false
                    )
                )
                spawnDustPuff(e.x, 0.16f, e.z, 7, 0.55f, 2.0f, 0.52f, 0.46f, 0.40f, 0.30f, 0.34f)
                audioQueue.add(AudioEvent.BOSS_SLAM)
            }
            EnemyAttackShape.LINE -> {
                dmgMult = if (e.kind.isElite) 1.15f else 1.0f
                slashEffects.add(
                    SlashEffectSim(
                        e.x, e.z, aimYaw, e.telegraphLength * 0.88f, false,
                        0.80f, 0.74f, 0.68f,
                        0.18f, 0.18f, height = 0.98f * e.kind.scale, tiltDeg = 82f, reverse = true, alpha = 0.40f, additive = false
                    )
                )
                spawnDustPuff(e.x + e.aimDirX * (e.telegraphLength * 0.7f), 0.12f, e.z + e.aimDirZ * (e.telegraphLength * 0.7f), 4, 0.20f, 1.3f, 0.52f, 0.48f, 0.42f, 0.28f, 0.26f)
                audioQueue.add(if (e.kind.isElite) AudioEvent.SWING_AXE else AudioEvent.SWING_SWORD)
            }
            EnemyAttackShape.CONE -> {
                dmgMult = 1.0f
                slashEffects.add(
                    SlashEffectSim(
                        e.x, e.z, aimYaw, e.telegraphRadius - 0.12f, false,
                        0.78f, 0.72f, 0.68f,
                        0.16f, 0.16f, height = 0.88f * e.kind.scale, tiltDeg = -10f, alpha = 0.36f, additive = false
                    )
                )
                audioQueue.add(AudioEvent.SLASH)
            }
        }
        return if (hitByShape) damageHero((e.damage * dmgMult).roundToInt(), e.x, e.z, audioQueue, e) else false
    }

    private fun damageHero(
        raw: Int,
        srcX: Float,
        srcZ: Float,
        audioQueue: MutableList<AudioEvent>,
        attacker: EnemySim? = null
    ): Boolean {
        if (tuning.godMode || runEnded) return false
        if (hero.invulnTimer > 0f) {
            if (hero.dashInvulnTimer > 0f && stats.measuredStep && hero.evasiveCooldown <= 0f) {
                hero.evasiveBuffTimer = 2.0f
                hero.evasiveCooldown = 3.0f
                spawnText(hero.x, 1.6f, hero.z, "КОНТРАТАКА!", FloatingTextKind.STATUS, 0.95f)
            }
            return false
        }
        // Armor formula kept at 100/(100 + 2.5*armor) per rejected decision 5.1; TEMPERED_PLATE -10% removed per 2.1/3.2
        val mitigation = (100f / (100f + stats.armor * 2.5f)) * stats.damageTakenMult
        val baseDmg = raw * tuning.enemyDamageFactor * mitigation
        val dx = hero.x - srcX
        val dz = hero.z - srcZ
        val d = hypot(dx, dz).coerceAtLeast(0.01f)

        val isPerfectParry = hero.isBlocking && hero.parryWindowTimer > 0f
        val isRegularBlock = hero.isBlocking && !isPerfectParry

        val dmg: Int = when {
            isPerfectParry -> (baseDmg * 0.20f).roundToInt().coerceAtLeast(0)
            isRegularBlock -> (baseDmg * 0.70f).roundToInt().coerceAtLeast(1)
            else -> baseDmg.roundToInt().coerceAtLeast(1)
        }

        hero.hp -= dmg
        hero.invulnTimer = tuning.hitInvulnSec
        hero.hitFlash = if (isPerfectParry) 0.2f else 1f
        damageFlashAlpha = when {
            isPerfectParry -> 0.12f
            isRegularBlock -> 0.24f
            else -> 0.48f
        }
        shakeIntensity = maxOf(
            shakeIntensity,
            when {
                isPerfectParry -> 0.14f
                isRegularBlock -> 0.10f
                else -> 0.18f
            }
        )
        wearEquippedDefense(
            when {
                isPerfectParry -> 1
                dmg >= stats.maxHp * 0.22f -> 2
                else -> 1
            }
        )

        val kbScale = when {
            isPerfectParry -> 0.20f
            isRegularBlock -> 0.45f
            else -> 1.0f
        }
        hero.vx += (dx / d) * 4.0f * kbScale
        hero.vz += (dz / d) * 4.0f * kbScale

        if (isPerfectParry) {
            if (hero.parryRefundReady) {
                hero.stamina = (hero.stamina + PARRY_STAMINA_COST).coerceAtMost(stats.maxStamina)
                hero.parryRefundReady = false
            }
            hero.parryFlashTimer = 0.28f
            spawnText(hero.x, 1.72f, hero.z, "ПАРИРОВАНИЕ!", FloatingTextKind.STATUS, 1.15f)
            if (dmg > 0) spawnText(hero.x, 1.44f, hero.z, "-$dmg", FloatingTextKind.PLAYER_HIT, 0.92f)
            spawnSparks(hero.x - (dx / d) * 0.22f, 1.05f, hero.z - (dz / d) * 0.22f, -dx / d, -dz / d, 12, 6.2f)
            audioQueue.add(AudioEvent.ANVIL)
            if (attacker != null && attacker.hp > 0f && !attacker.kind.isBoss) {
                if (attacker.kind.isElite) {
                    attacker.state = EnemyAiState.RECOVER
                    attacker.stateTimer = 0.55f
                } else {
                    attacker.state = EnemyAiState.STUNNED
                    attacker.stateTimer = maxOf(attacker.stateTimer, 0.50f)
                }
                attacker.telegraphActive = false
            }
        } else if (isRegularBlock) {
            hero.parryFlashTimer = 0.14f
            spawnText(hero.x, 1.66f, hero.z, "БЛОК", FloatingTextKind.STATUS, 0.95f)
            spawnText(hero.x, 1.42f, hero.z, "-$dmg", FloatingTextKind.PLAYER_HIT, 1.00f)
            spawnSparks(hero.x - (dx / d) * 0.22f, 1.02f, hero.z - (dz / d) * 0.22f, -dx / d, -dz / d, 6, 4.6f)
            audioQueue.add(AudioEvent.HIT_ARMOR)
        } else {
            spawnText(hero.x, 1.5f, hero.z, "-$dmg", FloatingTextKind.PLAYER_HIT, 1.15f)
            spawnBloodSpray(hero.x, 1.0f, hero.z, dx / d, dz / d, 5, 3.0f)
            spawnSparks(hero.x, 1.05f, hero.z, -dx / d, -dz / d, 4, 4.4f)
            audioQueue.add(AudioEvent.PLAYER_HURT)
        }
        return true
    }

    private fun wearEquippedWeapon(points: Int) {
        if (equippedWeapon.maxDurability <= 0 || equippedWeapon.durability <= 0) return
        weaponWearCounter += points
        if (weaponWearCounter < 3) return
        weaponWearCounter -= 3
        val prevMult = equippedWeapon.durabilityMult
        val nextDur = (equippedWeapon.durability - 1).coerceAtLeast(0)
        equippedWeapon = equippedWeapon.copy(durability = nextDur)
        if (equippedWeapon.durabilityMult != prevMult) {
            stats = recalcStatsInternal()
        }
        maybeWarnDurability(equippedWeapon)
    }

    private fun wearEquippedDefense(points: Int) {
        armorWearCounter += points
        if (armorWearCounter < 2) return
        armorWearCounter -= 2
        var slotCount = 0
        if (equippedArmor != null && equippedArmor!!.durability > 0) slotCount++
        if (equippedHelm != null && equippedHelm!!.durability > 0) slotCount++
        if (equippedOffhand != null && equippedOffhand!!.durability > 0) slotCount++
        if (slotCount == 0) return

        val pick = rng.nextInt(slotCount)
        var cursor = 0
        var changed = false
        equippedArmor?.takeIf { it.durability > 0 }?.let { item ->
            if (cursor++ == pick) {
                val prev = item.durabilityMult
                val updated = item.copy(durability = (item.durability - 1).coerceAtLeast(0))
                equippedArmor = updated
                changed = updated.durabilityMult != prev
                maybeWarnDurability(updated)
            }
        }
        equippedHelm?.takeIf { it.durability > 0 }?.let { item ->
            if (cursor++ == pick) {
                val prev = item.durabilityMult
                val updated = item.copy(durability = (item.durability - 1).coerceAtLeast(0))
                equippedHelm = updated
                changed = updated.durabilityMult != prev
                maybeWarnDurability(updated)
            }
        }
        equippedOffhand?.takeIf { it.durability > 0 }?.let { item ->
            if (cursor == pick) {
                val prev = item.durabilityMult
                val updated = item.copy(durability = (item.durability - 1).coerceAtLeast(0))
                equippedOffhand = updated
                changed = updated.durabilityMult != prev
                maybeWarnDurability(updated)
            }
        }
        if (changed) {
            applyStatsChangePreserveRatios()
        }
    }

    private fun maybeWarnDurability(item: GearItem) {
        if (item.isBroken && lowDurWarnedIds.add("${item.id}_broken")) {
            toastMessage = "Сломано: ${item.name}!"
            toastTimer = 2.6f
        } else if (item.durabilityRatio <= 0.30f && lowDurWarnedIds.add(item.id)) {
            toastMessage = "Износ: ${item.name} (${item.durabilityPercent}%)"
            toastTimer = 2.2f
        }
    }

    private fun updateProjectiles(dt: Float, audioQueue: MutableList<AudioEvent>) {
        val iter = projectiles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.life -= dt
            p.x += p.vx * dt
            p.z += p.vz * dt
            val cs = floor.cellSizeMeters
            val ptx = kotlin.math.floor(p.x / cs).toInt()
            val ptz = kotlin.math.floor(p.z / cs).toInt()
            val brazierHit = floor.braziers.any { it.mountY <= 1.05f && hypot(p.x - it.x, p.z - it.z) <= 0.30f }
            val hitObstacle = floor.obstacles.firstOrNull { it.overlapsCircle(p.x, p.z, 0.12f) && it.effectiveHeight >= 0.55f }
            val hitChest = floor.chests.any {
                overlapsRotatedBox(p.x, p.z, 0.12f, it.x, it.z, it.yaw, LEVEL1_CONFIG.chestHalfWidth, LEVEL1_CONFIG.chestHalfDepth)
            }
            if (p.life <= 0f || !floor.isWalkable(ptx, ptz) || brazierHit || hitObstacle != null || hitChest) {
                val len = hypot(p.vx, p.vz).coerceAtLeast(0.01f)
                val nx = -p.vx / len
                val nz = -p.vz / len
                when {
                    brazierHit -> {
                        spawnSparks(p.x, 0.68f, p.z, nx, nz, 6, 4.8f)
                        spawnSmokePuff(p.x, 0.78f, p.z, nx, nz, 3)
                        audioQueue.add(AudioEvent.HIT_METAL_ENV)
                    }
                    hitChest -> {
                        spawnSplinters(p.x, 0.52f, p.z, 4)
                        audioQueue.add(AudioEvent.HIT_WOOD_ENV)
                    }
                    hitObstacle != null -> {
                        if (hitObstacle.isDestructible && (!hitObstacle.playerOnlyDamage || p.fromHero)) {
                            damageObstacle(hitObstacle, p.damage.toFloat(), 0.78f, audioQueue, playerAttack = p.fromHero)
                        } else when (hitObstacle.kind.material) {
                            ObstacleMaterial.STONE -> {
                                spawnDustPuff(p.x, 0.74f, p.z, 3, 0.12f, 0.9f, 0.56f, 0.52f, 0.46f, 0.30f, 0.22f)
                                spawnStoneChips(p.x, 0.74f, p.z, nx, nz, 4)
                                spawnSparks(p.x, 0.74f, p.z, nx, nz, 3, 4.4f)
                                audioQueue.add(AudioEvent.HIT_STONE)
                            }
                            ObstacleMaterial.WOOD -> {
                                spawnSplinters(p.x, 0.78f, p.z, 5)
                                spawnDustPuff(p.x, 0.78f, p.z, 2, 0.12f, 0.8f, 0.54f, 0.44f, 0.34f, 0.26f, 0.20f)
                                audioQueue.add(AudioEvent.HIT_WOOD_ENV)
                            }
                            ObstacleMaterial.METAL -> {
                                spawnSparks(p.x, 0.78f, p.z, nx, nz, 7, 5.0f)
                                audioQueue.add(AudioEvent.HIT_METAL_ENV)
                            }
                        }
                    }
                    !floor.isWalkable(ptx, ptz) -> {
                        spawnDustPuff(p.x, 0.80f, p.z, 3, 0.12f, 0.9f, 0.56f, 0.52f, 0.46f, 0.30f, 0.22f)
                        spawnStoneChips(p.x, 0.80f, p.z, nx, nz, 4)
                        spawnSparks(p.x, 0.80f, p.z, nx, nz, 4, 4.6f)
                        audioQueue.add(AudioEvent.HIT_STONE)
                    }
                }
                iter.remove()
                continue
            }
            if (p.fromHero) {
                var removed = false
                for (e in floor.enemies) {
                    if (e.id in p.hitIds) continue
                    if (hypot(e.x - p.x, e.z - p.z) <= e.kind.radius + 0.35f) {
                        p.hitIds.add(e.id)
                        p.pierceLeft--
                        val len = hypot(p.vx, p.vz).coerceAtLeast(0.01f)
                        val boltRaw = applyTargetDamageModifiers(p.damage.toFloat(), e, p.cryActive, p.bonusCondPct)
                        damageEnemy(e, boltRaw, isCrit = p.isCrit, armorPierce = p.armorPierce, knockX = p.vx / len, knockZ = p.vz / len, knockback = tuning.knockbackDistStep12 * 1.5f * 8.0f, stunSec = 0f, applyBleed = stats.bleedOnHit > 0)
                        audioQueue.add(AudioEvent.HIT_CRIT)
                        if (p.pierceLeft <= 0) {
                            iter.remove()
                            removed = true
                            break
                        }
                    }
                }
                if (removed) continue
            } else {
                if (hypot(hero.x - p.x, hero.z - p.z) <= hero.radius + 0.25f) {
                    damageHero(p.damage, p.x, p.z, audioQueue)
                    iter.remove()
                }
            }
        }
    }

    private fun updateLootDrops(dt: Float, audioQueue: MutableList<AudioEvent>) {
        val iter = lootDrops.iterator()
        while (iter.hasNext()) {
            val d = iter.next()
            d.age += dt
            if (d.y > 0.14f || d.vy > 0f) {
                d.y += d.vy * dt
                d.vy -= 11f * dt
                if (d.y <= 0.14f) {
                    d.y = 0.14f
                    d.vy = 0f
                }
            }
            if (d.kind != LootKind.GEAR) {
                val dx = hero.x - d.x
                val dz = hero.z - d.z
                val dist = hypot(dx, dz)
                val magnet = tuning.lootMagnetRadius
                if (dist < magnet && dist > 0.01f) {
                    val pull = (magnet - dist) * 5.2f * dt
                    d.x += (dx / dist) * pull
                    d.z += (dz / dist) * pull
                }
                if (dist < 0.72f) {
                    when (d.kind) {
                        LootKind.GOLD -> {
                            runGold += d.amount
                            spawnText(hero.x, 1.35f, hero.z, "+${d.amount} з.", FloatingTextKind.GOLD, 0.9f)
                            audioQueue.add(AudioEvent.COIN)
                        }
                        LootKind.IRON -> {
                            runIron += d.amount
                            spawnText(hero.x, 1.45f, hero.z, "+${d.amount} руды", FloatingTextKind.STATUS, 0.92f)
                            audioQueue.add(AudioEvent.PICKUP_IRON)
                        }
                        LootKind.BANDAGE -> {
                            if (hero.flaskCharges < stats.maxFlasks) {
                                hero.flaskCharges++
                                spawnText(hero.x, 1.45f, hero.z, "+1 фляга", FloatingTextKind.HEAL, 0.95f)
                            } else {
                                val heal = (stats.maxHp * 0.20f).roundToInt()
                                hero.hp = (hero.hp + heal).coerceAtMost(stats.maxHp.toFloat())
                                spawnText(hero.x, 1.45f, hero.z, "+$heal ОЗ", FloatingTextKind.HEAL, 0.95f)
                            }
                            audioQueue.add(AudioEvent.PICKUP_SUPPLY)
                        }
                        LootKind.GEAR -> Unit
                    }
                    iter.remove()
                }
            }
        }
    }

    private fun updateParticles(dt: Float) {
        val iter = particles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.life -= dt
            if (p.life <= 0f) {
                iter.remove()
            } else {
                val dragMul = exp(-p.drag * dt)
                p.vx *= dragMul
                p.vz *= dragMul
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.z += p.vz * dt
                p.vy -= p.gravity * dt
                if (p.kind == ParticleKind.EMBER) {
                    p.x += sin(elapsedTime * 4.5f + p.z * 3.1f) * 0.35f * dt
                    p.z += cos(elapsedTime * 3.9f + p.x * 2.7f) * 0.35f * dt
                } else {
                    val minY = when (p.kind) {
                        ParticleKind.DUST, ParticleKind.SMOKE, ParticleKind.MIST -> 0.06f
                        else -> 0.03f
                    }
                    if (p.y < minY) {
                        p.y = minY
                        p.vx *= 0.45f
                        p.vz *= 0.45f
                        p.vy = if (p.kind == ParticleKind.SPARK || p.kind == ParticleKind.SPLINTER || p.kind == ParticleKind.STONE) -p.vy * 0.28f else 0f
                    }
                }
            }
        }
    }

    private fun updateSlashEffects(dt: Float) {
        val iter = slashEffects.iterator()
        while (iter.hasNext()) {
            val s = iter.next()
            if (s.delay > 0f) {
                s.delay = (s.delay - dt).coerceAtLeast(0f)
                continue
            }
            s.life -= dt
            if (s.life <= 0f) iter.remove()
        }
    }

    private fun updateDelayedVfx(dt: Float) {
        val iter = delayedVfx.iterator()
        while (iter.hasNext()) {
            val d = iter.next()
            d.delay -= dt
            if (d.delay <= 0f) {
                d.action()
                iter.remove()
            }
        }
    }

    private fun updateGroundDecals(dt: Float) {
        val iter = groundDecals.iterator()
        while (iter.hasNext()) {
            val g = iter.next()
            g.life -= dt
            if (g.life <= 0f) iter.remove()
        }
    }

    private fun updateHeroLocomotionVfx(dt: Float, audioQueue: MutableList<AudioEvent>) {
        val isDashing = hero.dashTimer > 0f
        if (isDashing) {
            hero.dashDustTimer -= dt
            if (hero.dashDustTimer <= 0f) {
                hero.dashDustTimer = 0.06f
                spawnDustPuff(hero.x, 0.09f, hero.z, 2, 0.14f, 0.7f, 0.54f, 0.50f, 0.44f, 0.24f, 0.22f)
            }
        } else if (hero.wasDashing) {
            // Soft landing skid puff when dash ends
            spawnDustPuff(hero.x + hero.dashDirX * 0.14f, 0.10f, hero.z + hero.dashDirZ * 0.14f, 4, 0.18f, 1.0f, 0.55f, 0.50f, 0.44f, 0.28f, 0.24f)
        }
        hero.wasDashing = isDashing

        // Heel strike occurs when sin(walkCycle) hits ±1, i.e. cos(walkCycle) crosses zero
        val c = cos(hero.walkCycle)
        if (!isDashing && hero.currentSpeed > 0.45f) {
            if ((hero.lastStepCos < 0f && c >= 0f) || (hero.lastStepCos > 0f && c <= 0f)) {
                val side = if (hero.lastStepCos > 0f) -0.14f else 0.14f
                val px = hero.x + cos(hero.yaw) * side
                val pz = hero.z - sin(hero.yaw) * side
                spawnDustPuff(px, 0.06f, pz, 2, 0.08f, 0.48f, 0.52f, 0.48f, 0.42f, 0.22f, 0.19f)
                val l1 = floor.level1
                val inCrypt = l1 != null && hero.x >= l1.crypt.minX && hero.x <= l1.crypt.maxX &&
                    hero.z >= l1.crypt.minY && hero.z <= l1.crypt.maxY
                val stepEv = if (l1 != null && !inCrypt) {
                    AudioEvent.STEP_MUD_LEAVES
                } else when (stats.dominantArmorClass) {
                    null -> AudioEvent.STEP_BARE
                    ArmorClass.LIGHT -> AudioEvent.STEP_LIGHT
                    ArmorClass.MEDIUM -> AudioEvent.STEP_MEDIUM
                    ArmorClass.HEAVY -> AudioEvent.STEP_HEAVY
                }
                audioQueue.add(stepEv)
                emitArmorJingles(0.86f + rng.nextFloat() * 0.24f)
            }
        }
        hero.lastStepCos = c
        hero.lastStepSin = sin(hero.walkCycle)
    }

    private fun emitArmorJingles(intensity: Float) {
        var lightGain = 0f
        var chainGain = 0f
        var plateGain = 0f
        equippedArmor?.armorClass?.let { cls ->
            when (cls) {
                ArmorClass.LIGHT -> lightGain += 0.58f
                ArmorClass.MEDIUM -> chainGain += 0.68f
                ArmorClass.HEAVY -> plateGain += 0.78f
            }
        }
        equippedHelm?.armorClass?.let { cls ->
            when (cls) {
                ArmorClass.LIGHT -> lightGain += 0.20f
                ArmorClass.MEDIUM -> chainGain += 0.24f
                ArmorClass.HEAVY -> plateGain += 0.30f
            }
        }
        if (equippedOffhand != null) {
            lightGain += 0.16f
            if (equippedOffhand?.id?.contains("kite", ignoreCase = true) == true ||
                equippedOffhand?.id?.contains("heater", ignoreCase = true) == true ||
                equippedOffhand?.id?.contains("tower", ignoreCase = true) == true
            ) {
                plateGain += 0.22f
            }
        }
        if (lightGain > 0.01f) scaledAudioQueueBuffer.add(AudioEvent.ARMOR_JINGLE_LIGHT to (lightGain * intensity).coerceIn(0.15f, 1.0f))
        if (chainGain > 0.01f) scaledAudioQueueBuffer.add(AudioEvent.ARMOR_JINGLE_CHAIN to (chainGain * intensity).coerceIn(0.15f, 1.0f))
        if (plateGain > 0.01f) scaledAudioQueueBuffer.add(AudioEvent.ARMOR_JINGLE_PLATE to (plateGain * intensity).coerceIn(0.15f, 1.0f))
    }

    private fun updateTorchAmbience(dt: Float) {
        if (floor.level1 != null) {
            windAmbientTimer -= dt
            if (windAmbientTimer <= 0f) {
                windAmbientTimer = 6.5f + rng.nextFloat() * 4.5f
                scaledAudioQueueBuffer.add(AudioEvent.WIND_AMBIENT to (0.30f + rng.nextFloat() * 0.14f))
            }
        }

        val braziers = floor.braziers
        var nearestDist = if (hero.torchActive) 0f else Float.MAX_VALUE
        for (i in braziers.indices) {
            val b = braziers[i]
            if (!b.lit) continue
            val d = hypot(b.x - hero.x, b.z - hero.z)
            if (d < nearestDist) nearestDist = d
        }

        // Smooth distance attenuation for the looping torch MP3 (0.0 when far or silent)
        currentTorchLoopGain = if (nearestDist < 9.5f) {
            val falloff = (1f - nearestDist / 9.5f).coerceIn(0f, 1f)
            (falloff * kotlin.math.sqrt(falloff) * 0.85f).coerceIn(0f, 0.85f)
        } else {
            0f
        }
        if (braziers.isEmpty()) return

        ambientEmberTimer -= dt
        if (ambientEmberTimer <= 0f && particles.size < 140) {
            ambientEmberTimer = 0.11f + rng.nextFloat() * 0.09f
            for (i in braziers.indices) {
                val b = braziers[i]
                if (!b.lit) continue
                if (hypot(b.x - hero.x, b.z - hero.z) < 12.5f && rng.nextFloat() < 0.36f) {
                    val maxLife = 0.9f + rng.nextFloat() * 0.95f
                    val tipX = b.x + b.wallNormalX * 0.14f
                    val tipZ = b.z + b.wallNormalZ * 0.14f
                    particles.add(
                        ParticleSim(
                            x = tipX + (rng.nextFloat() - 0.5f) * 0.14f,
                            y = b.mountY + 0.26f + rng.nextFloat() * 0.12f,
                            z = tipZ + (rng.nextFloat() - 0.5f) * 0.14f,
                            vx = (rng.nextFloat() - 0.5f) * 0.32f,
                            vy = 0.65f + rng.nextFloat() * 0.65f,
                            vz = (rng.nextFloat() - 0.5f) * 0.32f,
                            life = maxLife,
                            maxLife = maxLife,
                            size = 0.032f + rng.nextFloat() * 0.022f,
                            r = 1.0f,
                            g = 0.52f + rng.nextFloat() * 0.34f,
                            b = 0.14f + rng.nextFloat() * 0.14f,
                            gravity = -0.18f,
                            kind = ParticleKind.EMBER,
                            alpha = 0.92f,
                            drag = 0.45f,
                            growRate = -0.35f
                        )
                    )
                }
            }
        }
    }

    private fun updateWorldTexts(dt: Float) {
        val iter = worldTexts.iterator()
        while (iter.hasNext()) {
            val t = iter.next()
            t.life -= dt
            t.y += 1.05f * dt
            if (t.life <= 0f) iter.remove()
        }
    }

    private fun moveWithCollision(dx: Float, dz: Float) {
        val r = hero.radius
        val dist = hypot(dx, dz)
        if (dist < 0.00001f) {
            hero.touchingWall = false
            return
        }
        val maxStep = r * 0.5f
        val steps = kotlin.math.ceil((dist / maxStep).toDouble()).toInt().coerceIn(1, 16)
        val sx = dx / steps
        val sz = dz / steps
        var blocked = false
        for (i in 0 until steps) {
            val nx = hero.x + sx
            if (canStepTo(hero.x, hero.z, nx, hero.z, r)) {
                hero.x = nx
            } else {
                blocked = true
            }
            val nz = hero.z + sz
            if (canStepTo(hero.x, hero.z, hero.x, nz, r)) {
                hero.z = nz
            } else {
                blocked = true
            }
        }
        hero.touchingWall = blocked
    }

    private fun moveEnemyWithCollision(e: EnemySim, dx: Float, dz: Float) {
        val r = e.kind.radius
        val nx = e.x + dx
        if (canStepTo(e.x, e.z, nx, e.z, r)) e.x = nx else e.vx *= -0.2f
        val nz = e.z + dz
        if (canStepTo(e.x, e.z, e.x, nz, r)) e.z = nz else e.vz *= -0.2f
    }

    private fun distSqToRotatedBox(
        px: Float, pz: Float,
        bx: Float, bz: Float, yawRad: Float,
        halfW: Float, halfD: Float
    ): Float {
        val dx = px - bx
        val dz = pz - bz
        val lx: Float
        val lz: Float
        if (yawRad != 0f) {
            val c = cos(-yawRad)
            val s = sin(-yawRad)
            lx = dx * c + dz * s
            lz = -dx * s + dz * c
        } else {
            lx = dx
            lz = dz
        }
        val ox = lx - lx.coerceIn(-halfW, halfW)
        val oz = lz - lz.coerceIn(-halfD, halfD)
        return ox * ox + oz * oz
    }

    private fun canStandWithoutProps(x: Float, z: Float, r: Float): Boolean {
        val cs = floor.cellSizeMeters
        if (floor.level1 != null) {
            // Level 1: NEVER block whole cells via TILE_WALL — check only world bounds and real object colliders.
            val worldW = floor.width * cs
            val worldH = floor.height * cs
            if (x - r < 0f || x + r > worldW || z - r < 0f || z + r > worldH) return false
        } else {
            if (!floor.isWalkable(kotlin.math.floor((x - r) / cs).toInt(), kotlin.math.floor((z - r) / cs).toInt()) ||
                !floor.isWalkable(kotlin.math.floor((x + r) / cs).toInt(), kotlin.math.floor((z - r) / cs).toInt()) ||
                !floor.isWalkable(kotlin.math.floor((x - r) / cs).toInt(), kotlin.math.floor((z + r) / cs).toInt()) ||
                !floor.isWalkable(kotlin.math.floor((x + r) / cs).toInt(), kotlin.math.floor((z + r) / cs).toInt())
            ) return false
        }
        val obs = floor.obstacles
        for (i in obs.indices) {
            if (obs[i].overlapsCircle(x, z, r)) return false
        }
        if (floor.level1 != null) {
            val torchR = LEVEL1_CONFIG.standingTorchRadius
            val minTorchSq = (torchR + r) * (torchR + r)
            val braziers = floor.braziers
            for (i in braziers.indices) {
                val b = braziers[i]
                if (!b.isFreeStanding) continue
                val dx = x - b.x
                val dz = z - b.z
                if (dx * dx + dz * dz < minTorchSq) return false
            }
        }
        return true
    }

    private fun canStepTo(currX: Float, currZ: Float, nextX: Float, nextZ: Float, r: Float): Boolean {
        if (!canStandWithoutProps(nextX, nextZ, r)) return false
        val isL1 = floor.level1 != null
        val crateHalf = LEVEL1_CONFIG.crateHalfSize
        val minDist = PROP_COLLISION_RADIUS + r
        val minDistSq = minDist * minDist
        val rSq = r * r
        val degToRad = PI.toFloat() / 180f
        val props = floor.props
        for (i in props.indices) {
            val p = props[i]
            if (!p.alive) continue
            if (isL1 || p.kind == PropKind.CRATE) {
                val yaw = p.rotY * degToRad
                val nextSq = distSqToRotatedBox(nextX, nextZ, p.x, p.z, yaw, crateHalf, crateHalf)
                if (nextSq < rSq) {
                    val currSq = distSqToRotatedBox(currX, currZ, p.x, p.z, yaw, crateHalf, crateHalf)
                    if (nextSq <= currSq) return false
                }
            } else {
                val ndx = nextX - p.x
                val ndz = nextZ - p.z
                val nextSq = ndx * ndx + ndz * ndz
                if (nextSq < minDistSq) {
                    val cdx = currX - p.x
                    val cdz = currZ - p.z
                    val currSq = cdx * cdx + cdz * cdz
                    if (nextSq <= currSq) return false
                }
            }
        }
        val chests = floor.chests
        if (chests.isNotEmpty()) {
            val cw = LEVEL1_CONFIG.chestHalfWidth
            val cd = LEVEL1_CONFIG.chestHalfDepth
            for (i in chests.indices) {
                val c = chests[i]
                val nextSq = distSqToRotatedBox(nextX, nextZ, c.x, c.z, c.yaw, cw, cd)
                if (nextSq < rSq) {
                    val currSq = distSqToRotatedBox(currX, currZ, c.x, c.z, c.yaw, cw, cd)
                    if (nextSq <= currSq) return false
                }
            }
        }
        return true
    }

    fun canStand(x: Float, z: Float, r: Float): Boolean {
        if (!canStandWithoutProps(x, z, r)) return false
        val isL1 = floor.level1 != null
        val crateHalf = LEVEL1_CONFIG.crateHalfSize
        val minDist = PROP_COLLISION_RADIUS + r
        val minDistSq = minDist * minDist
        val degToRad = PI.toFloat() / 180f
        val props = floor.props
        for (i in props.indices) {
            val p = props[i]
            if (!p.alive) continue
            if (isL1 || p.kind == PropKind.CRATE) {
                if (overlapsRotatedBox(x, z, r, p.x, p.z, p.rotY * degToRad, crateHalf, crateHalf)) return false
            } else {
                val dx = x - p.x
                val dz = z - p.z
                if (dx * dx + dz * dz < minDistSq) return false
            }
        }
        val chests = floor.chests
        if (chests.isNotEmpty()) {
            val cw = LEVEL1_CONFIG.chestHalfWidth
            val cd = LEVEL1_CONFIG.chestHalfDepth
            for (i in chests.indices) {
                val c = chests[i]
                if (overlapsRotatedBox(x, z, r, c.x, c.z, c.yaw, cw, cd)) return false
            }
        }
        return true
    }

    /**
     * Builds/caches a 0.25-cell (0.50m) passability grid for Level 1 by spatially rasterizing ONLY
     * each real object's tight bounding box with the enemy's exact collision radius (no whole-cell TILE_WALL blocks).
     */
    private fun ensureLevel1NavGrid(enemyRadius: Float): BooleanArray {
        val subs = LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1)
        val cs = floor.cellSizeMeters
        val step = cs / subs
        val navW = floor.width * subs
        val navH = floor.height * subs
        val obs = floor.obstacles
        var aliveDestructibles = 0
        for (i in obs.indices) {
            if (obs[i].isDestructible && obs[i].alive) aliveDestructibles++
        }
        val props = floor.props
        var aliveProps = 0
        for (i in props.indices) {
            if (props[i].alive) aliveProps++
        }
        val rMm = (enemyRadius * 1000f).toInt()
        if (cachedNavGenId != floor.generationId ||
            cachedNavAliveDestructibles != aliveDestructibles ||
            cachedNavAliveProps != aliveProps ||
            cachedNavW != navW || cachedNavH != navH
        ) {
            cachedNavPassableByRadiusMm.clear()
            cachedNavGenId = floor.generationId
            cachedNavAliveDestructibles = aliveDestructibles
            cachedNavAliveProps = aliveProps
            cachedNavW = navW
            cachedNavH = navH
            cachedNavStep = step
        }
        cachedNavPassableByRadiusMm[rMm]?.let { return it }

        val total = navW * navH
        val passable = BooleanArray(total) { true }
        val invStep = 1f / step

        // Mark world-border margin where circle center cannot stay inside [0, worldW] x [0, worldH]
        val worldW = floor.width * cs
        val worldH = floor.height * cs
        for (nz in 0 until navH) {
            val wz = (nz + 0.5f) * step
            val rowOff = nz * navW
            if (wz - enemyRadius < 0f || wz + enemyRadius > worldH) {
                for (nx in 0 until navW) passable[rowOff + nx] = false
                continue
            }
            for (nx in 0 until navW) {
                val wx = (nx + 0.5f) * step
                if (wx - enemyRadius < 0f || wx + enemyRadius > worldW) passable[rowOff + nx] = false
                else break
            }
            for (nx in navW - 1 downTo 0) {
                val wx = (nx + 0.5f) * step
                if (wx - enemyRadius < 0f || wx + enemyRadius > worldW) passable[rowOff + nx] = false
                else break
            }
        }

        // Rasterize real ObstacleSim colliders (graves, thin fences, trees, pillars, walls, doors, gates)
        for (i in obs.indices) {
            val o = obs[i]
            if (!o.alive) continue
            val (hx, hz) = o.boundingHalfExtents()
            val x0 = kotlin.math.floor((o.x - hx - enemyRadius) * invStep).toInt().coerceIn(0, navW - 1)
            val x1 = kotlin.math.floor((o.x + hx + enemyRadius) * invStep).toInt().coerceIn(0, navW - 1)
            val z0 = kotlin.math.floor((o.z - hz - enemyRadius) * invStep).toInt().coerceIn(0, navH - 1)
            val z1 = kotlin.math.floor((o.z + hz + enemyRadius) * invStep).toInt().coerceIn(0, navH - 1)
            for (nz in z0..z1) {
                val wz = (nz + 0.5f) * step
                val rowOff = nz * navW
                for (nx in x0..x1) {
                    if (!passable[rowOff + nx]) continue
                    val wx = (nx + 0.5f) * step
                    if (o.overlapsCircle(wx, wz, enemyRadius)) passable[rowOff + nx] = false
                }
            }
        }

        // Rasterize free-standing standing torches
        val torchR = LEVEL1_CONFIG.standingTorchRadius
        val torchMinSq = (torchR + enemyRadius) * (torchR + enemyRadius)
        val braziers = floor.braziers
        for (i in braziers.indices) {
            val b = braziers[i]
            if (!b.isFreeStanding) continue
            val pad = torchR + enemyRadius
            val x0 = kotlin.math.floor((b.x - pad) * invStep).toInt().coerceIn(0, navW - 1)
            val x1 = kotlin.math.floor((b.x + pad) * invStep).toInt().coerceIn(0, navW - 1)
            val z0 = kotlin.math.floor((b.z - pad) * invStep).toInt().coerceIn(0, navH - 1)
            val z1 = kotlin.math.floor((b.z + pad) * invStep).toInt().coerceIn(0, navH - 1)
            for (nz in z0..z1) {
                val wz = (nz + 0.5f) * step
                val dz = wz - b.z
                val rowOff = nz * navW
                for (nx in x0..x1) {
                    if (!passable[rowOff + nx]) continue
                    val wx = (nx + 0.5f) * step
                    val dx = wx - b.x
                    if (dx * dx + dz * dz < torchMinSq) passable[rowOff + nx] = false
                }
            }
        }

        // Rasterize crates (exact rotated 0.58 x 0.58 box)
        val crateHalf = LEVEL1_CONFIG.crateHalfSize
        val crateBound = crateHalf * 1.42f + enemyRadius
        val degToRad = PI.toFloat() / 180f
        for (i in props.indices) {
            val p = props[i]
            if (!p.alive) continue
            val yaw = p.rotY * degToRad
            val x0 = kotlin.math.floor((p.x - crateBound) * invStep).toInt().coerceIn(0, navW - 1)
            val x1 = kotlin.math.floor((p.x + crateBound) * invStep).toInt().coerceIn(0, navW - 1)
            val z0 = kotlin.math.floor((p.z - crateBound) * invStep).toInt().coerceIn(0, navH - 1)
            val z1 = kotlin.math.floor((p.z + crateBound) * invStep).toInt().coerceIn(0, navH - 1)
            for (nz in z0..z1) {
                val wz = (nz + 0.5f) * step
                val rowOff = nz * navW
                for (nx in x0..x1) {
                    if (!passable[rowOff + nx]) continue
                    val wx = (nx + 0.5f) * step
                    if (overlapsRotatedBox(wx, wz, enemyRadius, p.x, p.z, yaw, crateHalf, crateHalf)) {
                        passable[rowOff + nx] = false
                    }
                }
            }
        }

        // Rasterize chests (exact rotated 0.92 x 0.62 box)
        val cw = LEVEL1_CONFIG.chestHalfWidth
        val cd = LEVEL1_CONFIG.chestHalfDepth
        val chests = floor.chests
        for (i in chests.indices) {
            val c = chests[i]
            val cc = abs(cos(c.yaw))
            val ss = abs(sin(c.yaw))
            val bx = cw * cc + cd * ss + enemyRadius
            val bz = cw * ss + cd * cc + enemyRadius
            val x0 = kotlin.math.floor((c.x - bx) * invStep).toInt().coerceIn(0, navW - 1)
            val x1 = kotlin.math.floor((c.x + bx) * invStep).toInt().coerceIn(0, navW - 1)
            val z0 = kotlin.math.floor((c.z - bz) * invStep).toInt().coerceIn(0, navH - 1)
            val z1 = kotlin.math.floor((c.z + bz) * invStep).toInt().coerceIn(0, navH - 1)
            for (nz in z0..z1) {
                val wz = (nz + 0.5f) * step
                val rowOff = nz * navW
                for (nx in x0..x1) {
                    if (!passable[rowOff + nx]) continue
                    val wx = (nx + 0.5f) * step
                    if (overlapsRotatedBox(wx, wz, enemyRadius, c.x, c.z, c.yaw, cw, cd)) {
                        passable[rowOff + nx] = false
                    }
                }
            }
        }

        cachedNavPassableByRadiusMm[rMm] = passable
        return passable
    }

    private fun ensurePassableMask(): BooleanArray {
        val w = floor.width
        val h = floor.height
        val total = w * h
        var aliveDestructibles = 0
        val obs = floor.obstacles
        for (i in obs.indices) {
            if (obs[i].isDestructible && obs[i].alive) aliveDestructibles++
        }
        if (cachedPassableGenId == floor.generationId &&
            cachedAliveDestructibles == aliveDestructibles &&
            cachedPassableMask.size == total
        ) {
            return cachedPassableMask
        }
        val mask = if (cachedPassableMask.size == total) cachedPassableMask else BooleanArray(total)
        val cs = floor.cellSizeMeters
        for (tz in 0 until h) {
            for (tx in 0 until w) {
                val idx = tz * w + tx
                if (!floor.isWalkable(tx, tz)) {
                    mask[idx] = false
                    continue
                }
                val cx = (tx + 0.5f) * cs
                val cz = (tz + 0.5f) * cs
                var blocked = false
                for (oi in obs.indices) {
                    if (obs[oi].overlapsCircle(cx, cz, 0.30f)) {
                        blocked = true
                        break
                    }
                }
                mask[idx] = !blocked
            }
        }
        cachedPassableMask = mask
        cachedPassableGenId = floor.generationId
        cachedAliveDestructibles = aliveDestructibles
        return mask
    }

    private fun ensureAstarBuffers(total: Int, useFine: Boolean) {
        if (astarGScore.size < total) {
            astarGScore = IntArray(total)
            astarGStamp = IntArray(total)
            astarParent = IntArray(total)
            astarClosedStamp = IntArray(total)
            astarStamp = 1
        }
        val heapNeed = if (useFine) maxOf(4096, minOf(total, 16384)) else maxOf(4096, total)
        if (astarHeapNodes.size < heapNeed) {
            astarHeapNodes = IntArray(heapNeed)
            astarHeapF = IntArray(heapNeed)
        }
    }

    /**
     * Allocation-free A* writing directly into [enemy.pathNodes] (reusable primitive IntArray).
     * Reuses the existing path if start and goal cells are unchanged and path is still valid.
     */
    private fun computeEnemyPathInto(
        enemy: EnemySim,
        startX: Float, startZ: Float,
        goalX: Float, goalZ: Float,
        enemyRadius: Float,
        stepMeters: Float
    ): Int {
        val useFine = floor.level1 != null
        val subs = if (useFine) LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else 1
        val w = floor.width * subs
        val h = floor.height * subs
        val step = floor.cellSizeMeters / subs
        val sx = kotlin.math.floor(startX / step).toInt().coerceIn(0, w - 1)
        val sz = kotlin.math.floor(startZ / step).toInt().coerceIn(0, h - 1)
        val gx = kotlin.math.floor(goalX / step).toInt().coerceIn(0, w - 1)
        val gz = kotlin.math.floor(goalZ / step).toInt().coerceIn(0, h - 1)

        if (sx == gx && sz == gz) {
            enemy.pathLength = 0
            enemy.pathIndex = 0
            enemy.pathStartTx = sx
            enemy.pathStartTz = sz
            enemy.pathGoalTx = gx
            enemy.pathGoalTz = gz
            enemy.pathStepMeters = stepMeters
            enemy.pathGridW = w
            return 0
        }

        // Reuse cached path if start & goal tiles did not change
        if (enemy.pathLength > 0 &&
            enemy.pathGridW == w &&
            enemy.pathStartTx == sx &&
            enemy.pathStartTz == sz &&
            enemy.pathGoalTx == gx &&
            enemy.pathGoalTz == gz &&
            enemy.pathIndex < enemy.pathLength
        ) {
            return enemy.pathLength
        }

        val len = runAstarIntoRevBuffer(sx, sz, gx, gz, w, h, useFine, enemyRadius)
        if (enemy.pathNodes.size < len) {
            enemy.pathNodes = IntArray(maxOf(64, len))
        }
        val dst = enemy.pathNodes
        val rev = astarRevPath
        for (i in 0 until len) {
            dst[i] = rev[len - 1 - i]
        }
        enemy.pathLength = len
        enemy.pathIndex = 0
        enemy.pathGridW = w
        enemy.pathStepMeters = stepMeters
        enemy.pathStartTx = sx
        enemy.pathStartTz = sz
        enemy.pathGoalTx = gx
        enemy.pathGoalTz = gz
        return len
    }

    /**
     * Core allocation-free A* search storing reversed node indices in [astarRevPath].
     * Preserves exact octile/manhattan heuristics, diagonal corner check, and maxExpand limits.
     */
    private fun runAstarIntoRevBuffer(
        sx: Int, sz: Int,
        gx: Int, gz: Int,
        w: Int, h: Int,
        useFine: Boolean,
        enemyRadius: Float
    ): Int {
        val passable = if (useFine) ensureLevel1NavGrid(enemyRadius) else ensurePassableMask()
        val total = w * h
        ensureAstarBuffers(total, useFine)

        astarStamp++
        if (astarStamp == Int.MAX_VALUE) {
            astarGStamp.fill(0)
            astarClosedStamp.fill(0)
            astarStamp = 1
        }
        val stamp = astarStamp

        val gScore = astarGScore
        val gStamp = astarGStamp
        val parent = astarParent
        val closedStamp = astarClosedStamp
        val heapNodes = astarHeapNodes
        val heapF = astarHeapF
        val heapCap = heapNodes.size
        var heapSize = 0

        fun heapPush(node: Int, f: Int) {
            if (heapSize >= heapCap) return
            var pos = heapSize++
            heapNodes[pos] = node
            heapF[pos] = f
            while (pos > 0) {
                val p = (pos - 1) ushr 1
                if (heapF[pos] < heapF[p]) {
                    val tn = heapNodes[pos]; heapNodes[pos] = heapNodes[p]; heapNodes[p] = tn
                    val tf = heapF[pos]; heapF[pos] = heapF[p]; heapF[p] = tf
                    pos = p
                } else break
            }
        }

        fun heapPop(): Int {
            val top = heapNodes[0]
            heapSize--
            if (heapSize > 0) {
                heapNodes[0] = heapNodes[heapSize]
                heapF[0] = heapF[heapSize]
                var pos = 0
                while (true) {
                    val l = (pos shl 1) + 1
                    if (l >= heapSize) break
                    val r = l + 1
                    val best = if (r < heapSize && heapF[r] < heapF[l]) r else l
                    if (heapF[best] < heapF[pos]) {
                        val tn = heapNodes[pos]; heapNodes[pos] = heapNodes[best]; heapNodes[best] = tn
                        val tf = heapF[pos]; heapF[pos] = heapF[best]; heapF[best] = tf
                        pos = best
                    } else break
                }
            }
            return top
        }

        val startIdx = sz * w + sx
        val goalIdx = gz * w + gx
        gScore[startIdx] = 0
        gStamp[startIdx] = stamp

        val initDx = abs(gx - sx)
        val initDz = abs(gz - sz)
        val initH = if (useFine) {
            val mn = if (initDx < initDz) initDx else initDz
            val mx = if (initDx > initDz) initDx else initDz
            mn * 14 + (mx - mn) * 10
        } else {
            initDx + initDz
        }
        heapPush(startIdx, initH)

        val dirCount = if (useFine) 8 else 4
        val dxDirs = astarDxDirs
        val dzDirs = astarDzDirs
        val stepCosts = astarStepCosts
        val maxExpand = if (useFine) 2400 else 900

        var found = false
        var bestIdx = startIdx
        var bestH = initH
        var expanded = 0

        while (heapSize > 0 && expanded < maxExpand) {
            val cur = heapPop()
            if (closedStamp[cur] == stamp) continue
            closedStamp[cur] = stamp
            expanded++
            if (cur == goalIdx) {
                found = true
                bestIdx = cur
                break
            }
            val cx = cur % w
            val cz = cur / w
            if (gStamp[cur] != stamp) continue
            val curG = gScore[cur]
            for (d in 0 until dirCount) {
                val nx = cx + dxDirs[d]
                val nz = cz + dzDirs[d]
                if (nx < 0 || nx >= w || nz < 0 || nz >= h) continue
                val nIdx = nz * w + nx
                if (closedStamp[nIdx] == stamp) continue
                if (!passable[nIdx] && nIdx != goalIdx && nIdx != startIdx) continue
                if (d >= 4) {
                    val adj1 = cz * w + nx
                    val adj2 = nz * w + cx
                    if (!passable[adj1] || !passable[adj2]) continue
                }
                val tentG = curG + if (useFine) stepCosts[d] else 1
                val prevG = if (gStamp[nIdx] == stamp) gScore[nIdx] else Int.MAX_VALUE
                if (tentG < prevG) {
                    gScore[nIdx] = tentG
                    gStamp[nIdx] = stamp
                    val hDx = abs(gx - nx)
                    val hDz = abs(gz - nz)
                    val hDist = if (useFine) {
                        val mn = if (hDx < hDz) hDx else hDz
                        val mx = if (hDx > hDz) hDx else hDz
                        mn * 14 + (mx - mn) * 10
                    } else {
                        hDx + hDz
                    }
                    parent[nIdx] = cur
                    heapPush(nIdx, tentG + hDist)
                    if (hDist < bestH) {
                        bestH = hDist
                        bestIdx = nIdx
                    }
                }
            }
        }

        val endIdx = if (found) goalIdx else bestIdx
        if (endIdx == startIdx) return 0

        var len = 0
        var node = endIdx
        while (node != startIdx && len < maxExpand + 4) {
            if (len >= astarRevPath.size) {
                astarRevPath = astarRevPath.copyOf(astarRevPath.size * 2)
            }
            astarRevPath[len++] = node
            if (gStamp[node] != stamp) break
            node = parent[node]
        }
        return len
    }

    internal fun computeEnemyPathForTest(
        startX: Float, startZ: Float,
        goalX: Float, goalZ: Float,
        enemyRadius: Float
    ): Pair<List<Pair<Int, Int>>, Float> {
        val useFine = floor.level1 != null
        val subs = if (useFine) LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else 1
        val step = floor.cellSizeMeters / subs
        val path = computeEnemyPath(startX, startZ, goalX, goalZ, enemyRadius)
        return path to step
    }

    private fun computeEnemyPath(
        startX: Float, startZ: Float,
        goalX: Float, goalZ: Float,
        enemyRadius: Float = 0.36f
    ): List<Pair<Int, Int>> {
        if (!perfAllocFreeAstar) {
            return computeEnemyPathLegacy(startX, startZ, goalX, goalZ, enemyRadius)
        }
        val useFine = floor.level1 != null
        val subs = if (useFine) LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else 1
        val w = floor.width * subs
        val h = floor.height * subs
        val step = floor.cellSizeMeters / subs
        val sx = kotlin.math.floor(startX / step).toInt().coerceIn(0, w - 1)
        val sz = kotlin.math.floor(startZ / step).toInt().coerceIn(0, h - 1)
        val gx = kotlin.math.floor(goalX / step).toInt().coerceIn(0, w - 1)
        val gz = kotlin.math.floor(goalZ / step).toInt().coerceIn(0, h - 1)
        if (sx == gx && sz == gz) return emptyList()
        val len = runAstarIntoRevBuffer(sx, sz, gx, gz, w, h, useFine, enemyRadius)
        if (len == 0) return emptyList()
        val out = ArrayList<Pair<Int, Int>>(len)
        for (i in len - 1 downTo 0) {
            val node = astarRevPath[i]
            out.add((node % w) to (node / w))
        }
        return out
    }

    private fun computeEnemyPathLegacy(
        startX: Float, startZ: Float,
        goalX: Float, goalZ: Float,
        enemyRadius: Float = 0.36f
    ): List<Pair<Int, Int>> {
        val useFine = floor.level1 != null
        val subs = if (useFine) LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else 1
        val w = floor.width * subs
        val h = floor.height * subs
        val step = floor.cellSizeMeters / subs
        val sx = kotlin.math.floor(startX / step).toInt().coerceIn(0, w - 1)
        val sz = kotlin.math.floor(startZ / step).toInt().coerceIn(0, h - 1)
        val gx = kotlin.math.floor(goalX / step).toInt().coerceIn(0, w - 1)
        val gz = kotlin.math.floor(goalZ / step).toInt().coerceIn(0, h - 1)
        if (sx == gx && sz == gz) return emptyList()

        val passable = if (useFine) ensureLevel1NavGrid(enemyRadius) else ensurePassableMask()
        val total = w * h
        val parent = HashMap<Int, Int>(256)
        val gScore = HashMap<Int, Int>(256)
        val closed = HashSet<Int>(256)
        val heapNodes = IntArray(if (useFine) 4096 else total)
        val heapF = IntArray(heapNodes.size)
        var heapSize = 0
        fun heapPush(node: Int, f: Int) {
            if (heapSize >= heapNodes.size) return
            var pos = heapSize++
            heapNodes[pos] = node
            heapF[pos] = f
            while (pos > 0) {
                val p = (pos - 1) ushr 1
                if (heapF[pos] < heapF[p]) {
                    val tn = heapNodes[pos]; heapNodes[pos] = heapNodes[p]; heapNodes[p] = tn
                    val tf = heapF[pos]; heapF[pos] = heapF[p]; heapF[p] = tf
                    pos = p
                } else break
            }
        }
        fun heapPop(): Int {
            val top = heapNodes[0]
            heapSize--
            if (heapSize > 0) {
                heapNodes[0] = heapNodes[heapSize]
                heapF[0] = heapF[heapSize]
                var pos = 0
                while (true) {
                    val l = (pos shl 1) + 1
                    if (l >= heapSize) break
                    val r = l + 1
                    val best = if (r < heapSize && heapF[r] < heapF[l]) r else l
                    if (heapF[best] < heapF[pos]) {
                        val tn = heapNodes[pos]; heapNodes[pos] = heapNodes[best]; heapNodes[best] = tn
                        val tf = heapF[pos]; heapF[pos] = heapF[best]; heapF[best] = tf
                        pos = best
                    } else break
                }
            }
            return top
        }
        fun heuristic(ax: Int, az: Int): Int = if (useFine) {
            val dx = abs(gx - ax); val dz = abs(gz - az)
            val mn = minOf(dx, dz); val mx = maxOf(dx, dz)
            mn * 14 + (mx - mn) * 10
        } else abs(gx - ax) + abs(gz - az)

        val startIdx = sz * w + sx
        val goalIdx = gz * w + gx
        gScore[startIdx] = 0
        val initH = heuristic(sx, sz)
        heapPush(startIdx, initH)
        val dirCount = if (useFine) 8 else 4
        val maxExpand = if (useFine) 2400 else 900
        var found = false
        var bestIdx = startIdx
        var bestH = initH
        var expanded = 0
        while (heapSize > 0 && expanded < maxExpand) {
            val cur = heapPop()
            if (!closed.add(cur)) continue
            expanded++
            if (cur == goalIdx) { found = true; bestIdx = cur; break }
            val cx = cur % w; val cz = cur / w
            val curG = gScore[cur] ?: continue
            for (d in 0 until dirCount) {
                val nx = cx + astarDxDirs[d]; val nz = cz + astarDzDirs[d]
                if (nx !in 0 until w || nz !in 0 until h) continue
                val nIdx = nz * w + nx
                if (nIdx in closed) continue
                if (!passable[nIdx] && nIdx != goalIdx && nIdx != startIdx) continue
                if (d >= 4 && (!passable[cz * w + nx] || !passable[nz * w + cx])) continue
                val tentG = curG + if (useFine) astarStepCosts[d] else 1
                if (tentG < (gScore[nIdx] ?: Int.MAX_VALUE)) {
                    gScore[nIdx] = tentG
                    val hDist = heuristic(nx, nz)
                    parent[nIdx] = cur
                    heapPush(nIdx, tentG + hDist)
                    if (hDist < bestH) { bestH = hDist; bestIdx = nIdx }
                }
            }
        }
        val endIdx = if (found) goalIdx else bestIdx
        if (endIdx == startIdx) return emptyList()
        val rev = ArrayList<Pair<Int, Int>>()
        var node = endIdx
        while (node != startIdx) {
            rev.add((node % w) to (node / w))
            node = parent[node] ?: break
        }
        rev.reverse()
        return rev
    }

    private fun hasLineClear(x0: Float, z0: Float, x1: Float, z1: Float, r: Float): Boolean {
        val d = hypot(x1 - x0, z1 - z0)
        val sampleStep = if (floor.level1 != null) 0.20f else 0.35f
        val steps = (d / sampleStep).toInt().coerceIn(1, 64)
        for (s in 1 until steps) {
            val t = s.toFloat() / steps
            if (!canStand(x0 + (x1 - x0) * t, z0 + (z1 - z0) * t, r)) return false
        }
        return true
    }

    private fun computeEnemySteeringInto(e: EnemySim, directX: Float, directZ: Float) {
        val r = e.kind.radius
        val useFine = floor.level1 != null
        val step = if (useFine) floor.cellSizeMeters / LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else floor.cellSizeMeters
        var desiredX = directX
        var desiredZ = directZ

        if (!e.aiHasClearLine && e.pathLength > 0 && e.pathGridW > 0) {
            val pStep = if (e.pathStepMeters > 0f) e.pathStepMeters else step
            val w = e.pathGridW
            val nodes = e.pathNodes
            val threshold = (if (useFine) 0.55f else 0.45f) * pStep
            while (e.pathIndex < e.pathLength) {
                val node = nodes[e.pathIndex]
                val tx = node % w
                val tz = node / w
                val wx = (tx + 0.5f) * pStep
                val wz = (tz + 0.5f) * pStep
                if (hypot(wx - e.x, wz - e.z) < threshold) {
                    e.pathIndex++
                } else {
                    val pdx = wx - e.x
                    val pdz = wz - e.z
                    val plen = hypot(pdx, pdz).coerceAtLeast(0.001f)
                    desiredX = pdx / plen
                    desiredZ = pdz / plen
                    break
                }
            }
        }

        val probe = (r + 0.42f).coerceAtLeast(0.65f)
        if (!canStand(e.x + desiredX * probe, e.z + desiredZ * probe, r * 0.90f)) {
            val baseAng = atan2(desiredX, desiredZ)
            val offsets = whiskerOffsets
            for (oi in offsets.indices) {
                val ang = baseAng + offsets[oi]
                val ax = sin(ang)
                val az = cos(ang)
                if (canStand(e.x + ax * probe, e.z + az * probe, r * 0.90f)) {
                    e.aiSteerX = ax
                    e.aiSteerZ = az
                    return
                }
            }
        }
        e.aiSteerX = desiredX
        e.aiSteerZ = desiredZ
    }

    private fun computeEnemySteeringDir(
        e: EnemySim,
        goalX: Float,
        goalZ: Float,
        directX: Float,
        directZ: Float,
        dist: Float,
        dt: Float,
        allowPathCalc: Boolean = true,
        useAllocFree: Boolean = perfAllocFreeAstar
    ) {
        val r = e.kind.radius
        val useFine = floor.level1 != null
        val step = if (useFine) floor.cellSizeMeters / LEVEL1_CONFIG.navGridSubdivisions.coerceAtLeast(1) else floor.cellSizeMeters
        var desiredX = directX
        var desiredZ = directZ

        if (dist > 1.15f && !hasLineClear(e.x, e.z, goalX, goalZ, r)) {
            val gtx = kotlin.math.floor(goalX / step).toInt()
            val gtz = kotlin.math.floor(goalZ / step).toInt()
            if (allowPathCalc && (e.pathTimer <= 0f || e.pathGoalTx != gtx || e.pathGoalTz != gtz || e.pathStepMeters != step || e.pathIndex >= e.pathTiles.size)) {
                e.pathTiles = if (useAllocFree) computeEnemyPath(e.x, e.z, goalX, goalZ, r) else computeEnemyPathLegacy(e.x, e.z, goalX, goalZ, r)
                e.pathStepMeters = step
                e.pathIndex = 0
                e.pathGoalTx = gtx
                e.pathGoalTz = gtz
                e.pathTimer = 0.35f
            }
            val pStep = if (e.pathStepMeters > 0f) e.pathStepMeters else step
            while (e.pathIndex < e.pathTiles.size) {
                val (tx, tz) = e.pathTiles[e.pathIndex]
                val wx = (tx + 0.5f) * pStep
                val wz = (tz + 0.5f) * pStep
                if (hypot(wx - e.x, wz - e.z) < (if (useFine) 0.55f else 0.45f) * pStep) {
                    e.pathIndex++
                } else {
                    val pdx = wx - e.x
                    val pdz = wz - e.z
                    val plen = hypot(pdx, pdz).coerceAtLeast(0.001f)
                    desiredX = pdx / plen
                    desiredZ = pdz / plen
                    break
                }
            }
        } else {
            e.pathTiles = emptyList()
            e.pathIndex = 0
            e.pathTimer = 0f
        }

        val probe = (r + 0.42f).coerceAtLeast(0.65f)
        if (!canStand(e.x + desiredX * probe, e.z + desiredZ * probe, r * 0.90f)) {
            val baseAng = atan2(desiredX, desiredZ)
            val offsets = whiskerOffsets
            for (oi in offsets.indices) {
                val ang = baseAng + offsets[oi]
                val ax = sin(ang)
                val az = cos(ang)
                if (canStand(e.x + ax * probe, e.z + az * probe, r * 0.90f)) {
                    e.aiSteerX = ax
                    e.aiSteerZ = az
                    return
                }
            }
        }
        e.aiSteerX = desiredX
        e.aiSteerZ = desiredZ
    }

    private fun spawnDustPuff(
        x: Float, y: Float, z: Float,
        count: Int, spread: Float, speed: Float,
        r: Float, g: Float, b: Float,
        alpha: Float, size: Float
    ) {
        if (particles.size > 160) return
        repeat(count) {
            val a = rng.nextFloat() * 6.283f
            val s = speed * (0.35f + rng.nextFloat() * 0.65f)
            val life = 0.34f + rng.nextFloat() * 0.26f
            particles.add(
                ParticleSim(
                    x = x + (rng.nextFloat() - 0.5f) * spread,
                    y = y + rng.nextFloat() * 0.08f,
                    z = z + (rng.nextFloat() - 0.5f) * spread,
                    vx = cos(a) * s,
                    vy = 0.25f + rng.nextFloat() * 0.55f,
                    vz = sin(a) * s,
                    life = life,
                    maxLife = life,
                    size = size * (0.75f + rng.nextFloat() * 0.5f),
                    r = r, g = g, b = b,
                    gravity = 0.15f,
                    kind = ParticleKind.DUST,
                    alpha = alpha,
                    drag = 3.2f,
                    growRate = 1.35f
                )
            )
        }
    }

    private fun spawnSmokePuff(x: Float, y: Float, z: Float, dirX: Float, dirZ: Float, count: Int) {
        if (particles.size > 160) return
        repeat(count) {
            val life = 0.28f + rng.nextFloat() * 0.20f
            val s = 0.6f + rng.nextFloat() * 1.1f
            particles.add(
                ParticleSim(
                    x = x, y = y, z = z,
                    vx = dirX * s + (rng.nextFloat() - 0.5f) * 0.6f,
                    vy = 0.35f + rng.nextFloat() * 0.5f,
                    vz = dirZ * s + (rng.nextFloat() - 0.5f) * 0.6f,
                    life = life, maxLife = life,
                    size = 0.18f + rng.nextFloat() * 0.12f,
                    r = 0.66f, g = 0.63f, b = 0.58f,
                    gravity = -0.25f,
                    kind = ParticleKind.SMOKE,
                    alpha = 0.30f,
                    drag = 3.5f,
                    growRate = 1.5f
                )
            )
        }
    }

    private fun spawnSparks(x: Float, y: Float, z: Float, dirX: Float, dirZ: Float, count: Int, speed: Float) {
        if (particles.size > 160) return
        repeat(count) {
            val life = 0.10f + rng.nextFloat() * 0.12f
            val spreadA = (rng.nextFloat() - 0.5f) * 1.8f
            val baseA = if (abs(dirX) + abs(dirZ) > 0.05f) atan2(dirZ, dirX) else rng.nextFloat() * 6.283f
            val a = baseA + spreadA
            val s = speed * (0.55f + rng.nextFloat() * 0.55f)
            particles.add(
                ParticleSim(
                    x = x, y = y, z = z,
                    vx = cos(a) * s,
                    vy = 1.4f + rng.nextFloat() * 2.6f,
                    vz = sin(a) * s,
                    life = life, maxLife = life,
                    size = 0.032f + rng.nextFloat() * 0.02f,
                    r = 0.96f, g = 0.72f, b = 0.34f,
                    gravity = 10.5f,
                    kind = ParticleKind.SPARK,
                    alpha = 0.85f,
                    drag = 1.2f,
                    growRate = 0f
                )
            )
        }
    }

    private fun spawnBloodSpray(x: Float, y: Float, z: Float, dirX: Float, dirZ: Float, count: Int, speed: Float) {
        if (particles.size > 160) return
        val hasDir = abs(dirX) + abs(dirZ) > 0.05f
        val baseA = if (hasDir) atan2(dirZ, dirX) else 0f
        repeat(count) {
            val a = if (hasDir) baseA + (rng.nextFloat() - 0.5f) * 1.4f else rng.nextFloat() * 6.283f
            val s = speed * (0.40f + rng.nextFloat() * 0.65f)
            val life = 0.22f + rng.nextFloat() * 0.22f
            particles.add(
                ParticleSim(
                    x = x, y = y, z = z,
                    vx = cos(a) * s,
                    vy = 1.2f + rng.nextFloat() * 2.2f,
                    vz = sin(a) * s,
                    life = life, maxLife = life,
                    size = 0.045f + rng.nextFloat() * 0.035f,
                    r = 0.44f + rng.nextFloat() * 0.12f, g = 0.06f, b = 0.05f,
                    gravity = 11.5f,
                    kind = ParticleKind.BLOOD,
                    alpha = 0.88f,
                    drag = 1.0f,
                    growRate = 0f
                )
            )
        }
    }

    private fun spawnSplinters(x: Float, y: Float, z: Float, count: Int) {
        if (particles.size > 160) return
        repeat(count) {
            val a = rng.nextFloat() * 6.283f
            val s = 1.8f + rng.nextFloat() * 2.4f
            val life = 0.30f + rng.nextFloat() * 0.28f
            particles.add(
                ParticleSim(
                    x = x, y = y, z = z,
                    vx = cos(a) * s,
                    vy = 1.8f + rng.nextFloat() * 2.6f,
                    vz = sin(a) * s,
                    life = life, maxLife = life,
                    size = 0.065f + rng.nextFloat() * 0.045f,
                    r = 0.38f + rng.nextFloat() * 0.12f,
                    g = 0.24f + rng.nextFloat() * 0.08f,
                    b = 0.13f,
                    gravity = 10.5f,
                    kind = ParticleKind.SPLINTER,
                    alpha = 1f,
                    drag = 1.1f,
                    growRate = 0f
                )
            )
        }
    }

    private fun spawnStoneChips(x: Float, y: Float, z: Float, dirX: Float, dirZ: Float, count: Int) {
        if (particles.size > 160) return
        val hasDir = abs(dirX) + abs(dirZ) > 0.05f
        val baseA = if (hasDir) atan2(dirZ, dirX) else 0f
        repeat(count) {
            val a = if (hasDir) baseA + (rng.nextFloat() - 0.5f) * 1.9f else rng.nextFloat() * 6.283f
            val s = 1.4f + rng.nextFloat() * 2.2f
            val life = 0.28f + rng.nextFloat() * 0.26f
            val shade = 0.42f + rng.nextFloat() * 0.18f
            particles.add(
                ParticleSim(
                    x = x, y = y, z = z,
                    vx = cos(a) * s,
                    vy = 1.5f + rng.nextFloat() * 2.4f,
                    vz = sin(a) * s,
                    life = life, maxLife = life,
                    size = 0.048f + rng.nextFloat() * 0.032f,
                    r = shade,
                    g = shade * 0.96f,
                    b = shade * 0.90f,
                    gravity = 11.8f,
                    kind = ParticleKind.STONE,
                    alpha = 1f,
                    drag = 1.0f,
                    growRate = 0f
                )
            )
        }
    }

    private fun spawnHealMist(x: Float, y: Float, z: Float, count: Int) {
        if (particles.size > 160) return
        repeat(count) {
            val a = rng.nextFloat() * 6.283f
            val rOff = rng.nextFloat() * 0.26f
            val life = 0.45f + rng.nextFloat() * 0.25f
            particles.add(
                ParticleSim(
                    x = x + cos(a) * rOff,
                    y = y + (rng.nextFloat() - 0.5f) * 0.3f,
                    z = z + sin(a) * rOff,
                    vx = cos(a) * 0.25f,
                    vy = 0.75f + rng.nextFloat() * 0.55f,
                    vz = sin(a) * 0.25f,
                    life = life, maxLife = life,
                    size = 0.18f + rng.nextFloat() * 0.10f,
                    r = 0.68f, g = 0.26f, b = 0.20f,
                    gravity = -0.35f,
                    kind = ParticleKind.MIST,
                    alpha = 0.24f,
                    drag = 2.0f,
                    growRate = 0.8f
                )
            )
        }
    }

    private fun spawnGroundDecal(x: Float, z: Float, radius: Float, r: Float, g: Float, b: Float, maxAlpha: Float, life: Float) {
        if (groundDecals.size >= 24) groundDecals.removeAt(0)
        groundDecals.add(
            GroundDecalSim(
                x = x, z = z,
                radius = radius,
                yaw = rng.nextFloat() * 6.283f,
                r = r, g = g, b = b,
                maxAlpha = maxAlpha,
                life = life,
                maxLife = life
            )
        )
    }

    private data class ComboStepSpec(
        val durMult: Float,
        val rangeMult: Float,
        val arcDeg: Float,
        val lungeMult: Float,
        val delayFrac: Float,
        val contactFrac: Float,
        val lifeFrac: Float,
        val tiltDeg: Float,
        val height: Float,
        val reverse: Boolean,
        val isThrust: Boolean,
        val fullCircle: Boolean,
        val swingAudio: AudioEvent,
        val hitAudio: AudioEvent,
        val slamFrac: Float = 0f
    )

    private fun comboSpecFor(wpn: WeaponKind, step: Int, swordVariant: Int = 0): ComboStepSpec = when (wpn) {
        // Left-hand weapon combos: forehand sweeps L->R (reverse=false), backhand sweeps R->L (reverse=true).
        // Sword features 3 distinct variations (0=Classical Guard, 1=Wide Cleaver, 2=Crisp Duelist), all strictly:
        // Hit 1: descending mid-torso L->R, Hit 2: chained descending mid-torso R->L, Hit 3: chained overhead cleave.
        WeaponKind.SWORD -> when (swordVariant.mod(3)) {
            0 -> when (step) {
                0 -> ComboStepSpec(0.95f, 1.00f, 82f, 1.00f, 0.26f, 0.36f, 0.24f, -18f, 1.00f, false, false, false, AudioEvent.SWING_SWORD, AudioEvent.HIT_SWORD)
                1 -> ComboStepSpec(0.92f, 1.02f, 86f, 1.00f, 0.25f, 0.35f, 0.24f, 18f, 0.98f, true, false, false, AudioEvent.SWING_SWORD, AudioEvent.HIT_SWORD)
                else -> ComboStepSpec(1.02f, 1.18f, 72f, 1.12f, 0.36f, 0.47f, 0.22f, 82f, 1.06f, true, false, false, AudioEvent.SWING_AXE, AudioEvent.HIT_SWORD, slamFrac = 0.56f)
            }
            1 -> when (step) {
                0 -> ComboStepSpec(0.98f, 1.04f, 92f, 1.02f, 0.28f, 0.38f, 0.25f, -24f, 1.00f, false, false, false, AudioEvent.SWING_SWORD, AudioEvent.HIT_SWORD)
                1 -> ComboStepSpec(0.96f, 1.06f, 96f, 1.02f, 0.27f, 0.37f, 0.25f, 22f, 0.97f, true, false, false, AudioEvent.SWING_SWORD, AudioEvent.HIT_SWORD)
                else -> ComboStepSpec(1.06f, 1.22f, 78f, 1.15f, 0.38f, 0.49f, 0.23f, 72f, 1.08f, true, false, false, AudioEvent.SWING_AXE, AudioEvent.HIT_SWORD, slamFrac = 0.58f)
            }
            else -> when (step) {
                0 -> ComboStepSpec(0.90f, 0.98f, 76f, 1.00f, 0.23f, 0.33f, 0.23f, -14f, 1.02f, false, false, false, AudioEvent.SWING_SWORD, AudioEvent.HIT_SWORD)
                1 -> ComboStepSpec(0.88f, 1.00f, 80f, 1.02f, 0.22f, 0.32f, 0.23f, 14f, 1.00f, true, false, false, AudioEvent.SWING_SWORD, AudioEvent.HIT_SWORD)
                else -> ComboStepSpec(1.00f, 1.16f, 68f, 1.18f, 0.34f, 0.45f, 0.22f, 88f, 1.10f, true, false, false, AudioEvent.SWING_AXE, AudioEvent.HIT_SWORD, slamFrac = 0.54f)
            }
        }
        WeaponKind.SABER -> when (step) {
            0 -> ComboStepSpec(0.86f, 1.00f, 105f, 1.02f, 0.22f, 0.32f, 0.23f, -10f, 0.96f, false, false, false, AudioEvent.SWING_SABER, AudioEvent.HIT_SABER)
            1 -> ComboStepSpec(0.84f, 1.02f, 110f, 1.04f, 0.21f, 0.31f, 0.23f, 26f, 0.94f, true, false, false, AudioEvent.SWING_SABER, AudioEvent.HIT_SABER)
            else -> ComboStepSpec(0.88f, 1.18f, 210f, 1.18f, 0.24f, 0.38f, 0.26f, 0f, 0.98f, false, false, true, AudioEvent.SWING_SABER, AudioEvent.HIT_SABER)
        }
        WeaponKind.MACE -> when (step) {
            0 -> ComboStepSpec(1.08f, 1.00f, 108f, 0.96f, 0.32f, 0.43f, 0.25f, -8f, 0.96f, false, false, false, AudioEvent.SWING_MACE, AudioEvent.HIT_MACE)
            1 -> ComboStepSpec(1.06f, 1.00f, 102f, 0.98f, 0.30f, 0.41f, 0.25f, 28f, 0.94f, true, false, false, AudioEvent.SWING_MACE, AudioEvent.HIT_MACE)
            else -> ComboStepSpec(1.14f, 1.12f, 92f, 1.05f, 0.38f, 0.48f, 0.22f, 78f, 1.06f, true, false, false, AudioEvent.SWING_MACE, AudioEvent.HIT_MACE, slamFrac = 0.54f)
        }
        WeaponKind.AXE -> when (step) {
            0 -> ComboStepSpec(1.12f, 1.00f, 118f, 0.98f, 0.33f, 0.44f, 0.25f, -24f, 0.98f, false, false, false, AudioEvent.SWING_AXE, AudioEvent.HIT_AXE)
            1 -> ComboStepSpec(1.10f, 1.04f, 145f, 1.00f, 0.31f, 0.42f, 0.26f, -4f, 0.95f, true, false, false, AudioEvent.SWING_AXE, AudioEvent.HIT_AXE)
            else -> ComboStepSpec(1.18f, 1.15f, 100f, 1.08f, 0.40f, 0.50f, 0.22f, 80f, 1.08f, true, false, false, AudioEvent.SWING_AXE, AudioEvent.HIT_AXE, slamFrac = 0.56f)
        }
        WeaponKind.HALBERD -> when (step) {
            0 -> ComboStepSpec(1.02f, 1.18f, 48f, 1.15f, 0.28f, 0.39f, 0.22f, 0f, 1.02f, false, true, false, AudioEvent.SWING_THRUST, AudioEvent.HIT_HALBERD)
            1 -> ComboStepSpec(1.12f, 1.08f, 135f, 0.96f, 0.34f, 0.45f, 0.26f, -5f, 0.98f, true, false, false, AudioEvent.SWING_HALBERD, AudioEvent.HIT_HALBERD)
            else -> ComboStepSpec(1.18f, 1.14f, 86f, 1.06f, 0.40f, 0.50f, 0.22f, 76f, 1.08f, true, false, false, AudioEvent.SWING_HALBERD, AudioEvent.HIT_HALBERD, slamFrac = 0.56f)
        }
    }

    private fun spawnText(x: Float, y: Float, z: Float, text: String, kind: FloatingTextKind, scale: Float = 1f) {
        if (worldTexts.size > 24) worldTexts.removeAt(0)
        worldTexts.add(FloatingWorldText(nextId++, text, kind, x, y, z, 0.85f, 0.85f, scale))
    }

    private fun computeInteractPromptInternal(): InteractPrompt? {
        // Priority 1: Gear drop
        val nearGear = lootDrops
            .filter { it.kind == LootKind.GEAR && it.item != null }
            .minByOrNull { hypot(it.x - hero.x, it.z - hero.z) }
        if (nearGear != null && hypot(nearGear.x - hero.x, nearGear.z - hero.z) <= 1.65f) {
            return InteractPrompt.PickupGear(nearGear.id, nearGear.item!!)
        }
        // Priority 2: Light hero's own torch from any lit map torch on Level 1 (within 1.5 cells)
        if (floor.level1 != null && !hero.hasTorch) {
            val lightRad = LEVEL1_CONFIG.torchPickupRadiusMeters
            val nearTorch = floor.braziers
                .filter { it.lit }
                .minByOrNull { hypot(it.x - hero.x, it.z - hero.z) }
            if (nearTorch != null && hypot(nearTorch.x - hero.x, nearTorch.z - hero.z) <= lightRad) {
                return InteractPrompt.LightTorch(nearTorch.x, nearTorch.z)
            }
        }
        // Priority 3: Chests (yard or storehouse)
        val nearChest = floor.chests
            .filter { !it.opened }
            .minByOrNull { hypot(it.x - hero.x, it.z - hero.z) }
        if (nearChest != null && hypot(nearChest.x - hero.x, nearChest.z - hero.z) <= 1.75f) {
            return InteractPrompt.OpenChest(nearChest.id, nearChest.guaranteedNextLevel)
        }
        // Priority 4: Stairs down (legacy dungeon floors only; Level 1 triggers automatically at crypt stair bottom)
        if (floor.level1 == null && hypot(floor.stairsX - hero.x, floor.stairsZ - hero.z) <= 1.65f) {
            val bossAlive = floor.enemies.any { it.kind.isBoss }
            return InteractPrompt.DescendStairs(floor.floorNumber + 1, lockedByBoss = bossAlive)
        }
        return null
    }

    fun buildHudSnapshot(
        drawCalls: Int = 0,
        vramMiB: Float = 0f,
        includeLevel1Debug: Boolean = false,
        insideBuilding: Boolean = false,
        cryptRoofHide: Float = 0f,
        storeRoofHide: Float = 0f,
        activeCutRInner: Float = 0f,
        activeCutROuter: Float = 0f,
        perfMetrics: com.example.model.PerfMetricsSnapshot? = null,
        projectToScreen: (wx: Float, wy: Float, wz: Float) -> Pair<Float, Float>?
    ): HudSnapshot {
        val outXY = FloatArray(2)
        return buildHudSnapshot(
            drawCalls = drawCalls,
            vramMiB = vramMiB,
            includeLevel1Debug = includeLevel1Debug,
            insideBuilding = insideBuilding,
            cryptRoofHide = cryptRoofHide,
            storeRoofHide = storeRoofHide,
            activeCutRInner = activeCutRInner,
            activeCutROuter = activeCutROuter,
            perfMetrics = perfMetrics,
            projectOutXY = outXY,
            projectInto = { wx, wy, wz, dst ->
                val p = projectToScreen(wx, wy, wz)
                if (p != null) {
                    dst[0] = p.first
                    dst[1] = p.second
                    true
                } else {
                    false
                }
            }
        )
    }

    fun buildHudSnapshot(
        fps: Int = 0,
        drawCalls: Int = 0,
        vramMiB: Float = 0f,
        includeLevel1Debug: Boolean = false,
        includePerfMetrics: Boolean = false,
        insideBuilding: Boolean = false,
        cryptRoofHide: Float = 0f,
        storeRoofHide: Float = 0f,
        activeCutRInner: Float = 0f,
        activeCutROuter: Float = 0f,
        perfMetrics: com.example.model.PerfMetricsSnapshot? = null,
        projectOutXY: FloatArray,
        projectInto: (wx: Float, wy: Float, wz: Float, outXY: FloatArray) -> Boolean
    ): HudSnapshot {
        hasLastHudSignature = false
        return buildHudSnapshotIfChanged(
            fps = fps,
            drawCalls = drawCalls,
            vramMiB = vramMiB,
            includeLevel1Debug = includeLevel1Debug,
            includePerfMetrics = includePerfMetrics || perfMetrics != null,
            insideBuilding = insideBuilding,
            cryptRoofHide = cryptRoofHide,
            storeRoofHide = storeRoofHide,
            activeCutRInner = activeCutRInner,
            activeCutROuter = activeCutROuter,
            perfMetrics = perfMetrics,
            projectOutXY = projectOutXY,
            projectInto = projectInto
        )!!
    }

    fun buildHudSnapshotIfChanged(
        fps: Int = 0,
        drawCalls: Int = 0,
        vramMiB: Float = 0f,
        includeLevel1Debug: Boolean = false,
        includePerfMetrics: Boolean = false,
        insideBuilding: Boolean = false,
        cryptRoofHide: Float = 0f,
        storeRoofHide: Float = 0f,
        activeCutRInner: Float = 0f,
        activeCutROuter: Float = 0f,
        perfMetrics: com.example.model.PerfMetricsSnapshot? = null,
        projectOutXY: FloatArray,
        projectInto: (wx: Float, wy: Float, wz: Float, outXY: FloatArray) -> Boolean
    ): HudSnapshot? = synchronized(lock) {
        val reuseLists = perfHudThrottle
        val slot = hudPoolSlot
        val projectedTexts = if (reuseLists) projectedTextsPool[slot].also { it.clear() } else ArrayList(worldTexts.size)
        for (i in worldTexts.indices) {
            val t = worldTexts[i]
            if (!projectInto(t.x, t.y, t.z, projectOutXY)) continue
            projectedTexts.add(
                FloatingTextItem(
                    id = t.id,
                    text = t.text,
                    kind = t.kind,
                    screenX = projectOutXY[0],
                    screenY = projectOutXY[1],
                    alpha = (t.life / t.maxLife).coerceIn(0f, 1f),
                    scale = t.scale
                )
            )
        }

        val bars = if (reuseLists) enemyBarsPool[slot].also { it.clear() } else ArrayList(12)
        for (i in floor.enemies.indices) {
            val e = floor.enemies[i]
            if (e.kind.isBoss) continue
            if (e.hp >= e.maxHp && !e.aggroed) continue
            val dx = e.x - hero.x
            val dz = e.z - hero.z
            if (dx * dx + dz * dz > 11.5f * 11.5f) continue
            if (!projectInto(e.x, 1.55f * e.kind.scale, e.z, projectOutXY)) continue
            bars.add(
                EnemyBarItem(
                    id = e.id,
                    screenX = projectOutXY[0],
                    screenY = projectOutXY[1],
                    hpFraction = (e.hp / e.maxHp).coerceIn(0f, 1f),
                    isElite = e.kind.isElite,
                    stunned = e.state == EnemyAiState.STUNNED,
                    bleeding = e.bleedTimer > 0f
                )
            )
        }

        val boss = floor.enemies.firstOrNull { it.kind.isBoss && it.aggroed }
            ?: floor.enemies.firstOrNull { it.kind.isBoss && hypot(it.x - hero.x, it.z - hero.z) < 12f }
        val target = if (boss == null) floor.enemies.firstOrNull { it.id == lastHitEnemyId } else null

        if (reuseLists && !includeLevel1Debug && !includePerfMetrics) {
            var sig = 17L
            sig = sig * 31L + floor.floorNumber
            sig = sig * 31L + fps
            sig = sig * 31L + level
            sig = sig * 31L + xp
            sig = sig * 31L + (hero.hp * 2f).toInt()
            sig = sig * 31L + (hero.stamina * 2f).toInt()
            sig = sig * 31L + hero.flaskCharges
            sig = sig * 31L + runGold
            sig = sig * 31L + runIron
            sig = sig * 31L + kills
            sig = sig * 31L + floor.enemies.size
            sig = sig * 31L + bag.size
            sig = sig * 31L + (hero.dashCooldown * 20f).toInt()
            sig = sig * 31L + (hero.skillCooldown * 20f).toInt()
            sig = sig * 31L + (hero.cryCooldown * 20f).toInt()
            sig = sig * 31L + (hero.cryActiveTimer * 20f).toInt()
            sig = sig * 31L + (if (hero.isBlocking) 1 else 0)
            sig = sig * 31L + (if (hero.torchActive) 2 else 0)
            sig = sig * 31L + (if (hero.parryWindowTimer > 0f) 4 else 0)
            sig = sig * 31L + (if (hero.dashTimer > 0f) 8 else 0)
            sig = sig * 31L + (boss?.hp?.toInt() ?: -1)
            sig = sig * 31L + (target?.hp?.toInt() ?: -1)
            sig = sig * 31L + (damageFlashAlpha * 30f).toInt()
            sig = sig * 31L + (toastMessage?.hashCode() ?: 0)
            sig = sig * 31L + pendingLevelQueue.size
            sig = sig * 31L + projectedTexts.size
            for (i in projectedTexts.indices) {
                val pt = projectedTexts[i]
                sig = sig * 31L + pt.id + (pt.screenX * 100f).toInt() + (pt.screenY * 100f).toInt()
            }
            sig = sig * 31L + bars.size
            for (i in bars.indices) {
                val b = bars[i]
                sig = sig * 31L + b.id + (b.hpFraction * 100f).toInt() + (b.screenX * 100f).toInt() + (b.screenY * 100f).toInt()
            }
            sig = sig * 31L + (hero.level1FadeAlpha * 30f).toInt()
            sig = sig * 31L + (if (hero.level1PrototypeEnded) 1 else 0)
            sig = sig * 31L + (computeInteractPromptInternal()?.hashCode() ?: 0)
            if (hasLastHudSignature && sig == lastHudSignature) {
                return@synchronized null
            }
            lastHudSignature = sig
            hasLastHudSignature = true
        } else {
            hasLastHudSignature = false
        }

        if (reuseLists) {
            hudPoolSlot = slot xor 1
        }

        val dashCdMax = tuning.dashCooldown.coerceAtLeast(0.01f)
        val skillCdMax = (origin.skillCooldown * stats.cooldownMult).coerceAtLeast(0.01f)
        val cryCdMax = (tuning.warCryCooldownSec * stats.cooldownMult).coerceAtLeast(0.01f)
        val cryDurMax = tuning.warCryDurationSec.coerceAtLeast(0.01f)
        val l1 = floor.level1
        val debugSnap = if (includeLevel1Debug && l1 != null) {
            val horizCount = l1.graveBlocks.count { it.orientation == GraveOrientation.HORIZONTAL }
            val vertCount = l1.graveBlocks.size - horizCount
            val houndsTotal = floor.enemies.count { it.kind == EnemyKind.HOUND }
            val diggersTotal = floor.enemies.count { it.kind == EnemyKind.GRAVEDIGGER }
            val totalEnemies = floor.enemies.size
            val area = l1.mapMetersW * l1.mapMetersH
            val density = if (area > 0f) (totalEnemies / (area / 1000f)) else 0f
            val houndPacks = if (houndsTotal > 0) ((houndsTotal + 1) / 2).coerceAtLeast(1) else 0
            com.example.model.Level1DebugSnapshot(
                seed = l1.seed,
                gridWidth = l1.gridWidth,
                gridHeight = l1.gridHeight,
                mapMetersW = l1.mapMetersW,
                mapMetersH = l1.mapMetersH,
                mapAreaM2 = area,
                graveOrientationsSummary = "H:$horizCount / V:$vertCount",
                cryptCellX = l1.crypt.cellX,
                cryptCellY = l1.crypt.cellY,
                storehouseCellX = l1.storehouse.cellX,
                storehouseCellY = l1.storehouse.cellY,
                houndPacksCount = houndPacks,
                totalHounds = houndsTotal,
                gravediggersCount = diggersTotal,
                totalEnemies = totalEnemies,
                cratesCount = floor.props.size,
                chestsCount = floor.chests.size,
                graveBlocksCount = l1.graveBlocks.size,
                treesCount = l1.trees.size,
                enemyDensityPer1000m2 = density,
                levelTimerSec = hero.level1ElapsedSec,
                drawCalls = drawCalls,
                vramMiB = vramMiB,
                insideBuilding = insideBuilding,
                cryptRoofHide = cryptRoofHide,
                storeRoofHide = storeRoofHide,
                activeCutRInner = activeCutRInner,
                activeCutROuter = activeCutROuter
            )
        } else null

        HudSnapshot(
            floor = floor.floorNumber,
            biomeTitle = floor.biome.title,
            origin = origin,
            level = level,
            xp = xp,
            xpToNext = xpToNext,
            hp = hero.hp.coerceAtLeast(0f),
            maxHp = stats.maxHp,
            stamina = hero.stamina,
            maxStamina = stats.maxStamina,
            flaskCharges = hero.flaskCharges,
            maxFlasks = stats.maxFlasks,
            runGold = runGold,
            runIron = runIron,
            kills = kills,
            enemiesRemaining = floor.enemies.size,
            bagCount = bag.size,
            bagCapacity = BAG_CAPACITY,
            dashCooldownFrac = (hero.dashCooldown / dashCdMax).coerceIn(0f, 1f),
            skillCooldownFrac = (hero.skillCooldown / skillCdMax).coerceIn(0f, 1f),
            cryCooldownFrac = (hero.cryCooldown / cryCdMax).coerceIn(0f, 1f),
            cryActiveFrac = (hero.cryActiveTimer / cryDurMax).coerceIn(0f, 1f),
            canAffordDash = hero.stamina >= stats.dashCost,
            canAffordSkill = hero.stamina >= origin.skillStaminaCost,
            canAffordAttack = hero.stamina >= attackStaminaCostFor(hero.comboStep, tuning) && hero.flaskAnimTimer <= 0f && !hero.isBlocking,
            parryModeActive = origin == HeroOrigin.MAN_AT_ARMS && hero.skillCooldown > 0f && equippedOffhand != null && !hero.torchActive,
            isBlocking = hero.isBlocking,
            parryWindowActive = hero.isBlocking && hero.parryWindowTimer > 0f,
            canAffordParry = hero.stamina >= PARRY_STAMINA_COST,
            bossName = boss?.displayName,
            bossHpFrac = boss?.let { (it.hp / it.maxHp).coerceIn(0f, 1f) } ?: 0f,
            bossMaxHp = boss?.maxHp?.roundToInt() ?: 0,
            bossHp = boss?.hp?.roundToInt()?.coerceAtLeast(0) ?: 0,
            targetName = target?.displayName,
            targetHpFrac = target?.let { (it.hp / it.maxHp).coerceIn(0f, 1f) } ?: 0f,
            interactPrompt = computeInteractPromptInternal(),
            floatingTexts = projectedTexts,
            enemyBars = bars,
            damageFlashAlpha = damageFlashAlpha,
            comboStep = hero.comboStep,
            toastMessage = toastMessage,
            hasPendingLevelUp = pendingLevelQueue.isNotEmpty(),
            heroX = hero.x,
            heroZ = hero.z,
            heroSpeed = hero.currentSpeed,
            isDashing = hero.dashTimer > 0f,
            touchingWall = hero.touchingWall,
            hasTorch = hero.hasTorch,
            torchActive = hero.torchActive,
            torchSwapFrac = (hero.torchSwapTimer / LEVEL1_CONFIG.torchSwapDurationSec).coerceIn(0f, 1f),
            isLevel1PrototypeEnded = hero.level1PrototypeEnded,
            level1FadeAlpha = hero.level1FadeAlpha,
            level1Debug = debugSnap,
            perfMetrics = if (includePerfMetrics) perfMetrics else null,
            fps = fps
        )
    }

    private fun refreshFenceNeighbors(broken: ObstacleSim) {
        val bx = broken.gridX
        val by = broken.gridY
        for (i in floor.obstacles.indices) {
            val nb = floor.obstacles[i]
            if (!nb.alive || nb.gridX < 0) continue
            if (nb.kind != ObstacleKind.WOOD_FENCE && nb.kind != ObstacleKind.IRON_FENCE) continue
            val dx = nb.gridX - bx
            val dy = nb.gridY - by
            if (dx == 0 && dy == -1) nb.fenceMask = nb.fenceMask and ObstacleSim.FENCE_S.inv()
            else if (dx == 0 && dy == 1) nb.fenceMask = nb.fenceMask and ObstacleSim.FENCE_N.inv()
            else if (dx == -1 && dy == 0) nb.fenceMask = nb.fenceMask and ObstacleSim.FENCE_E.inv()
            else if (dx == 1 && dy == 0) nb.fenceMask = nb.fenceMask and ObstacleSim.FENCE_W.inv()
        }
    }

    /**
     * Melee auto-aim candidate selector (v1.2.1):
     * - Radius = hitRange + 1 cell.
     * - Living hostile NPCs only (destructibles never selected).
     * - Joystick deflected -> closest angular match within +-45 deg cone.
     * - Otherwise (or none in cone) -> lowest current absolute HP (ties -> nearest).
     */
    private fun findAutoAimTarget(hitRange: Float, hasStick: Boolean, stickDirX: Float, stickDirZ: Float): EnemySim? {
        val aimRad = hitRange + LEVEL1_CONFIG.autoAimExtraRangeCells * floor.cellSizeMeters
        val coneHalfRad = LEVEL1_CONFIG.autoAimConeHalfDeg * (PI.toFloat() / 180f)
        val cosThreshold = cos(coneHalfRad)
        var bestStickEnemy: EnemySim? = null
        var bestStickDot = -2f
        var bestStickDist = Float.MAX_VALUE
        var bestHpEnemy: EnemySim? = null
        var bestHp = Float.MAX_VALUE
        var bestHpDist = Float.MAX_VALUE

        for (i in floor.enemies.indices) {
            val e = floor.enemies[i]
            if (e.hp <= 0f) continue
            val dx = e.x - hero.x
            val dz = e.z - hero.z
            val d = hypot(dx, dz)
            if (d > aimRad + e.kind.radius) continue

            if (hasStick && d > 0.001f) {
                val dot = (dx * stickDirX + dz * stickDirZ) / d
                if (dot >= cosThreshold) {
                    if (dot > bestStickDot + 0.0005f || (abs(dot - bestStickDot) <= 0.0005f && d < bestStickDist)) {
                        bestStickDot = dot
                        bestStickDist = d
                        bestStickEnemy = e
                    }
                }
            }
            if (e.hp < bestHp - 0.001f || (abs(e.hp - bestHp) <= 0.001f && d < bestHpDist)) {
                bestHp = e.hp
                bestHpDist = d
                bestHpEnemy = e
            }
        }
        return bestStickEnemy ?: bestHpEnemy
    }

    /** Current melee auto-aim radius in meters (used by debug overlay). */
    fun currentAutoAimRadiusMeters(): Float {
        val wpn = equippedWeapon.weaponKind ?: WeaponKind.SWORD
        val effRange = (wpn.range + stats.polearmBraceStacks * 0.25f) * tuning.meleeRangeFactor
        return effRange + LEVEL1_CONFIG.autoAimExtraRangeCells * floor.cellSizeMeters
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a
        while (r > PI) r -= (2 * PI).toFloat()
        while (r < -PI) r += (2 * PI).toFloat()
        return r
    }

    private fun startLunge(fx: Float, fz: Float, dist: Float) {
        if (dist > 0.001f) {
            val dur = 0.10f
            hero.lungeTimer = dur
            hero.lungeDirX = fx
            hero.lungeDirZ = fz
            hero.lungeSpeed = dist / dur
        } else {
            hero.lungeTimer = 0f
            hero.lungeSpeed = 0f
        }
    }

    private fun moveVelocityToward(targetVx: Float, targetVz: Float, maxDelta: Float) {
        val dvx = targetVx - hero.vx
        val dvz = targetVz - hero.vz
        val dist = hypot(dvx, dvz)
        if (dist <= maxDelta || dist < 0.00001f) {
            hero.vx = targetVx
            hero.vz = targetVz
        } else {
            val s = maxDelta / dist
            hero.vx += dvx * s
            hero.vz += dvz * s
        }
    }

    private fun stepAngleToward(cur: Float, target: Float, maxStep: Float): Float {
        val diff = normalizeAngle(target - cur)
        return if (abs(diff) <= maxStep) target else cur + if (diff > 0f) maxStep else -maxStep
    }

    private fun lerpAngle(a: Float, b: Float, t: Float): Float = a + normalizeAngle(b - a) * t

    private fun pointNearSegment(px: Float, pz: Float, ax: Float, az: Float, bx: Float, bz: Float): Float {
        val abx = bx - ax
        val abz = bz - az
        val lenSq = abx * abx + abz * abz
        if (lenSq < 0.0001f) return hypot(px - ax, pz - az)
        val t = (((px - ax) * abx + (pz - az) * abz) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + abx * t), pz - (az + abz * t))
    }
}
