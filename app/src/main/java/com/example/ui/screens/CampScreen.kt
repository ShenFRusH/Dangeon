package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ActiveRunEntity
import com.example.data.PlayerProfileEntity
import com.example.model.HeroOrigin
import com.example.ui.components.CurrencyPill
import com.example.ui.components.GothicClickableCard
import com.example.ui.components.GothicDivider
import com.example.ui.components.IronPrimaryButton
import com.example.ui.components.IronSecondaryButton
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.HammeredStone
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.TorchEmber

@Composable
fun CampScreen(
    profile: PlayerProfileEntity,
    activeRun: ActiveRunEntity?,
    onSelectOrigin: (HeroOrigin) -> Unit,
    onStartNewRun: (HeroOrigin) -> Unit,
    onContinueRun: () -> Unit,
    onOpenForge: () -> Unit,
    onOpenChronicle: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSandbox: () -> Unit,
    onOpenDevMenu: () -> Unit,
    availableUpdateVersion: String? = null,
    onOpenUpdate: () -> Unit = {}
) {
    val selectedOrigin = profile.originEnum()
    var showOverwriteDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_camp_backdrop_1797592978711),
            contentDescription = stringResource(R.string.cd_camp_backdrop),
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        )
        // Smooth atmospheric gradient framing title at top & readable controls at bottom
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ObsidianVoid.copy(alpha = 0.96f),
                            0.20f to ObsidianVoid.copy(alpha = 0.68f),
                            0.42f to ObsidianVoid.copy(alpha = 0.25f),
                            0.62f to ObsidianVoid.copy(alpha = 0.72f),
                            1.0f to ObsidianVoid.copy(alpha = 0.98f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CurrencyPill(gold = profile.gold, iron = profile.iron)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (profile.bestFloor > 0) {
                            Surface(
                                color = ObsidianVoid.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = "Рекорд: эт. ${profile.bestFloor}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AshLinen,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenSandbox)
                                .testTag("camp_sandbox_button"),
                            color = ObsidianVoid.copy(alpha = 0.80f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, AntiqueBrass.copy(alpha = 0.75f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GridOn,
                                    contentDescription = null,
                                    tint = BrassBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.camp_sandbox_button),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ParchmentInk,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.displayLarge,
                    color = ParchmentInk,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                GothicDivider(modifier = Modifier.widthIn(max = 260.dp))
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.app_subtitle).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = AntiqueBrass,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(84.dp))

                Text(
                    text = stringResource(R.string.camp_choose_origin).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = AshLinen,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroOrigin.entries.forEach { origin ->
                        OriginCard(
                            origin = origin,
                            selected = origin == selectedOrigin,
                            onClick = { onSelectOrigin(origin) }
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                if (activeRun != null) {
                    IronPrimaryButton(
                        text = stringResource(R.string.camp_continue_button, activeRun.floor),
                        onClick = onContinueRun,
                        icon = Icons.Filled.PlayArrow,
                        modifier = Modifier.fillMaxWidth(),
                        tag = "camp_continue_button"
                    )
                    Spacer(Modifier.height(8.dp))
                    IronSecondaryButton(
                        text = stringResource(R.string.camp_new_run_button),
                        onClick = { showOverwriteDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        tag = "camp_new_run_button"
                    )
                } else {
                    IronPrimaryButton(
                        text = stringResource(R.string.camp_descend_button),
                        onClick = { onStartNewRun(selectedOrigin) },
                        icon = Icons.Filled.PlayArrow,
                        modifier = Modifier.fillMaxWidth(),
                        tag = "camp_descend_button"
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IronSecondaryButton(
                        text = stringResource(R.string.camp_forge_button),
                        onClick = onOpenForge,
                        icon = Icons.Filled.Hardware,
                        modifier = Modifier.weight(1f),
                        tag = "camp_forge_button"
                    )
                    IronSecondaryButton(
                        text = stringResource(R.string.camp_chronicle_button),
                        onClick = onOpenChronicle,
                        icon = Icons.Filled.HistoryEdu,
                        modifier = Modifier.weight(1f),
                        tag = "camp_chronicle_button"
                    )
                    Surface(
                        color = CharcoalIron.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, AntiqueBrass.copy(alpha = 0.7f))
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("camp_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = stringResource(R.string.camp_settings_button),
                                tint = AntiqueBrass
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                IronSecondaryButton(
                    text = stringResource(R.string.dev_menu_open_button),
                    onClick = onOpenDevMenu,
                    icon = Icons.Filled.Tune,
                    modifier = Modifier.fillMaxWidth(),
                    tag = "camp_dev_menu_button"
                )
                Spacer(Modifier.height(8.dp))
                val updateLabel = if (availableUpdateVersion != null) {
                    "${stringResource(R.string.camp_update_button)} · ${stringResource(R.string.camp_update_available_badge, availableUpdateVersion)}"
                } else {
                    stringResource(R.string.camp_update_button)
                }
                IronSecondaryButton(
                    text = updateLabel,
                    onClick = onOpenUpdate,
                    icon = Icons.Filled.Download,
                    borderColor = if (availableUpdateVersion != null) BrassBright else AntiqueBrass.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                    tag = "camp_update_button"
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showOverwriteDialog && activeRun != null) {
        AlertDialog(
            onDismissRequest = { showOverwriteDialog = false },
            containerColor = HammeredStone,
            titleContentColor = ParchmentInk,
            textContentColor = AshLinen,
            title = { Text(stringResource(R.string.camp_overwrite_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.camp_overwrite_body, activeRun.floor), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showOverwriteDialog = false
                        onStartNewRun(selectedOrigin)
                    },
                    modifier = Modifier.testTag("camp_confirm_overwrite")
                ) {
                    Text(stringResource(R.string.action_confirm), color = BrassBright, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverwriteDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = AshLinen)
                }
            }
        )
    }
}

@Composable
private fun OriginCard(
    origin: HeroOrigin,
    selected: Boolean,
    onClick: () -> Unit
) {
    val icon = when (origin) {
        HeroOrigin.MAN_AT_ARMS -> Icons.Filled.Shield
        HeroOrigin.EXECUTIONER -> Icons.Filled.SportsMartialArts
        HeroOrigin.RANGER -> Icons.Filled.TrackChanges
    }
    GothicClickableCard(
        selected = selected,
        onClick = onClick,
        accentBorder = BrassBright,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("origin_card_${origin.name.lowercase()}"),
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = if (selected) BrassDim.copy(alpha = 0.55f) else CharcoalIron,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) BrassBright else AshLinen,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = origin.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = if (selected) BrassBright else ParchmentInk
                    )
                    Text(
                        text = origin.roleTag.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) TorchEmber else AshLinen
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Приём: ${origin.skillName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = AntiqueBrass
                )
                Text(
                    text = origin.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = AshLinen
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("СИЛ ${origin.baseStr}", style = MaterialTheme.typography.labelSmall, color = ParchmentInk)
                Text("ЛОВ ${origin.baseAgi}", style = MaterialTheme.typography.labelSmall, color = ParchmentInk)
                Text("СТО ${origin.baseVit}", style = MaterialTheme.typography.labelSmall, color = ParchmentInk)
                Text("ВЫД ${origin.baseEnd}", style = MaterialTheme.typography.labelSmall, color = ParchmentInk)
            }
        }
    }
}
