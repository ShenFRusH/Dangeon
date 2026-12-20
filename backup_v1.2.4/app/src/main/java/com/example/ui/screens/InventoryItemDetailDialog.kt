package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ArmorClass
import com.example.model.ArmorSetId
import com.example.model.EquipSlot
import com.example.model.GearItem
import com.example.model.InventoryState
import com.example.model.ItemRarity
import com.example.model.LoadTier
import com.example.model.WeaponKind
import com.example.ui.components.DurabilityMeter
import com.example.ui.components.GearItemIcon
import com.example.ui.components.GothicDivider
import com.example.ui.components.IronPrimaryButton
import com.example.ui.components.IronSecondaryButton
import com.example.ui.components.OrnateMedievalPanel
import com.example.ui.components.durabilityColor
import com.example.ui.components.fmtFloat
import com.example.ui.components.itemSalvageGold
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MutedAsh
import com.example.ui.theme.NegativeRed
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.PositiveGreen
import com.example.ui.theme.RustedOutline
import com.example.ui.theme.TorchEmber
import com.example.ui.theme.composeColor
import kotlin.math.roundToInt

/**
 * Centered dark-medieval popup displaying full stats, description, durability, comparison deltas,
 * and real item actions (equip/unequip, repair, salvage, drop).
 */
@Composable
fun ItemDetailModal(
    item: GearItem,
    isEquipped: Boolean,
    state: InventoryState,
    onEquip: (String) -> Unit,
    onUnequip: (EquipSlot) -> Unit,
    onRepair: (String) -> Unit,
    onSalvage: (String) -> Unit,
    onDrop: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val rarityColor = item.rarity.composeColor()
    val compared = when (item.slot) {
        EquipSlot.WEAPON -> state.weapon
        EquipSlot.OFFHAND -> state.offhand
        EquipSlot.ARMOR -> state.armor
        EquipSlot.HELM -> state.helm
    }
    val canRepairWithIron = state.runIron >= item.repairIronCost
    val canRepairWithGold = state.runGold >= item.repairGoldCost
    val canAffordRepair = item.isDamaged && (canRepairWithIron || canRepairWithGold)
    val repairCostLabel = when {
        !item.isDamaged -> stringResource(R.string.inventory_intact)
        canRepairWithIron -> "${item.repairIronCost} р."
        else -> "${item.repairGoldCost} з."
    }
    val bagFull = state.bag.size >= state.bagCapacity

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 18.dp, vertical = 24.dp)
            .testTag("item_detail_modal"),
        contentAlignment = Alignment.Center
    ) {
        OrnateMedievalPanel(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 390.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            topAlpha = 0.96f,
            bottomAlpha = 0.98f,
            accentColor = rarityColor,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header: icon with level corner badge + title/meta + close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.size(64.dp)) {
                        GearItemIcon(
                            item = item,
                            framed = true,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(ObsidianVoid.copy(alpha = 0.86f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.inventory_item_level_short, item.itemLevel),
                                color = BrassBright,
                                fontSize = 10.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = DisplayFontFamily),
                            color = rarityColor,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val kindLabel = item.weaponKind?.label ?: item.armorClass?.label
                        val meta = buildList {
                            add(item.rarity.label)
                            add(item.slot.label)
                            if (kindLabel != null) add(kindLabel)
                        }.joinToString(" · ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelMedium,
                            color = AshLinen
                        )
                        Text(
                            text = "${stringResource(R.string.inventory_item_level_label, item.itemLevel)} · ${fmtFloat(item.weight, 1)} кг" +
                                if (isEquipped) " · ${stringResource(R.string.inventory_equipped)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedAsh
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("item_detail_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = AshLinen,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                GothicDivider()

                // Grounded non-magical medieval description
                Text(
                    text = itemDescription(item),
                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    color = AshLinen
                )

                // Armor set bonus block
                item.armorSet?.let { set ->
                    val equippedSetCount = listOfNotNull(state.helm, state.armor, state.offhand)
                        .count { it.armorSet == set }
                    val active = equippedSetCount >= 2
                    Surface(
                        color = CharcoalIron.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, if (active) AntiqueBrass.copy(alpha = 0.7f) else RustedOutline)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(
                                text = "Комплект «${set.title}» ($equippedSetCount/3)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) BrassBright else ParchmentInk,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "2+ предмета: ${set.bonusSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (active) PositiveGreen else MutedAsh
                            )
                        }
                    }
                }

                // Durability bar & percentage
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val durText = if (item.durabilityMult < 0.999f) {
                        stringResource(
                            R.string.inventory_durability_eff_format,
                            item.durability,
                            item.maxDurability,
                            item.durabilityPercent,
                            (item.durabilityMult * 100f).roundToInt()
                        )
                    } else {
                        stringResource(
                            R.string.inventory_durability_format,
                            item.durability,
                            item.maxDurability,
                            item.durabilityPercent
                        )
                    }
                    Text(
                        text = durText,
                        style = MaterialTheme.typography.labelSmall,
                        color = durabilityColor(item),
                        fontWeight = FontWeight.SemiBold
                    )
                    DurabilityMeter(item = item, height = 5.dp, modifier = Modifier.fillMaxWidth())
                }

                // Item stat lines (with comparison deltas when inspecting a bag item)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (isEquipped) {
                        StatPlainLine("Урон", item.totalDamage)
                        StatPlainLine("Броня", item.effectiveArmor)
                        StatPlainLine("Здоровье", item.effectiveBonusHp, prefix = "+")
                        StatPlainLine("Выносливость", item.effectiveBonusStamina, prefix = "+")
                        StatPlainLine("Шанс крита", item.effectiveCritBonusPct, prefix = "+", suffix = "%")
                    } else {
                        StatDeltaLine("Урон", item.totalDamage, compared?.totalDamage ?: 0)
                        StatDeltaLine("Броня", item.effectiveArmor, compared?.effectiveArmor ?: 0)
                        StatDeltaLine("Здоровье", item.effectiveBonusHp, compared?.effectiveBonusHp ?: 0)
                        StatDeltaLine("Выносливость", item.effectiveBonusStamina, compared?.effectiveBonusStamina ?: 0)
                        StatDeltaLine("Шанс крита", item.effectiveCritBonusPct, compared?.effectiveCritBonusPct ?: 0, suffix = "%")
                    }

                    val attrBonuses = buildList {
                        if (item.bonusStr > 0) add("+${item.bonusStr} Сила")
                        if (item.bonusAgi > 0) add("+${item.bonusAgi} Ловкость")
                        if (item.bonusVit > 0) add("+${item.bonusVit} Стойкость")
                        if (item.bonusEnd > 0) add("+${item.bonusEnd} Выдержка")
                    }
                    if (attrBonuses.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = attrBonuses.joinToString("  ·  "),
                            style = MaterialTheme.typography.labelMedium,
                            color = BrassBright,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                GothicDivider()

                // Action buttons
                if (!isEquipped) {
                    val salvageGold = itemSalvageGold(item, state.floorNumber)
                    val salvageIron = item.rarity.salvageIron
                    IronPrimaryButton(
                        text = stringResource(R.string.inventory_equip),
                        icon = Icons.Filled.Checkroom,
                        onClick = {
                            onEquip(item.id)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        tag = "item_detail_equip"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionTileButton(
                            title = if (item.isDamaged) stringResource(R.string.inventory_repair) else repairCostLabel,
                            subtitle = if (item.isDamaged) repairCostLabel else "100%",
                            icon = Icons.Filled.Build,
                            accent = AntiqueBrass,
                            enabled = canAffordRepair,
                            tag = "item_detail_repair",
                            onClick = { onRepair(item.id) },
                            modifier = Modifier.weight(1f)
                        )
                        ActionTileButton(
                            title = stringResource(R.string.inventory_salvage),
                            subtitle = "+${salvageGold} з. · +${salvageIron} р.",
                            icon = Icons.Filled.Whatshot,
                            accent = TorchEmber,
                            enabled = true,
                            tag = "item_detail_salvage",
                            onClick = {
                                onSalvage(item.id)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    IronSecondaryButton(
                        text = stringResource(R.string.inventory_drop),
                        icon = Icons.Filled.DeleteOutline,
                        borderColor = CrimsonBright.copy(alpha = 0.72f),
                        onClick = {
                            onDrop(item.id)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        tag = "item_detail_drop"
                    )
                } else {
                    if (item.slot == EquipSlot.WEAPON) {
                        Text(
                            text = stringResource(R.string.inventory_weapon_locked_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedAsh
                        )
                        IronPrimaryButton(
                            text = if (item.isDamaged) "${stringResource(R.string.inventory_repair)} · $repairCostLabel" else repairCostLabel,
                            icon = Icons.Filled.Build,
                            enabled = canAffordRepair,
                            onClick = { onRepair(item.id) },
                            modifier = Modifier.fillMaxWidth(),
                            tag = "item_detail_repair"
                        )
                    } else {
                        if (bagFull) {
                            Text(
                                text = stringResource(R.string.inventory_bag_full_unequip),
                                style = MaterialTheme.typography.bodySmall,
                                color = TorchEmber
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ActionTileButton(
                                title = stringResource(R.string.inventory_unequip),
                                subtitle = if (bagFull) "Нет места" else "В сумку",
                                icon = Icons.Filled.Checkroom,
                                accent = AntiqueBrass,
                                enabled = !bagFull,
                                tag = "item_detail_unequip",
                                onClick = {
                                    onUnequip(item.slot)
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            ActionTileButton(
                                title = if (item.isDamaged) stringResource(R.string.inventory_repair) else repairCostLabel,
                                subtitle = if (item.isDamaged) repairCostLabel else "100%",
                                icon = Icons.Filled.Build,
                                accent = AntiqueBrass,
                                enabled = canAffordRepair,
                                tag = "item_detail_repair",
                                onClick = { onRepair(item.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        IronSecondaryButton(
                            text = stringResource(R.string.inventory_drop),
                            icon = Icons.Filled.DeleteOutline,
                            borderColor = CrimsonBright.copy(alpha = 0.72f),
                            onClick = {
                                onDrop(item.id)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            tag = "item_detail_drop"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionTileButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = CharcoalIron.copy(alpha = if (enabled) 0.90f else 0.45f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (enabled) accent.copy(alpha = 0.72f) else RustedOutline),
        modifier = modifier
            .heightIn(min = 50.dp)
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) accent else MutedAsh,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) ParchmentInk else MutedAsh,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = subtitle,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = if (enabled) AshLinen else MutedAsh.copy(alpha = 0.7f),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun StatPlainLine(label: String, value: Int, prefix: String = "", suffix: String = "") {
    if (value == 0) return
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = AshLinen)
        Text(
            text = "$prefix$value$suffix",
            style = MaterialTheme.typography.bodyMedium,
            color = ParchmentInk,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun StatDeltaLine(label: String, newVal: Int, oldVal: Int, suffix: String = "") {
    if (newVal == 0 && oldVal == 0) return
    val diff = newVal - oldVal
    val diffColor = when {
        diff > 0 -> PositiveGreen
        diff < 0 -> NegativeRed
        else -> MutedAsh
    }
    val diffText = when {
        diff > 0 -> " (+$diff$suffix)"
        diff < 0 -> " ($diff$suffix)"
        else -> ""
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = AshLinen)
        Row {
            Text(
                text = "$newVal$suffix",
                style = MaterialTheme.typography.bodyMedium,
                color = ParchmentInk,
                fontWeight = FontWeight.SemiBold
            )
            if (diffText.isNotEmpty()) {
                Text(
                    text = diffText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = diffColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Secondary modal displaying full armor class modifiers, weight load tier, active set bonuses,
 * and taken perks without cluttering the main reference-style inventory layout.
 */
@Composable
fun CharacterDetailsModal(
    state: InventoryState,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val s = state.stats
    val loadColor = when (s.loadTier) {
        LoadTier.LIGHT -> PositiveGreen
        LoadTier.MEDIUM -> ParchmentInk
        LoadTier.HEAVY -> TorchEmber
        LoadTier.OVERLOAD -> CrimsonBright
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 18.dp, vertical = 24.dp)
            .testTag("character_details_modal"),
        contentAlignment = Alignment.Center
    ) {
        OrnateMedievalPanel(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 390.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            topAlpha = 0.96f,
            bottomAlpha = 0.98f,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.inventory_stats_details),
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = DisplayFontFamily),
                        color = BrassBright,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = AshLinen
                        )
                    }
                }
                GothicDivider()

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Нагрузка", style = MaterialTheme.typography.bodyMedium, color = AshLinen)
                    Text(
                        text = "${fmtFloat(s.totalWeight, 1)} / ${LoadTier.HEAVY_LIMIT_KG.roundToInt()} кг · ${s.loadTier.label}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = loadColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Реген. выносливости", style = MaterialTheme.typography.bodyMedium, color = AshLinen)
                    Text("${fmtFloat(s.staminaRegen, 1)} / с", style = MaterialTheme.typography.bodyMedium, color = ParchmentInk, fontWeight = FontWeight.SemiBold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Скорость атаки", style = MaterialTheme.typography.bodyMedium, color = AshLinen)
                    Text("×${fmtFloat(s.attackSpeedMult, 2)}", style = MaterialTheme.typography.bodyMedium, color = ParchmentInk, fontWeight = FontWeight.SemiBold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Крит. урон", style = MaterialTheme.typography.bodyMedium, color = AshLinen)
                    Text("${(s.critMult * 100f).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, color = ParchmentInk, fontWeight = FontWeight.SemiBold)
                }

                s.dominantArmorClass?.let { cls ->
                    GothicDivider()
                    Text(
                        text = "Класс брони: ${cls.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = ParchmentInk
                    )
                    Text(text = cls.buffSummary, style = MaterialTheme.typography.bodySmall, color = PositiveGreen)
                    Text(text = cls.debuffSummary, style = MaterialTheme.typography.bodySmall, color = NegativeRed)
                }

                if (s.activeSetBonuses.isNotEmpty()) {
                    GothicDivider()
                    Text("Бонусы комплектов", style = MaterialTheme.typography.titleMedium, color = BrassBright)
                    s.activeSetBonuses.forEach { bonus ->
                        Text(text = "• $bonus", style = MaterialTheme.typography.bodySmall, color = PositiveGreen)
                    }
                }

                if (state.perks.isNotEmpty()) {
                    GothicDivider()
                    Text(
                        text = stringResource(R.string.inventory_perks),
                        style = MaterialTheme.typography.titleMedium,
                        color = BrassBright
                    )
                    state.perks.forEach { (perk, stacks) ->
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = if (stacks > 1) "${perk.title} ×$stacks" else perk.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = ParchmentInk,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = perk.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = AshLinen
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Grounded, strictly non-magical Russian description derived from gear metadata. */
fun itemDescription(item: GearItem): String {
    val quality = when (item.rarity) {
        ItemRarity.WORN -> "Покрыто следами сырости и прежних стычек, но ещё держит удар."
        ItemRarity.FORGED -> "Выковано в крепостной кузне для долгой караульной службы."
        ItemRarity.MASTERWORK -> "Тонкая работа опытного оружейника с выверенным балансом и закалкой."
        ItemRarity.RELIC -> "Редкая работа старого ордена, пережившая не одну осаду Чёрного Удела."
    }
    val base = when (item.slot) {
        EquipSlot.WEAPON -> when (item.weaponKind) {
            WeaponKind.SWORD -> "Надёжный прямой клинок, одинаково удобный для рубящих и колющих выпадов."
            WeaponKind.AXE -> "Тяжёлое лезвие сносит щиты и пробивает кольчугу за счёт веса."
            WeaponKind.MACE -> "Массивное навершие оглушает и гнёт даже прочные латные пластины."
            WeaponKind.SABER -> "Лёгкий изогнутый клинок для стремительных рассекающих серий."
            WeaponKind.HALBERD -> "Древковое оружие держит врага на расстоянии и бьёт с огромным рычагом."
            null -> "Прочное стальное оружие ближнего боя."
        }
        EquipSlot.OFFHAND -> when (item.armorClass) {
            ArmorClass.LIGHT -> "Небольшой манёвренный щит — не стесняет шаг и хорош для отвода клинка."
            ArmorClass.HEAVY -> "Тяжёлый окованный щит, рассчитанный на прямой натиск и град ударов."
            else -> "Деревянная основа, обтянутая кожей и усиленная железным умбоном."
        }
        EquipSlot.ARMOR -> when (item.armorSet) {
            ArmorSetId.GARRISON_MAIL -> "Потёртая бригантина на латунных заклёпках поверх проклёпанной кольчуги."
            ArmorSetId.MERCENARY_SCALE -> "Перекрывающиеся металлические чешуйки смягчают скользящие удары."
            ArmorSetId.SCOUT_LEATHER -> "Плотная выделанная кожа с простёжкой — тихая и лёгкая в походе."
            ArmorSetId.REAVER_GAMBESON -> "Многослойный льняной гамбезон с ремнями и кожаными накладками."
            ArmorSetId.IRON_VOW_PLATE -> "Цельнокованые стальные пластины, скреплённые толстой сыромятной кожей."
            ArmorSetId.EXECUTIONER_PLATE -> "Мрачный усиленный доспех с тяжёлыми наплечниками и тёмным воронением."
            null -> "Защитное снаряжение для бойца первой линии."
        }
        EquipSlot.HELM -> when (item.armorClass) {
            ArmorClass.LIGHT -> "Защищает голову от случайных порезов, не закрывая обзор и слух."
            ArmorClass.HEAVY -> "Глухой кованый шлем с узкой прорезью и усиленным лобным гребнем."
            else -> "Клёпаный железный шлем с отворотом, отводящий удары сверху от шеи."
        }
    }
    return "$base $quality"
}
