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
    when (category) {
        DevTuningCategory.MOVEMENT -> {
            BoolRow("Фикс. скорость джойстика", "Любое отклонение задаёт полную скорость с разгоном и инерцией", c.fixedStickSpeed, d.fixedStickSpeed, "fixed_stick") { onUpdate(c.copy(fixedStickSpeed = it)) }
            FloatRow("Скорость бега", c.moveSpeed, d.moveSpeed, 1.5f..10.0f, 0.05f, "кл/с", "move_speed") { onUpdate(c.copy(moveSpeed = it)) }
            FloatRow("Разгон", c.moveAccel, d.moveAccel, 1.0f..40.0f, 0.5f, "", "move_accel") { onUpdate(c.copy(moveAccel = it)) }
            FloatRow("Торможение (инерция)", c.moveDecel, d.moveDecel, 1.0f..40.0f, 0.5f, "", "move_decel", "Меньше — длиннее скольжение") { onUpdate(c.copy(moveDecel = it)) }
            FloatRow("Скорость поворота", c.turnSpeed, d.turnSpeed, 2.0f..40.0f, 0.5f, "", "turn_speed") { onUpdate(c.copy(turnSpeed = it)) }
            FloatRow("Мёртвая зона джойстика", c.joystickDeadzone, d.joystickDeadzone, 0.02f..0.45f, 0.01f, "", "deadzone") { onUpdate(c.copy(joystickDeadzone = it)) }
            FloatRow("Скорость рывка", c.dashSpeed, d.dashSpeed, 4.0f..24.0f, 0.2f, "кл/с", "dash_speed") { onUpdate(c.copy(dashSpeed = it)) }
            FloatRow("Длительность рывка", c.dashDuration, d.dashDuration, 0.08f..0.60f, 0.01f, "с", "dash_dur") { onUpdate(c.copy(dashDuration = it)) }
            FloatRow("Откат рывка", c.dashCooldown, d.dashCooldown, 0.05f..3.0f, 0.05f, "с", "dash_cd") { onUpdate(c.copy(dashCooldown = it)) }
            FloatRow("Цена рывка (вын.)", c.dashStaminaCost, d.dashStaminaCost, 0f..80f, 1f, "", "dash_cost") { onUpdate(c.copy(dashStaminaCost = it)) }
            IntRow("Буфер нажатия", c.inputBufferMs, d.inputBufferMs, 40..400, 10, "мс", "input_buf") { onUpdate(c.copy(inputBufferMs = it)) }
            FloatRow("Радиус коллизии героя", c.heroRadius, d.heroRadius, 0.18f..0.48f, 0.01f, "кл.", "hero_radius") { onUpdate(c.copy(heroRadius = it)) }
        }
        DevTuningCategory.CAMERA -> {
            FloatRow("Зум (удаление)", c.cameraZoom, d.cameraZoom, 0.55f..2.0f, 0.05f, "×", "cam_zoom") { onUpdate(c.copy(cameraZoom = it)) }
            FloatRow("Гориз. смещение", c.cameraDistOffset, d.cameraDistOffset, 4.0f..18.0f, 0.2f, "", "cam_dist") { onUpdate(c.copy(cameraDistOffset = it)) }
            FloatRow("Высота камеры", c.cameraHeight, d.cameraHeight, 4.0f..22.0f, 0.2f, "", "cam_height") { onUpdate(c.copy(cameraHeight = it)) }
            FloatRow("Плавность следования", c.cameraSmooth, d.cameraSmooth, 1.0f..25.0f, 0.5f, "", "cam_smooth") { onUpdate(c.copy(cameraSmooth = it)) }
            FloatRow("FOV (портрет)", c.cameraFovPortrait, d.cameraFovPortrait, 24f..72f, 1f, "°", "cam_fov_p") { onUpdate(c.copy(cameraFovPortrait = it)) }
            FloatRow("FOV (альбом)", c.cameraFovLandscape, d.cameraFovLandscape, 20f..65f, 1f, "°", "cam_fov_l") { onUpdate(c.copy(cameraFovLandscape = it)) }
            FloatRow("Сила тряски", c.cameraShakeMult, d.cameraShakeMult, 0.0f..2.5f, 0.1f, "×", "cam_shake") { onUpdate(c.copy(cameraShakeMult = it)) }
        }
        DevTuningCategory.HERO -> {
            BoolRow("Неуязвимость (тест)", "Герой не получает урон в забеге", c.godMode, d.godMode, "god_mode") { onUpdate(c.copy(godMode = it)) }
            FloatRow("Множитель ОЗ", c.heroHpMult, d.heroHpMult, 0.2f..5.0f, 0.1f, "×", "hero_hp") { onUpdate(c.copy(heroHpMult = it)) }
            FloatRow("Множитель выносливости", c.heroStaminaMult, d.heroStaminaMult, 0.2f..5.0f, 0.1f, "×", "hero_stam") { onUpdate(c.copy(heroStaminaMult = it)) }
            FloatRow("Реген выносливости", c.heroStaminaRegenMult, d.heroStaminaRegenMult, 0.2f..5.0f, 0.1f, "×", "hero_regen") { onUpdate(c.copy(heroStaminaRegenMult = it)) }
            FloatRow("Множитель урона", c.heroDamageMult, d.heroDamageMult, 0.2f..5.0f, 0.1f, "×", "hero_dmg") { onUpdate(c.copy(heroDamageMult = it)) }
            FloatRow("Множитель брони", c.heroArmorMult, d.heroArmorMult, 0.0f..5.0f, 0.1f, "×", "hero_armor") { onUpdate(c.copy(heroArmorMult = it)) }
            FloatRow("Скорость атаки", c.heroAttackSpeedMult, d.heroAttackSpeedMult, 0.4f..3.0f, 0.05f, "×", "hero_aspd") { onUpdate(c.copy(heroAttackSpeedMult = it)) }
            FloatRow("Бонус шанса крита", c.heroCritChanceBonus, d.heroCritChanceBonus, -20f..100f, 1f, "%", "hero_crit") { onUpdate(c.copy(heroCritChanceBonus = it)) }
            FloatRow("Базовый крит. урон", c.heroCritMult, d.heroCritMult, 1.0f..4.0f, 0.05f, "×", "hero_cmult") { onUpdate(c.copy(heroCritMult = it)) }
            FloatRow("Лечение фляги", c.flaskHealMult, d.flaskHealMult, 0.2f..3.0f, 0.1f, "×", "flask_heal") { onUpdate(c.copy(flaskHealMult = it)) }
            IntRow("Доп. заряды фляги", c.extraFlasks, d.extraFlasks, -2..10, 1, "", "extra_flask") { onUpdate(c.copy(extraFlasks = it)) }
        }
        DevTuningCategory.COMBAT -> {
            FloatRow("Дальность удара", c.meleeRangeMult, d.meleeRangeMult, 0.5f..2.5f, 0.05f, "×", "c_range") { onUpdate(c.copy(meleeRangeMult = it)) }
            FloatRow("Шаг вперёд при ударе", c.meleeLungeMult, d.meleeLungeMult, 0.0f..2.5f, 0.1f, "×", "c_lunge") { onUpdate(c.copy(meleeLungeMult = it)) }
            FloatRow("Отдача (отбрасывание)", c.knockbackMult, d.knockbackMult, 0.0f..3.0f, 0.1f, "×", "c_kb") { onUpdate(c.copy(knockbackMult = it)) }
            FloatRow("Пауза при ударе", c.hitStopMult, d.hitStopMult, 0.0f..3.0f, 0.1f, "×", "c_hitstop") { onUpdate(c.copy(hitStopMult = it)) }
            FloatRow("Окно сброса комбо", c.comboResetSec, d.comboResetSec, 0.3f..2.5f, 0.05f, "с", "c_combo") { onUpdate(c.copy(comboResetSec = it)) }
            FloatRow("Скорость при ударе", c.attackMoveSlow, d.attackMoveSlow, 0.0f..1.0f, 0.02f, "×", "c_slow") { onUpdate(c.copy(attackMoveSlow = it)) }
            FloatRow("Множитель откатов", c.cooldownMult, d.cooldownMult, 0.1f..3.0f, 0.05f, "×", "c_cd") { onUpdate(c.copy(cooldownMult = it)) }
            FloatRow("Неуязвимость рывка (+)", c.dashInvulnBonusSec, d.dashInvulnBonusSec, 0.0f..0.5f, 0.01f, "с", "c_iframe") { onUpdate(c.copy(dashInvulnBonusSec = it)) }
        }
        DevTuningCategory.ENEMIES -> {
            FloatRow("ОЗ врагов", c.enemyHpMult, d.enemyHpMult, 0.1f..5.0f, 0.1f, "×", "e_hp") { onUpdate(c.copy(enemyHpMult = it)) }
            FloatRow("Урон врагов", c.enemyDamageMult, d.enemyDamageMult, 0.1f..5.0f, 0.1f, "×", "e_dmg") { onUpdate(c.copy(enemyDamageMult = it)) }
            FloatRow("Скорость врагов", c.enemySpeedMult, d.enemySpeedMult, 0.2f..3.0f, 0.05f, "×", "e_spd") { onUpdate(c.copy(enemySpeedMult = it)) }
            FloatRow("Дальность агра", c.enemyAggroMult, d.enemyAggroMult, 0.2f..2.5f, 0.1f, "×", "e_aggro") { onUpdate(c.copy(enemyAggroMult = it)) }
            FloatRow("Время замаха", c.enemyWindupMult, d.enemyWindupMult, 0.3f..3.0f, 0.05f, "×", "e_windup") { onUpdate(c.copy(enemyWindupMult = it)) }
            FloatRow("Пауза между атаками", c.enemyCooldownMult, d.enemyCooldownMult, 0.3f..3.0f, 0.05f, "×", "e_cd") { onUpdate(c.copy(enemyCooldownMult = it)) }
            FloatRow("Кол-во врагов (спавн)", c.enemySpawnMult, d.enemySpawnMult, 0.0f..3.0f, 0.1f, "×", "e_spawn", "Применится на следующем этаже") { onUpdate(c.copy(enemySpawnMult = it)) }
        }
        DevTuningCategory.ITEMS -> {
            FloatRow("Шанс выпадения", c.itemDropChanceMult, d.itemDropChanceMult, 0.0f..4.0f, 0.1f, "×", "i_drop") { onUpdate(c.copy(itemDropChanceMult = it)) }
            FloatRow("Бонус качества", c.itemQualityBonus, d.itemQualityBonus, -0.5f..1.5f, 0.05f, "", "i_qual") { onUpdate(c.copy(itemQualityBonus = it)) }
            FloatRow("Сила статов предметов", c.itemStatMult, d.itemStatMult, 0.2f..4.0f, 0.1f, "×", "i_stat", "Для новых найденных вещей") { onUpdate(c.copy(itemStatMult = it)) }
            FloatRow("Золото", c.goldMult, d.goldMult, 0.0f..5.0f, 0.1f, "×", "i_gold") { onUpdate(c.copy(goldMult = it)) }
            FloatRow("Железная руда", c.ironMult, d.ironMult, 0.0f..5.0f, 0.1f, "×", "i_iron") { onUpdate(c.copy(ironMult = it)) }
            FloatRow("Опыт", c.xpMult, d.xpMult, 0.1f..5.0f, 0.1f, "×", "i_xp") { onUpdate(c.copy(xpMult = it)) }
            FloatRow("Магнит лута", c.lootMagnetRadius, d.lootMagnetRadius, 0.5f..8.0f, 0.1f, "кл.", "i_mag") { onUpdate(c.copy(lootMagnetRadius = it)) }
        }
        DevTuningCategory.DUNGEON -> {
            IntRow("Сдвиг числа комнат", c.roomCountDelta, d.roomCountDelta, -4..6, 1, "", "d_rooms") { onUpdate(c.copy(roomCountDelta = it)) }
            IntRow("Полуширина коридора", c.corridorHalfWidth, d.corridorHalfWidth, 1..2, 1, "кл.", "d_corr", "1 = 3 кл., 2 = 5 кл.") { onUpdate(c.copy(corridorHalfWidth = it)) }
            FloatRow("Радиус обзора (туман)", c.fogRevealRadius, d.fogRevealRadius, 3.0f..18.0f, 0.2f, "кл.", "d_fog", "Применяется сразу") { onUpdate(c.copy(fogRevealRadius = it)) }
            FloatRow("Кол-во ящиков/бочек", c.propCountMult, d.propCountMult, 0.0f..3.0f, 0.1f, "×", "d_props") { onUpdate(c.copy(propCountMult = it)) }
        }
    }
}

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
    val modified = abs(value - defaultValue) > step * 0.1f
    val u = if (unit.isNotEmpty()) " $unit" else ""
    fun snap(v: Float): Float = ((v / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)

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
    fun snap(v: Float): Int = (((v - range.first) / step).roundToInt() * step + range.first).coerceIn(range.first, range.last)

    SliderCard(
        label = label,
        valueText = "$value$u",
        defaultText = if (modified) "$defaultValue$u" else null,
        hint = hint,
        modified = modified,
        sliderValue = value.coerceIn(range.first, range.last).toFloat(),
        sliderRange = range.first.toFloat()..range.last.toFloat(),
        onSliderChange = { onChange(snap(it)) },
        onDecrement = { onChange((value - step).coerceIn(range.first, range.last)) },
        onIncrement = { onChange((value + step).coerceIn(range.first, range.last)) },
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
