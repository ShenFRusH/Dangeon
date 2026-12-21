package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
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
import com.example.game.LEVEL1_CONFIG
import com.example.game.Level1CemeteryGenerator
import com.example.game.Level1RuntimeDebugState
import com.example.game.QualityMode
import com.example.gl.SoakTestLogger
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
import com.example.update.AppUpdateManager
import com.example.update.GitHubRelease
import com.example.update.UpdateCheckResult
import com.example.update.UpdateErrorKind
import com.example.update.UpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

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

    private val _route = MutableStateFlow(ScreenRoute.MENU)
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

    private val _debugLevel1Enabled = MutableStateFlow(tuningRepository.loadDebugLevel1Enabled())
    val debugLevel1Enabled: StateFlow<Boolean> = _debugLevel1Enabled.asStateFlow()

    private val _level1DebugState = MutableStateFlow(Level1RuntimeDebugState())
    val level1DebugState: StateFlow<Level1RuntimeDebugState> = _level1DebugState.asStateFlow()

    private val _qualityMode = MutableStateFlow(tuningRepository.loadQualityMode())
    val qualityMode: StateFlow<QualityMode> = _qualityMode.asStateFlow()

    val soakTestLogger = SoakTestLogger()
    private val _soakActive = MutableStateFlow(false)
    val soakActive: StateFlow<Boolean> = _soakActive.asStateFlow()

    private val _stressTestStatus = MutableStateFlow<String?>(null)
    val stressTestStatus: StateFlow<String?> = _stressTestStatus.asStateFlow()

    private var stressTestJob: Job? = null

    private val _updateDialogOpen = MutableStateFlow(false)
    val updateDialogOpen: StateFlow<Boolean> = _updateDialogOpen.asStateFlow()

    private val _updateRepoSlug = MutableStateFlow(AppUpdateManager.loadRepoSlug(application))
    val updateRepoSlug: StateFlow<String> = _updateRepoSlug.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val _availableUpdateVersion = MutableStateFlow<String?>(null)
    val availableUpdateVersion: StateFlow<String?> = _availableUpdateVersion.asStateFlow()

    private var updateJob: Job? = null
    private var silentCheckStarted = false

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
        _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
        viewModelScope.launch {
            repository.settings.collect { s ->
                soundSynth.enabled = s.sfxEnabled
                soundSynth.volume = s.sfxVolume
                hapticsEnabled = s.hapticsEnabled
                if (!s.sfxEnabled || s.sfxVolume <= 0.01f) {
                    soundSynth.pauseTorchLoop()
                }
            }
        }
        maybeSilentUpdateCheck()
    }

    fun playFromMenu() {
        val saved = activeRunMeta.value
        if (saved != null) {
            continueSavedRun()
        } else {
            startNewRun(profile.value.originEnum())
        }
    }

    fun openCampFromMenu() {
        soundSynth.pauseTorchLoop()
        _devMenuOpen.value = false
        _overlay.value = GameOverlay.None
        _route.value = ScreenRoute.CAMP
    }

    fun openMenu() {
        soundSynth.pauseTorchLoop()
        inputState.clearAll()
        simulation.paused = true
        _devMenuOpen.value = false
        _overlay.value = GameOverlay.None
        _route.value = ScreenRoute.MENU
    }

    private var settingsReturnRoute: ScreenRoute = ScreenRoute.CAMP

    fun openSettingsFrom(from: ScreenRoute) {
        settingsReturnRoute = from
        _devMenuOpen.value = false
        _route.value = ScreenRoute.SETTINGS
    }

    fun exitSettings() {
        _devMenuOpen.value = false
        _route.value = settingsReturnRoute
    }

    fun openUpdateDialog() {
        _updateDialogOpen.value = true
        val current = _updateState.value
        if (current is UpdateUiState.Idle && _updateRepoSlug.value.isNotBlank()) {
            checkForUpdates(_updateRepoSlug.value)
        }
    }

    fun closeUpdateDialog() {
        _updateDialogOpen.value = false
    }

    fun saveAndCheckUpdates(rawRepo: String) {
        val normalized = AppUpdateManager.normalizeRepoSlug(rawRepo)
        if (normalized == null) {
            _updateState.value = UpdateUiState.Error(UpdateErrorKind.InvalidRepo)
            return
        }
        AppUpdateManager.saveRepoSlug(getApplication(), normalized)
        _updateRepoSlug.value = normalized
        checkForUpdates(normalized)
    }

    private fun maybeSilentUpdateCheck() {
        if (silentCheckStarted) return
        val slug = _updateRepoSlug.value
        if (slug.isBlank()) return
        silentCheckStarted = true
        viewModelScope.launch {
            val result = AppUpdateManager.checkLatestRelease(slug, BuildConfig.VERSION_NAME)
            if (result is UpdateCheckResult.UpdateAvailable) {
                _availableUpdateVersion.value = result.release.effectiveVersion
                if (_updateState.value is UpdateUiState.Idle) {
                    _updateState.value = UpdateUiState.UpdateAvailable(result.release)
                }
            }
        }
    }

    fun checkForUpdates(rawRepo: String = _updateRepoSlug.value) {
        val normalized = AppUpdateManager.normalizeRepoSlug(rawRepo)
        if (normalized == null) {
            _updateState.value = UpdateUiState.Error(UpdateErrorKind.InvalidRepo)
            return
        }
        updateJob?.cancel()
        _updateState.value = UpdateUiState.Checking
        updateJob = viewModelScope.launch {
            when (val result = AppUpdateManager.checkLatestRelease(normalized, BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _availableUpdateVersion.value = result.release.effectiveVersion
                    _updateState.value = UpdateUiState.UpdateAvailable(result.release)
                }
                is UpdateCheckResult.UpToDate -> {
                    _availableUpdateVersion.value = null
                    _updateState.value = UpdateUiState.UpToDate(result.currentVersion)
                }
                is UpdateCheckResult.Error -> {
                    _updateState.value = UpdateUiState.Error(result.kind)
                }
            }
        }
    }

    fun startUpdateDownload(release: GitHubRelease) {
        updateJob?.cancel()
        _updateState.value = UpdateUiState.Downloading(release, 0L, release.apkSizeBytes)
        updateJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val result = AppUpdateManager.downloadApk(app, release) { read, total ->
                _updateState.value = UpdateUiState.Downloading(release, read, total)
            }
            result.onSuccess { file ->
                if (AppUpdateManager.canInstallPackages(app)) {
                    _updateState.value = UpdateUiState.ReadyToInstall(release, file.absolutePath)
                    launchInstaller(file, release)
                } else {
                    _updateState.value = UpdateUiState.NeedsInstallPermission(release, file.absolutePath)
                }
            }.onFailure {
                _updateState.value = UpdateUiState.Error(UpdateErrorKind.Download, release)
            }
        }
    }

    fun cancelUpdateDownload() {
        val current = _updateState.value
        updateJob?.cancel()
        updateJob = null
        if (current is UpdateUiState.Downloading) {
            _updateState.value = UpdateUiState.UpdateAvailable(current.release)
        }
    }

    fun onReturnedFromInstallPermission() {
        val current = _updateState.value as? UpdateUiState.NeedsInstallPermission ?: return
        val app = getApplication<Application>()
        if (AppUpdateManager.canInstallPackages(app)) {
            val file = File(current.apkPath)
            if (file.exists()) {
                _updateState.value = UpdateUiState.ReadyToInstall(current.release, current.apkPath)
                launchInstaller(file, current.release)
            } else {
                _updateState.value = UpdateUiState.UpdateAvailable(current.release)
            }
        }
    }

    fun launchPendingInstall() {
        val current = _updateState.value
        val (release, path) = when (current) {
            is UpdateUiState.ReadyToInstall -> current.release to current.apkPath
            is UpdateUiState.NeedsInstallPermission -> current.release to current.apkPath
            else -> return
        }
        val app = getApplication<Application>()
        val file = File(path)
        if (!file.exists()) {
            _updateState.value = UpdateUiState.UpdateAvailable(release)
            return
        }
        if (!AppUpdateManager.canInstallPackages(app)) {
            _updateState.value = UpdateUiState.NeedsInstallPermission(release, path)
            return
        }
        launchInstaller(file, release)
    }

    private fun launchInstaller(apkFile: File, release: GitHubRelease) {
        val app = getApplication<Application>()
        try {
            app.startActivity(AppUpdateManager.buildInstallApkIntent(app, apkFile))
        } catch (_: Exception) {
            _updateState.value = UpdateUiState.Error(UpdateErrorKind.Installer, release)
        }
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
        if (_route.value == ScreenRoute.GAME) {
            _hud.value = simulation.buildHudSnapshot { _, _, _ -> null }
        }
    }

    fun resetDevCategory(category: DevTuningCategory) {
        updateDevTuning(_devTuning.value.resetCategory(category))
    }

    fun resetAllDevTuning() {
        updateDevTuning(DevTuningConfig.DEFAULT)
    }

    fun setDebugLevel1Enabled(enabled: Boolean) {
        _debugLevel1Enabled.value = enabled
        tuningRepository.saveDebugLevel1Enabled(enabled)
    }

    fun updateLevel1DebugState(state: Level1RuntimeDebugState) {
        _level1DebugState.value = state
    }

    fun resetLevel1DebugState() {
        _level1DebugState.value = Level1RuntimeDebugState()
    }

    fun updateQualityMode(mode: QualityMode) {
        _qualityMode.value = mode
        tuningRepository.saveQualityMode(mode)
    }

    fun toggleSoakTest() {
        if (soakTestLogger.active) {
            soakTestLogger.stop("manual")
            _soakActive.value = false
        } else {
            soakTestLogger.start(android.os.SystemClock.uptimeMillis())
            _soakActive.value = true
        }
    }

    fun triggerTorch() {
        inputState.triggerTorch()
    }

    fun regenerateLevel1(newSeed: Long? = null) {
        _overlay.value = GameOverlay.None
        _stressTestStatus.value = null
        simulation.regenerateLevel1(newSeed)
        _hud.value = simulation.buildHudSnapshot(includeLevel1Debug = _debugLevel1Enabled.value) { _, _, _ -> null }
    }

    fun run500SeedStressTest() {
        if (stressTestJob?.isActive == true) return
        _stressTestStatus.value = getApplication<Application>().getString(com.example.R.string.level1_debug_stress_running)
        stressTestJob = viewModelScope.launch(Dispatchers.Default) {
            val startMs = System.currentTimeMillis()
            var viol3a = 0
            var viol3b = 0
            var viol3c = 0
            var violEntranceDir = 0
            var violReach = 0
            var otherErr = 0
            var totalGraveSectors = 0
            var totalMergedPairs = 0
            var maxSlope = 0f
            val tuning = _devTuning.value
            val cfg = LEVEL1_CONFIG
            val seedsCount = 500

            for (i in 0 until seedsCount) {
                val seed = 1000L + i * 7919L
                try {
                    val floor = Level1CemeteryGenerator.generate(seed, tuning, cfg)
                    val l1 = floor.level1 ?: error("missing Level1Data")
                    val slope = l1.maxPlayableSlopeDegrees()
                    if (slope > maxSlope) maxSlope = slope

                    val cols = l1.sectorCols
                    val rows = l1.sectorRows
                    val kinds = l1.sectorKinds
                    fun kindAt(sx: Int, sy: Int) = kinds[sy * cols + sx]

                    // 3a: orthogonal GRAVES components max size 2, no adjacent merged pairs
                    val compVisited = BooleanArray(cols * rows)
                    var seed3a = false
                    for (sy in 0 until rows) {
                        for (sx in 0 until cols) {
                            val idx = sy * cols + sx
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
                                    if (nx in 0 until cols && ny in 0 until rows) {
                                        val nIdx = ny * cols + nx
                                        if (!compVisited[nIdx] && kindAt(nx, ny) == com.example.game.SectorKind.GRAVES) {
                                            compVisited[nIdx] = true
                                            cq.add(nx to ny)
                                        }
                                    }
                                }
                            }
                            if (compSize > 2) seed3a = true
                        }
                    }
                    if (seed3a) viol3a++

                    // 3b: any 2x2 has <= 3 grave blocks
                    var seed3b = false
                    for (sy in 0 until rows - 1) {
                        for (sx in 0 until cols - 1) {
                            var c = 0
                            for (dy in 0..1) for (dx in 0..1) {
                                if (kindAt(sx + dx, sy + dy) == com.example.game.SectorKind.GRAVES) c++
                            }
                            if (c > 3) seed3b = true
                        }
                    }
                    if (seed3b) viol3b++

                    // 3c: bottom row r = 0 (sy = rows - 1) has >= 1 grave sector
                    val hasRow0Grave = (0 until cols).any { kindAt(it, rows - 1) == com.example.game.SectorKind.GRAVES }
                    if (!hasRow0Grave) viol3c++

                    totalGraveSectors += kinds.count { it == com.example.game.SectorKind.GRAVES }
                    totalMergedPairs += l1.graveBlocks.count { it.fenceMode == com.example.game.FenceMode.IRON }

                    // Entrance direction toward spawn & >= 3 free cells in front inside sector
                    val cryptDot = l1.crypt.doorFacingDirY * (l1.spawnY - l1.crypt.doorY)
                    val storeDot = l1.storehouse.doorFacingDirY * (l1.spawnY - l1.storehouse.doorY)
                    val farSecEndY = l1.sectorOriginYCells + l1.sectorSize
                    val cryptFrontFree = farSecEndY - (l1.crypt.cellY + l1.crypt.depthCells)
                    val storeFrontFree = farSecEndY - (l1.storehouse.cellY + l1.storehouse.depthCells)
                    if (cryptDot <= 0f || storeDot <= 0f || cryptFrontFree < 3 || storeFrontFree < 3) {
                        violEntranceDir++
                    }

                    // Reachability BFS from spawn
                    val cs = l1.cellSize
                    val sx = (l1.spawnX / cs).toInt().coerceIn(0, l1.gridWidth - 1)
                    val sy = (l1.spawnY / cs).toInt().coerceIn(0, l1.gridHeight - 1)
                    val visited = BooleanArray(l1.gridWidth * l1.gridHeight)
                    val q = ArrayDeque<Int>()
                    val startIdx = sy * l1.gridWidth + sx
                    if (l1.walkableMask[startIdx]) {
                        visited[startIdx] = true
                        q.add(startIdx)
                    }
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
                    val cryptDoorX = (l1.crypt.doorX / cs).toInt().coerceIn(0, l1.gridWidth - 1)
                    val cryptDoorY = ((l1.crypt.doorY + l1.crypt.doorFacingDirY * cs) / cs).toInt().coerceIn(0, l1.gridHeight - 1)
                    val storeDoorX = (l1.storehouse.doorX / cs).toInt().coerceIn(0, l1.gridWidth - 1)
                    val storeDoorY = ((l1.storehouse.doorY + l1.storehouse.doorFacingDirY * cs) / cs).toInt().coerceIn(0, l1.gridHeight - 1)
                    val torchReachable = floor.braziers.any { b ->
                        if (!b.lit) return@any false
                        val bx = (b.x / cs).toInt()
                        val by = (b.z / cs).toInt()
                        (-2..2).any { dy ->
                            (-2..2).any { dx ->
                                val nx = bx + dx
                                val ny = by + dy
                                nx in 0 until l1.gridWidth && ny in 0 until l1.gridHeight &&
                                    visited[ny * l1.gridWidth + nx] &&
                                    kotlin.math.hypot((nx + 0.5f) * cs - b.x, (ny + 0.5f) * cs - b.z) <= cfg.torchPickupRadiusMeters
                            }
                        }
                    }
                    val cryptOk = visited[cryptDoorY * l1.gridWidth + cryptDoorX]
                    val storeOk = visited[storeDoorY * l1.gridWidth + storeDoorX]
                    if (!cryptOk || !storeOk || !torchReachable) {
                        violReach++
                    }
                    if (slope > cfg.maxSlopeDeg + 0.5f ||
                        floor.chests.count { it.guaranteedNextLevel } != cfg.storehouseChestCount ||
                        floor.enemies.count { it.kind == com.example.model.EnemyKind.ARMORED_GUARD } != 1
                    ) {
                        otherErr++
                    }
                } catch (_: Throwable) {
                    otherErr++
                }
            }
            val elapsedMs = System.currentTimeMillis() - startMs
            val graveSharePct = (totalGraveSectors * 100f) / (seedsCount * 34f)
            val totalViolations = viol3a + viol3b + viol3c + violEntranceDir + violReach + otherErr
            val app = getApplication<Application>()
            _stressTestStatus.value = if (totalViolations == 0) {
                app.getString(
                    com.example.R.string.level1_debug_stress_pass,
                    graveSharePct,
                    totalMergedPairs,
                    maxSlope,
                    elapsedMs
                )
            } else {
                app.getString(
                    com.example.R.string.level1_debug_stress_fail,
                    viol3a,
                    viol3b,
                    viol3c,
                    violEntranceDir,
                    violReach,
                    otherErr,
                    elapsedMs
                )
            }
        }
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
            soundSynth.pauseTorchLoop()
            inputState.clearAll()
            _overlay.value = GameOverlay.Pause
        }
    }

    fun openInventory() {
        if (_overlay.value is GameOverlay.None && _route.value == ScreenRoute.GAME) {
            simulation.paused = true
            soundSynth.pauseTorchLoop()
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

    fun dropItem(itemId: String) {
        _overlay.value = GameOverlay.Inventory(simulation.dropItem(itemId))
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
        soundSynth.pauseTorchLoop()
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
        soundSynth.pauseTorchLoop()
        _devMenuOpen.value = false
        val summary = simulation.abandonRun()
        onRunEnded(summary)
    }

    fun onSummaryToCamp() {
        soundSynth.pauseTorchLoop()
        _devMenuOpen.value = false
        _overlay.value = GameOverlay.None
        _route.value = ScreenRoute.CAMP
    }

    fun onSummaryRetry() {
        startNewRun(simulation.origin)
    }

    fun onHostPaused() {
        inputState.clearAll()
        soundSynth.pauseTorchLoop()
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

    override fun onTorchLoopGain(gain: Float) {
        if (_route.value == ScreenRoute.GAME && _overlay.value is GameOverlay.None && !simulation.paused) {
            soundSynth.updateTorchLoop(gain)
        } else {
            soundSynth.pauseTorchLoop()
        }
    }

    override fun onHaptic(heavy: Boolean) {
        triggerHaptic(heavy)
    }

    override fun onLevelUp(offer: LevelUpOffer) {
        soundSynth.pauseTorchLoop()
        _overlay.value = GameOverlay.LevelUp(offer)
    }

    override fun onOpenAnvil(state: AnvilState) {
        soundSynth.pauseTorchLoop()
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
        updateJob?.cancel()
        soundSynth.release()
    }
}
