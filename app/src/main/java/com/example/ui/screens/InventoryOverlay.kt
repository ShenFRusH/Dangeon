package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.gl.HeroPreviewController
import com.example.model.EquipSlot
import com.example.model.GearItem
import com.example.model.InventoryState
import com.example.ui.components.CurrencyPill
import com.example.ui.components.InventoryItemSlot
import com.example.ui.components.OrnateMedievalPanel
import com.example.ui.components.OrnateTitleBanner
import com.example.ui.components.OrnateXpBar
import com.example.ui.components.fmtFloat
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.IronOreBlue
import com.example.ui.theme.MutedAsh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.StaminaOlive
import com.example.ui.theme.TorchEmber
import kotlin.math.roundToInt

/**
 * Dark-medieval RPG inventory screen:
 * - Top: character title with ornate flanking brass rules, level & tapered XP bar.
 * - Upper half: left non-magical stats panel, center transparent stage showcasing the live
 *   interactive 3D hero (rendered by [IsometricGLRenderer]), right equipment slots.
 * - Lower half: ornate 8-slot inventory grid (4×2) with item level badges in icon corners.
 */
@Composable
fun InventoryOverlay(
    state: InventoryState,
    heroPreview: HeroPreviewController,
    onEquip: (String) -> Unit,
    onUnequip: (EquipSlot) -> Unit,
    onRepair: (String) -> Unit,
    onRepairAll: () -> Unit,
    onSalvage: (String) -> Unit,
    onDrop: (String) -> Unit,
    onClose: () -> Unit
) {
    var selectedItemId by remember { mutableStateOf<String?>(null) }
    var detailsOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedItemId == null && !detailsOpen, onBack = onClose)

    // Track root origin/size so stage normalization remains exact even in multi-window mode
    var rootLeft by remember { mutableFloatStateOf(0f) }
    var rootTop by remember { mutableFloatStateOf(0f) }
    var rootW by remember { mutableFloatStateOf(1f) }
    var rootH by remember { mutableFloatStateOf(1f) }

    val equippedList = listOfNotNull(state.helm, state.armor, state.weapon, state.offhand)
    val selectedEquipped = selectedItemId?.let { id -> equippedList.firstOrNull { it.id == id } }
    val selectedBag = selectedItemId?.let { id -> state.bag.firstOrNull { it.id == id } }
    val selectedItem = selectedEquipped ?: selectedBag
    val selectedIsEquipped = selectedEquipped != null
    val damagedEquippedCount = equippedList.count { it.isDamaged }
    val totalPerkStacks = state.perks.values.sum()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                rootLeft = b.left
                rootTop = b.top
                rootW = b.width.coerceAtLeast(1f)
                rootH = b.height.coerceAtLeast(1f)
            }
            // Subtle top/bottom vignette keeping the center 3D hero stage crystal clear
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to ObsidianVoid.copy(alpha = 0.72f),
                        0.16f to ObsidianVoid.copy(alpha = 0.16f),
                        0.50f to Color.Transparent,
                        0.62f to ObsidianVoid.copy(alpha = 0.36f),
                        1.00f to ObsidianVoid.copy(alpha = 0.84f)
                    )
                )
            )
            .testTag("inventory_overlay")
    ) {
        val isWide = maxWidth >= 600.dp
        val isCompactHeight = maxHeight < 460.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .widthIn(max = 920.dp)
                .align(Alignment.Center)
                .padding(horizontal = if (isWide) 18.dp else 10.dp, vertical = if (isCompactHeight) 4.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 6.dp else 10.dp)
        ) {
            // --- TOP HEADER: Name + Currency/Close + Level & XP Bar ---
            InventoryHeader(
                state = state,
                compact = isCompactHeight,
                onClose = onClose
            )

            // --- UPPER HALF: Stats (left) | Live 3D Hero (center) | Equipment (right) ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (isCompactHeight) 0.60f else 0.54f),
                horizontalArrangement = Arrangement.spacedBy(if (isWide) 12.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatsPanel(
                    state = state,
                    compact = !isWide || isCompactHeight,
                    onOpenDetails = { detailsOpen = true },
                    modifier = Modifier
                        .weight(if (isWide) 0.32f else 0.40f)
                        .fillMaxHeight()
                )

                // Transparent center stage over OpenGL 3D hero with drag-to-rotate
                Box(
                    modifier = Modifier
                        .weight(if (isWide) 0.38f else 0.38f)
                        .fillMaxHeight()
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInRoot()
                            heroPreview.updateStageRect(
                                left = (b.left - rootLeft) / rootW,
                                top = (b.top - rootTop) / rootH,
                                right = (b.right - rootLeft) / rootW,
                                bottom = (b.bottom - rootTop) / rootH
                            )
                        }
                        .pointerInput(heroPreview) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                heroPreview.yawDeg += dragAmount * 0.65f
                            }
                        }
                        .testTag("inventory_hero_stage"),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Row(
                        modifier = Modifier.padding(bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Cached,
                            contentDescription = null,
                            tint = AshLinen.copy(alpha = 0.62f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = stringResource(R.string.inventory_rotate_hint),
                            fontSize = 10.sp,
                            color = AshLinen.copy(alpha = 0.62f),
                            maxLines = 1
                        )
                    }
                }

                EquipmentPanel(
                    state = state,
                    useTwoColumns = isWide,
                    onSelectItem = { selectedItemId = it.id },
                    modifier = Modifier
                        .weight(if (isWide) 0.30f else 0.22f)
                        .fillMaxHeight()
                )
            }

            // --- LOWER HALF: 8-Slot Inventory Grid ---
            BagPanel(
                state = state,
                singleRow = isWide && isCompactHeight,
                damagedEquippedCount = damagedEquippedCount,
                totalPerkStacks = totalPerkStacks,
                onSelectItem = { selectedItemId = it.id },
                onRepairAll = onRepairAll,
                onOpenDetails = { detailsOpen = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (isCompactHeight) 0.40f else 0.46f)
            )
        }

        // --- ITEM DETAIL MODAL ---
        if (selectedItem != null) {
            ItemDetailModal(
                item = selectedItem,
                isEquipped = selectedIsEquipped,
                state = state,
                onEquip = onEquip,
                onUnequip = onUnequip,
                onRepair = onRepair,
                onSalvage = onSalvage,
                onDrop = onDrop,
                onDismiss = { selectedItemId = null }
            )
        } else if (detailsOpen) {
            CharacterDetailsModal(
                state = state,
                onDismiss = { detailsOpen = false }
            )
        }
    }
}

@Composable
private fun InventoryHeader(
    state: InventoryState,
    compact: Boolean,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            CurrencyPill(
                gold = state.runGold,
                iron = state.runIron,
                compact = true,
                modifier = Modifier.align(Alignment.CenterStart)
            )
            OrnateTitleBanner(
                title = state.origin.title,
                textStyle = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                showBaselineFlourish = !compact,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 82.dp)
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .testTag("inventory_close")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = ParchmentInk,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Level + Tapered XP bar + XP fraction
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Ур.",
                    style = MaterialTheme.typography.labelMedium,
                    color = AshLinen
                )
                Text(
                    text = "${state.level}",
                    fontFamily = DisplayFontFamily,
                    fontSize = if (compact) 16.sp else 19.sp,
                    lineHeight = if (compact) 16.sp else 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = BrassBright
                )
            }
            OrnateXpBar(
                fraction = state.xp.toFloat() / state.xpToNext.coerceAtLeast(1).toFloat(),
                height = if (compact) 10.dp else 12.dp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.inventory_xp_format, state.xp, state.xpToNext),
                style = MaterialTheme.typography.labelSmall,
                color = ParchmentInk,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun StatsPanel(
    state: InventoryState,
    compact: Boolean,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = state.stats
    val labelSize = if (compact) 10.5.sp else 12.sp
    val valueSize = if (compact) 10.5.sp else 12.sp
    val iconSize = if (compact) 12.dp else 14.dp

    val detailsLabel = stringResource(R.string.inventory_stats_details)
    OrnateMedievalPanel(
        modifier = modifier
            .clickable(role = Role.Button, onClickLabel = detailsLabel, onClick = onOpenDetails)
            .testTag("inventory_stats_panel"),
        topAlpha = 0.78f,
        bottomAlpha = 0.88f,
        fillHeight = true,
        contentPadding = PaddingValues(horizontal = if (compact) 9.dp else 13.dp, vertical = if (compact) 9.dp else 12.dp)
    ) {
        Text(
            text = stringResource(R.string.inventory_stats_title),
            fontFamily = DisplayFontFamily,
            fontSize = if (compact) 14.sp else 18.sp,
            fontWeight = FontWeight.Bold,
            color = ParchmentInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
        StatsHairline()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
        ) {
            Spacer(Modifier.height(1.dp))
            // Group 1: Vitals
            StatLine(Icons.Filled.Favorite, CrimsonBright, "Здоровье", "${state.currentHp}/${s.maxHp}", labelSize, valueSize, iconSize)
            StatLine(Icons.Filled.Bolt, BrassBright, if (compact) "Выносл." else "Выносливость", "${state.currentStamina}/${s.maxStamina.roundToInt()}", labelSize, valueSize, iconSize)

            StatsHairline(Modifier.padding(vertical = 2.dp))

            // Group 2: Primary Martial Attributes (strictly non-magic)
            StatLine(Icons.Filled.FitnessCenter, ParchmentInk, "Сила", "${s.str}", labelSize, valueSize, iconSize)
            StatLine(Icons.Filled.DirectionsRun, StaminaOlive, "Ловкость", "${s.agi}", labelSize, valueSize, iconSize)
            StatLine(Icons.Filled.Shield, IronOreBlue, "Стойкость", "${s.vit}", labelSize, valueSize, iconSize)
            StatLine(Icons.Filled.HourglassBottom, TorchEmber, "Выдержка", "${s.end}", labelSize, valueSize, iconSize)

            StatsHairline(Modifier.padding(vertical = 2.dp))

            // Group 3: Combat
            StatLine(Icons.Filled.SportsMartialArts, CrimsonBright, "Урон", "${s.damageMin}–${s.damageMax}", labelSize, valueSize, iconSize)
            StatLine(Icons.Filled.Security, IronOreBlue, "Броня", "${s.armor}", labelSize, valueSize, iconSize)
            StatLine(Icons.Filled.Speed, AshLinen, "Скорость", "${fmtFloat(s.moveSpeed, 1)}", labelSize, valueSize, iconSize)
            StatLine(Icons.Filled.GpsFixed, BrassBright, "Крит", "${s.critChancePct.roundToInt()}%", labelSize, valueSize, iconSize)
        }
    }
}

@Composable
private fun StatLine(
    icon: ImageVector,
    tint: Color,
    label: String,
    value: String,
    labelSize: androidx.compose.ui.unit.TextUnit,
    valueSize: androidx.compose.ui.unit.TextUnit,
    iconSize: androidx.compose.ui.unit.Dp
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
        Text(
            text = label,
            fontSize = labelSize,
            lineHeight = labelSize * 1.2f,
            color = AshLinen,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = valueSize,
            lineHeight = valueSize * 1.2f,
            fontWeight = FontWeight.SemiBold,
            color = ParchmentInk,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun StatsHairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.8.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, BrassDim.copy(alpha = 0.65f), Color.Transparent)
                )
            )
    )
}

@Composable
private fun EquipmentPanel(
    state: InventoryState,
    useTwoColumns: Boolean,
    onSelectItem: (GearItem) -> Unit,
    modifier: Modifier = Modifier
) {
    OrnateMedievalPanel(
        modifier = modifier.testTag("inventory_equipment_panel"),
        topAlpha = 0.78f,
        bottomAlpha = 0.88f,
        fillHeight = true,
        contentPadding = PaddingValues(if (useTwoColumns) 12.dp else 8.dp)
    ) {
        if (useTwoColumns) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EquipSlotCell(state.helm, EquipSlot.HELM, onSelectItem, Modifier.weight(1f).aspectRatio(1f))
                    EquipSlotCell(state.armor, EquipSlot.ARMOR, onSelectItem, Modifier.weight(1f).aspectRatio(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EquipSlotCell(state.weapon, EquipSlot.WEAPON, onSelectItem, Modifier.weight(1f).aspectRatio(1f))
                    EquipSlotCell(state.offhand, EquipSlot.OFFHAND, onSelectItem, Modifier.weight(1f).aspectRatio(1f))
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                EquipSlotCell(state.helm, EquipSlot.HELM, onSelectItem, Modifier.weight(1f, fill = false).aspectRatio(1f))
                EquipSlotCell(state.armor, EquipSlot.ARMOR, onSelectItem, Modifier.weight(1f, fill = false).aspectRatio(1f))
                EquipSlotCell(state.weapon, EquipSlot.WEAPON, onSelectItem, Modifier.weight(1f, fill = false).aspectRatio(1f))
                EquipSlotCell(state.offhand, EquipSlot.OFFHAND, onSelectItem, Modifier.weight(1f, fill = false).aspectRatio(1f))
            }
        }
    }
}

@Composable
private fun EquipSlotCell(
    item: GearItem?,
    slot: EquipSlot,
    onSelectItem: (GearItem) -> Unit,
    modifier: Modifier = Modifier
) {
    InventoryItemSlot(
        item = item,
        emptySlot = slot,
        onClick = item?.let { { onSelectItem(it) } },
        tag = "inventory_slot_${slot.name.lowercase()}",
        modifier = modifier
    )
}

@Composable
private fun BagPanel(
    state: InventoryState,
    singleRow: Boolean,
    damagedEquippedCount: Int,
    totalPerkStacks: Int,
    onSelectItem: (GearItem) -> Unit,
    onRepairAll: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val slotCount = maxOf(state.bagCapacity, state.bag.size).coerceAtLeast(8)
    val columns = if (singleRow && slotCount <= 8) 8 else 4
    val rows = (slotCount + columns - 1) / columns
    val showUtilityRow = damagedEquippedCount > 0 || totalPerkStacks > 0 || state.hasTorch

    OrnateMedievalPanel(
        modifier = modifier.testTag("inventory_bag_panel"),
        topAlpha = 0.86f,
        bottomAlpha = 0.94f,
        fillHeight = true,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            OrnateTitleBanner(
                title = stringResource(R.string.inventory_panel_title),
                textStyle = MaterialTheme.typography.titleLarge,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 42.dp)
            )
            Text(
                text = stringResource(R.string.hud_bag_counter, state.bag.size, state.bagCapacity),
                style = MaterialTheme.typography.labelSmall,
                color = if (state.bag.size >= state.bagCapacity) TorchEmber else AshLinen,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }

        Spacer(Modifier.height(8.dp))

        val gridScrollMod = if (rows > 2) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(gridScrollMod),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            for (r in 0 until rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (rows <= 2) Modifier.weight(1f, fill = false) else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (c in 0 until columns) {
                        val idx = r * columns + c
                        if (idx < slotCount) {
                            val item = state.bag.getOrNull(idx)
                            InventoryItemSlot(
                                item = item,
                                onClick = item?.let { { onSelectItem(it) } },
                                tag = "inventory_bag_slot_$idx",
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(if (singleRow) 1f else 1.02f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (showUtilityRow) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (damagedEquippedCount > 0) {
                    UtilityChip(
                        icon = Icons.Filled.Build,
                        label = stringResource(R.string.inventory_repair_all),
                        tint = TorchEmber,
                        tag = "inventory_repair_all",
                        onClick = onRepairAll
                    )
                }
                if (totalPerkStacks > 0) {
                    UtilityChip(
                        icon = Icons.Filled.MilitaryTech,
                        label = stringResource(R.string.inventory_perks_button, totalPerkStacks),
                        tint = BrassBright,
                        tag = "inventory_perks_chip",
                        onClick = onOpenDetails
                    )
                }
                if (state.hasTorch) {
                    Surface(
                        color = CharcoalIron.copy(alpha = 0.86f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(
                            1.dp,
                            if (state.torchActive) TorchEmber.copy(alpha = 0.85f) else BrassDim.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("inventory_torch_status")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocalFireDepartment,
                                contentDescription = stringResource(R.string.hud_torch_cd),
                                tint = if (state.torchActive) TorchEmber else AshLinen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (state.torchActive) R.string.inventory_torch_active else R.string.inventory_torch_sheathed
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.torchActive) TorchEmber else ParchmentInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UtilityChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = CharcoalIron.copy(alpha = 0.86f),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.62f)),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = ParchmentInk,
                maxLines = 1
            )
        }
    }
}
