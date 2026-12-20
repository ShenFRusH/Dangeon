package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PlayerProfileEntity
import com.example.data.RunRecordEntity
import com.example.model.HeroOrigin
import com.example.ui.components.CurrencyPill
import com.example.ui.components.GothicPanel
import com.example.ui.components.GothicTopBar
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChronicleScreen(
    profile: PlayerProfileEntity,
    records: List<RunRecordEntity>,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val dateFmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }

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
                    .widthIn(max = 640.dp)
            ) {
                GothicTopBar(title = stringResource(R.string.chronicle_title), onBack = onBack)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryStatTile(stringResource(R.string.chronicle_best_floor), profile.bestFloor.toString(), Modifier.weight(1f))
                    SummaryStatTile(stringResource(R.string.chronicle_total_runs), profile.totalRuns.toString(), Modifier.weight(1f))
                    SummaryStatTile(stringResource(R.string.chronicle_total_kills), profile.totalKills.toString(), Modifier.weight(1f))
                }

                if (records.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Filled.HistoryEdu,
                                contentDescription = null,
                                tint = BrassDim,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.chronicle_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = ParchmentInk,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.chronicle_empty_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = AshLinen,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(records, key = { it.id }) { rec ->
                            val originTitle = HeroOrigin.entries.firstOrNull { it.name == rec.origin }?.title ?: rec.origin
                            GothicPanel(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$originTitle · ${stringResource(R.string.chronicle_floor_format, rec.floorReached)}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = BrassBright
                                    )
                                    Text(
                                        text = dateFmt.format(Date(rec.timestampMs)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AshLinen
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(rec.causeOfEnd, style = MaterialTheme.typography.bodyMedium, color = ParchmentInk)
                                Text("Оружие: ${rec.weaponName}", style = MaterialTheme.typography.bodySmall, color = AntiqueBrass)
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(stringResource(R.string.chronicle_kills_format, rec.kills), style = MaterialTheme.typography.bodySmall, color = AshLinen)
                                        Text(stringResource(R.string.chronicle_damage_format, rec.totalDamage), style = MaterialTheme.typography.bodySmall, color = AshLinen)
                                    }
                                    CurrencyPill(gold = rec.goldEarned, iron = rec.ironEarned, compact = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    GothicPanel(modifier = modifier, contentPadding = PaddingValues(10.dp), borderColor = BrassDim) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = BrassBright,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = AshLinen,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
