package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.model.ArmorClass
import com.example.model.ArmorSetId
import com.example.model.EquipSlot
import com.example.model.GearItem
import com.example.model.ItemRarity
import com.example.model.WeaponKind
import com.example.ui.theme.ObsidianVoid

/**
 * Distinct dark-medieval procedural icon for every [GearItem] variant
 * (all 5 weapons, all 6 armor-set shields, chestpieces, and helms) styled to match
 * the exact in-world 3D models, materials, and rarity trims.
 */
@Composable
fun GearItemIcon(
    item: GearItem,
    modifier: Modifier = Modifier,
    framed: Boolean = true
) {
    val rarityColor = rarityTrimColor(item.rarity)
    val contentDesc = item.displayName
    val inner: @Composable () -> Unit = {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (framed) 3.dp else 0.dp)
                .alpha(if (item.isBroken) 0.58f else 1f)
                .semantics { contentDescription = contentDesc }
        ) {
            val wear = if (item.maxDurability > 0 && item.durabilityRatio < 0.45f) {
                0.76f + (item.durabilityRatio / 0.45f) * 0.24f
            } else 1f
            when (item.slot) {
                EquipSlot.WEAPON -> drawWeaponIcon(item.weaponKind ?: WeaponKind.SWORD, rarityColor, wear)
                EquipSlot.OFFHAND -> drawShieldIcon(resolveSet(item), rarityColor, wear)
                EquipSlot.ARMOR -> drawArmorIcon(resolveSet(item), item.armorClass ?: ArmorClass.MEDIUM, rarityColor, wear)
                EquipSlot.HELM -> drawHelmIcon(resolveSet(item), item.armorClass ?: ArmorClass.MEDIUM, rarityColor, wear)
            }
            if (item.isBroken) {
                drawBrokenCrack()
            }
        }
    }
    if (framed) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(5.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            rarityColor.copy(alpha = 0.22f),
                            ObsidianVoid.copy(alpha = 0.92f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = (if (item.isBroken) Color(0xFFB8322A) else rarityColor).copy(alpha = 0.72f),
                    shape = RoundedCornerShape(5.dp)
                )
        ) {
            inner()
        }
    } else {
        Box(modifier = modifier) { inner() }
    }
}

/** Muted dark-medieval silhouette shown inside an empty equipment slot. */
@Composable
fun EmptySlotIcon(
    slot: EquipSlot,
    modifier: Modifier = Modifier,
    tint: Color = Color(0xFF6B6257)
) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        when (slot) {
            EquipSlot.WEAPON -> {
                drawLine(tint, Offset(w * 0.24f, h * 0.76f), Offset(w * 0.78f, h * 0.22f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.28f, h * 0.56f), Offset(w * 0.44f, h * 0.72f), stroke.width, StrokeCap.Round)
                drawCircle(tint, w * 0.06f, Offset(w * 0.21f, h * 0.79f))
            }
            EquipSlot.OFFHAND -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.82f, h * 0.26f)
                    lineTo(w * 0.76f, h * 0.62f)
                    lineTo(w * 0.5f, h * 0.86f)
                    lineTo(w * 0.24f, h * 0.62f)
                    lineTo(w * 0.18f, h * 0.26f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            EquipSlot.ARMOR -> {
                val p = Path().apply {
                    moveTo(w * 0.28f, h * 0.20f)
                    lineTo(w * 0.72f, h * 0.20f)
                    lineTo(w * 0.82f, h * 0.40f)
                    lineTo(w * 0.70f, h * 0.46f)
                    lineTo(w * 0.68f, h * 0.82f)
                    lineTo(w * 0.32f, h * 0.82f)
                    lineTo(w * 0.30f, h * 0.46f)
                    lineTo(w * 0.18f, h * 0.40f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            EquipSlot.HELM -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.58f)
                    quadraticTo(w * 0.24f, h * 0.18f, w * 0.5f, h * 0.18f)
                    quadraticTo(w * 0.76f, h * 0.18f, w * 0.76f, h * 0.58f)
                    lineTo(w * 0.66f, h * 0.80f)
                    lineTo(w * 0.34f, h * 0.80f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
        }
    }
}

/** Stacked stamped medieval gold coin icon for HUD currency pills. */
@Composable
fun GoldCoinIcon(
    modifier: Modifier = Modifier,
    contentDesc: String? = null
) {
    Canvas(
        modifier = modifier.then(
            if (contentDesc != null) Modifier.semantics { contentDescription = contentDesc } else Modifier
        )
    ) {
        val w = size.width
        val h = size.height
        // Rear coin
        drawOval(Color(0xFFB5821C), Offset(w * 0.30f, h * 0.18f), Size(w * 0.56f, h * 0.56f))
        drawOval(Color(0xFFE5B542), Offset(w * 0.32f, h * 0.20f), Size(w * 0.48f, h * 0.48f))
        // Front stamped coin
        drawCircle(Color(0xFF9E6E14), w * 0.34f, Offset(w * 0.44f, h * 0.58f))
        drawCircle(
            Brush.linearGradient(listOf(Color(0xFFFAD86B), Color(0xFFD19A24))),
            w * 0.29f,
            Offset(w * 0.44f, h * 0.58f)
        )
        drawCircle(Color(0xFF8C5E10), w * 0.20f, Offset(w * 0.44f, h * 0.58f), style = Stroke(w * 0.04f))
        drawLine(Color(0xFFFFF0A8), Offset(w * 0.44f, h * 0.46f), Offset(w * 0.44f, h * 0.70f), w * 0.055f, StrokeCap.Round)
    }
}

/** Faceted raw iron ore chunk icon for HUD currency pills. */
@Composable
fun IronOreIcon(
    modifier: Modifier = Modifier,
    contentDesc: String? = null
) {
    Canvas(
        modifier = modifier.then(
            if (contentDesc != null) Modifier.semantics { contentDescription = contentDesc } else Modifier
        )
    ) {
        val w = size.width
        val h = size.height
        val base = Path().apply {
            moveTo(w * 0.18f, h * 0.68f)
            lineTo(w * 0.26f, h * 0.30f)
            lineTo(w * 0.56f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.38f)
            lineTo(w * 0.78f, h * 0.76f)
            lineTo(w * 0.42f, h * 0.86f)
            close()
        }
        drawPath(base, Color(0xFF475264))
        val topFacet = Path().apply {
            moveTo(w * 0.26f, h * 0.30f)
            lineTo(w * 0.56f, h * 0.16f)
            lineTo(w * 0.68f, h * 0.40f)
            lineTo(w * 0.44f, h * 0.48f)
            close()
        }
        drawPath(topFacet, Color(0xFF9EB0C8))
        val rightFacet = Path().apply {
            moveTo(w * 0.68f, h * 0.40f)
            lineTo(w * 0.84f, h * 0.38f)
            lineTo(w * 0.78f, h * 0.76f)
            lineTo(w * 0.54f, h * 0.68f)
            close()
        }
        drawPath(rightFacet, Color(0xFF6B7C96))
        drawLine(Color(0xFFD6E3F4), Offset(w * 0.34f, h * 0.34f), Offset(w * 0.54f, h * 0.26f), w * 0.045f, StrokeCap.Round)
    }
}

private fun resolveSet(item: GearItem): ArmorSetId = item.armorSet ?: when (item.armorClass ?: ArmorClass.MEDIUM) {
    ArmorClass.LIGHT -> ArmorSetId.SCOUT_LEATHER
    ArmorClass.MEDIUM -> ArmorSetId.GARRISON_MAIL
    ArmorClass.HEAVY -> ArmorSetId.IRON_VOW_PLATE
}

private fun rarityTrimColor(rarity: ItemRarity): Color = when (rarity) {
    ItemRarity.WORN -> Color(0xFFA89E90)
    ItemRarity.FORGED -> Color(0xFFC8D2DE)
    ItemRarity.MASTERWORK -> Color(0xFFE5AE42)
    ItemRarity.RELIC -> Color(0xFFE0523E)
}

private fun Color.scaleRgb(f: Float): Color = Color(
    red = (red * f).coerceIn(0f, 1f),
    green = (green * f).coerceIn(0f, 1f),
    blue = (blue * f).coerceIn(0f, 1f),
    alpha = alpha
)

private fun DrawScope.drawWeaponIcon(kind: WeaponKind, trim: Color, wear: Float) {
    val w = size.width
    val h = size.height
    val steelLight = Color(0xFFE2E7EE).scaleRgb(wear)
    val steelMid = Color(0xFF9EA8B5).scaleRgb(wear)
    val steelDark = Color(0xFF5D6673).scaleRgb(wear)
    val wood = Color(0xFF704B2D)
    val leather = Color(0xFF4A3120)
    val outline = Color(0xFF141110)

    rotate(-45f, pivot = Offset(w * 0.5f, h * 0.5f)) {
        when (kind) {
            WeaponKind.SWORD -> {
                // Pommel & grip
                drawCircle(trim, w * 0.075f, Offset(w * 0.5f, h * 0.87f))
                drawRoundRect(leather, Offset(w * 0.455f, h * 0.67f), Size(w * 0.09f, h * 0.17f), CornerRadius(2f))
                // Crossguard
                drawRoundRect(trim, Offset(w * 0.28f, h * 0.62f), Size(w * 0.44f, h * 0.075f), CornerRadius(3f))
                // Tapered double-edged blade
                val blade = Path().apply {
                    moveTo(w * 0.43f, h * 0.62f)
                    lineTo(w * 0.45f, h * 0.18f)
                    lineTo(w * 0.50f, h * 0.07f)
                    lineTo(w * 0.55f, h * 0.18f)
                    lineTo(w * 0.57f, h * 0.62f)
                    close()
                }
                drawPath(blade, Brush.horizontalGradient(listOf(steelDark, steelLight, steelMid), w * 0.42f, w * 0.58f))
                drawLine(steelLight, Offset(w * 0.50f, h * 0.14f), Offset(w * 0.50f, h * 0.58f), w * 0.025f)
                drawPath(blade, outline, style = Stroke(w * 0.022f))
            }
            WeaponKind.AXE -> {
                // Ash haft + collar + bearded blade
                drawRoundRect(wood, Offset(w * 0.455f, h * 0.16f), Size(w * 0.09f, h * 0.76f), CornerRadius(2f))
                drawRoundRect(leather, Offset(w * 0.445f, h * 0.62f), Size(w * 0.11f, h * 0.20f), CornerRadius(2f))
                drawRoundRect(trim, Offset(w * 0.43f, h * 0.21f), Size(w * 0.14f, h * 0.16f), CornerRadius(2f))
                val head = Path().apply {
                    moveTo(w * 0.54f, h * 0.22f)
                    quadraticTo(w * 0.80f, h * 0.10f, w * 0.84f, h * 0.30f)
                    quadraticTo(w * 0.82f, h * 0.50f, w * 0.56f, h * 0.46f)
                    lineTo(w * 0.54f, h * 0.35f)
                    close()
                }
                drawPath(head, Brush.horizontalGradient(listOf(steelDark, steelLight), w * 0.52f, w * 0.86f))
                drawPath(head, outline, style = Stroke(w * 0.024f))
                // Small back poll
                drawRoundRect(steelMid, Offset(w * 0.34f, h * 0.25f), Size(w * 0.11f, h * 0.08f), CornerRadius(2f))
            }
            WeaponKind.MACE -> {
                // Haft + grip + banded flanged head
                drawRoundRect(wood, Offset(w * 0.46f, h * 0.30f), Size(w * 0.08f, h * 0.60f), CornerRadius(2f))
                drawRoundRect(leather, Offset(w * 0.45f, h * 0.64f), Size(w * 0.10f, h * 0.20f), CornerRadius(2f))
                drawCircle(trim, w * 0.068f, Offset(w * 0.50f, h * 0.88f))
                drawRoundRect(trim, Offset(w * 0.43f, h * 0.36f), Size(w * 0.14f, h * 0.065f), CornerRadius(2f))
                // Flanged steel core
                drawOval(Brush.horizontalGradient(listOf(steelDark, steelLight, steelDark), w * 0.30f, w * 0.70f), Offset(w * 0.33f, h * 0.12f), Size(w * 0.34f, h * 0.26f))
                // Side flanges
                val leftFlange = Path().apply {
                    moveTo(w * 0.38f, h * 0.14f); lineTo(w * 0.24f, h * 0.25f); lineTo(w * 0.38f, h * 0.36f); close()
                }
                val rightFlange = Path().apply {
                    moveTo(w * 0.62f, h * 0.14f); lineTo(w * 0.76f, h * 0.25f); lineTo(w * 0.62f, h * 0.36f); close()
                }
                drawPath(leftFlange, steelMid)
                drawPath(rightFlange, steelLight)
                // Top spike
                val spike = Path().apply {
                    moveTo(w * 0.45f, h * 0.14f); lineTo(w * 0.50f, h * 0.05f); lineTo(w * 0.55f, h * 0.14f); close()
                }
                drawPath(spike, steelLight)
            }
            WeaponKind.SABER -> {
                // Curved single-edged blade + swept knuckle bow
                drawRoundRect(leather, Offset(w * 0.45f, h * 0.68f), Size(w * 0.085f, h * 0.17f), CornerRadius(2f))
                drawCircle(trim, w * 0.06f, Offset(w * 0.49f, h * 0.87f))
                val bow = Path().apply {
                    moveTo(w * 0.36f, h * 0.67f)
                    lineTo(w * 0.62f, h * 0.66f)
                    quadraticTo(w * 0.68f, h * 0.77f, w * 0.53f, h * 0.86f)
                }
                drawPath(bow, trim, style = Stroke(w * 0.055f, cap = StrokeCap.Round))
                val blade = Path().apply {
                    moveTo(w * 0.45f, h * 0.66f)
                    quadraticTo(w * 0.40f, h * 0.36f, w * 0.54f, h * 0.08f)
                    lineTo(w * 0.60f, h * 0.14f)
                    quadraticTo(w * 0.52f, h * 0.40f, w * 0.54f, h * 0.66f)
                    close()
                }
                drawPath(blade, Brush.horizontalGradient(listOf(steelDark, steelLight), w * 0.40f, w * 0.62f))
                drawPath(blade, outline, style = Stroke(w * 0.022f))
            }
            WeaponKind.HALBERD -> {
                // Long pole + spear tip + axe blade + rear fluke
                drawRoundRect(wood, Offset(w * 0.465f, h * 0.18f), Size(w * 0.07f, h * 0.78f), CornerRadius(2f))
                drawRoundRect(trim, Offset(w * 0.44f, h * 0.24f), Size(w * 0.12f, h * 0.18f), CornerRadius(2f))
                val tip = Path().apply {
                    moveTo(w * 0.46f, h * 0.24f); lineTo(w * 0.50f, h * 0.04f); lineTo(w * 0.54f, h * 0.24f); close()
                }
                drawPath(tip, steelLight)
                val axe = Path().apply {
                    moveTo(w * 0.53f, h * 0.24f)
                    quadraticTo(w * 0.78f, h * 0.22f, w * 0.76f, h * 0.44f)
                    lineTo(w * 0.53f, h * 0.42f)
                    close()
                }
                drawPath(axe, Brush.horizontalGradient(listOf(steelDark, steelLight), w * 0.52f, w * 0.78f))
                val fluke = Path().apply {
                    moveTo(w * 0.47f, h * 0.28f)
                    lineTo(w * 0.24f, h * 0.34f)
                    lineTo(w * 0.47f, h * 0.38f)
                    close()
                }
                drawPath(fluke, steelMid)
                drawPath(axe, outline, style = Stroke(w * 0.02f))
            }
        }
    }
}

private fun DrawScope.drawShieldIcon(set: ArmorSetId, trim: Color, wear: Float) {
    val w = size.width
    val h = size.height
    val rimW = w * 0.075f
    val outline = Color(0xFF141110)

    when (set) {
        ArmorSetId.SCOUT_LEATHER -> {
            // Compact steel buckler with raised boss
            drawCircle(Color(0xFF8C9096).scaleRgb(wear), w * 0.34f)
            drawCircle(trim, w * 0.34f, style = Stroke(rimW))
            drawCircle(Color(0xFFCED4DC).scaleRgb(wear), w * 0.14f)
            drawCircle(outline, w * 0.14f, style = Stroke(w * 0.03f))
        }
        ArmorSetId.REAVER_GAMBESON -> {
            // Round studded wooden targe
            drawCircle(Color(0xFF7D5435).scaleRgb(wear), w * 0.38f)
            drawLine(Color(0xFF563822), Offset(w * 0.5f, h * 0.13f), Offset(w * 0.5f, h * 0.87f), w * 0.035f)
            drawLine(Color(0xFF563822), Offset(w * 0.32f, h * 0.20f), Offset(w * 0.32f, h * 0.80f), w * 0.025f)
            drawLine(Color(0xFF563822), Offset(w * 0.68f, h * 0.20f), Offset(w * 0.68f, h * 0.80f), w * 0.025f)
            drawCircle(trim, w * 0.38f, style = Stroke(rimW))
            drawCircle(trim, w * 0.11f)
        }
        ArmorSetId.GARRISON_MAIL -> {
            // Tall crimson-painted wooden kite shield
            val p = Path().apply {
                moveTo(w * 0.5f, h * 0.10f)
                quadraticTo(w * 0.84f, h * 0.12f, w * 0.78f, h * 0.44f)
                lineTo(w * 0.5f, h * 0.90f)
                lineTo(w * 0.22f, h * 0.44f)
                quadraticTo(w * 0.16f, h * 0.12f, w * 0.5f, h * 0.10f)
                close()
            }
            drawPath(p, Color(0xFF8C322A).scaleRgb(wear))
            drawLine(trim.copy(alpha = 0.75f), Offset(w * 0.5f, h * 0.12f), Offset(w * 0.5f, h * 0.88f), w * 0.05f)
            drawPath(p, trim, style = Stroke(rimW, join = StrokeJoin.Round))
        }
        ArmorSetId.MERCENARY_SCALE -> {
            // Broad ochre-wood round shield with brass trim
            drawCircle(Color(0xFF916E40).scaleRgb(wear), w * 0.40f)
            val brass = Color(0xFFD6B056)
            drawCircle(brass, w * 0.40f, style = Stroke(rimW))
            drawLine(brass.copy(alpha = 0.7f), Offset(w * 0.14f, h * 0.5f), Offset(w * 0.86f, h * 0.5f), w * 0.045f)
            drawCircle(trim, w * 0.12f)
        }
        ArmorSetId.IRON_VOW_PLATE -> {
            // Heavy rectangular-bottomed steel pavise with central ridge
            val p = Path().apply {
                moveTo(w * 0.24f, h * 0.12f)
                lineTo(w * 0.76f, h * 0.12f)
                lineTo(w * 0.74f, h * 0.84f)
                lineTo(w * 0.50f, h * 0.90f)
                lineTo(w * 0.26f, h * 0.84f)
                close()
            }
            drawPath(p, Brush.horizontalGradient(listOf(Color(0xFF7B8492), Color(0xFFC4CCD8), Color(0xFF6B7482)), w * 0.24f, w * 0.76f))
            drawLine(Color(0xFF8E2420), Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.84f), w * 0.08f)
            drawPath(p, trim, style = Stroke(rimW, join = StrokeJoin.Miter))
        }
        ArmorSetId.EXECUTIONER_PLATE -> {
            // Dark smoked-steel notched heater / ecu shield
            val p = Path().apply {
                moveTo(w * 0.20f, h * 0.14f)
                lineTo(w * 0.80f, h * 0.14f)
                lineTo(w * 0.78f, h * 0.54f)
                lineTo(w * 0.50f, h * 0.88f)
                lineTo(w * 0.22f, h * 0.54f)
                lineTo(w * 0.22f, h * 0.34f)
                lineTo(w * 0.32f, h * 0.28f)
                lineTo(w * 0.20f, h * 0.22f)
                close()
            }
            drawPath(p, Color(0xFF3E3B42).scaleRgb(wear))
            drawLine(Color(0xFF6B2424), Offset(w * 0.36f, h * 0.42f), Offset(w * 0.64f, h * 0.42f), w * 0.06f)
            drawPath(p, trim, style = Stroke(rimW, join = StrokeJoin.Round))
        }
    }
}

private fun DrawScope.drawArmorIcon(set: ArmorSetId, armorClass: ArmorClass, trim: Color, wear: Float) {
    val w = size.width
    val h = size.height
    val outline = Color(0xFF141110)

    if (set == ArmorSetId.GARRISON_MAIL) {
        val steelLight = Color(0xFFA8A49E).scaleRgb(wear)
        val steelDark = Color(0xFF564B42).scaleRgb(wear)
        val rust = Color(0xFF7D5030).scaleRgb(wear)
        val brigTop = Color(0xFF5C4739).scaleRgb(wear)
        val brigBot = Color(0xFF33261E).scaleRgb(wear)
        val mail = Color(0xFF5A5248).scaleRgb(wear)
        val gambeson = Color(0xFFC2B296).scaleRgb(wear)
        val belt = Color(0xFF543522).scaleRgb(wear)
        val brass = Color(0xFFD4AC62)

        // Rusted chainmail skirt hem
        val skirt = Path().apply {
            moveTo(w * 0.27f, h * 0.68f)
            lineTo(w * 0.73f, h * 0.68f)
            lineTo(w * 0.77f, h * 0.88f)
            lineTo(w * 0.23f, h * 0.88f)
            close()
        }
        drawPath(skirt, Brush.verticalGradient(listOf(mail.scaleRgb(1.1f), mail.scaleRgb(0.68f)), h * 0.68f, h * 0.88f))
        for (row in 0..3) {
            val ry = h * (0.72f + row * 0.042f)
            drawLine(Color(0xFF2B2621), Offset(w * 0.26f, ry), Offset(w * 0.74f, ry), w * 0.014f)
        }
        // Asymmetric peeking beige gambeson tab on viewer's right hip
        drawRect(gambeson, Offset(w * 0.52f, h * 0.68f), Size(w * 0.18f, h * 0.08f))

        // High padded oatmeal-beige quilted gambeson collar
        drawRoundRect(gambeson, Offset(w * 0.39f, h * 0.10f), Size(w * 0.22f, h * 0.14f), CornerRadius(w * 0.04f))
        drawLine(Color(0xFF8C7D66), Offset(w * 0.40f, h * 0.17f), Offset(w * 0.60f, h * 0.17f), w * 0.018f)

        // Fitted dark leather brigandine torso & tattered fauld
        val torso = Path().apply {
            moveTo(w * 0.30f, h * 0.18f)
            lineTo(w * 0.40f, h * 0.22f)
            lineTo(w * 0.60f, h * 0.22f)
            lineTo(w * 0.70f, h * 0.18f)
            lineTo(w * 0.78f, h * 0.32f)
            lineTo(w * 0.70f, h * 0.50f)
            lineTo(w * 0.72f, h * 0.69f)
            lineTo(w * 0.58f, h * 0.72f)
            lineTo(w * 0.50f, h * 0.67f)
            lineTo(w * 0.42f, h * 0.72f)
            lineTo(w * 0.28f, h * 0.69f)
            lineTo(w * 0.30f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.32f)
            close()
        }
        drawPath(torso, Brush.verticalGradient(listOf(brigTop, brigBot), h * 0.18f, h * 0.72f))

        // Vertical plate seams & dense rows of small brass rivets
        for (fx in floatArrayOf(0.39f, 0.50f, 0.61f)) {
            drawLine(Color(0xFF201813), Offset(w * fx, h * 0.23f), Offset(w * fx, h * 0.68f), w * 0.016f)
        }
        for (ry in floatArrayOf(0.28f, 0.37f, 0.46f, 0.54f, 0.65f)) {
            for (rx in floatArrayOf(0.34f, 0.43f, 0.57f, 0.66f)) {
                drawCircle(brass, w * 0.016f, Offset(w * rx, h * ry))
            }
        }
        // Small jagged front battle tear peeking pale gambeson
        drawOval(gambeson, Offset(w * 0.52f, h * 0.50f), Size(w * 0.055f, h * 0.06f))

        // Worn brown leather waist belt, brass buckle & dangling front strap
        drawRect(belt, Offset(w * 0.29f, h * 0.57f), Size(w * 0.42f, h * 0.065f))
        drawRect(belt.scaleRgb(1.1f), Offset(w * 0.46f, h * 0.61f), Size(w * 0.055f, h * 0.13f))
        drawRoundRect(brass, Offset(w * 0.47f, h * 0.56f), Size(w * 0.085f, h * 0.08f), CornerRadius(1.5f))

        // Compact multi-lame rusted steel pauldrons
        for (cx in floatArrayOf(0.21f, 0.79f)) {
            val pGrad = Brush.radialGradient(listOf(steelLight, rust, steelDark), Offset(w * cx, h * 0.26f), w * 0.16f)
            drawOval(pGrad, Offset(w * (cx - 0.13f), h * 0.19f), Size(w * 0.26f, h * 0.22f))
            drawLine(outline, Offset(w * (cx - 0.11f), h * 0.31f), Offset(w * (cx + 0.11f), h * 0.31f), w * 0.018f)
            drawOval(trim.copy(alpha = 0.75f), Offset(w * (cx - 0.13f), h * 0.19f), Size(w * 0.26f, h * 0.22f), style = Stroke(w * 0.025f))
        }
        drawPath(torso, outline, style = Stroke(w * 0.024f, join = StrokeJoin.Round))
        return
    }
    val bodyColor = when (set) {
        ArmorSetId.SCOUT_LEATHER -> Color(0xFF3E593B)
        ArmorSetId.REAVER_GAMBESON -> Color(0xFF744830)
        ArmorSetId.GARRISON_MAIL -> Color(0xFF8C94A0)
        ArmorSetId.MERCENARY_SCALE -> Color(0xFFB59F72)
        ArmorSetId.IRON_VOW_PLATE -> Color(0xFFB4BCC8)
        ArmorSetId.EXECUTIONER_PLATE -> Color(0xFF4B474E)
    }.scaleRgb(wear)
    val accent = when (set) {
        ArmorSetId.SCOUT_LEATHER -> Color(0xFF5A3F2A)
        ArmorSetId.REAVER_GAMBESON -> Color(0xFF4E2E1E)
        ArmorSetId.GARRISON_MAIL -> Color(0xFF8E2B24)
        ArmorSetId.MERCENARY_SCALE -> Color(0xFF6E5430)
        ArmorSetId.IRON_VOW_PLATE -> Color(0xFF942420)
        ArmorSetId.EXECUTIONER_PLATE -> Color(0xFF5C2222)
    }

    // Torso silhouette
    val torso = Path().apply {
        moveTo(w * 0.32f, h * 0.16f)
        lineTo(w * 0.42f, h * 0.22f)
        lineTo(w * 0.58f, h * 0.22f)
        lineTo(w * 0.68f, h * 0.16f)
        lineTo(w * 0.84f, h * 0.30f)
        lineTo(w * 0.74f, h * 0.44f)
        lineTo(w * 0.70f, h * 0.62f)
        lineTo(w * 0.78f, h * 0.84f)
        lineTo(w * 0.22f, h * 0.84f)
        lineTo(w * 0.30f, h * 0.62f)
        lineTo(w * 0.26f, h * 0.44f)
        lineTo(w * 0.16f, h * 0.30f)
        close()
    }
    drawPath(torso, Brush.verticalGradient(listOf(bodyColor.scaleRgb(1.18f), bodyColor.scaleRgb(0.76f))))

    // Pauldrons for medium/heavy armor
    if (armorClass == ArmorClass.MEDIUM || armorClass == ArmorClass.HEAVY) {
        val pr = if (armorClass == ArmorClass.HEAVY) w * 0.16f else w * 0.13f
        drawCircle(bodyColor.scaleRgb(1.12f), pr, Offset(w * 0.22f, h * 0.30f))
        drawCircle(bodyColor.scaleRgb(1.12f), pr, Offset(w * 0.78f, h * 0.30f))
        drawCircle(trim, pr, Offset(w * 0.22f, h * 0.30f), style = Stroke(w * 0.035f))
        drawCircle(trim, pr, Offset(w * 0.78f, h * 0.30f), style = Stroke(w * 0.035f))
    }

    // Center strap / surcoat tabard
    drawRect(accent, Offset(w * 0.43f, h * 0.24f), Size(w * 0.14f, h * 0.56f))
    // Belt & buckle
    drawRect(Color(0xFF422C1C), Offset(w * 0.28f, h * 0.58f), Size(w * 0.44f, h * 0.09f))
    drawRoundRect(trim, Offset(w * 0.44f, h * 0.57f), Size(w * 0.12f, h * 0.11f), CornerRadius(2f))
    // Gorget / collar trim
    drawPath(torso, Color(0xFF141110), style = Stroke(w * 0.03f, join = StrokeJoin.Round))
    if (armorClass == ArmorClass.HEAVY) {
        drawLine(trim, Offset(w * 0.36f, h * 0.21f), Offset(w * 0.64f, h * 0.21f), w * 0.06f, StrokeCap.Round)
    }
}

private fun DrawScope.drawHelmIcon(set: ArmorSetId, armorClass: ArmorClass, trim: Color, wear: Float) {
    val w = size.width
    val h = size.height
    val outline = Color(0xFF141110)

    when (armorClass) {
        ArmorClass.LIGHT -> {
            val cowl = if (set == ArmorSetId.SCOUT_LEATHER) Color(0xFF44623D) else Color(0xFF744830)
            val hood = Path().apply {
                moveTo(w * 0.20f, h * 0.78f)
                quadraticTo(w * 0.14f, h * 0.24f, w * 0.50f, h * 0.12f)
                quadraticTo(w * 0.86f, h * 0.24f, w * 0.80f, h * 0.78f)
                lineTo(w * 0.64f, h * 0.84f)
                lineTo(w * 0.36f, h * 0.84f)
                close()
            }
            drawPath(hood, cowl.scaleRgb(wear))
            drawOval(Color(0xFF181412), Offset(w * 0.31f, h * 0.34f), Size(w * 0.38f, h * 0.38f))
            drawPath(hood, trim.copy(alpha = 0.7f), style = Stroke(w * 0.04f, join = StrokeJoin.Round))
        }
        ArmorClass.MEDIUM -> {
            if (set == ArmorSetId.GARRISON_MAIL) {
                val steelHi = Color(0xFFB4B0AA).scaleRgb(wear)
                val steelMid = Color(0xFF7B736B).scaleRgb(wear)
                val rustDark = Color(0xFF4F3B2C).scaleRgb(wear)
                // Gothic visored sallet silhouette (domed skull + flared sweeping tail/brim)
                val sallet = Path().apply {
                    moveTo(w * 0.12f, h * 0.68f)
                    quadraticTo(w * 0.22f, h * 0.56f, w * 0.26f, h * 0.40f)
                    quadraticTo(w * 0.28f, h * 0.16f, w * 0.50f, h * 0.14f)
                    quadraticTo(w * 0.70f, h * 0.16f, w * 0.72f, h * 0.38f)
                    lineTo(w * 0.86f, h * 0.62f)
                    quadraticTo(w * 0.62f, h * 0.60f, w * 0.36f, h * 0.66f)
                    close()
                }
                drawPath(sallet, Brush.linearGradient(listOf(steelHi, steelMid, rustDark), Offset(w * 0.30f, h * 0.16f), Offset(w * 0.78f, h * 0.70f)))
                // Dark underside shadow cavity
                drawOval(Color(0xFF14110F), Offset(w * 0.24f, h * 0.62f), Size(w * 0.52f, h * 0.12f))
                // Recessed split horizontal ocular eye-slit + brow lip
                drawRect(Color(0xFF100E0D), Offset(w * 0.42f, h * 0.41f), Size(w * 0.14f, h * 0.048f))
                drawRect(Color(0xFF100E0D), Offset(w * 0.60f, h * 0.41f), Size(w * 0.14f, h * 0.048f))
                drawLine(steelHi, Offset(w * 0.40f, h * 0.39f), Offset(w * 0.74f, h * 0.39f), w * 0.022f)
                // Medial crest highlight
                drawLine(steelHi.copy(alpha = 0.72f), Offset(w * 0.49f, h * 0.16f), Offset(w * 0.58f, h * 0.39f), w * 0.022f)
                // Lower-visor breathing holes
                for (pt in arrayOf(Offset(0.46f, 0.51f), Offset(0.52f, 0.52f), Offset(0.58f, 0.51f), Offset(0.49f, 0.56f), Offset(0.55f, 0.56f))) {
                    drawCircle(Color(0xFF161311), w * 0.015f, Offset(w * pt.x, h * pt.y))
                }
                // Temple pivot rivet & crisp outline
                drawCircle(trim, w * 0.026f, Offset(w * 0.34f, h * 0.44f))
                drawPath(sallet, outline, style = Stroke(w * 0.028f, join = StrokeJoin.Round))
                return
            }
            val metal = if (set == ArmorSetId.MERCENARY_SCALE) Color(0xFFB59F72) else Color(0xFFA2ABB8)
            val dome = Path().apply {
                moveTo(w * 0.22f, h * 0.56f)
                quadraticTo(w * 0.22f, h * 0.18f, w * 0.50f, h * 0.18f)
                quadraticTo(w * 0.78f, h * 0.18f, w * 0.78f, h * 0.56f)
                close()
            }
            drawPath(dome, Brush.verticalGradient(listOf(metal.scaleRgb(1.18f * wear), metal.scaleRgb(0.76f * wear))))
            // Wide kettle brim
            drawOval(metal.scaleRgb(0.92f * wear), Offset(w * 0.10f, h * 0.48f), Size(w * 0.80f, h * 0.20f))
            drawLine(trim, Offset(w * 0.22f, h * 0.50f), Offset(w * 0.78f, h * 0.50f), w * 0.045f)
            if (set == ArmorSetId.MERCENARY_SCALE) {
                // Nasal guard bar
                drawRect(trim, Offset(w * 0.47f, h * 0.54f), Size(w * 0.06f, h * 0.22f))
            }
            drawPath(dome, outline, style = Stroke(w * 0.03f))
        }
        ArmorClass.HEAVY -> {
            if (set == ArmorSetId.EXECUTIONER_PLATE) {
                // Dark flat-top greathelm
                val helm = Path().apply {
                    moveTo(w * 0.24f, h * 0.20f)
                    lineTo(w * 0.76f, h * 0.20f)
                    lineTo(w * 0.74f, h * 0.82f)
                    lineTo(w * 0.50f, h * 0.88f)
                    lineTo(w * 0.26f, h * 0.82f)
                    close()
                }
                drawPath(helm, Color(0xFF47434A).scaleRgb(wear))
                drawRect(trim, Offset(w * 0.24f, h * 0.18f), Size(w * 0.52f, h * 0.06f))
                drawRect(Color(0xFF100E0E), Offset(w * 0.30f, h * 0.44f), Size(w * 0.40f, h * 0.075f))
                drawRect(trim, Offset(w * 0.47f, h * 0.24f), Size(w * 0.06f, h * 0.58f))
                drawPath(helm, outline, style = Stroke(w * 0.03f))
            } else {
                // Steel barbute with brass T-visor
                val helm = Path().apply {
                    moveTo(w * 0.22f, h * 0.56f)
                    quadraticTo(w * 0.22f, h * 0.14f, w * 0.50f, h * 0.14f)
                    quadraticTo(w * 0.78f, h * 0.14f, w * 0.78f, h * 0.56f)
                    lineTo(w * 0.72f, h * 0.84f)
                    lineTo(w * 0.28f, h * 0.84f)
                    close()
                }
                drawPath(helm, Brush.horizontalGradient(listOf(Color(0xFF7B8492), Color(0xFFC8D0DC), Color(0xFF6B7482)), w * 0.22f, w * 0.78f))
                // T-visor opening with trim surround
                drawRect(Color(0xFF121010), Offset(w * 0.30f, h * 0.44f), Size(w * 0.40f, h * 0.08f))
                drawRect(Color(0xFF121010), Offset(w * 0.45f, h * 0.48f), Size(w * 0.10f, h * 0.30f))
                drawLine(trim, Offset(w * 0.28f, h * 0.42f), Offset(w * 0.72f, h * 0.42f), w * 0.045f)
                drawLine(trim, Offset(w * 0.50f, h * 0.15f), Offset(w * 0.50f, h * 0.42f), w * 0.045f)
                drawPath(helm, outline, style = Stroke(w * 0.03f))
            }
        }
    }
}

private fun DrawScope.drawBrokenCrack() {
    val w = size.width
    val h = size.height
    val crack = Path().apply {
        moveTo(w * 0.18f, h * 0.22f)
        lineTo(w * 0.46f, h * 0.48f)
        lineTo(w * 0.38f, h * 0.58f)
        lineTo(w * 0.78f, h * 0.82f)
    }
    drawPath(crack, Color(0xFFD9382E), style = Stroke(w * 0.065f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
