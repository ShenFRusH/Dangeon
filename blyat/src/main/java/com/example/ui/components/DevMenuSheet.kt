package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.DevTuningCategory
import com.example.model.DevTuningConfig
import com.example.ui.theme.GreyboxHeroAmber
import com.example.ui.theme.GreyboxMuted
import com.example.ui.theme.GreyboxOutline
import com.example.ui.theme.GreyboxSurface
import com.example.ui.theme.GreyboxText
import com.example.ui.theme.GreyboxVoid
import com.example.ui.theme.GreyboxWallHit
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StaminaOlive
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DevTuningOverlay(
    visible: Boolean,
    config: DevTuningConfig,
    isSandbox: Boolean,
    onUpdate: (DevTuningConfig) -> Unit,
    onResetCategory: (DevTuningCategory) -> Unit,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit
) {
    if (visible) {
        BackHandler(onBack = onDismiss)
    }

    var selectedCategory by remember { mutableStateOf(DevTuningCategory.MOVEMENT) }
    var halfHeight by remember { mutableStateOf(true) }
    var showResetAllDialog by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(copiedNotice) {
        if (copiedNotice) {
            delay(1800L)
            copiedNotice = false
        }
    }

    val heightFraction by animateFloatAsState(
        targetValue = if (halfHeight) 0.52f else 0.86f,
        animationSpec = tween(200),
        label = "dev_sheet_height"
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (halfHeight && isSandbox) 0.14f else 0.56f,
        animationSpec = tween(200),
        label = "dev_scrim_alpha"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianVoid.copy(alpha = scrimAlpha))
                .statusBarsPadding()
        ) {
            // Tap scrim outside sheet to dismiss
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )

            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(tween(220)) { it },
                exit = slideOutVertically(tween(180)) { it },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                        .fillMaxHeight(heightFraction)
                        .testTag("dev_menu_sheet"),
                    color = GreyboxVoid.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    border = BorderStroke(1.dp, GreyboxHeroAmber.copy(alpha = 0.55f)),
                    shadowElevation = 14.dp
                ) {
                    val totalDiff = remember(config) { config.diffCount() }
                    val catDiff = remember(config, selectedCategory) { config.diffCount(selectedCategory) }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                    ) {
                        // Top bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.dev_menu_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = GreyboxText,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (totalDiff > 0) {
                                        Surface(
                                            color = GreyboxHeroAmber.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(4.dp),
                                            border = BorderStroke(1.dp, GreyboxHeroAmber.copy(alpha = 0.7f))
                                        ) {
                                            Text(
                                                text = "$totalDiff",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = GreyboxHeroAmber,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                if (copiedNotice) {
                                    Text(
                                        text = stringResource(R.string.dev_menu_copied),
                                        fontSize = 11.sp,
                                        color = StaminaOlive,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            IconButton(
                                onClick = { halfHeight = !halfHeight },
                                modifier = Modifier.testTag("dev_menu_toggle_height")
                            ) {
                                Icon(
                                    imageVector = if (halfHeight) Icons.Filled.UnfoldMore else Icons.Filled.UnfoldLess,
                                    contentDescription = stringResource(R.string.dev_menu_height_cd),
                                    tint = GreyboxText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("dev_tuning", config.toSummaryText()))
                                    copiedNotice = true
                                },
                                modifier = Modifier.testTag("dev_menu_copy")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.dev_menu_copy_cd),
                                    tint = GreyboxHeroAmber,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { showResetAllDialog = true },
                                enabled = totalDiff > 0,
                                modifier = Modifier.testTag("dev_menu_reset_all")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = stringResource(R.string.dev_menu_reset_all_cd),
                                    tint = if (totalDiff > 0) GreyboxWallHit else GreyboxMuted.copy(alpha = 0.45f),
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("dev_menu_close")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = GreyboxText,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        // Category tabs
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(DevTuningCategory.entries) { cat ->
                                val selected = cat == selectedCategory
                                val count = remember(config, cat) { config.diffCount(cat) }
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { selectedCategory = cat }
                                        .testTag("dev_tab_${cat.name.lowercase()}"),
                                    color = if (selected) GreyboxHeroAmber.copy(alpha = 0.22f) else GreyboxSurface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) GreyboxHeroAmber else GreyboxOutline
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = categoryIcon(cat),
                                            contentDescription = null,
                                            tint = if (selected) GreyboxHeroAmber else GreyboxMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = cat.title,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) GreyboxHeroAmber else GreyboxText
                                        )
                                        if (count > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(GreyboxHeroAmber)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = GreyboxOutline, thickness = 1.dp)

                        // Parameter list for selected category
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "header_${selectedCategory.name}") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = selectedCategory.subtitle,
                                        fontSize = 11.sp,
                                        color = GreyboxMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { onResetCategory(selectedCategory) },
                                        enabled = catDiff > 0,
                                        modifier = Modifier.testTag("dev_reset_category")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.dev_menu_reset_cat),
                                            fontSize = 11.sp,
                                            color = if (catDiff > 0) GreyboxHeroAmber else GreyboxMuted.copy(alpha = 0.45f)
                                        )
                                    }
                                }
                                if (isSandbox && selectedCategory in setOf(
                                        DevTuningCategory.ENEMIES,
                                        DevTuningCategory.ITEMS,
                                        DevTuningCategory.DUNGEON
                                    )
                                ) {
                                    Text(
                                        text = stringResource(R.string.dev_menu_sandbox_note),
                                        fontSize = 10.sp,
                                        color = GreyboxHeroAmber.copy(alpha = 0.85f),
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                            }

                            item(key = "body_${selectedCategory.name}") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CategoryControls(selectedCategory, config, onUpdate)
                                }
                            }

                            item(key = "bottom_spacer") {
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResetAllDialog) {
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            containerColor = GreyboxSurface,
            titleContentColor = GreyboxText,
            textContentColor = GreyboxMuted,
            title = { Text(stringResource(R.string.dev_menu_reset_all_title), style = MaterialTheme.typography.titleMedium) },
            text = { Text(stringResource(R.string.dev_menu_reset_all_body), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetAllDialog = false
                        onResetAll()
                    },
                    modifier = Modifier.testTag("dev_confirm_reset_all")
                ) {
                    Text(stringResource(R.string.action_confirm), color = GreyboxWallHit, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = GreyboxText)
                }
            }
        )
    }
}

@Composable
private fun CategoryControls(
    category: DevTuningCategory,
    c: DevTuningConfig,
    onUpdate: (DevTuningConfig) -> Unit
) {
    val d = DevTuningConfig.DEFAULT
    val u = DevTuningConfig.UNIT_LABEL
    when (category) {
        DevTuningCategory.MOVEMENT -> {
            BoolRow("Фикс. скорость джойстика", "Любое отклонение задаёт полную скорость с разгоном и инерцией", c.fixedStickSpeed, d.fixedStickSpeed, "fixed_stick") { onUpdate(c.copy(fixedStickSpeed = it)) }
            FloatRow("Скорость бега", c.moveSpeed, d.moveSpeed, 0.5f..10.0f, fivePctFloat(d.moveSpeed), "кл/с", "move_speed") { onUpdate(c.copy(moveSpeed = it)) }
            FloatRow("Скорость бега за 1 ЛОВ", c.moveSpeedPerAgi, d.moveSpeedPerAgi, 0.0f..0.5f, fivePctFloat(d.moveSpeedPerAgi), "кл/с", "move_speed_agi") { onUpdate(c.copy(moveSpeedPerAgi = it)) }
            FloatRow("Разгон", c.moveAccel, d.moveAccel, 0.5f..60.0f, fivePctFloat(d.moveAccel), "кл/с²", "move_accel") { onUpdate(c.copy(moveAccel = it)) }
            FloatRow("Торможение (инерция)", c.moveDecel, d.moveDecel, 0.5f..60.0f, fivePctFloat(d.moveDecel), "кл/с²", "move_decel", "Меньше — длиннее скольжение") { onUpdate(c.copy(moveDecel = it)) }
            FloatRow("Скорость поворота", c.turnSpeedDeg, d.turnSpeedDeg, 10f..720f, fivePctFloat(d.turnSpeedDeg), "°/с", "turn_speed") { onUpdate(c.copy(turnSpeedDeg = it)) }
            FloatRow("Мёртвая зона джойстика", c.joystickDeadzone, d.joystickDeadzone, 0.02f..0.50f, fivePctFloat(d.joystickDeadzone), "", "deadzone") { onUpdate(c.copy(joystickDeadzone = it)) }
            FloatRow("Скорость рывка", c.dashSpeed, d.dashSpeed, 1.0f..24.0f, fivePctFloat(d.dashSpeed), "кл/с", "dash_speed") { onUpdate(c.copy(dashSpeed = it)) }
            FloatRow("Длительность рывка", c.dashDuration, d.dashDuration, 0.05f..0.60f, fivePctFloat(d.dashDuration), "с", "dash_dur") { onUpdate(c.copy(dashDuration = it)) }
            FloatRow("Откат рывка", c.dashCooldown, d.dashCooldown, 0.05f..4.0f, fivePctFloat(d.dashCooldown), "с", "dash_cd") { onUpdate(c.copy(dashCooldown = it)) }
            FloatRow("Цена рывка", c.dashStaminaCost, d.dashStaminaCost, 0f..80f, fivePctFloat(d.dashStaminaCost), "ед.", "dash_cost") { onUpdate(c.copy(dashStaminaCost = it)) }
            FloatRow("Доп. неуязвимость рывка", c.dashInvulnBonusSec, d.dashInvulnBonusSec, 0.0f..0.8f, fivePctFloat(d.dashInvulnBonusSec), "с", "c_iframe") { onUpdate(c.copy(dashInvulnBonusSec = it)) }
            IntRow("Буфер нажатия", c.inputBufferMs, d.inputBufferMs, 20..400, fivePctInt(d.inputBufferMs), "мс", "input_buf") { onUpdate(c.copy(inputBufferMs = it)) }
            FloatRow("Радиус коллизии героя", c.heroRadius, d.heroRadius, 0.15f..0.48f, fivePctFloat(d.heroRadius), "кл.", "hero_radius") { onUpdate(c.copy(heroRadius = it)) }
        }
        DevTuningCategory.CAMERA -> {
            IntRow("Отдаление камеры", c.cameraZoomUnits, d.cameraZoomUnits, 11..40, fivePctInt(d.cameraZoomUnits), u, "cam_zoom") { onUpdate(c.copy(cameraZoomUnits = it)) }
            FloatRow("Гориз. смещение", c.cameraDistOffset, d.cameraDistOffset, 4.0f..18.0f, fivePctFloat(d.cameraDistOffset), "кл.", "cam_dist") { onUpdate(c.copy(cameraDistOffset = it)) }
            FloatRow("Высота камеры", c.cameraHeight, d.cameraHeight, 4.0f..22.0f, fivePctFloat(d.cameraHeight), "кл.", "cam_height") { onUpdate(c.copy(cameraHeight = it)) }
            IntRow("Плавность следования", c.cameraSmoothUnits, d.cameraSmoothUnits, 2..66, fivePctInt(d.cameraSmoothUnits), u, "cam_smooth") { onUpdate(c.copy(cameraSmoothUnits = it)) }
            FloatRow("FOV (портрет)", c.cameraFovPortrait, d.cameraFovPortrait, 24f..72f, fivePctFloat(d.cameraFovPortrait), "°", "cam_fov_p") { onUpdate(c.copy(cameraFovPortrait = it)) }
            FloatRow("FOV (альбом)", c.cameraFovLandscape, d.cameraFovLandscape, 20f..65f, fivePctFloat(d.cameraFovLandscape), "°", "cam_fov_l") { onUpdate(c.copy(cameraFovLandscape = it)) }
            IntRow("Сила тряски", c.cameraShakeUnits, d.cameraShakeUnits, 0..50, fivePctInt(d.cameraShakeUnits), u, "cam_shake") { onUpdate(c.copy(cameraShakeUnits = it)) }
        }
        DevTuningCategory.HERO -> {
            BoolRow("Неуязвимость (тест)", "Герой не получает урон в забеге", c.godMode, d.godMode, "god_mode") { onUpdate(c.copy(godMode = it)) }
            IntRow("Базовое ОЗ", c.baseHp, d.baseHp, 1..500, fivePctInt(d.baseHp), "ед.", "base_hp") { onUpdate(c.copy(baseHp = it)) }
            IntRow("ОЗ за 1 СТО", c.hpPerVit, d.hpPerVit, 0..50, fivePctInt(d.hpPerVit), "ед.", "hp_vit") { onUpdate(c.copy(hpPerVit = it)) }
            IntRow("Базовая выносливость", c.baseStamina, d.baseStamina, 5..300, fivePctInt(d.baseStamina), "ед.", "base_stam") { onUpdate(c.copy(baseStamina = it)) }
            IntRow("Выносливость за 1 ВЫД", c.staminaPerEnd, d.staminaPerEnd, 0..40, fivePctInt(d.staminaPerEnd), "ед.", "stam_end") { onUpdate(c.copy(staminaPerEnd = it)) }
            FloatRow("Базовый реген вын.", c.baseStaminaRegen, d.baseStaminaRegen, 0.5f..80f, fivePctFloat(d.baseStaminaRegen), "ед/с", "base_regen", "×0.25 во время атаки/рывка") { onUpdate(c.copy(baseStaminaRegen = it)) }
            FloatRow("Реген вын. за 1 ВЫД", c.staminaRegenPerEnd, d.staminaRegenPerEnd, 0f..15f, fivePctFloat(d.staminaRegenPerEnd), "ед/с", "regen_end") { onUpdate(c.copy(staminaRegenPerEnd = it)) }
            IntRow("Урон за 1 СИЛ", c.damagePerStr, d.damagePerStr, 0..30, fivePctInt(d.damagePerStr), "ед.", "dmg_str") { onUpdate(c.copy(damagePerStr = it)) }
            IntRow("Мин. разброс урона", c.damageSpreadMinPct, d.damageSpreadMinPct, 10..150, fivePctInt(d.damageSpreadMinPct), "%", "dmg_spread_min") { onUpdate(c.copy(damageSpreadMinPct = it)) }
            IntRow("Макс. разброс урона", c.damageSpreadMaxPct, d.damageSpreadMaxPct, 10..200, fivePctInt(d.damageSpreadMaxPct), "%", "dmg_spread_max") { onUpdate(c.copy(damageSpreadMaxPct = it)) }
            FloatRow("Базовый шанс крита", c.baseCritChancePct, d.baseCritChancePct, 0f..100f, fivePctFloat(d.baseCritChancePct), "%", "crit_base") { onUpdate(c.copy(baseCritChancePct = it)) }
            FloatRow("Крит за 1 ЛОВ", c.critPerAgiPct, d.critPerAgiPct, 0f..20f, fivePctFloat(d.critPerAgiPct), "%", "crit_agi") { onUpdate(c.copy(critPerAgiPct = it)) }
            FloatRow("Базовая сила крита", c.baseCritDamagePct, d.baseCritDamagePct, 100f..400f, fivePctFloat(d.baseCritDamagePct), "%", "crit_dmg") { onUpdate(c.copy(baseCritDamagePct = it)) }
            FloatRow("Скор. атаки за 1 ЛОВ", c.attackSpeedPerAgiPct, d.attackSpeedPerAgiPct, 0f..30f, fivePctFloat(d.attackSpeedPerAgiPct), "%", "aspd_agi", "Для ЛОВ > 4") { onUpdate(c.copy(attackSpeedPerAgiPct = it)) }
            IntRow("Базовые заряды фляги", c.baseFlasks, d.baseFlasks, 0..15, fivePctInt(d.baseFlasks), "шт.", "base_flask") { onUpdate(c.copy(baseFlasks = it)) }
            FloatRow("Лечение фляги", c.flaskHealPct, d.flaskHealPct, 1f..100f, fivePctFloat(d.flaskHealPct), "%", "flask_pct", "От макс. ОЗ") { onUpdate(c.copy(flaskHealPct = it)) }
            FloatRow("Неуязвимость после удара", c.hitInvulnSec, d.hitInvulnSec, 0f..2.0f, fivePctFloat(d.hitInvulnSec), "с", "hit_iframe") { onUpdate(c.copy(hitInvulnSec = it)) }
        }
        DevTuningCategory.COMBAT -> {
            FloatRow("Цена удара (выносл.)", c.attackStaminaCost, d.attackStaminaCost, 0f..60f, 0.5f, "ед.", "c_stam_cost", "Шаг 1–2: ×1.0, шаг 3: ×1.25") { onUpdate(c.copy(attackStaminaCost = it)) }
            FloatRow("Окно сброса комбо", c.comboResetSec, d.comboResetSec, 0.2f..3.0f, fivePctFloat(d.comboResetSec), "с", "c_combo") { onUpdate(c.copy(comboResetSec = it)) }
            FloatRow("Длит. удара (шаг 1–2)", c.attackDurStep12Sec, d.attackDurStep12Sec, 0.08f..1.0f, fivePctFloat(d.attackDurStep12Sec), "с", "c_dur12") { onUpdate(c.copy(attackDurStep12Sec = it)) }
            FloatRow("Длит. удара (шаг 3)", c.attackDurStep3Sec, d.attackDurStep3Sec, 0.08f..1.2f, fivePctFloat(d.attackDurStep3Sec), "с", "c_dur3") { onUpdate(c.copy(attackDurStep3Sec = it)) }
            FloatRow("Урон комбо (шаг 1)", c.comboDmgStep1, d.comboDmgStep1, 0.2f..3.0f, fivePctFloat(d.comboDmgStep1), "", "c_cdmg1") { onUpdate(c.copy(comboDmgStep1 = it)) }
            FloatRow("Урон комбо (шаг 2)", c.comboDmgStep2, d.comboDmgStep2, 0.2f..3.0f, fivePctFloat(d.comboDmgStep2), "", "c_cdmg2") { onUpdate(c.copy(comboDmgStep2 = it)) }
            FloatRow("Урон комбо (шаг 3)", c.comboDmgStep3, d.comboDmgStep3, 0.2f..4.0f, fivePctFloat(d.comboDmgStep3), "", "c_cdmg3") { onUpdate(c.copy(comboDmgStep3 = it)) }
            FloatRow("Шаг вперёд (шаг 1–2)", c.lungeDistStep12, d.lungeDistStep12, 0f..2.0f, fivePctFloat(d.lungeDistStep12), "кл.", "c_lunge12") { onUpdate(c.copy(lungeDistStep12 = it)) }
            FloatRow("Шаг вперёд (шаг 3)", c.lungeDistStep3, d.lungeDistStep3, 0f..2.5f, fivePctFloat(d.lungeDistStep3), "кл.", "c_lunge3") { onUpdate(c.copy(lungeDistStep3 = it)) }
            FloatRow("Отдача (шаг 1–2)", c.knockbackDistStep12, d.knockbackDistStep12, 0f..3.0f, fivePctFloat(d.knockbackDistStep12), "кл.", "c_kb12") { onUpdate(c.copy(knockbackDistStep12 = it)) }
            FloatRow("Отдача (шаг 3)", c.knockbackDistStep3, d.knockbackDistStep3, 0f..3.5f, fivePctFloat(d.knockbackDistStep3), "кл.", "c_kb3") { onUpdate(c.copy(knockbackDistStep3 = it)) }
            FloatRow("Скорость при ударе", c.attackMoveSpeedRatio, d.attackMoveSpeedRatio, 0f..1.0f, fivePctFloat(d.attackMoveSpeedRatio), "", "c_slow") { onUpdate(c.copy(attackMoveSpeedRatio = it)) }
            FloatRow("Откат боевого клича", c.warCryCooldownSec, d.warCryCooldownSec, 1.0f..45.0f, fivePctFloat(d.warCryCooldownSec), "с", "c_cry_cd") { onUpdate(c.copy(warCryCooldownSec = it)) }
            FloatRow("Длит. боевого клича", c.warCryDurationSec, d.warCryDurationSec, 0.5f..20.0f, fivePctFloat(d.warCryDurationSec), "с", "c_cry_dur") { onUpdate(c.copy(warCryDurationSec = it)) }
            FloatRow("Бонус бега (клич)", c.warCryMoveBonusPct, d.warCryMoveBonusPct, 0f..100f, fivePctFloat(d.warCryMoveBonusPct), "%", "c_cry_mv") { onUpdate(c.copy(warCryMoveBonusPct = it)) }
            FloatRow("Бонус атаки (клич)", c.warCryAttackSpeedBonusPct, d.warCryAttackSpeedBonusPct, 0f..100f, fivePctFloat(d.warCryAttackSpeedBonusPct), "%", "c_cry_as") { onUpdate(c.copy(warCryAttackSpeedBonusPct = it)) }
            FloatRow("Бонус урона (клич)", c.warCryDamageBonusPct, d.warCryDamageBonusPct, 0f..100f, fivePctFloat(d.warCryDamageBonusPct), "%", "c_cry_dmg", "В аддитивное ведро Урон%") { onUpdate(c.copy(warCryDamageBonusPct = it)) }
            IntRow("Дальность удара", c.meleeRangeUnits, d.meleeRangeUnits, 10..50, fivePctInt(d.meleeRangeUnits), u, "c_range") { onUpdate(c.copy(meleeRangeUnits = it)) }
            IntRow("Откаты умений", c.cooldownUnits, d.cooldownUnits, 2..60, fivePctInt(d.cooldownUnits), u, "c_cd") { onUpdate(c.copy(cooldownUnits = it)) }
        }
        DevTuningCategory.ENEMIES -> {
            IntRow("ОЗ врагов", c.enemyHpUnits, d.enemyHpUnits, 2..100, fivePctInt(d.enemyHpUnits), u, "e_hp") { onUpdate(c.copy(enemyHpUnits = it)) }
            IntRow("Урон врагов", c.enemyDamageUnits, d.enemyDamageUnits, 2..100, fivePctInt(d.enemyDamageUnits), u, "e_dmg") { onUpdate(c.copy(enemyDamageUnits = it)) }
            IntRow("Скорость врагов", c.enemySpeedUnits, d.enemySpeedUnits, 4..60, fivePctInt(d.enemySpeedUnits), u, "e_spd") { onUpdate(c.copy(enemySpeedUnits = it)) }
            IntRow("Дальность агра", c.enemyAggroUnits, d.enemyAggroUnits, 4..50, fivePctInt(d.enemyAggroUnits), u, "e_aggro") { onUpdate(c.copy(enemyAggroUnits = it)) }
            IntRow("Время замаха", c.enemyWindupUnits, d.enemyWindupUnits, 6..60, fivePctInt(d.enemyWindupUnits), u, "e_windup") { onUpdate(c.copy(enemyWindupUnits = it)) }
            IntRow("Пауза между атаками", c.enemyCooldownUnits, d.enemyCooldownUnits, 6..60, fivePctInt(d.enemyCooldownUnits), u, "e_cd") { onUpdate(c.copy(enemyCooldownUnits = it)) }
            IntRow("Кол-во врагов (спавн)", c.enemySpawnUnits, d.enemySpawnUnits, 0..60, fivePctInt(d.enemySpawnUnits), u, "e_spawn", "Применится на следующем этаже") { onUpdate(c.copy(enemySpawnUnits = it)) }
        }
        DevTuningCategory.ITEMS -> {
            IntRow("Шанс выпадения", c.itemDropChanceUnits, d.itemDropChanceUnits, 0..80, fivePctInt(d.itemDropChanceUnits), u, "i_drop") { onUpdate(c.copy(itemDropChanceUnits = it)) }
            IntRow("Качество предметов", c.itemQualityUnits, d.itemQualityUnits, 0..80, fivePctInt(d.itemQualityUnits), u, "i_qual") { onUpdate(c.copy(itemQualityUnits = it)) }
            IntRow("Сила статов предметов", c.itemStatUnits, d.itemStatUnits, 4..80, fivePctInt(d.itemStatUnits), u, "i_stat", "Для новых найденных вещей") { onUpdate(c.copy(itemStatUnits = it)) }
            IntRow("Золото", c.goldUnits, d.goldUnits, 0..100, fivePctInt(d.goldUnits), u, "i_gold") { onUpdate(c.copy(goldUnits = it)) }
            IntRow("Железная руда", c.ironUnits, d.ironUnits, 0..100, fivePctInt(d.ironUnits), u, "i_iron") { onUpdate(c.copy(ironUnits = it)) }
            IntRow("Опыт", c.xpUnits, d.xpUnits, 2..100, fivePctInt(d.xpUnits), u, "i_xp") { onUpdate(c.copy(xpUnits = it)) }
            FloatRow("Магнит лута", c.lootMagnetRadius, d.lootMagnetRadius, 0.5f..8.0f, fivePctFloat(d.lootMagnetRadius), "кл.", "i_mag") { onUpdate(c.copy(lootMagnetRadius = it)) }
        }
        DevTuningCategory.DUNGEON -> {
            IntRow("Сдвиг числа комнат", c.roomCountDelta, d.roomCountDelta, -4..6, 1, "комн.", "d_rooms") { onUpdate(c.copy(roomCountDelta = it)) }
            IntRow("Полуширина коридора", c.corridorHalfWidth, d.corridorHalfWidth, 1..2, fivePctInt(d.corridorHalfWidth), "кл.", "d_corr", "1 = 3 кл., 2 = 5 кл.") { onUpdate(c.copy(corridorHalfWidth = it)) }
            FloatRow("Радиус обзора (туман)", c.fogRevealRadius, d.fogRevealRadius, 3.0f..18.0f, fivePctFloat(d.fogRevealRadius), "кл.", "d_fog", "Применяется сразу") { onUpdate(c.copy(fogRevealRadius = it)) }
            IntRow("Кол-во ящиков/бочек", c.propCountUnits, d.propCountUnits, 0..60, fivePctInt(d.propCountUnits), u, "d_props") { onUpdate(c.copy(propCountUnits = it)) }
        }
    }
}

private fun fivePctInt(baseValue: Int): Int =
    (abs(baseValue) * 0.05f).roundToInt().coerceAtLeast(1)

private fun fivePctFloat(baseValue: Float): Float =
    ((abs(baseValue) * 0.05f * 100f).roundToInt() / 100f).coerceAtLeast(0.01f)

@Composable
private fun BoolRow(
    label: String,
    hint: String,
    value: Boolean,
    defaultValue: Boolean,
    key: String,
    onChange: (Boolean) -> Unit
) {
    val modified = value != defaultValue
    Surface(
        color = GreyboxSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (modified) GreyboxHeroAmber.copy(alpha = 0.65f) else GreyboxOutline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (modified) GreyboxHeroAmber else GreyboxText)
                Text(hint, fontSize = 11.sp, color = GreyboxMuted, lineHeight = 14.sp)
            }
            Switch(
                checked = value,
                onCheckedChange = onChange,
                modifier = Modifier.testTag("dev_switch_$key"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = GreyboxVoid,
                    checkedTrackColor = GreyboxHeroAmber,
                    uncheckedThumbColor = GreyboxMuted,
                    uncheckedTrackColor = GreyboxVoid,
                    uncheckedBorderColor = GreyboxOutline
                )
            )
        }
    }
}

@Composable
private fun FloatRow(
    label: String,
    value: Float,
    defaultValue: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    unit: String,
    key: String,
    hint: String? = null,
    onChange: (Float) -> Unit
) {
    val modified = abs(value - defaultValue) > 0.004f
    val u = if (unit.isNotEmpty()) " $unit" else ""
    fun snap(v: Float): Float {
        val raw = (((v - defaultValue) / step).roundToInt() * step + defaultValue).coerceIn(range.start, range.endInclusive)
        return (raw * 100f).roundToInt() / 100f
    }

    SliderCard(
        label = label,
        valueText = "${DevTuningConfig.fmt(value)}$u",
        defaultText = if (modified) "${DevTuningConfig.fmt(defaultValue)}$u" else null,
        hint = hint,
        modified = modified,
        sliderValue = value.coerceIn(range.start, range.endInclusive),
        sliderRange = range,
        onSliderChange = { onChange(snap(it)) },
        onDecrement = { onChange(snap(value - step)) },
        onIncrement = { onChange(snap(value + step)) },
        key = key
    )
}

@Composable
private fun IntRow(
    label: String,
    value: Int,
    defaultValue: Int,
    range: IntRange,
    step: Int,
    unit: String,
    key: String,
    hint: String? = null,
    onChange: (Int) -> Unit
) {
    val modified = value != defaultValue
    val u = if (unit.isNotEmpty()) " $unit" else ""
    fun snap(v: Float): Int = (((v - defaultValue) / step).roundToInt() * step + defaultValue).coerceIn(range.first, range.last)

    SliderCard(
        label = label,
        valueText = "$value$u",
        defaultText = if (modified) "$defaultValue$u" else null,
        hint = hint,
        modified = modified,
        sliderValue = value.coerceIn(range.first, range.last).toFloat(),
        sliderRange = range.first.toFloat()..range.last.toFloat(),
        onSliderChange = { onChange(snap(it)) },
        onDecrement = { onChange(snap((value - step).toFloat())) },
        onIncrement = { onChange(snap((value + step).toFloat())) },
        key = key
    )
}

@Composable
private fun SliderCard(
    label: String,
    valueText: String,
    defaultText: String?,
    hint: String?,
    modified: Boolean,
    sliderValue: Float,
    sliderRange: ClosedFloatingPointRange<Float>,
    onSliderChange: (Float) -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    key: String
) {
    Surface(
        color = GreyboxSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (modified) GreyboxHeroAmber.copy(alpha = 0.65f) else GreyboxOutline)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (modified) GreyboxHeroAmber else GreyboxText,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = valueText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (modified) GreyboxHeroAmber else GreyboxText
                )
                if (defaultText != null) {
                    Text(
                        text = " ($defaultText)",
                        fontSize = 10.sp,
                        color = GreyboxMuted
                    )
                }
            }
            if (hint != null) {
                Text(hint, fontSize = 10.sp, color = GreyboxMuted)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDecrement,
                    modifier = Modifier.testTag("dev_dec_$key")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Remove,
                        contentDescription = stringResource(R.string.dev_menu_dec_cd, label),
                        tint = GreyboxText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Slider(
                    value = sliderValue,
                    onValueChange = onSliderChange,
                    valueRange = sliderRange,
                    modifier = Modifier.weight(1f).testTag("dev_slider_$key"),
                    colors = SliderDefaults.colors(
                        thumbColor = if (modified) GreyboxHeroAmber else GreyboxText,
                        activeTrackColor = GreyboxHeroAmber,
                        inactiveTrackColor = GreyboxOutline
                    )
                )
                IconButton(
                    onClick = onIncrement,
                    modifier = Modifier.testTag("dev_inc_$key")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.dev_menu_inc_cd, label),
                        tint = GreyboxText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun categoryIcon(category: DevTuningCategory): ImageVector = when (category) {
    DevTuningCategory.MOVEMENT -> Icons.Filled.DirectionsRun
    DevTuningCategory.CAMERA -> Icons.Filled.Videocam
    DevTuningCategory.HERO -> Icons.Filled.Person
    DevTuningCategory.COMBAT -> Icons.Filled.SportsMartialArts
    DevTuningCategory.ENEMIES -> Icons.Filled.BugReport
    DevTuningCategory.ITEMS -> Icons.Filled.Inventory2
    DevTuningCategory.DUNGEON -> Icons.Filled.GridView
}
