package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundSynth
import com.example.data.ActiveRunEntity
import com.example.data.AppDatabase
import com.example.data.AppSettingsEntity
import com.example.data.DevTuningRepository
import com.example.data.GameRepository
import com.example.data.PlayerProfileEntity
import com.example.data.RunRecordEntity
import com.example.game.DungeonSimulation
import com.example.game.InputState
import com.example.model.ActiveRunData
import com.example.model.AnvilState
import com.example.model.AudioEvent
import com.example.model.DevTuningCategory
import com.example.model.DevTuningConfig
import com.example.model.ForgeUpgradeType
import com.example.model.ForgeUpgradeUi
import com.example.model.GameOverlay
import com.example.model.HeroOrigin
import com.example.model.HudSnapshot
import com.example.model.LevelUpOffer
import com.example.model.PerkId
import com.example.model.RunSummaryData
import com.example.model.ScreenRoute
import com.example.model.StatAttribute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GameViewModel(application: Application) : AndroidViewModel(application), DungeonSimulation.Listener {
    private val repository = GameRepository(AppDatabase.getInstance(application).gameDao())
    private val tuningRepository = DevTuningRepository(application)
    private val soundSynth = SoundSynth(application)
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    val inputState = InputState()
    val simulation = DungeonSimulation(inputState).apply {
        listener = this@GameViewModel
        paused = true
    }

    @Volatile
    private var hapticsEnabled = true
    private var isStartingRun = false

    private val _route = MutableStateFlow(ScreenRoute.SANDBOX)
    val route: StateFlow<ScreenRoute> = _route.asStateFlow()

    private val _hud = MutableStateFlow(HudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    private val _overlay = MutableStateFlow<GameOverlay>(GameOverlay.None)
    val overlay: StateFlow<GameOverlay> = _overlay.asStateFlow()

    private val _anvilNotice = MutableStateFlow<String?>(null)
    val anvilNotice: StateFlow<String?> = _anvilNotice.asStateFlow()

    private val _devTuning = MutableStateFlow(tuningRepository.load())
    val devTuning: StateFlow<DevTuningConfig> = _devTuning.asStateFlow()

    private val _devMenuOpen = MutableStateFlow(false)
    val devMenuOpen: StateFlow<Boolean> = _devMenuOpen.asStateFlow()

    val profile: StateFlow<PlayerProfileEntity> = repository.profile.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerProfileEntity()
    )

    val upgradeUiList: StateFlow<List<ForgeUpgradeUi>> = combine(
        repository.profile,
        repository.upgradeLevels
    ) { prof, levels ->
        ForgeUpgradeType.entries.map { type ->
            val lvl = levels[type] ?: 0
            val maxed = lvl >= type.maxLevel
            val nextGold = if (maxed) 0 else type.goldCostFor(lvl + 1)
            val nextIron = if (maxed) 0 else type.ironCostFor(lvl + 1)
            ForgeUpgradeUi(
                type = type,
                level = lvl,
                nextGoldCost = nextGold,
                nextIronCost = nextIron,
                canAfford = !maxed && prof.gold >= nextGold && prof.iron >= nextIron,
                isMaxed = maxed
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val runRecords: StateFlow<List<RunRecordEntity>> = repository.runRecords.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val activeRunMeta: StateFlow<ActiveRunEntity?> = repository.activeRunMeta.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), null
    )

    val settings: StateFlow<AppSettingsEntity> = repository.settings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettingsEntity()
    )

    init {
        simulation.updateTuning(_devTuning.value)
        simulation.startSandbox()
        _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
        viewModelScope.launch {
            repository.settings.collect { s ->
                soundSynth.enabled = s.sfxEnabled
                soundSynth.volume = s.sfxVolume
                hapticsEnabled = s.hapticsEnabled
            }
        }
    }

    fun openSandbox() {
        _devMenuOpen.value = false
        _overlay.value = GameOverlay.None
        simulation.startSandbox()
        _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
        _route.value = ScreenRoute.SANDBOX
    }

    fun resetSandbox() {
        simulation.resetSandbox()
        _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
    }

    fun exitSandboxToCamp() {
        inputState.clearAll()
        simulation.paused = true
        _devMenuOpen.value = false
        _overlay.value = GameOverlay.None
        _route.value = ScreenRoute.CAMP
    }

    fun openDevMenu() {
        inputState.clearAll()
        _devMenuOpen.value = true
    }

    fun closeDevMenu() {
        _devMenuOpen.value = false
    }

    fun updateDevTuning(config: DevTuningConfig) {
        val clean = config.sanitized()
        _devTuning.value = clean
        simulation.updateTuning(clean)
        tuningRepository.save(clean)
        if (_route.value == ScreenRoute.SANDBOX || _route.value == ScreenRoute.GAME) {
            _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
        }
    }

    fun resetDevCategory(category: DevTuningCategory) {
        updateDevTuning(_devTuning.value.resetCategory(category))
    }

    fun resetAllDevTuning() {
        updateDevTuning(DevTuningConfig.DEFAULT)
    }

    fun navigateTo(target: ScreenRoute) {
        _devMenuOpen.value = false
        _route.value = target
    }

    fun selectOrigin(origin: HeroOrigin) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setSelectedOrigin(origin)
        }
    }

    fun startNewRun(origin: HeroOrigin) {
        if (isStartingRun) return
        isStartingRun = true
        _devMenuOpen.value = false
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val upgrades = repository.getUpgradeLevelsOnce()
                repository.clearActiveRun()
                simulation.startNewRun(origin, upgrades)
                _overlay.value = GameOverlay.None
                _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
                _route.value = ScreenRoute.GAME
            } finally {
                isStartingRun = false
            }
        }
    }

    fun continueSavedRun() {
        if (isStartingRun) return
        isStartingRun = true
        _devMenuOpen.value = false
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val saved = repository.loadActiveRun()
                val upgrades = repository.getUpgradeLevelsOnce()
                if (saved != null) {
                    simulation.restoreRun(saved, upgrades)
                } else {
                    simulation.startNewRun(profile.value.originEnum(), upgrades)
                }
                _overlay.value = GameOverlay.None
                _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
                _route.value = ScreenRoute.GAME
            } finally {
                isStartingRun = false
            }
        }
    }

    fun purchaseForgeUpgrade(type: ForgeUpgradeType) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repository.purchaseUpgrade(type)
            if (ok) {
                soundSynth.play(AudioEvent.ANVIL)
                triggerHaptic(true)
            }
        }
    }

    fun updateSettings(newSettings: AppSettingsEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateSettings(newSettings)
        }
    }

    fun resetAllProgress() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.resetAllProgress()
        }
    }

    fun onHudSnapshot(snapshot: HudSnapshot) {
        _hud.value = snapshot
    }

    fun openPause() {
        if (_overlay.value is GameOverlay.None && _route.value == ScreenRoute.GAME) {
            simulation.paused = true
            inputState.clearAll()
            _overlay.value = GameOverlay.Pause
        }
    }

    fun openInventory() {
        if (_overlay.value is GameOverlay.None && _route.value == ScreenRoute.GAME) {
            simulation.paused = true
            inputState.clearAll()
            _overlay.value = GameOverlay.Inventory(simulation.getInventoryState())
        }
    }

    fun closeOverlay() {
        if (_overlay.value is GameOverlay.LevelUp || _overlay.value is GameOverlay.Summary) return
        _anvilNotice.value = null
        _overlay.value = GameOverlay.None
        simulation.paused = false
    }

    fun equipItem(itemId: String) {
        _overlay.value = GameOverlay.Inventory(simulation.equipItem(itemId))
    }

    fun unequipSlot(slot: com.example.model.EquipSlot) {
        _overlay.value = GameOverlay.Inventory(simulation.unequipSlot(slot))
    }

    fun repairItem(itemId: String) {
        _overlay.value = GameOverlay.Inventory(simulation.repairItem(itemId))
    }

    fun repairAllEquipped() {
        _overlay.value = GameOverlay.Inventory(simulation.repairAllEquipped())
    }

    fun salvageItem(itemId: String) {
        _overlay.value = GameOverlay.Inventory(simulation.salvageItem(itemId))
    }

    fun confirmLevelUp(attr: StatAttribute, perk: PerkId?) {
        _overlay.value = GameOverlay.None
        simulation.applyLevelUp(attr, perk)
    }

    fun useAnvilRest() {
        _anvilNotice.value = null
        _overlay.value = GameOverlay.Anvil(simulation.useAnvilRest())
    }

    fun useAnvilSharpen() {
        _anvilNotice.value = "Оружие заточено!"
        _overlay.value = GameOverlay.Anvil(simulation.useAnvilSharpen())
    }

    fun useAnvilForge() {
        val (st, msg) = simulation.useAnvilForge()
        _anvilNotice.value = msg
        _overlay.value = GameOverlay.Anvil(st)
    }

    fun saveAndExitToCamp() {
        simulation.paused = true
        inputState.clearAll()
        _devMenuOpen.value = false
        val snap = simulation.exportSnapshot()
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveActiveRun(snap)
            _overlay.value = GameOverlay.None
            _route.value = ScreenRoute.CAMP
        }
    }

    fun abandonRun() {
        _devMenuOpen.value = false
        val summary = simulation.abandonRun()
        onRunEnded(summary)
    }

    fun onSummaryToCamp() {
        _devMenuOpen.value = false
        _overlay.value = GameOverlay.None
        _route.value = ScreenRoute.CAMP
    }

    fun onSummaryRetry() {
        startNewRun(simulation.origin)
    }

    fun onHostPaused() {
        inputState.clearAll()
        if (_route.value == ScreenRoute.GAME && _overlay.value is GameOverlay.None) {
            simulation.paused = true
            _overlay.value = GameOverlay.Pause
        }
    }

    // --- DungeonSimulation.Listener callbacks (may arrive from GL thread) ---

    override fun onAudio(event: AudioEvent) {
        soundSynth.play(event)
    }

    override fun onAudioScaled(event: AudioEvent, gainScale: Float) {
        soundSynth.play(event, gainScale = gainScale)
    }

    override fun onHaptic(heavy: Boolean) {
        triggerHaptic(heavy)
    }

    override fun onLevelUp(offer: LevelUpOffer) {
        _overlay.value = GameOverlay.LevelUp(offer)
    }

    override fun onOpenAnvil(state: AnvilState) {
        _anvilNotice.value = null
        _overlay.value = GameOverlay.Anvil(state)
    }

    override fun onFloorChanged(snapshot: ActiveRunData) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveActiveRun(snapshot)
        }
    }

    override fun onRunEnded(summary: RunSummaryData) {
        _overlay.value = GameOverlay.Summary(summary)
        viewModelScope.launch(Dispatchers.IO) {
            repository.recordRunFinished(summary)
        }
    }

    private fun triggerHaptic(heavy: Boolean) {
        if (!hapticsEnabled) return
        val v = vibrator ?: return
        try {
            val ms = if (heavy) 32L else 14L
            val amp = if (heavy) 180 else 80
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        } catch (_: Exception) {
            // Ignore devices without vibration hardware.
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundSynth.release()
    }
}
