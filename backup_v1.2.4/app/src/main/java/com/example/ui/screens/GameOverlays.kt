package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AnvilState
import com.example.model.EquipSlot
import com.example.model.GearItem
import com.example.model.InventoryState
import com.example.model.LevelUpOffer
import com.example.model.PerkId
import com.example.model.RunSummaryData
import com.example.model.StatAttribute
import com.example.ui.components.CurrencyPill
import com.example.ui.components.GothicClickableCard
import com.example.ui.components.GothicDivider
import com.example.ui.components.GothicPanel
import com.example.ui.components.IronPrimaryButton
import com.example.ui.components.IronSecondaryButton
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BloodCrimson
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.HammeredStone
import com.example.ui.theme.MutedAsh
import com.example.ui.theme.NegativeRed
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.PositiveGreen
import com.example.ui.theme.RustedOutline
import com.example.ui.theme.TorchEmber
import com.example.ui.theme.composeColor
import kotlin.math.roundToInt

@Composable
private fun OverlayScrim(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.80f))
            .clickable(enabled = false, onClick = {})
            .safeDrawingPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}


@Composable
fun LevelUpOverlay(
    offer: LevelUpOffer,
    onConfirm: (StatAttribute, PerkId?) -> Unit
) {
    // Prevent dismissing level-up without picking a reward
    BackHandler(enabled = true) {}
    var chosenAttr by remember(offer) { mutableStateOf(StatAttribute.STR) }
    var chosenPerk by remember(offer) { mutableStateOf(offer.perkChoices.firstOrNull()) }

    OverlayScrim {
        GothicPanel(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .testTag("levelup_overlay"),
            borderColor = BrassBright
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.levelup_title, offer.newLevel).uppercase(),
                    style = MaterialTheme.typography.displayMedium,
                    color = BrassBright,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                GothicDivider()

                Text(stringResource(R.string.levelup_stat_step), style = MaterialTheme.typography.labelLarge, color = ParchmentInk)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatAttribute.entries.forEach { attr ->
                        val sel = attr == chosenAttr
                        GothicClickableCard(
                            selected = sel,
                            onClick = { chosenAttr = attr },
                            accentBorder = BrassBright,
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("levelup_stat_${attr.name.lowercase()}")
                        ) {
                            Text(
                                text = attr.shortLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) BrassBright else ParchmentInk,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "+1",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sel) PositiveGreen else AshLinen,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Text(chosenAttr.summary, style = MaterialTheme.typography.bodySmall, color = AntiqueBrass)

                if (offer.perkChoices.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.levelup_perk_step), style = MaterialTheme.typography.labelLarge, color = ParchmentInk)

                    offer.perkChoices.forEach { perk ->
                        val sel = perk == chosenPerk
                        GothicClickableCard(
                            selected = sel,
                            onClick = { chosenPerk = perk },
                            accentBorder = BrassBright,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("levelup_perk_${perk.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = perk.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (sel) BrassBright else ParchmentInk,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Text(perk.tag.uppercase(), style = MaterialTheme.typography.labelSmall, color = TorchEmber)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(perk.description, style = MaterialTheme.typography.bodySmall, color = AshLinen)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                IronPrimaryButton(
                    text = stringResource(R.string.levelup_confirm),
                    onClick = { onConfirm(chosenAttr, if (offer.perkChoices.isNotEmpty()) chosenPerk else null) },
                    modifier = Modifier.fillMaxWidth(),
                    tag = "levelup_confirm_button"
                )
            }
        }
    }
}

@Composable
fun AnvilOverlay(
    state: AnvilState,
    notice: String?,
    onRest: () -> Unit,
    onSharpen: () -> Unit,
    onForge: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    OverlayScrim {
        GothicPanel(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag("anvil_overlay"),
            borderColor = TorchEmber
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.anvil_title), style = MaterialTheme.typography.headlineMedium, color = BrassBright)
                IconButton(onClick = onClose, modifier = Modifier.testTag("anvil_close")) {
                    Icon(Icons.Filled.Close, stringResource(R.string.action_close), tint = ParchmentInk)
                }
            }
            Text(stringResource(R.string.anvil_subtitle), style = MaterialTheme.typography.bodySmall, color = AshLinen)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.MonetizationOn, null, tint = BrassBright, modifier = Modifier.size(16.dp))
                Text("Золото в забеге: ${state.runGold}", style = MaterialTheme.typography.labelLarge, color = BrassBright)
            }
            Spacer(Modifier.height(10.dp))

            if (notice != null) {
                Surface(
                    color = BrassDim.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Text(notice, style = MaterialTheme.typography.bodySmall, color = ParchmentInk, modifier = Modifier.padding(8.dp))
                }
            }

            AnvilActionRow(
                title = stringResource(R.string.anvil_rest_title),
                desc = stringResource(R.string.anvil_rest_desc),
                actionLabel = if (state.restUsed) stringResource(R.string.anvil_used) else stringResource(R.string.anvil_free),
                enabled = !state.restUsed,
                icon = Icons.Filled.LocalHospital,
                onClick = onRest,
                tag = "anvil_rest_button"
            )
            Spacer(Modifier.height(8.dp))
            AnvilActionRow(
                title = stringResource(R.string.anvil_sharpen_title),
                desc = "${state.weaponName} (${state.weaponDamage}) → +${String.format(java.util.Locale.US, "%.1f", state.sharpenBonusPct).trimEnd('0').trimEnd('.')}% урона",
                actionLabel = "${state.sharpenCost} з.",
                enabled = state.runGold >= state.sharpenCost,
                icon = Icons.Filled.Upgrade,
                onClick = onSharpen,
                tag = "anvil_sharpen_button"
            )
            Spacer(Modifier.height(8.dp))
            AnvilActionRow(
                title = stringResource(R.string.anvil_forge_title),
                desc = stringResource(R.string.anvil_forge_desc),
                actionLabel = "${state.forgeCost} з.",
                enabled = state.runGold >= state.forgeCost,
                icon = Icons.Filled.Hardware,
                onClick = onForge,
                tag = "anvil_forge_button"
            )
        }
    }
}

@Composable
private fun AnvilActionRow(
    title: String,
    desc: String,
    actionLabel: String,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        color = CharcoalIron,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (enabled) AntiqueBrass.copy(alpha = 0.6f) else RustedOutline)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, null, tint = if (enabled) TorchEmber else MutedAsh, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = ParchmentInk)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = AshLinen)
            }
            IronSecondaryButton(
                text = actionLabel,
                onClick = onClick,
                enabled = enabled,
                tag = tag
            )
        }
    }
}

@Composable
fun PauseOverlay(
    onResume: () -> Unit,
    onOpenDevMenu: () -> Unit,
    onSaveAndExit: () -> Unit,
    onAbandon: () -> Unit,
    debugLevel1Enabled: Boolean = false,
    onToggleDebugLevel1: (Boolean) -> Unit = {}
) {
    BackHandler(onBack = onResume)
    OverlayScrim {
        GothicPanel(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .testTag("pause_overlay"),
            borderColor = AntiqueBrass
        ) {
            Text(
                text = stringResource(R.string.pause_title).uppercase(),
                style = MaterialTheme.typography.displayMedium,
                color = ParchmentInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            GothicDivider()
            Spacer(Modifier.height(16.dp))
            IronPrimaryButton(
                text = stringResource(R.string.pause_resume),
                onClick = onResume,
                icon = Icons.Filled.PlayArrow,
                modifier = Modifier.fillMaxWidth(),
                tag = "pause_resume_button"
            )
            Spacer(Modifier.height(10.dp))
            IronSecondaryButton(
                text = stringResource(R.string.dev_menu_open_button),
                onClick = onOpenDevMenu,
                icon = Icons.Filled.Tune,
                modifier = Modifier.fillMaxWidth(),
                tag = "pause_dev_menu_button"
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_debug_level1_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ParchmentInk,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Switch(
                    checked = debugLevel1Enabled,
                    onCheckedChange = onToggleDebugLevel1,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BrassBright,
                        checkedTrackColor = BloodCrimson,
                        uncheckedThumbColor = AshLinen,
                        uncheckedTrackColor = CharcoalIron
                    ),
                    modifier = Modifier.testTag("pause_debug_level1_toggle")
                )
            }
            Spacer(Modifier.height(8.dp))
            IronSecondaryButton(
                text = stringResource(R.string.pause_save_camp),
                onClick = onSaveAndExit,
                icon = Icons.Filled.Save,
                modifier = Modifier.fillMaxWidth(),
                tag = "pause_save_button"
            )
            Spacer(Modifier.height(10.dp))
            IronSecondaryButton(
                text = stringResource(R.string.pause_abandon),
                onClick = onAbandon,
                borderColor = BloodCrimson,
                modifier = Modifier.fillMaxWidth(),
                tag = "pause_abandon_button"
            )
        }
    }
}

@Composable
fun RunSummaryOverlay(
    data: RunSummaryData,
    onToCamp: () -> Unit,
    onRetry: () -> Unit
) {
    BackHandler(onBack = onToCamp)
    OverlayScrim {
        GothicPanel(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .testTag("summary_overlay"),
            borderColor = if (data.isRetreat) AntiqueBrass else BloodCrimson
        ) {
            Text(
                text = stringResource(if (data.isRetreat) R.string.summary_retreat_title else R.string.summary_defeat_title).uppercase(),
                style = MaterialTheme.typography.headlineMedium,
                color = if (data.isRetreat) BrassBright else CrimsonBright,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = data.causeOfEnd,
                style = MaterialTheme.typography.bodyMedium,
                color = AshLinen,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            GothicDivider()
            Spacer(Modifier.height(12.dp))

            SummaryRow(stringResource(R.string.summary_floor_reached), "${data.floorReached}")
            SummaryRow(stringResource(R.string.summary_enemies_slain), "${data.kills}")
            SummaryRow(stringResource(R.string.summary_damage_dealt), "${data.totalDamageDealt}")
            SummaryRow("Оружие", data.bestWeaponName)

            Spacer(Modifier.height(12.dp))
            Surface(
                color = CharcoalIron,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, BrassDim)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.summary_saved_loot), style = MaterialTheme.typography.labelLarge, color = ParchmentInk)
                    CurrencyPill(gold = data.goldEarned, iron = data.ironEarned, compact = true)
                }
            }

            Spacer(Modifier.height(16.dp))
            IronPrimaryButton(
                text = stringResource(R.string.summary_to_camp),
                onClick = onToCamp,
                modifier = Modifier.fillMaxWidth(),
                tag = "summary_to_camp_button"
            )
            Spacer(Modifier.height(8.dp))
            IronSecondaryButton(
                text = stringResource(R.string.summary_retry),
                onClick = onRetry,
                icon = Icons.Filled.Refresh,
                modifier = Modifier.fillMaxWidth(),
                tag = "summary_retry_button"
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AshLinen)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = ParchmentInk, fontWeight = FontWeight.SemiBold)
    }
}
