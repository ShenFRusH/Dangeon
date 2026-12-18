package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.DungeonSimulation
import com.example.gl.IsometricGameView
import com.example.model.HudSnapshot
import com.example.ui.components.CombatActionButton
import com.example.ui.components.GothicBar
import com.example.ui.components.VirtualThumbstick
import com.example.ui.theme.GreyboxHeroAmber
import com.example.ui.theme.GreyboxMuted
import com.example.ui.theme.GreyboxOutline
import com.example.ui.theme.GreyboxSurface
import com.example.ui.theme.GreyboxText
import com.example.ui.theme.GreyboxVoid
import com.example.ui.theme.GreyboxWallHit
import com.example.ui.theme.StaminaDark
import com.example.ui.theme.StaminaOlive
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SandboxScreen(
    simulation: DungeonSimulation,
    hud: HudSnapshot,
    onHudSnapshot: (HudSnapshot) -> Unit,
    onMove: (Float, Float) -> Unit,
    onDash: () -> Unit,
    onReset: () -> Unit,
    onExitToCamp: () -> Unit
) {
    BackHandler(onBack = onExitToCamp)
    var showParams by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(GreyboxVoid)
    ) {
        val isCompact = maxWidth < 460.dp

        IsometricGameView(
            simulation = simulation,
            onHudSnapshot = onHudSnapshot,
            greyboxMode = true,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            // Top bar: telemetry on the left, utility controls on the right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                TelemetryCard(
                    hud = hud,
                    modifier = Modifier.widthIn(min = 168.dp, max = if (isCompact) 206.dp else 250.dp)
                )

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SandboxIconChip(
                            icon = Icons.Filled.Refresh,
                            contentDesc = stringResource(R.string.sandbox_reset_cd),
                            onClick = onReset,
                            tag = "sandbox_reset_button"
                        )
                        SandboxIconChip(
                            icon = Icons.Filled.Tune,
                            contentDesc = stringResource(R.string.sandbox_params_cd),
                            onClick = { showParams = !showParams },
                            active = showParams,
                            tag = "sandbox_params_button"
                        )
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onExitToCamp)
                                .testTag("sandbox_exit_camp_button"),
                            color = GreyboxSurface.copy(alpha = 0.90f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, GreyboxOutline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!isCompact) {
                                    Text(
                                        text = stringResource(R.string.sandbox_exit_camp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GreyboxText
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = stringResource(R.string.sandbox_exit_camp_cd),
                                    tint = GreyboxHeroAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showParams,
                        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
                    ) {
                        BaselineParamsCard(
                            modifier = Modifier.widthIn(min = 196.dp, max = 236.dp)
                        )
                    }
                }
            }

            // Bottom-left: virtual thumbstick with inner deadzone ring
            VirtualThumbstick(
                onMove = onMove,
                baseSize = if (isCompact) 132.dp else 148.dp,
                deadzoneFraction = DungeonSimulation.JOYSTICK_DEADZONE,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, bottom = 10.dp)
            )

            // Bottom-right: single Dash button
            CombatActionButton(
                icon = Icons.Filled.DirectionsRun,
                label = "РЫВОК",
                contentDesc = stringResource(R.string.hud_dash_cd),
                sizeDp = 76.dp,
                onPress = onDash,
                accentColor = StaminaOlive,
                fillColor = GreyboxSurface,
                cooldownFraction = hud.dashCooldownFrac,
                enabled = hud.canAffordDash,
                tag = "sandbox_dash_button",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 18.dp)
            )
        }
    }
}

@Composable
private fun TelemetryCard(hud: HudSnapshot, modifier: Modifier = Modifier) {
    val stateLabel = when {
        hud.isDashing -> stringResource(R.string.sandbox_state_dash)
        hud.heroSpeed > 0.25f -> stringResource(R.string.sandbox_state_run)
        else -> stringResource(R.string.sandbox_state_idle)
    }
    val stateColor = when {
        hud.isDashing -> StaminaOlive
        hud.heroSpeed > 0.25f -> GreyboxHeroAmber
        else -> GreyboxMuted
    }
    val speedStr = String.format(Locale.US, "%.2f", hud.heroSpeed)
    val xStr = String.format(Locale.US, "%.1f", hud.heroX)
    val zStr = String.format(Locale.US, "%.1f", hud.heroZ)

    Surface(
        modifier = modifier.testTag("sandbox_telemetry_card"),
        color = GreyboxSurface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (hud.touchingWall) GreyboxWallHit else GreyboxOutline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.sandbox_badge).uppercase(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = GreyboxHeroAmber,
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = "${hud.fps} FPS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GreyboxMuted
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = stateColor,
                    fontWeight = FontWeight.Bold
                )
                if (hud.touchingWall) {
                    Surface(
                        color = GreyboxWallHit.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(1.dp, GreyboxWallHit)
                    ) {
                        Text(
                            text = stringResource(R.string.sandbox_wall_hit).uppercase(),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = GreyboxWallHit,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Text(
                text = "$speedStr кл/с  ·  X $xStr  Z $zStr",
                fontSize = 11.sp,
                color = GreyboxText,
                fontWeight = FontWeight.Medium
            )

            Spacer(Modifier.height(2.dp))

            GothicBar(
                fraction = hud.stamina / hud.maxStamina.coerceAtLeast(1f),
                fillColor = StaminaOlive,
                trackColor = StaminaDark.copy(alpha = 0.85f),
                borderColor = GreyboxOutline,
                height = 11.dp,
                label = "${hud.stamina.roundToInt()} / ${hud.maxStamina.roundToInt()}",
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hud.dashCooldownFrac <= 0.01f) stringResource(R.string.sandbox_dash_ready)
                    else stringResource(R.string.sandbox_dash_cd),
                    fontSize = 10.sp,
                    color = if (hud.dashCooldownFrac <= 0.01f) StaminaOlive else GreyboxMuted
                )
                Spacer(Modifier.width(6.dp))
                GothicBar(
                    fraction = 1f - hud.dashCooldownFrac,
                    fillColor = GreyboxHeroAmber,
                    trackColor = GreyboxVoid.copy(alpha = 0.8f),
                    borderColor = GreyboxOutline,
                    height = 5.dp,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = stringResource(R.string.sandbox_grid_hint),
                fontSize = 9.sp,
                color = GreyboxMuted
            )
        }
    }
}

@Composable
private fun BaselineParamsCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testTag("sandbox_params_card"),
        color = GreyboxSurface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, GreyboxHeroAmber.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = stringResource(R.string.sandbox_params_title).uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = GreyboxHeroAmber,
                letterSpacing = 0.6.sp
            )
            ParamRow("Бег", "${DungeonSimulation.BASE_MOVE_SPEED} кл/с")
            ParamRow("Разгон / тормоз", "${DungeonSimulation.MOVE_ACCEL}")
            ParamRow("Поворот", "${DungeonSimulation.TURN_SPEED}")
            ParamRow("Мёртвая зона", "${DungeonSimulation.JOYSTICK_DEADZONE}")
            ParamRow("Рывок", "${DungeonSimulation.DASH_SPEED} × ${DungeonSimulation.DASH_DURATION} с")
            ParamRow("Откат / цена", "${DungeonSimulation.DASH_COOLDOWN} с / ${DungeonSimulation.DASH_STAMINA_COST.roundToInt()}")
            ParamRow("Радиус героя", "0.36 кл.")
            ParamRow("Стены (срез)", "0.52 / 2.25")
            ParamRow("Камера", "42° · плавн. 7.5")
            ParamRow("FOV (порт./альб.)", "46° / 33°")
        }
    }
}

@Composable
private fun ParamRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 11.sp, color = GreyboxMuted)
        Text(value, fontSize = 11.sp, color = GreyboxText, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SandboxIconChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    onClick: () -> Unit,
    tag: String,
    active: Boolean = false
) {
    Surface(
        color = if (active) GreyboxHeroAmber.copy(alpha = 0.22f) else GreyboxSurface.copy(alpha = 0.90f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (active) GreyboxHeroAmber else GreyboxOutline)
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (active) GreyboxHeroAmber else GreyboxText,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
