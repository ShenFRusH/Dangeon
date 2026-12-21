package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.game.QualityMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppSettingsEntity
import com.example.ui.components.GothicPanel
import com.example.ui.components.GothicTopBar
import com.example.ui.components.IronSecondaryButton
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BloodCrimson
import com.example.ui.theme.BrassBright
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.HammeredStone
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettingsEntity,
    onUpdateSettings: (AppSettingsEntity) -> Unit,
    onResetProgress: () -> Unit,
    onBack: () -> Unit,
    debugLevel1Enabled: Boolean = false,
    onToggleDebugLevel1: (Boolean) -> Unit = {},
    qualityMode: QualityMode = QualityMode.MAX,
    onUpdateQualityMode: (QualityMode) -> Unit = {}
) {
    BackHandler(onBack = onBack)
    var confirmReset by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
            ) {
                GothicTopBar(title = stringResource(R.string.settings_title), onBack = onBack)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    GothicPanel(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_audio_section),
                            style = MaterialTheme.typography.titleLarge,
                            color = AntiqueBrass
                        )
                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.settings_sfx_toggle), style = MaterialTheme.typography.bodyLarge, color = ParchmentInk)
                            Switch(
                                checked = settings.sfxEnabled,
                                onCheckedChange = { onUpdateSettings(settings.copy(sfxEnabled = it)) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BrassBright,
                                    checkedTrackColor = BloodCrimson,
                                    uncheckedThumbColor = AshLinen,
                                    uncheckedTrackColor = CharcoalIron
                                ),
                                modifier = Modifier.testTag("settings_sfx_switch")
                            )
                        }

                        if (settings.sfxEnabled) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(stringResource(R.string.settings_sfx_volume), style = MaterialTheme.typography.bodyMedium, color = AshLinen)
                                Text("${(settings.sfxVolume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = ParchmentInk)
                            }
                            Slider(
                                value = settings.sfxVolume,
                                onValueChange = { onUpdateSettings(settings.copy(sfxVolume = it)) },
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(
                                    thumbColor = BrassBright,
                                    activeTrackColor = AntiqueBrass,
                                    inactiveTrackColor = CharcoalIron
                                ),
                                modifier = Modifier.testTag("settings_volume_slider")
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.settings_haptics_toggle), style = MaterialTheme.typography.bodyLarge, color = ParchmentInk)
                            Switch(
                                checked = settings.hapticsEnabled,
                                onCheckedChange = { onUpdateSettings(settings.copy(hapticsEnabled = it)) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = BrassBright,
                                    checkedTrackColor = BloodCrimson,
                                    uncheckedThumbColor = AshLinen,
                                    uncheckedTrackColor = CharcoalIron
                                ),
                                modifier = Modifier.testTag("settings_haptics_switch")
                            )
                        }
                    }

                    GothicPanel(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_quality_section),
                            style = MaterialTheme.typography.titleLarge,
                            color = AntiqueBrass
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val options = listOf(
                                Triple(QualityMode.MAX, R.string.settings_quality_max, "settings_quality_max"),
                                Triple(QualityMode.ECO, R.string.settings_quality_eco, "settings_quality_eco"),
                                Triple(QualityMode.AUTO, R.string.settings_quality_auto, "settings_quality_auto")
                            )
                            for ((mode, labelRes, tag) in options) {
                                val selected = qualityMode == mode
                                Surface(
                                    onClick = { onUpdateQualityMode(mode) },
                                    color = if (selected) BloodCrimson else CharcoalIron,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) BrassBright else AntiqueBrass.copy(alpha = 0.6f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag(tag)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                        Text(
                                            text = stringResource(labelRes),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) BrassBright else ParchmentInk,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                when (qualityMode) {
                                    QualityMode.MAX -> R.string.settings_quality_max_hint
                                    QualityMode.ECO -> R.string.settings_quality_eco_hint
                                    QualityMode.AUTO -> R.string.settings_quality_auto_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = AshLinen
                        )
                    }

                    GothicPanel(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_storage_section),
                            style = MaterialTheme.typography.titleLarge,
                            color = AntiqueBrass
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.settings_storage_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = AshLinen
                        )
                        Spacer(Modifier.height(14.dp))
                        IronSecondaryButton(
                            text = stringResource(R.string.settings_reset_button),
                            onClick = { confirmReset = true },
                            borderColor = BloodCrimson,
                            modifier = Modifier.fillMaxWidth(),
                            tag = "settings_reset_button"
                        )
                    }

                    GothicPanel(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_debug_section),
                            style = MaterialTheme.typography.titleLarge,
                            color = AntiqueBrass
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.settings_debug_level1_toggle),
                                style = MaterialTheme.typography.bodyLarge,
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
                                modifier = Modifier.testTag("debug_level1_toggle")
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_debug_level1_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = AshLinen
                        )
                    }
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = HammeredStone,
            titleContentColor = ParchmentInk,
            textContentColor = AshLinen,
            title = { Text(stringResource(R.string.settings_reset_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.settings_reset_body), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        onResetProgress()
                    },
                    modifier = Modifier.testTag("settings_confirm_reset")
                ) {
                    Text(stringResource(R.string.action_confirm), color = BloodCrimson, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(R.string.action_cancel), color = AshLinen)
                }
            }
        )
    }
}
