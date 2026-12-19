package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.model.ArmorClass
import com.example.model.EquipSlot
import com.example.model.GearItem
import com.example.model.InventoryState
import com.example.model.LoadTier
import com.example.ui.components.CurrencyPill
import com.example.ui.components.EmptySlotIcon
import com.example.ui.components.GearItemIcon
import com.example.ui.components.GothicDivider
import com.example.ui.components.GothicPanel
import com.example.ui.components.IronPrimaryButton
import com.example.ui.components.IronSecondaryButton
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BrassBright
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.MutedAsh
import com.example.ui.theme.NegativeRed
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.PositiveGreen
import com.example.ui.theme.RustedOutline
import com.example.ui.theme.TorchEmber
import com.example.ui.theme.composeColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private sealed interface DragSource {
    data class FromBag(val item: GearItem) : DragSource
    data class FromSlot(val slot: EquipSlot, val item: GearItem) : DragSource
}

@Composable
fun InventoryOverlay(
    state: InventoryState,
    onEquip: (String) -> Unit,
    onUnequip: (EquipSlot) -> Unit,
    onRepair: (String) -> Unit,
    onRepairAll: () -> Unit,
    onSalvage: (String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    var selectedBagId by remember { mutableStateOf<String?>(null) }
    var selectedSlot by remember { mutableStateOf<EquipSlot?>(null) }
    val selectedBagItem = state.bag.firstOrNull { it.id == selectedBagId }

    val slotBounds = remember { mutableStateMapOf<EquipSlot, Rect>() }
    var bagDropBounds by remember { mutableStateOf<Rect?>(null) }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }

    var dragSource by remember { mutableStateOf<DragSource?>(null) }
    var dragPosRoot by remember { mutableStateOf(Offset.Zero) }

    val latestOnEquip by rememberUpdatedState(onEquip)
    val latestOnUnequip by rememberUpdatedState(onUnequip)

    val hoveredSlot = remember(dragSource, dragPosRoot) {
        val src = dragSource
        if (src is DragSource.FromBag) {
            slotBounds[src.item.slot]?.takeIf { it.contains(dragPosRoot) }?.let { src.item.slot }
        } else null
    }
    val hoveredBagDrop = remember(dragSource, dragPosRoot, bagDropBounds) {
        val src = dragSource
        src is DragSource.FromSlot && src.slot != EquipSlot.WEAPON && (bagDropBounds?.contains(dragPosRoot) == true)
    }

    val damagedEquipped = remember(state.weapon, state.offhand, state.armor, state.helm) {
        listOfNotNull(state.weapon, state.offhand, state.armor, state.helm).filter { it.isDamaged }
    }
    val canAffordAnyRepair = remember(damagedEquipped, state.runGold, state.runIron) {
        damagedEquipped.any { state.runIron >= it.repairIronCost || state.runGold >= it.repairGoldCost }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.84f))
            .clickable(enabled = false, onClick = {})
            .onGloballyPositioned { overlayOrigin = it.boundsInRoot().topLeft }
            .safeDrawingPadding()
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        GothicPanel(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .testTag("inventory_overlay"),
            borderColor = AntiqueBrass,
            contentPadding = PaddingValues(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.inventory_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = ParchmentInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${state.origin.title} · Уровень ${state.level}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AntiqueBrass
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CurrencyPill(gold = state.runGold, iron = state.runIron, compact = true)
                    IconButton(onClick = onClose, modifier = Modifier.testTag("inventory_close")) {
                        Icon(Icons.Filled.Close, stringResource(R.string.action_close), tint = ParchmentInk)
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            GothicDivider()
            Spacer(Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // === 9-STAT LIVE BREAKDOWN PANEL: base (+gear) ===
                StatsBreakdownCard(state)

                // === INTERACTIVE PAPER-DOLL EQUIPMENT SLOTS ===
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "ЭКИПИРОВКА (УДЕРЖИВАЙТЕ ДЛЯ ПЕРЕНОСА)",
                        style = MaterialTheme.typography.labelSmall,
                        color = AshLinen
                    )
                    if (damagedEquipped.isNotEmpty()) {
                        val tint = if (canAffordAnyRepair) TorchEmber else MutedAsh
                        Surface(
                            color = CharcoalIron,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, tint),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(enabled = canAffordAnyRepair) { onRepairAll() }
                                .testTag("inventory_repair_all_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.Build, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                                Text("Починить всё", style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                PaperDollSection(
                    state = state,
                    selectedSlot = selectedSlot,
                    dragSource = dragSource,
                    hoveredSlot = hoveredSlot,
                    onSlotBounds = { slot, rect -> slotBounds[slot] = rect },
                    onTapSlot = { slot ->
                        selectedSlot = if (selectedSlot == slot) null else slot
                        selectedBagId = null
                    },
                    onDragStart = { slot, item, startPos ->
                        dragSource = DragSource.FromSlot(slot, item)
                        dragPosRoot = startPos
                    },
                    onDragDelta = { delta -> dragPosRoot += delta },
                    onDragEnd = {
                        val src = dragSource
                        val dropRect = bagDropBounds
                        if (src is DragSource.FromSlot && src.slot != EquipSlot.WEAPON && dropRect != null && dropRect.contains(dragPosRoot)) {
                            latestOnUnequip(src.slot)
                        }
                        dragSource = null
                    },
                    onDragCancel = { dragSource = null }
                )

                // Selected EQUIPPED slot detail bar (Unequip / Repair)
                val activeSlot = selectedSlot
                if (activeSlot != null) {
                    val eqItem = when (activeSlot) {
                        EquipSlot.WEAPON -> state.weapon
                        EquipSlot.OFFHAND -> state.offhand
                        EquipSlot.ARMOR -> state.armor
                        EquipSlot.HELM -> state.helm
                    }
                    if (eqItem != null) {
                        SelectedItemPanel(
                            item = eqItem,
                            equipped = null,
                            isCurrentlyEquipped = true,
                            runGold = state.runGold,
                            runIron = state.runIron,
                            onEquip = {},
                            onUnequip = { onUnequip(activeSlot); selectedSlot = null },
                            onRepair = { onRepair(eqItem.id) },
                            onSalvage = {}
                        )
                    }
                }

                // === BAG DROP ZONE & LIST ===
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { bagDropBounds = it.boundsInRoot() }
                        .background(
                            color = if (hoveredBagDrop) BrassBright.copy(alpha = 0.14f) else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (hoveredBagDrop) "ОТПУСТИТЕ, ЧТОБЫ СНЯТЬ В СУМКУ" else stringResource(R.string.inventory_bag).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hoveredBagDrop) BrassBright else AshLinen
                        )
                        Text(
                            stringResource(R.string.hud_bag_counter, state.bag.size, state.bagCapacity),
                            style = MaterialTheme.typography.labelSmall,
                            color = AntiqueBrass
                        )
                    }

                    if (state.bag.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = CharcoalIron.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (hoveredBagDrop) BrassBright else RustedOutline)
                        ) {
                            Text(
                                text = stringResource(R.string.inventory_empty_bag),
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedAsh,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        state.bag.forEach { item ->
                            val isSel = item.id == selectedBagItem?.id && selectedSlot == null
                            val itemOriginState = remember(item.id) { mutableStateOf(Offset.Zero) }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                BagItemCard(
                                    item = item,
                                    selected = isSel,
                                    isDragging = (dragSource as? DragSource.FromBag)?.item?.id == item.id,
                                    onPositioned = { itemOriginState.value = it.boundsInRoot().topLeft },
                                    onClick = {
                                        selectedBagId = if (selectedBagId == item.id && selectedSlot == null) null else item.id
                                        selectedSlot = null
                                    },
                                    onDragStart = { localOffset ->
                                        selectedBagId = item.id
                                        selectedSlot = null
                                        dragSource = DragSource.FromBag(item)
                                        dragPosRoot = itemOriginState.value + localOffset
                                    },
                                    onDragDelta = { delta -> dragPosRoot += delta },
                                    onDragEnd = {
                                        val src = dragSource
                                        if (src is DragSource.FromBag) {
                                            val target = slotBounds[src.item.slot]
                                            if (target != null && target.contains(dragPosRoot)) {
                                                latestOnEquip(src.item.id)
                                            }
                                        }
                                        dragSource = null
                                    },
                                    onDragCancel = { dragSource = null }
                                )
                                if (isSel) {
                                    val equipped = when (item.slot) {
                                        EquipSlot.WEAPON -> state.weapon
                                        EquipSlot.OFFHAND -> state.offhand
                                        EquipSlot.ARMOR -> state.armor
                                        EquipSlot.HELM -> state.helm
                                    }
                                    SelectedItemPanel(
                                        item = item,
                                        equipped = equipped,
                                        isCurrentlyEquipped = false,
                                        runGold = state.runGold,
                                        runIron = state.runIron,
                                        onEquip = { onEquip(item.id) },
                                        onUnequip = {},
                                        onRepair = { onRepair(item.id) },
                                        onSalvage = { onSalvage(item.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Active Perks
                if (state.perks.isNotEmpty()) {
                    GothicDivider()
                    Text(stringResource(R.string.inventory_perks).uppercase(), style = MaterialTheme.typography.labelSmall, color = AshLinen)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        state.perks.forEach { (perk, count) ->
                            val inactiveWeapon = perk.weaponKind != null && state.weapon.weaponKind != perk.weaponKind
                            val suffix = if (inactiveWeapon) " (треб.: ${perk.weaponKind!!.label.lowercase()})" else ""
                            Text(
                                text = "• ${perk.title}${if (count > 1) " ×$count" else ""} — ${perk.description}$suffix",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (inactiveWeapon) AshLinen else ParchmentInk
                            )
                        }
                    }
                }
            }
        }

        // Floating dragged item chip
        val activeDrag = dragSource
        if (activeDrag != null) {
            val draggedItem = when (activeDrag) {
                is DragSource.FromBag -> activeDrag.item
                is DragSource.FromSlot -> activeDrag.item
            }
            val relX = (dragPosRoot.x - overlayOrigin.x - 86f).roundToInt()
            val relY = (dragPosRoot.y - overlayOrigin.y - 26f).roundToInt()
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .zIndex(20f)
                    .offset { IntOffset(relX, relY) },
                color = ObsidianVoid.copy(alpha = 0.94f),
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.5.dp, BrassBright),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GearItemIcon(item = draggedItem, modifier = Modifier.size(22.dp), framed = false)
                    Text(
                        text = draggedItem.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = draggedItem.rarity.composeColor(),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsBreakdownCard(state: InventoryState) {
    val s = state.stats
    val b = s.breakdown
    val armorCls = s.dominantArmorClass
    val loadFrac = (s.totalWeight / LoadTier.HEAVY_LIMIT_KG).coerceIn(0f, 1f)
    val loadColor = when (s.loadTier) {
        LoadTier.LIGHT -> PositiveGreen
        LoadTier.MEDIUM -> BrassBright
        LoadTier.HEAVY -> TorchEmber
        LoadTier.OVERLOAD -> CrimsonBright
    }

    Surface(
        color = CharcoalIron.copy(alpha = 0.88f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, RustedOutline)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Armor class banner & active buffs/debuffs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (armorCls != null) "Класс брони: ${armorCls.label}" else "Без брони (нательное бельё)",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (armorCls != null) BrassBright else AshLinen,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = s.loadTier.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = loadColor,
                    fontWeight = FontWeight.Bold
                )
            }
            if (armorCls != null) {
                Text(
                    text = "Бафы: ${armorCls.buffSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PositiveGreen
                )
                Text(
                    text = "Дебаф: ${armorCls.debuffSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = NegativeRed
                )
            }
            s.activeSetBonuses.forEach { bonus ->
                Text(
                    text = "Сет $bonus",
                    style = MaterialTheme.typography.labelSmall,
                    color = BrassBright,
                    fontWeight = FontWeight.SemiBold
                )
            }

            GothicDivider()

            // 9 required stats formatted as base (+gear) / base (-gear)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    StatBreakdownRow("Здоровье", "${b.baseHp}", b.gearHp)
                    StatBreakdownRow("Броня", "${b.baseArmor}", b.gearArmor)
                    StatBreakdownRow("Выносливость", "${b.baseStamina.roundToInt()}", b.gearStamina.roundToInt())
                    StatBreakdownRow("Подвижность", fmtFloat(b.baseMoveSpeed, 2), b.gearMoveSpeed, 2)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    StatBreakdownRow("Урон", "${b.baseDamageAvg}", b.gearDamageAvg)
                    StatBreakdownRow("Скорость удара", fmtFloat(b.baseAttackSpeed, 2), b.gearAttackSpeed, 2)
                    StatBreakdownRow("Шанс крита", "${b.baseCritChancePct.roundToInt()}%", b.gearCritChancePct.roundToInt(), "%")
                    StatBreakdownRow("Урон крита", "${b.baseCritDmgPct}%", b.gearCritDmgPct, "%")
                }
            }

            // Weight bar (9th stat)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Вес со снаряжением", style = MaterialTheme.typography.labelSmall, color = AshLinen)
                Text(
                    "${fmtFloat(s.totalWeight, 1)} / ${LoadTier.HEAVY_LIMIT_KG.toInt()} кг",
                    style = MaterialTheme.typography.labelSmall,
                    color = loadColor,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(ObsidianVoid)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(loadFrac)
                        .height(5.dp)
                        .background(loadColor)
                )
            }
        }
    }
}

@Composable
private fun StatBreakdownRow(label: String, baseText: String, deltaInt: Int, unit: String = "") {
    val deltaStr = when {
        deltaInt > 0 -> "(+$deltaInt$unit)"
        deltaInt < 0 -> "($deltaInt$unit)"
        else -> "(0)"
    }
    val deltaColor = when {
        deltaInt > 0 -> PositiveGreen
        deltaInt < 0 -> NegativeRed
        else -> MutedAsh
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = AshLinen, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(baseText, style = MaterialTheme.typography.labelSmall, color = ParchmentInk, fontWeight = FontWeight.SemiBold)
            Text(deltaStr, style = MaterialTheme.typography.labelSmall, color = deltaColor, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StatBreakdownRow(label: String, baseText: String, deltaFloat: Float, decimals: Int) {
    val eps = 0.005f
    val deltaStr = when {
        deltaFloat > eps -> "(+${fmtFloat(deltaFloat, decimals)})"
        deltaFloat < -eps -> "(-${fmtFloat(abs(deltaFloat), decimals)})"
        else -> "(0)"
    }
    val deltaColor = when {
        deltaFloat > eps -> PositiveGreen
        deltaFloat < -eps -> NegativeRed
        else -> MutedAsh
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = AshLinen, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(baseText, style = MaterialTheme.typography.labelSmall, color = ParchmentInk, fontWeight = FontWeight.SemiBold)
            Text(deltaStr, style = MaterialTheme.typography.labelSmall, color = deltaColor, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PaperDollSection(
    state: InventoryState,
    selectedSlot: EquipSlot?,
    dragSource: DragSource?,
    hoveredSlot: EquipSlot?,
    onSlotBounds: (EquipSlot, Rect) -> Unit,
    onTapSlot: (EquipSlot) -> Unit,
    onDragStart: (EquipSlot, GearItem, Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val activeHighlightSlot = (dragSource as? DragSource.FromBag)?.item?.slot
    val armorCls = state.stats.dominantArmorClass

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaperDollSlotCard(
                slot = EquipSlot.HELM,
                item = state.helm,
                selected = selectedSlot == EquipSlot.HELM,
                highlightTarget = activeHighlightSlot == EquipSlot.HELM,
                hovered = hoveredSlot == EquipSlot.HELM,
                onBounds = { onSlotBounds(EquipSlot.HELM, it) },
                onTap = { onTapSlot(EquipSlot.HELM) },
                onDragStart = { item, pos -> onDragStart(EquipSlot.HELM, item, pos) },
                onDragDelta = onDragDelta,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel
            )
            PaperDollSlotCard(
                slot = EquipSlot.WEAPON,
                item = state.weapon,
                selected = selectedSlot == EquipSlot.WEAPON,
                highlightTarget = activeHighlightSlot == EquipSlot.WEAPON,
                hovered = hoveredSlot == EquipSlot.WEAPON,
                onBounds = { onSlotBounds(EquipSlot.WEAPON, it) },
                onTap = { onTapSlot(EquipSlot.WEAPON) },
                onDragStart = { _, _ -> },
                onDragDelta = {},
                onDragEnd = {},
                onDragCancel = {}
            )
        }

        // Center warrior silhouette crest
        Surface(
            modifier = Modifier.width(80.dp).height(134.dp),
            color = ObsidianVoid.copy(alpha = 0.72f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, BrassDimColor)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (armorCls != null) CharcoalIron else Color(0xFF4F3E32))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (armorCls) {
                            ArmorClass.HEAVY -> Icons.Filled.VerifiedUser
                            ArmorClass.MEDIUM -> Icons.Filled.Shield
                            ArmorClass.LIGHT -> Icons.Filled.Checkroom
                            null -> Icons.Filled.Person
                        },
                        contentDescription = null,
                        tint = if (armorCls != null) BrassBright else ParchmentInk,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = armorCls?.label ?: "Бельё",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (armorCls != null) BrassBright else AshLinen,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "${fmtFloat(state.stats.totalWeight, 1)} кг",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedAsh,
                    fontSize = 10.sp
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaperDollSlotCard(
                slot = EquipSlot.ARMOR,
                item = state.armor,
                selected = selectedSlot == EquipSlot.ARMOR,
                highlightTarget = activeHighlightSlot == EquipSlot.ARMOR,
                hovered = hoveredSlot == EquipSlot.ARMOR,
                onBounds = { onSlotBounds(EquipSlot.ARMOR, it) },
                onTap = { onTapSlot(EquipSlot.ARMOR) },
                onDragStart = { item, pos -> onDragStart(EquipSlot.ARMOR, item, pos) },
                onDragDelta = onDragDelta,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel
            )
            PaperDollSlotCard(
                slot = EquipSlot.OFFHAND,
                item = state.offhand,
                selected = selectedSlot == EquipSlot.OFFHAND,
                highlightTarget = activeHighlightSlot == EquipSlot.OFFHAND,
                hovered = hoveredSlot == EquipSlot.OFFHAND,
                onBounds = { onSlotBounds(EquipSlot.OFFHAND, it) },
                onTap = { onTapSlot(EquipSlot.OFFHAND) },
                onDragStart = { item, pos -> onDragStart(EquipSlot.OFFHAND, item, pos) },
                onDragDelta = onDragDelta,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel
            )
        }
    }
}

private val BrassDimColor = Color(0xFF7A6132)

@Composable
private fun PaperDollSlotCard(
    slot: EquipSlot,
    item: GearItem?,
    selected: Boolean,
    highlightTarget: Boolean,
    hovered: Boolean,
    onBounds: (Rect) -> Unit,
    onTap: () -> Unit,
    onDragStart: (GearItem, Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val topLeftState = remember { mutableStateOf(Offset.Zero) }
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)
    val borderColor = when {
        hovered -> BrassBright
        highlightTarget -> PositiveGreen
        selected -> AntiqueBrass
        item?.isBroken == true -> CrimsonBright
        item != null -> item.rarity.composeColor().copy(alpha = 0.65f)
        else -> RustedOutline
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .onGloballyPositioned {
                val b = it.boundsInRoot()
                topLeftState.value = b.topLeft
                onBounds(b)
            }
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onTap)
            .then(
                if (item != null && slot != EquipSlot.WEAPON) {
                    Modifier.pointerInput(item.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { offset -> latestOnDragStart(item, topLeftState.value + offset) },
                            onDrag = { change, amount -> change.consume(); latestOnDragDelta(amount) },
                            onDragEnd = { latestOnDragEnd() },
                            onDragCancel = { latestOnDragCancel() }
                        )
                    }
                } else Modifier
            )
            .testTag("inventory_slot_${slot.name.lowercase()}"),
        color = if (hovered) BrassBright.copy(alpha = 0.14f) else CharcoalIron.copy(alpha = 0.78f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(if (hovered || highlightTarget || selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (item != null) {
                GearItemIcon(item = item, modifier = Modifier.size(34.dp), framed = true)
            } else {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(ObsidianVoid.copy(alpha = 0.65f))
                        .padding(5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptySlotIcon(slot = slot, modifier = Modifier.fillMaxSize())
                }
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(slot.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MutedAsh, fontSize = 9.sp, maxLines = 1)
                    item?.armorClass?.let { cls ->
                        Text(cls.shortLabel, style = MaterialTheme.typography.labelSmall, color = BrassBright, fontSize = 9.sp)
                    }
                }
                if (item != null) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = item.rarity.composeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                    DurabilityBar(item)
                } else {
                    Text(
                        text = stringResource(R.string.inventory_empty_slot),
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedAsh,
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.height(3.dp))
                }
            }
        }
    }
}

@Composable
private fun BagItemCard(
    item: GearItem,
    selected: Boolean,
    isDragging: Boolean,
    onPositioned: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit,
    onClick: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .onGloballyPositioned(onPositioned)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .pointerInput(item.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset -> latestOnDragStart(offset) },
                    onDrag = { change, amount -> change.consume(); latestOnDragDelta(amount) },
                    onDragEnd = { latestOnDragEnd() },
                    onDragCancel = { latestOnDragCancel() }
                )
            },
        color = if (selected) CharcoalIron else CharcoalIron.copy(alpha = if (isDragging) 0.35f else 0.72f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) BrassBright else item.rarity.composeColor().copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GearItemIcon(item = item, modifier = Modifier.size(36.dp), framed = true)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = item.rarity.composeColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        add(item.weaponKind?.label ?: item.slot.label)
                        item.armorClass?.let { add(it.label) }
                        if (item.weight > 0f) add("${fmtFloat(item.weight, 1)} кг")
                    }.joinToString(" · ")
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = AshLinen)
                }
                Text(
                    text = itemCompactStats(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = ParchmentInk,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(4.dp))
            DurabilityBar(item)
        }
    }
}

@Composable
private fun SelectedItemPanel(
    item: GearItem,
    equipped: GearItem?,
    isCurrentlyEquipped: Boolean,
    runGold: Int,
    runIron: Int,
    onEquip: () -> Unit,
    onUnequip: () -> Unit,
    onRepair: () -> Unit,
    onSalvage: () -> Unit
) {
    val canAffordRepair = item.isDamaged && (runIron >= item.repairIronCost || runGold >= item.repairGoldCost)
    val repairCostText = if (runIron >= item.repairIronCost) "${item.repairIronCost} руды" else "${item.repairGoldCost} з."
    val durColor = durabilityColor(item)

    Surface(
        color = ObsidianVoid.copy(alpha = 0.78f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, item.rarity.composeColor().copy(alpha = 0.72f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GearItemIcon(item = item, modifier = Modifier.size(38.dp), framed = true)
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = item.rarity.composeColor(),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.weight > 0f) {
                    Text("${fmtFloat(item.weight, 1)} кг", style = MaterialTheme.typography.labelSmall, color = AshLinen)
                }
            }
            item.armorSet?.let { set ->
                Text("Сет «${set.title}» (${set.armorClass.label}) · 2+: ${set.bonusSummary}", style = MaterialTheme.typography.labelSmall, color = BrassBright)
            }
            Text(
                text = "Прочность: ${item.durability} / ${item.maxDurability} (${item.durabilityPercent}%)" +
                    if (item.durabilityMult < 0.999f) " · эфф. ${(item.durabilityMult * 100f).roundToInt()}%" else "",
                style = MaterialTheme.typography.labelSmall,
                color = durColor,
                fontWeight = FontWeight.SemiBold
            )

            if (isCurrentlyEquipped) {
                if (item.totalDamage > 0) Text("Урон: ${item.totalDamage}", style = MaterialTheme.typography.bodySmall, color = ParchmentInk)
                if (item.effectiveArmor > 0) Text("Броня: ${item.effectiveArmor}", style = MaterialTheme.typography.bodySmall, color = ParchmentInk)
                if (item.effectiveBonusHp > 0) Text("Здоровье: +${item.effectiveBonusHp}", style = MaterialTheme.typography.bodySmall, color = ParchmentInk)
                if (item.effectiveBonusStamina > 0) Text("Выносливость: +${item.effectiveBonusStamina}", style = MaterialTheme.typography.bodySmall, color = ParchmentInk)
                if (item.effectiveCritBonusPct > 0) Text("Крит: +${item.effectiveCritBonusPct}%", style = MaterialTheme.typography.bodySmall, color = ParchmentInk)
            } else {
                ItemDeltaRow("Урон", item.totalDamage, equipped?.totalDamage ?: 0)
                ItemDeltaRow("Броня", item.effectiveArmor, equipped?.effectiveArmor ?: 0)
                ItemDeltaRow("Здоровье", item.effectiveBonusHp, equipped?.effectiveBonusHp ?: 0)
                ItemDeltaRow("Выносливость", item.effectiveBonusStamina, equipped?.effectiveBonusStamina ?: 0)
                ItemDeltaRow("Крит %", item.effectiveCritBonusPct, equipped?.effectiveCritBonusPct ?: 0)
            }
            val bonuses = buildList {
                if (item.bonusStr > 0) add("+${item.bonusStr} СИЛ")
                if (item.bonusAgi > 0) add("+${item.bonusAgi} ЛОВ")
                if (item.bonusVit > 0) add("+${item.bonusVit} СТО")
                if (item.bonusEnd > 0) add("+${item.bonusEnd} ВЫД")
            }
            if (bonuses.isNotEmpty()) {
                Text(bonuses.joinToString("  "), style = MaterialTheme.typography.labelSmall, color = BrassBright)
            }

            Spacer(Modifier.height(6.dp))
            if (isCurrentlyEquipped) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.slot != EquipSlot.WEAPON) {
                        IronSecondaryButton(
                            text = "Снять",
                            onClick = onUnequip,
                            modifier = Modifier.weight(1f),
                            tag = "inventory_unequip_button"
                        )
                    }
                    if (item.isDamaged) {
                        IronPrimaryButton(
                            text = "Починить ($repairCostText)",
                            onClick = onRepair,
                            enabled = canAffordRepair,
                            modifier = Modifier.weight(1f),
                            tag = "inventory_repair_button"
                        )
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IronPrimaryButton(
                        text = stringResource(R.string.inventory_equip),
                        onClick = onEquip,
                        modifier = Modifier.weight(1f),
                        tag = "inventory_equip_button"
                    )
                    IronSecondaryButton(
                        text = "${stringResource(R.string.inventory_salvage)} (+${item.rarity.salvageIron} р.)",
                        onClick = onSalvage,
                        modifier = Modifier.weight(1f),
                        tag = "inventory_salvage_button"
                    )
                }
                if (item.isDamaged) {
                    Spacer(Modifier.height(4.dp))
                    IronSecondaryButton(
                        text = "Починить ($repairCostText)",
                        onClick = onRepair,
                        enabled = canAffordRepair,
                        modifier = Modifier.fillMaxWidth(),
                        tag = "inventory_repair_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun DurabilityBar(item: GearItem) {
    val color = durabilityColor(item)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(ObsidianVoid)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(item.durabilityRatio)
                .height(3.dp)
                .background(color)
        )
    }
}

private fun durabilityColor(item: GearItem): Color = when {
    item.durabilityRatio >= 0.70f -> PositiveGreen
    item.durabilityRatio >= 0.35f -> TorchEmber
    else -> CrimsonBright
}

@Composable
private fun ItemDeltaRow(label: String, newVal: Int, oldVal: Int) {
    if (newVal == 0 && oldVal == 0) return
    val diff = newVal - oldVal
    val diffStr = when {
        diff > 0 -> " (+$diff)"
        diff < 0 -> " ($diff)"
        else -> ""
    }
    val diffColor = when {
        diff > 0 -> PositiveGreen
        diff < 0 -> NegativeRed
        else -> AshLinen
    }
    Row {
        Text("$label: $newVal", style = MaterialTheme.typography.bodySmall, color = ParchmentInk)
        if (diffStr.isNotEmpty()) {
            Text(diffStr, style = MaterialTheme.typography.bodySmall, color = diffColor, fontWeight = FontWeight.Bold)
        }
    }
}

private fun itemCompactStats(item: GearItem): String = buildList {
    if (item.totalDamage > 0) add("УР ${item.totalDamage}")
    if (item.effectiveArmor > 0) add("БР ${item.effectiveArmor}")
    if (item.effectiveBonusHp > 0) add("ОЗ +${item.effectiveBonusHp}")
    if (item.effectiveBonusStamina > 0) add("С +${item.effectiveBonusStamina}")
    if (item.effectiveCritBonusPct > 0) add("КР +${item.effectiveCritBonusPct}%")
}.joinToString(" · ")

private fun fmtFloat(value: Float, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", value)
