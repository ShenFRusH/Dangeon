package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.Level1RuntimeDebugState
import com.example.model.Level1DebugSnapshot
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BloodCrimson
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.PositiveGreen
import com.example.ui.theme.TorchEmber
import kotlin.math.roundToInt

@Composable
fun Level1DebugPanel(
    snapshot: Level1DebugSnapshot,
    debugState: Level1RuntimeDebugState,
    stressTestStatus: String?,
    isCompactPortrait: Boolean,
    onUpdateDebugState: (Level1RuntimeDebugState) -> Unit,
    onResetDebugState: () -> Unit,
    onRegenerateLevel1: () -> Unit,
    onRunStressTest: () -> Unit,
    soakActive: Boolean = false,
    onToggleSoakTest: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(true) }
    var copiedNotice by remember { mutableStateOf(false) }

    val totalSec = snapshot.levelTimerSec.toInt().coerceAtLeast(0)
    val timerStr = "%02d:%02d".format(totalSec / 60, totalSec % 60)

    Surface(
        color = ObsidianVoid.copy(alpha = 0.86f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, BrassDim.copy(alpha = 0.90f)),
        modifier = modifier
            .widthIn(max = if (isCompactPortrait) 256.dp else 304.dp)
            .testTag("level1_debug_panel")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .testTag("debug_panel_toggle_expand"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.BugReport,
                        contentDescription = null,
                        tint = TorchEmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.level1_debug_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = BrassBright,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.level1_debug_collapse_cd else R.string.level1_debug_expand_cd
                    ),
                    tint = AshLinen,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (isCompactPortrait) 280.dp else 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.level1_debug_seed, snapshot.seed),
                        style = MaterialTheme.typography.labelSmall,
                        color = ParchmentInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.level1_debug_grid_extended,
                            snapshot.gridWidth, snapshot.gridHeight,
                            snapshot.mapMetersW, snapshot.mapMetersH,
                            snapshot.mapAreaM2
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = AshLinen
                    )
                    Text(
                        text = stringResource(
                            R.string.level1_debug_enemies,
                            snapshot.totalHounds, snapshot.houndPacksCount,
                            snapshot.gravediggersCount, snapshot.totalEnemies,
                            snapshot.enemyDensityPer1000m2
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = AshLinen
                    )
                    Text(
                        text = stringResource(
                            R.string.level1_debug_objects,
                            snapshot.cratesCount, snapshot.chestsCount,
                            snapshot.graveBlocksCount, snapshot.treesCount
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = AshLinen
                    )
                    Text(
                        text = stringResource(R.string.level1_debug_graves, snapshot.graveOrientationsSummary),
                        style = MaterialTheme.typography.labelSmall,
                        color = AshLinen
                    )
                    Text(
                        text = stringResource(
                            R.string.level1_debug_landmarks,
                            snapshot.cryptCellX, snapshot.cryptCellY,
                            snapshot.storehouseCellX, snapshot.storehouseCellY
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = AshLinen
                    )
                    Text(
                        text = stringResource(R.string.level1_debug_perf, timerStr, snapshot.drawCalls, snapshot.vramMiB),
                        style = MaterialTheme.typography.labelSmall,
                        color = ParchmentInk
                    )

                    if (stressTestStatus != null) {
                        Text(
                            text = stressTestStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stressTestStatus.contains("OK")) PositiveGreen else TorchEmber
                        )
                    }

                    // Lighting & Fog sliders (v1.2.1)
                    DebugSliderRow(
                        label = stringResource(R.string.debug_moon_intensity, debugState.moonIntensity),
                        value = debugState.moonIntensity,
                        valueRange = 0.10f..1.50f,
                        tag = "debug_slider_moon",
                        onChange = { onUpdateDebugState(debugState.copy(moonIntensity = it)) }
                    )
                    DebugSliderRow(
                        label = stringResource(R.string.debug_ambient_intensity, debugState.ambientIntensity),
                        value = debugState.ambientIntensity,
                        valueRange = 0.05f..0.80f,
                        tag = "debug_slider_ambient",
                        onChange = { onUpdateDebugState(debugState.copy(ambientIntensity = it)) }
                    )
                    DebugSliderRow(
                        label = stringResource(R.string.debug_exposure, debugState.exposure),
                        value = debugState.exposure,
                        valueRange = 0.60f..2.20f,
                        tag = "debug_slider_exposure",
                        onChange = { onUpdateDebugState(debugState.copy(exposure = it)) }
                    )
                    // Dedicated Fog Debug Section (v1.2.3)
                    Surface(
                        color = CharcoalIron.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(5.dp),
                        border = BorderStroke(1.dp, BrassDim.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .testTag("debug_fog_section")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.debug_fog_section).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = BrassBright,
                                fontWeight = FontWeight.Bold
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_fog_enabled_toggle),
                                checked = debugState.fogGroundEnabled,
                                tag = "debug_toggle_fog_enabled",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(fogGroundEnabled = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_ground_fog_density, debugState.fogGroundDensity),
                                value = debugState.fogGroundDensity,
                                valueRange = 0.00f..2.00f,
                                tag = "debug_slider_ground_fog",
                                onChange = { onUpdateDebugState(debugState.copy(fogGroundDensity = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_ground_fog_height, debugState.fogGroundHeight),
                                value = debugState.fogGroundHeight,
                                valueRange = 0.10f..1.20f,
                                tag = "debug_slider_ground_fog_height",
                                onChange = { onUpdateDebugState(debugState.copy(fogGroundHeight = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_hero_clear_radius, debugState.heroClearRadiusCells),
                                value = debugState.heroClearRadiusCells,
                                valueRange = 0.00f..4.00f,
                                tag = "debug_slider_hero_clear_radius",
                                onChange = { onUpdateDebugState(debugState.copy(heroClearRadiusCells = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_ground_mist_strength, debugState.groundMistStrength),
                                value = debugState.groundMistStrength,
                                valueRange = 0.00f..1.80f,
                                tag = "debug_slider_ground_mist_strength",
                                onChange = { onUpdateDebugState(debugState.copy(groundMistStrength = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_fog_drift_speed, debugState.fogDriftSpeed),
                                value = debugState.fogDriftSpeed,
                                valueRange = 0.00f..3.00f,
                                tag = "debug_slider_fog_drift_speed",
                                onChange = { onUpdateDebugState(debugState.copy(fogDriftSpeed = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_dist_fog_density, debugState.distFogDensity),
                                value = debugState.distFogDensity,
                                valueRange = 0.00f..2.50f,
                                tag = "debug_slider_dist_fog",
                                onChange = { onUpdateDebugState(debugState.copy(distFogDensity = it)) }
                            )
                        }
                    }
                    DebugSliderRow(
                        label = stringResource(R.string.debug_player_torch_radius, debugState.playerTorchRadiusCells),
                        value = debugState.playerTorchRadiusCells,
                        valueRange = 3.0f..14.0f,
                        tag = "debug_slider_player_torch_rad",
                        onChange = { onUpdateDebugState(debugState.copy(playerTorchRadiusCells = it)) }
                    )
                    DebugSliderRow(
                        label = stringResource(R.string.debug_env_torch_radius, debugState.envTorchRadiusCells),
                        value = debugState.envTorchRadiusCells,
                        valueRange = 2.0f..12.0f,
                        tag = "debug_slider_env_torch_rad",
                        onChange = { onUpdateDebugState(debugState.copy(envTorchRadiusCells = it)) }
                    )
                    DebugSliderRow(
                        label = stringResource(R.string.debug_max_lights, debugState.maxDynamicLights),
                        value = debugState.maxDynamicLights.toFloat(),
                        valueRange = 0f..8f,
                        steps = 7,
                        tag = "debug_slider_max_lights",
                        onChange = { onUpdateDebugState(debugState.copy(maxDynamicLights = it.roundToInt().coerceIn(0, 8))) }
                    )

                    // Toggles (v1.2.1)
                    DebugToggleRow(
                        label = stringResource(R.string.debug_ground_detail_toggle),
                        checked = debugState.groundDetail,
                        tag = "debug_toggle_ground_detail",
                        onCheckedChange = { onUpdateDebugState(debugState.copy(groundDetail = it)) }
                    )
                    DebugToggleRow(
                        label = stringResource(R.string.debug_show_collisions_toggle),
                        checked = debugState.showCollisions,
                        tag = "debug_toggle_collisions",
                        onCheckedChange = { onUpdateDebugState(debugState.copy(showCollisions = it)) }
                    )
                    DebugToggleRow(
                        label = stringResource(R.string.debug_show_sector_grid_toggle),
                        checked = debugState.showSectorGrid,
                        tag = "debug_toggle_sector_grid",
                        onCheckedChange = { onUpdateDebugState(debugState.copy(showSectorGrid = it)) }
                    )
                    DebugToggleRow(
                        label = stringResource(R.string.debug_show_auto_aim_toggle),
                        checked = debugState.showAutoAimRadius,
                        tag = "debug_toggle_auto_aim",
                        onCheckedChange = { onUpdateDebugState(debugState.copy(showAutoAimRadius = it)) }
                    )
                    // Line-of-sight cutaway & roof hide section (v1.2.9)
                    Surface(
                        color = CharcoalIron.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(5.dp),
                        border = BorderStroke(1.dp, BrassDim.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .testTag("debug_cutaway_section")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.debug_cut_section).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = BrassBright,
                                fontWeight = FontWeight.Bold
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_show_cut_toggle),
                                checked = debugState.showCutDebug,
                                tag = "debug_toggle_cut_debug",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(showCutDebug = it)) }
                            )
                            if (debugState.showCutDebug) {
                                val placeLabel = stringResource(
                                    if (snapshot.insideBuilding) R.string.debug_cut_state_inside else R.string.debug_cut_state_outside
                                )
                                Text(
                                    text = stringResource(
                                        R.string.debug_cut_readout,
                                        snapshot.activeCutRInner,
                                        snapshot.activeCutROuter,
                                        placeLabel,
                                        snapshot.cryptRoofHide,
                                        snapshot.storeRoofHide
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (snapshot.insideBuilding) TorchEmber else PositiveGreen
                                )
                            }
                            DebugSliderRow(
                                label = stringResource(R.string.debug_cut_radius_inner, debugState.cutRadiusInnerM),
                                value = debugState.cutRadiusInnerM,
                                valueRange = 0.2f..3.5f,
                                tag = "debug_slider_cut_r_inner",
                                onChange = {
                                    val nextOuter = maxOf(debugState.cutRadiusOuterM, it + 0.05f)
                                    onUpdateDebugState(debugState.copy(cutRadiusInnerM = it, cutRadiusOuterM = nextOuter))
                                }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_cut_radius_outer, debugState.cutRadiusOuterM),
                                value = debugState.cutRadiusOuterM,
                                valueRange = 0.4f..5.0f,
                                tag = "debug_slider_cut_r_outer",
                                onChange = {
                                    val safeOuter = maxOf(it, debugState.cutRadiusInnerM + 0.05f)
                                    onUpdateDebugState(debugState.copy(cutRadiusOuterM = safeOuter))
                                }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_cut_radius_inside_inner, debugState.cutRadiusInsideInnerM),
                                value = debugState.cutRadiusInsideInnerM,
                                valueRange = 0.4f..4.5f,
                                tag = "debug_slider_cut_in_r_inner",
                                onChange = {
                                    val nextOuter = maxOf(debugState.cutRadiusInsideOuterM, it + 0.05f)
                                    onUpdateDebugState(debugState.copy(cutRadiusInsideInnerM = it, cutRadiusInsideOuterM = nextOuter))
                                }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_cut_radius_inside_outer, debugState.cutRadiusInsideOuterM),
                                value = debugState.cutRadiusInsideOuterM,
                                valueRange = 0.6f..6.0f,
                                tag = "debug_slider_cut_in_r_outer",
                                onChange = {
                                    val safeOuter = maxOf(it, debugState.cutRadiusInsideInnerM + 0.05f)
                                    onUpdateDebugState(debugState.copy(cutRadiusInsideOuterM = safeOuter))
                                }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_cut_floor_band, debugState.cutFloorBandM),
                                value = debugState.cutFloorBandM,
                                valueRange = 0.0f..2.5f,
                                tag = "debug_slider_cut_floor_band",
                                onChange = { onUpdateDebugState(debugState.copy(cutFloorBandM = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_cut_behind_margin, debugState.cutBehindMarginM),
                                value = debugState.cutBehindMarginM,
                                valueRange = 0.0f..1.5f,
                                tag = "debug_slider_cut_behind_margin",
                                onChange = { onUpdateDebugState(debugState.copy(cutBehindMarginM = it)) }
                            )
                            DebugSliderRow(
                                label = stringResource(R.string.debug_roof_fade_sec, debugState.roofFadeSec),
                                value = debugState.roofFadeSec,
                                valueRange = 0.05f..1.0f,
                                tag = "debug_slider_roof_fade_sec",
                                onChange = { onUpdateDebugState(debugState.copy(roofFadeSec = it)) }
                            )
                        }
                    }

                    // ES 2.0 Performance & Profiling Switches (v1.2.7)
                    Surface(
                        color = CharcoalIron.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(5.dp),
                        border = BorderStroke(1.dp, BrassDim.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .testTag("debug_perf_section")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.debug_perf_section).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = BrassBright,
                                fontWeight = FontWeight.Bold
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_hud_toggle),
                                checked = debugState.perfDebugHudEnabled,
                                tag = "debug_toggle_perf_hud",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfDebugHudEnabled = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_shadows_toggle),
                                checked = debugState.perfShadowsEnabled,
                                tag = "debug_toggle_perf_shadows",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfShadowsEnabled = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_normal_maps_toggle),
                                checked = debugState.perfNormalMapsEnabled,
                                tag = "debug_toggle_perf_normals",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfNormalMapsEnabled = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_fences_toggle),
                                checked = debugState.perfFencesEnabled,
                                tag = "debug_toggle_perf_fences",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfFencesEnabled = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_trees_toggle),
                                checked = debugState.perfTreesEnabled,
                                tag = "debug_toggle_perf_trees",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfTreesEnabled = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_enemies_toggle),
                                checked = debugState.perfEnemiesEnabled,
                                tag = "debug_toggle_perf_enemies",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfEnemiesEnabled = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_merged_fence_toggle),
                                checked = debugState.perfMergedFence,
                                tag = "debug_toggle_perf_merged_fence",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfMergedFence = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_merged_trees_toggle),
                                checked = debugState.perfMergedTrees,
                                tag = "debug_toggle_perf_merged_trees",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfMergedTrees = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_chunk_culling_toggle),
                                checked = debugState.perfChunkCulling,
                                tag = "debug_toggle_perf_chunk_culling",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfChunkCulling = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_terrain_chunks_toggle),
                                checked = debugState.perfTerrainChunks,
                                tag = "debug_toggle_perf_terrain_chunks",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfTerrainChunks = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_fog_opt_toggle),
                                checked = debugState.perfFogOptimized,
                                tag = "debug_toggle_perf_fog_opt",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfFogOptimized = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_fog_light_toggle),
                                checked = debugState.perfFogLight,
                                tag = "debug_toggle_perf_fog_light",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfFogLight = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_shadow_opt_toggle),
                                checked = debugState.perfShadowOpt,
                                tag = "debug_toggle_perf_shadow_opt",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfShadowOpt = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_light_opt_toggle),
                                checked = debugState.perfLightShaderOpt,
                                tag = "debug_toggle_perf_light_opt",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfLightShaderOpt = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_static_batching_toggle),
                                checked = debugState.perfStaticBatching,
                                tag = "debug_toggle_perf_static_batching",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfStaticBatching = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_fixed_timestep_toggle),
                                checked = debugState.perfFixedTimestep,
                                tag = "debug_toggle_perf_fixed_timestep",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfFixedTimestep = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_staggered_ai_toggle),
                                checked = debugState.perfStaggeredAi,
                                tag = "debug_toggle_perf_staggered_ai",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfStaggeredAi = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_alloc_free_astar_toggle),
                                checked = debugState.perfAllocFreeAstar,
                                tag = "debug_toggle_perf_alloc_free_astar",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfAllocFreeAstar = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_hud_throttle_toggle),
                                checked = debugState.perfHudThrottle,
                                tag = "debug_toggle_perf_hud_throttle",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfHudThrottle = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_choreographer_toggle),
                                checked = debugState.perfChoreographerPacing,
                                tag = "debug_toggle_perf_choreographer",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfChoreographerPacing = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_surface_rate_toggle),
                                checked = debugState.perfSurfaceFrameRate,
                                tag = "debug_toggle_perf_surface_rate",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfSurfaceFrameRate = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_eco_scale_toggle),
                                checked = debugState.perfEcoRenderScale,
                                tag = "debug_toggle_perf_eco_scale",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfEcoRenderScale = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_eco_shadow_skip_toggle),
                                checked = debugState.perfEcoShadowSkip,
                                tag = "debug_toggle_perf_eco_shadow_skip",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfEcoShadowSkip = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_eco_fog_single_toggle),
                                checked = debugState.perfEcoFogSingleLayer,
                                tag = "debug_toggle_perf_eco_fog_single",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfEcoFogSingleLayer = it)) }
                            )
                            DebugToggleRow(
                                label = stringResource(R.string.debug_perf_adpf_toggle),
                                checked = debugState.perfAdpf,
                                tag = "debug_toggle_perf_adpf",
                                onCheckedChange = { onUpdateDebugState(debugState.copy(perfAdpf = it)) }
                            )
                            Surface(
                                onClick = onToggleSoakTest,
                                color = if (soakActive) BloodCrimson else CharcoalIron,
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, if (soakActive) BrassBright else AntiqueBrass),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(top = 4.dp)
                                    .testTag("debug_soak_test_button")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text(
                                        text = stringResource(
                                            if (soakActive) R.string.debug_soak_test_stop else R.string.debug_soak_test_start
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (soakActive) BrassBright else ParchmentInk,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Copy config + reset defaults
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("LEVEL1_CONFIG", debugState.toConfigKotlinSnippet()))
                                copiedNotice = true
                            },
                            color = CharcoalIron,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, AntiqueBrass),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("debug_copy_config_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    tint = BrassBright,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (copiedNotice) R.string.debug_config_copied else R.string.debug_copy_config
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (copiedNotice) PositiveGreen else BrassBright,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                copiedNotice = false
                                onResetDebugState()
                            },
                            color = CharcoalIron,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, BrassDim),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("debug_reset_config_button")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.debug_reset_config),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AshLinen,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Regen & 200-seed stress test
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = {
                                copiedNotice = false
                                onRegenerateLevel1()
                            },
                            color = CharcoalIron,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, AntiqueBrass),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("debug_regen_button")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                Text(
                                    text = stringResource(R.string.level1_debug_regen),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BrassBright,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            onClick = onRunStressTest,
                            color = CharcoalIron,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, BrassDim),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("debug_stress_test_button")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                Text(
                                    text = stringResource(R.string.level1_debug_stress_test),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ParchmentInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebugSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    tag: String,
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ParchmentInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onChange,
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = BrassBright,
                activeTrackColor = AntiqueBrass,
                inactiveTrackColor = CharcoalIron
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(tag)
        )
    }
}

@Composable
private fun DebugToggleRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ParchmentInk,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = BrassBright,
                checkedTrackColor = AntiqueBrass.copy(alpha = 0.55f),
                uncheckedThumbColor = AshLinen,
                uncheckedTrackColor = CharcoalIron
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}
