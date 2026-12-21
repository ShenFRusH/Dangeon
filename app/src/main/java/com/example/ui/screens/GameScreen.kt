package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.Stairs
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.DungeonSimulation
import com.example.game.Level1RuntimeDebugState
import com.example.game.QualityMode
import com.example.gl.HeroPreviewController
import com.example.gl.IsometricGameView
import com.example.gl.SoakTestLogger
import com.example.model.FloatingTextKind
import com.example.model.GameOverlay
import com.example.model.HeroOrigin
import com.example.model.HudSnapshot
import com.example.model.InteractPrompt
import com.example.model.PerfMetricsSnapshot
import com.example.model.PerkId
import com.example.model.StatAttribute
import com.example.ui.components.CombatActionButton
import com.example.ui.components.CurrencyPill
import com.example.ui.components.GearItemIcon
import com.example.ui.components.GothicBar
import com.example.ui.components.GothicPanel
import com.example.ui.components.IronPrimaryButton
import com.example.ui.components.Level1DebugPanel
import com.example.ui.components.VirtualThumbstick
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BloodCrimson
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonDark
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.PositiveGreen
import com.example.ui.theme.StaminaDark
import com.example.ui.theme.StaminaOlive
import com.example.ui.theme.TorchEmber
import com.example.ui.theme.composeColor
import kotlin.math.roundToInt

@Composable
fun GameScreen(
    simulation: DungeonSimulation,
    hud: HudSnapshot,
    overlay: GameOverlay,
    anvilNotice: String?,
    joystickDeadzone: Float,
    onHudSnapshot: (HudSnapshot) -> Unit,
    onMove: (Float, Float) -> Unit,
    onAttackPress: () -> Unit,
    onAttackHold: (Boolean) -> Unit,
    onDash: () -> Unit,
    onSkill: () -> Unit,
    onSkillHold: (Boolean) -> Unit,
    onCry: () -> Unit,
    onFlask: () -> Unit,
    onInteract: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenPause: () -> Unit,
    onOpenDevMenu: () -> Unit,
    onCloseOverlay: () -> Unit,
    onEquipItem: (String) -> Unit,
    onUnequipSlot: (com.example.model.EquipSlot) -> Unit,
    onRepairItem: (String) -> Unit,
    onRepairAll: () -> Unit,
    onSalvageItem: (String) -> Unit,
    onDropItem: (String) -> Unit,
    onConfirmLevelUp: (StatAttribute, PerkId?) -> Unit,
    onAnvilRest: () -> Unit,
    onAnvilSharpen: () -> Unit,
    onAnvilForge: () -> Unit,
    onSaveAndExit: () -> Unit,
    onAbandonRun: () -> Unit,
    onSummaryToCamp: () -> Unit,
    onSummaryRetry: () -> Unit,
    debugLevel1Enabled: Boolean = false,
    level1DebugState: Level1RuntimeDebugState = Level1RuntimeDebugState(),
    stressTestStatus: String? = null,
    onToggleDebugLevel1: (Boolean) -> Unit = {},
    onUpdateLevel1DebugState: (Level1RuntimeDebugState) -> Unit = {},
    onResetLevel1DebugState: () -> Unit = {},
    onToggleTorch: () -> Unit = {},
    onRegenerateLevel1: () -> Unit = {},
    onRunStressTest: () -> Unit = {},
    onRestartLevel1: () -> Unit = {},
    qualityMode: QualityMode = QualityMode.MAX,
    soakTestLogger: SoakTestLogger = remember { SoakTestLogger() },
    soakActive: Boolean = false,
    onToggleSoakTest: () -> Unit = {}
) {
    BackHandler(enabled = overlay is GameOverlay.None) {
        onOpenPause()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val isCompactPortrait = maxWidth < 520.dp
        val isNarrowPhone = maxWidth < 400.dp
        val isInventoryOpen = overlay is GameOverlay.Inventory
        val heroPreview = remember { HeroPreviewController() }
        SideEffect { heroPreview.active = isInventoryOpen }
        LaunchedEffect(isInventoryOpen) {
            if (isInventoryOpen) heroPreview.resetYaw()
        }
        DisposableEffect(Unit) {
            onDispose { heroPreview.active = false }
        }

        // Full-bleed real-time 3D OpenGL ES surface
        IsometricGameView(
            simulation = simulation,
            onHudSnapshot = onHudSnapshot,
            heroPreview = heroPreview,
            debugLevel1Enabled = debugLevel1Enabled,
            level1DebugState = level1DebugState,
            qualityMode = qualityMode,
            soakTestLogger = soakTestLogger,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle atmospheric corner vignette
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.55f to Color.Transparent,
                            1.0f to ObsidianVoid.copy(alpha = 0.52f)
                        )
                    )
                )
        )

        // Crimson damage flash vignette
        if (!isInventoryOpen && hud.damageFlashAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0.35f to Color.Transparent,
                                1.0f to BloodCrimson.copy(alpha = hud.damageFlashAlpha * 0.7f)
                            )
                        )
                    )
            )
        }

        // World-space projected enemy HP bars
        if (!isInventoryOpen) hud.enemyBars.forEach { bar ->
            val bw = if (bar.isElite) 56.dp else 40.dp
            val x = (bar.screenX * widthPx).roundToInt()
            val y = (bar.screenY * heightPx).roundToInt()
            Box(
                modifier = Modifier.offset { IntOffset(x - (bw.roundToPx() / 2), y) }
            ) {
                GothicBar(
                    fraction = bar.hpFraction,
                    fillColor = if (bar.isElite) TorchEmber else CrimsonBright,
                    trackColor = ObsidianVoid.copy(alpha = 0.8f),
                    borderColor = if (bar.stunned) BrassBright else Color(0xFF2B1C18),
                    height = if (bar.isElite) 7.dp else 5.dp,
                    modifier = Modifier.width(bw)
                )
            }
        }

        // World-space projected floating damage & pickup numbers
        if (!isInventoryOpen) hud.floatingTexts.forEach { ft ->
            val color = when (ft.kind) {
                FloatingTextKind.DAMAGE -> ParchmentInk
                FloatingTextKind.CRIT -> BrassBright
                FloatingTextKind.PLAYER_HIT -> CrimsonBright
                FloatingTextKind.BLEED -> Color(0xFFE05246)
                FloatingTextKind.HEAL -> PositiveGreen
                FloatingTextKind.GOLD -> AntiqueBrass
                FloatingTextKind.STATUS -> TorchEmber
            }
            val x = (ft.screenX * widthPx).roundToInt()
            val y = (ft.screenY * heightPx).roundToInt()
            Text(
                text = ft.text,
                color = color,
                fontSize = (13f * ft.scale).sp,
                fontWeight = if (ft.kind == FloatingTextKind.CRIT || ft.kind == FloatingTextKind.PLAYER_HIT) FontWeight.ExtraBold else FontWeight.Bold,
                modifier = Modifier
                    .offset { IntOffset(x - 24, y - 16) }
                    .alpha(ft.alpha)
            )
        }

        // HUD Overlay Layer
        if (overlay !is GameOverlay.Summary && !isInventoryOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // TOP ROW
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    // Top-left: Level medallion + HP / Stamina / XP + Floor label
                    Column(
                        modifier = Modifier.widthIn(max = if (isCompactPortrait) 195.dp else 250.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(CrimsonDark)
                                    .border(1.5.dp, AntiqueBrass, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${hud.level}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = BrassBright,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                GothicBar(
                                    fraction = hud.hp / hud.maxHp.coerceAtLeast(1),
                                    fillColor = BloodCrimson,
                                    trackColor = ObsidianVoid.copy(alpha = 0.82f),
                                    borderColor = BrassDim,
                                    height = 14.dp,
                                    label = "${hud.hp.roundToInt()} / ${hud.maxHp}",
                                    modifier = Modifier.fillMaxWidth()
                                )
                                GothicBar(
                                    fraction = hud.stamina / hud.maxStamina.coerceAtLeast(1f),
                                    fillColor = StaminaOlive,
                                    trackColor = StaminaDark.copy(alpha = 0.78f),
                                    height = 8.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                GothicBar(
                                    fraction = hud.xp.toFloat() / hud.xpToNext.coerceAtLeast(1),
                                    fillColor = AntiqueBrass,
                                    trackColor = ObsidianVoid.copy(alpha = 0.65f),
                                    height = 4.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Surface(
                            color = ObsidianVoid.copy(alpha = 0.68f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.hud_floor_format, hud.floor, hud.biomeTitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = AshLinen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }

                        CurrencyPill(gold = hud.runGold, iron = hud.runIron, compact = true)

                        hud.level1Debug?.let { dbg ->
                            Level1DebugPanel(
                                snapshot = dbg,
                                debugState = level1DebugState,
                                stressTestStatus = stressTestStatus,
                                isCompactPortrait = isCompactPortrait,
                                onUpdateDebugState = onUpdateLevel1DebugState,
                                onResetDebugState = onResetLevel1DebugState,
                                onRegenerateLevel1 = onRegenerateLevel1,
                                onRunStressTest = onRunStressTest,
                                soakActive = soakActive,
                                onToggleSoakTest = onToggleSoakTest
                            )
                        }
                    }

                    // Top-right: FPS badge, Bag, and Pause
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = ObsidianVoid.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, BrassDim)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${hud.fps} FPS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hud.fps >= 55) PositiveGreen else if (hud.fps >= 30) BrassBright else TorchEmber,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.testTag("fps_counter_text")
                                    )
                                }
                            }
                            Box {
                                Surface(
                                    color = ObsidianVoid.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, BrassDim)
                                ) {
                                    IconButton(
                                        onClick = onOpenInventory,
                                        modifier = Modifier.testTag("hud_bag_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Backpack,
                                            contentDescription = stringResource(R.string.hud_bag_cd),
                                            tint = ParchmentInk,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                if (hud.bagCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(AntiqueBrass),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${hud.bagCount}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ObsidianVoid)
                                    }
                                }
                            }
                            Surface(
                                color = ObsidianVoid.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, BrassDim)
                            ) {
                                IconButton(
                                    onClick = onOpenPause,
                                    modifier = Modifier.testTag("hud_pause_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Pause,
                                        contentDescription = stringResource(R.string.hud_pause_cd),
                                        tint = ParchmentInk,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                        if (hud.hasTorch) {
                            Surface(
                                onClick = onToggleTorch,
                                color = if (hud.torchActive) TorchEmber.copy(alpha = 0.28f) else ObsidianVoid.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(
                                    1.2.dp,
                                    if (hud.torchActive) TorchEmber else BrassDim
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("torch_toggle_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LocalFireDepartment,
                                        contentDescription = stringResource(R.string.hud_torch_cd),
                                        tint = if (hud.torchActive) TorchEmber else AshLinen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = stringResource(if (hud.torchActive) R.string.hud_torch_on else R.string.hud_torch_off),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hud.torchActive) BrassBright else AshLinen
                                    )
                                }
                            }
                        }
                        if (level1DebugState.perfDebugHudEnabled) {
                            val pm = hud.perfMetrics ?: PerfMetricsSnapshot()
                            Surface(
                                color = ObsidianVoid.copy(alpha = 0.84f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, BrassDim.copy(alpha = 0.90f)),
                                modifier = Modifier
                                    .widthIn(max = if (isCompactPortrait) 216.dp else 280.dp)
                                    .testTag("perf_debug_hud")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.perf_hud_title),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrassBright,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(R.string.perf_hud_summary, pm.fps, pm.frameAvgMs, pm.frameP95Ms),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ParchmentInk,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.perf_hud_totals,
                                            pm.totalDrawCalls,
                                            pm.totalTriangles,
                                            pm.visibleObjects,
                                            pm.activeDynamicLights
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AshLinen,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = stringResource(R.string.perf_hud_gc, pm.gcCountDelta, pm.allocRateKBPerSec),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AshLinen,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.perf_hud_breakdown,
                                            pm.simMs, pm.simSteps,
                                            pm.hudBuildMs,
                                            pm.renderCpuMs,
                                            pm.waitMs
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrassBright,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.perf_hud_device,
                                            pm.thermalStatusLabel,
                                            pm.usedMemMb,
                                            pm.gcPerMin,
                                            pm.targetFps,
                                            pm.simHz
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AshLinen,
                                        fontSize = 10.sp
                                    )
                                    if (pm.soakActive) {
                                        Text(
                                            text = stringResource(R.string.perf_hud_soak, pm.soakElapsedSec),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PositiveGreen,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = stringResource(
                                            R.string.perf_hud_stages,
                                            pm.prepMs,
                                            pm.shadowMs, pm.shadowDrawCalls,
                                            pm.opaqueMs, pm.opaqueDrawCalls,
                                            pm.actorsMs, pm.actorsDrawCalls,
                                            pm.transparentMs, pm.transparentDrawCalls,
                                            pm.fogMs, pm.fogDrawCalls,
                                            pm.overlaysMs
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AshLinen,
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Boss HP bar / Toast banner (upper-middle)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (isCompactPortrait) 124.dp else 12.dp)
                        .widthIn(max = 300.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hud.bossName != null) {
                        Surface(
                            color = ObsidianVoid.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, BloodCrimson)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = hud.bossName.uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = BrassBright,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(3.dp))
                                GothicBar(
                                    fraction = hud.bossHpFrac,
                                    fillColor = CrimsonBright,
                                    trackColor = CharcoalIron,
                                    borderColor = AntiqueBrass,
                                    height = 12.dp,
                                    label = "${hud.bossHp} / ${hud.bossMaxHp}",
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    } else if (hud.targetName != null) {
                        Surface(
                            color = ObsidianVoid.copy(alpha = 0.70f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = hud.targetName,
                                style = MaterialTheme.typography.labelSmall,
                                color = ParchmentInk,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = hud.toastMessage != null, enter = fadeIn(), exit = fadeOut()) {
                        hud.toastMessage?.let { msg ->
                            Surface(
                                color = ObsidianVoid.copy(alpha = 0.84f),
                                shape = RoundedCornerShape(5.dp),
                                border = BorderStroke(1.dp, BrassDim)
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BrassBright,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Context Interaction Pill (loot / stairs)
                val prompt = hud.interactPrompt
                if (prompt != null) {
                    val (label, accent, icon) = when (prompt) {
                        is InteractPrompt.PickupGear -> Triple(
                            stringResource(R.string.hud_pickup_prompt, prompt.item.displayName),
                            prompt.item.rarity.composeColor(),
                            Icons.Filled.Inventory2
                        )
                        is InteractPrompt.DescendStairs -> Triple(
                            if (prompt.lockedByBoss) stringResource(R.string.hud_boss_locked)
                            else stringResource(R.string.hud_stairs_prompt, prompt.nextFloor),
                            if (prompt.lockedByBoss) CrimsonBright else BrassBright,
                            Icons.Filled.Stairs
                        )
                        is InteractPrompt.OpenChest -> Triple(
                            stringResource(
                                if (prompt.guaranteedNextLevel) R.string.hud_open_next_level_chest_prompt
                                else R.string.hud_open_chest_prompt
                            ),
                            if (prompt.guaranteedNextLevel) BrassBright else AntiqueBrass,
                            Icons.Filled.Inventory2
                        )
                        is InteractPrompt.LightTorch -> Triple(
                            stringResource(R.string.hud_light_torch_prompt),
                            TorchEmber,
                            Icons.Filled.LocalFireDepartment
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (isCompactPortrait) 156.dp else 18.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onInteract)
                            .testTag("hud_interact_button"),
                        color = ObsidianVoid.copy(alpha = 0.90f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.5.dp, accent),
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (prompt) {
                                is InteractPrompt.PickupGear -> GearItemIcon(item = prompt.item, modifier = Modifier.size(26.dp), framed = true)
                                else -> Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                            }
                            Text(label, style = MaterialTheme.typography.labelLarge, color = ParchmentInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // BOTTOM-LEFT: Virtual Thumbstick
                VirtualThumbstick(
                    onMove = onMove,
                    baseSize = when {
                        isNarrowPhone -> 118.dp
                        isCompactPortrait -> 128.dp
                        else -> 142.dp
                    },
                    deadzoneFraction = joystickDeadzone,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 4.dp, bottom = 10.dp)
                )

                // BOTTOM-RIGHT: Ergonomic Martial Action Cluster (verified non-overlapping arc)
                val skillIcon = when (hud.origin) {
                    HeroOrigin.MAN_AT_ARMS -> Icons.Filled.Shield
                    HeroOrigin.EXECUTIONER -> Icons.Filled.SportsMartialArts
                    HeroOrigin.RANGER -> Icons.Filled.TrackChanges
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(186.dp, 192.dp)
                        .padding(bottom = 2.dp)
                ) {
                    // Flask (top arc)
                    CombatActionButton(
                        icon = Icons.Filled.LocalHospital,
                        label = "Фляга",
                        contentDesc = stringResource(R.string.hud_flask_cd),
                        sizeDp = 52.dp,
                        onPress = onFlask,
                        accentColor = CrimsonBright,
                        fillColor = CrimsonDark,
                        enabled = hud.flaskCharges > 0,
                        badge = "${hud.flaskCharges}",
                        tag = "hud_flask_button",
                        modifier = Modifier.align(Alignment.TopStart).offset(x = 54.dp, y = 4.dp)
                    )
                    // War Cry (upper-right)
                    CombatActionButton(
                        icon = Icons.Filled.Campaign,
                        label = "Клич",
                        contentDesc = stringResource(R.string.hud_cry_cd),
                        sizeDp = 52.dp,
                        onPress = onCry,
                        accentColor = TorchEmber,
                        cooldownFraction = hud.cryCooldownFrac,
                        activeFraction = hud.cryActiveFrac,
                        tag = "hud_cry_button",
                        modifier = Modifier.align(Alignment.TopStart).offset(x = 118.dp, y = 48.dp)
                    )
                    // Class Martial Skill (becomes Shield Parry/Block while Shield Bash is on cooldown)
                    CombatActionButton(
                        icon = skillIcon,
                        label = if (hud.parryModeActive) "Парир." else hud.origin.skillShort,
                        contentDesc = if (hud.parryModeActive) "Парирование и блок щитом" else stringResource(R.string.hud_skill_cd),
                        sizeDp = 60.dp,
                        onPress = { if (!hud.parryModeActive) onSkill() },
                        onHoldChanged = onSkillHold,
                        accentColor = if (hud.parryWindowActive) ParchmentInk else BrassBright,
                        cooldownFraction = hud.skillCooldownFrac,
                        activeFraction = when {
                            hud.parryWindowActive -> 1f
                            hud.isBlocking -> 0.55f
                            else -> 0f
                        },
                        enabled = if (hud.parryModeActive) (hud.isBlocking || hud.canAffordParry) else hud.canAffordSkill,
                        dimOnCooldown = !hud.parryModeActive,
                        tag = "hud_skill_button",
                        modifier = Modifier.align(Alignment.TopStart).offset(x = 48.dp, y = 66.dp)
                    )
                    // Dash (lower-left)
                    CombatActionButton(
                        icon = Icons.Filled.DirectionsRun,
                        label = "Рывок",
                        contentDesc = stringResource(R.string.hud_dash_cd),
                        sizeDp = 54.dp,
                        onPress = onDash,
                        accentColor = StaminaOlive,
                        cooldownFraction = hud.dashCooldownFrac,
                        enabled = hud.canAffordDash,
                        tag = "hud_dash_button",
                        modifier = Modifier.align(Alignment.TopStart).offset(x = 42.dp, y = 134.dp)
                    )
                    // Primary Attack (large corner anchor, supports press & hold for combo!)
                    CombatActionButton(
                        icon = Icons.Filled.SportsMartialArts,
                        label = "УДАР",
                        contentDesc = stringResource(R.string.hud_attack_cd),
                        sizeDp = 76.dp,
                        onPress = onAttackPress,
                        onHoldChanged = onAttackHold,
                        accentColor = AntiqueBrass,
                        fillColor = BloodCrimson,
                        enabled = hud.canAffordAttack,
                        tag = "hud_attack_button",
                        modifier = Modifier.align(Alignment.TopStart).offset(x = 108.dp, y = 114.dp)
                    )
                }
            }
        }

        // Modal Overlays
        when (overlay) {
            GameOverlay.None -> Unit
            GameOverlay.Pause -> PauseOverlay(
                onResume = onCloseOverlay,
                onOpenDevMenu = onOpenDevMenu,
                onSaveAndExit = onSaveAndExit,
                onAbandon = onAbandonRun,
                debugLevel1Enabled = debugLevel1Enabled,
                onToggleDebugLevel1 = onToggleDebugLevel1
            )
            is GameOverlay.Inventory -> InventoryOverlay(
                state = overlay.state,
                heroPreview = heroPreview,
                onEquip = onEquipItem,
                onUnequip = onUnequipSlot,
                onRepair = onRepairItem,
                onRepairAll = onRepairAll,
                onSalvage = onSalvageItem,
                onDrop = onDropItem,
                onClose = onCloseOverlay
            )
            is GameOverlay.LevelUp -> LevelUpOverlay(
                offer = overlay.offer,
                onConfirm = onConfirmLevelUp
            )
            is GameOverlay.Anvil -> AnvilOverlay(
                state = overlay.state,
                notice = anvilNotice,
                onRest = onAnvilRest,
                onSharpen = onAnvilSharpen,
                onForge = onAnvilForge,
                onClose = onCloseOverlay
            )
            is GameOverlay.Summary -> RunSummaryOverlay(
                data = overlay.data,
                onToCamp = onSummaryToCamp,
                onRetry = onSummaryRetry
            )
        }

        // Level 1 prototype end fade-to-black & restart overlay
        if (hud.level1FadeAlpha > 0.01f || hud.isLevel1PrototypeEnded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (hud.isLevel1PrototypeEnded) 1f else hud.level1FadeAlpha.coerceIn(0f, 1f)))
                    .safeDrawingPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (hud.isLevel1PrototypeEnded) {
                    GothicPanel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 380.dp)
                            .testTag("level1_end_overlay"),
                        borderColor = AntiqueBrass
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.level1_end_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = BrassBright,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.level1_end_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = AshLinen
                            )
                            Spacer(Modifier.height(4.dp))
                            IronPrimaryButton(
                                text = stringResource(R.string.level1_end_restart),
                                onClick = onRestartLevel1,
                                icon = Icons.Filled.Refresh,
                                modifier = Modifier.fillMaxWidth(),
                                tag = "level1_restart_button"
                            )
                        }
                    }
                }
            }
        }
    }
}
