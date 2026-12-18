package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hexagon
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PlayerProfileEntity
import com.example.model.ForgeUpgradeType
import com.example.model.ForgeUpgradeUi
import com.example.ui.components.CurrencyPill
import com.example.ui.components.GothicPanel
import com.example.ui.components.GothicTopBar
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BloodCrimson
import com.example.ui.theme.BrassBright
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.IronOreBlue
import com.example.ui.theme.MutedAsh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.PositiveGreen
import com.example.ui.theme.RustedOutline

@Composable
fun ForgeScreen(
    profile: PlayerProfileEntity,
    upgrades: List<ForgeUpgradeUi>,
    onPurchase: (ForgeUpgradeType) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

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
                GothicTopBar(
                    title = stringResource(R.string.forge_title),
                    onBack = onBack,
                    trailing = {
                        CurrencyPill(gold = profile.gold, iron = profile.iron, modifier = Modifier.padding(end = 8.dp))
                    }
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(156.dp)
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            Image(
                                painter = painterResource(R.drawable.img_forge_banner_1797592981428),
                                contentDescription = stringResource(R.string.cd_forge_banner),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, ObsidianVoid.copy(alpha = 0.88f))
                                        )
                                    )
                            )
                            Text(
                                text = stringResource(R.string.forge_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = ParchmentInk,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(14.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }

                    items(upgrades, key = { it.type.name }) { item ->
                        ForgeUpgradeCard(item = item, onPurchase = { onPurchase(item.type) })
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ForgeUpgradeCard(
    item: ForgeUpgradeUi,
    onPurchase: () -> Unit
) {
    GothicPanel(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("forge_card_${item.type.name.lowercase()}"),
        borderColor = if (item.canAfford && !item.isMaxed) AntiqueBrass.copy(alpha = 0.8f) else RustedOutline
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.type.title,
                style = MaterialTheme.typography.titleLarge,
                color = ParchmentInk
            )
            Text(
                text = if (item.isMaxed) stringResource(R.string.forge_max_level)
                else stringResource(R.string.forge_level_format, item.level, item.type.maxLevel),
                style = MaterialTheme.typography.labelMedium,
                color = if (item.isMaxed) BrassBright else AntiqueBrass,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.type.description,
            style = MaterialTheme.typography.bodySmall,
            color = AshLinen
        )
        Spacer(Modifier.height(8.dp))

        // Level pips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(item.type.maxLevel) { idx ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (idx < item.level) AntiqueBrass else CharcoalIron)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Сейчас: ${item.type.perLevelSummary(item.level)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ParchmentInk
                )
                if (!item.isMaxed) {
                    Text(
                        text = "Далее: ${item.type.perLevelSummary(item.level + 1)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = PositiveGreen,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (!item.isMaxed) {
                Button(
                    onClick = onPurchase,
                    enabled = item.canAfford,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("forge_buy_${item.type.name.lowercase()}"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BloodCrimson,
                        contentColor = ParchmentInk,
                        disabledContainerColor = CharcoalIron,
                        disabledContentColor = MutedAsh
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.forge_upgrade_button),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(Icons.Filled.MonetizationOn, null, tint = if (item.canAfford) BrassBright else MutedAsh, modifier = Modifier.size(12.dp))
                                Text("${item.nextGoldCost}", style = MaterialTheme.typography.labelSmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(Icons.Filled.Hexagon, null, tint = if (item.canAfford) IronOreBlue else MutedAsh, modifier = Modifier.size(12.dp))
                                Text("${item.nextIronCost}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
