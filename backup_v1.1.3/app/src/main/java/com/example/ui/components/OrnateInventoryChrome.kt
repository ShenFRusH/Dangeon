package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.EquipSlot
import com.example.model.GearItem
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.DeepSoot
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.HammeredStone
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.PositiveGreen
import com.example.ui.theme.RustedOutline
import com.example.ui.theme.TorchEmber
import com.example.ui.theme.composeColor
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Dark-medieval stone panel framed with a double tarnished-brass hairline border and
 * subtle spear-diamond corner flourishes.
 */
@Composable
fun OrnateMedievalPanel(
    modifier: Modifier = Modifier,
    topAlpha: Float = 0.84f,
    bottomAlpha: Float = 0.92f,
    accentColor: Color = AntiqueBrass,
    fillHeight: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(10.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val outerBrass = accentColor.copy(alpha = 0.78f)
    val innerBrass = BrassDim.copy(alpha = 0.58f)
    val highlight = BrassBright.copy(alpha = 0.52f)
    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        HammeredStone.copy(alpha = topAlpha),
                        ObsidianVoid.copy(alpha = bottomAlpha)
                    )
                )
            )
            .drawBehind {
                drawOrnateFrame(outerBrass, innerBrass, highlight)
            }
    ) {
        Column(
            modifier = Modifier
                .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(contentPadding),
            content = content
        )
    }
}

private fun DrawScope.drawOrnateFrame(outer: Color, inner: Color, highlight: Color) {
    val w = size.width
    val h = size.height
    if (w < 8f || h < 8f) return
    val outerStroke = 1.25.dp.toPx()
    val innerStroke = 0.75.dp.toPx()
    val inset = 4.dp.toPx()
    val corner = 9.dp.toPx().coerceAtMost(minOf(w, h) * 0.24f)

    // Outer hairline border
    drawRect(
        color = outer,
        topLeft = Offset(outerStroke * 0.5f, outerStroke * 0.5f),
        size = Size(w - outerStroke, h - outerStroke),
        style = Stroke(width = outerStroke)
    )
    // Inner recessed hairline border
    drawRect(
        color = inner,
        topLeft = Offset(inset, inset),
        size = Size(w - inset * 2f, h - inset * 2f),
        style = Stroke(width = innerStroke)
    )

    // Corner filigree brackets + tiny diamond pips
    val corners = listOf(
        Triple(0f, 0f, 1f to 1f),
        Triple(w, 0f, -1f to 1f),
        Triple(0f, h, 1f to -1f),
        Triple(w, h, -1f to -1f)
    )
    for ((cx, cy, dir) in corners) {
        val sx = dir.first
        val sy = dir.second
        val pad = 1.5.dp.toPx()
        val p0 = Offset(cx + sx * pad, cy + sy * pad)
        drawLine(highlight, p0, Offset(cx + sx * corner, cy + sy * pad), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Square)
        drawLine(highlight, p0, Offset(cx + sx * pad, cy + sy * corner), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Square)
        // Small diagonal diamond accent pointing inward
        val dx = cx + sx * (inset + 2.2.dp.toPx())
        val dy = cy + sy * (inset + 2.2.dp.toPx())
        val r = 2.0.dp.toPx()
        val diamond = Path().apply {
            moveTo(dx, dy - r)
            lineTo(dx + r, dy)
            lineTo(dx, dy + r)
            lineTo(dx - r, dy)
            close()
        }
        drawPath(diamond, color = highlight)
    }
}

/**
 * Centered medieval serif heading flanked on both sides by tapered brass rules with diamond finials.
 */
@Composable
fun OrnateTitleBanner(
    title: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    textColor: Color = ParchmentInk,
    showBaselineFlourish: Boolean = false
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TaperedBrassRule(
                pointsRight = true,
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
            )
            Text(
                text = title,
                style = textStyle.copy(fontFamily = DisplayFontFamily),
                color = textColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            TaperedBrassRule(
                pointsRight = false,
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
            )
        }
        if (showBaselineFlourish) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth(0.62f)
                    .height(5.dp)
            ) {
                val midY = size.height * 0.5f
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, BrassDim, AntiqueBrass, BrassDim, Color.Transparent)
                    ),
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 1.dp.toPx()
                )
            }
        }
    }
}

@Composable
private fun TaperedBrassRule(pointsRight: Boolean, modifier: Modifier = Modifier) {
    val bright = BrassBright.copy(alpha = 0.85f)
    val mid = AntiqueBrass.copy(alpha = 0.62f)
    Canvas(modifier = modifier) {
        val w = size.width
        val cy = size.height * 0.5f
        if (w < 6f) return@Canvas
        val r = 3.2.dp.toPx().coerceAtMost(size.height * 0.42f)
        val innerX = if (pointsRight) w - r else r
        val outerX = if (pointsRight) 0f else w
        val colors = if (pointsRight) {
            listOf(Color.Transparent, mid, bright)
        } else {
            listOf(bright, mid, Color.Transparent)
        }
        drawLine(
            brush = Brush.horizontalGradient(colors),
            start = Offset(if (pointsRight) outerX else innerX, cy),
            end = Offset(if (pointsRight) innerX else outerX, cy),
            strokeWidth = 1.1.dp.toPx()
        )
        val diamond = Path().apply {
            moveTo(innerX, cy - r)
            lineTo(innerX + r, cy)
            lineTo(innerX, cy + r)
            lineTo(innerX - r, cy)
            close()
        }
        drawPath(diamond, color = bright)
    }
}

/**
 * Chamfered golden medieval experience bar matching the inventory header reference.
 */
@Composable
fun OrnateXpBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 12.dp
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val trackColor = ObsidianVoid.copy(alpha = 0.88f)
    val borderColor = AntiqueBrass.copy(alpha = 0.85f)
    val fillBrush = Brush.verticalGradient(
        listOf(BrassBright, AntiqueBrass, BrassDim)
    )
    val sheenColor = ParchmentInk.copy(alpha = 0.28f)
    Canvas(
        modifier = modifier
            .height(height)
            .semantics {
                contentDescription = "${(clamped * 100f).roundToInt()}%"
            }
    ) {
        val w = size.width
        val h = size.height
        val bevel = (h * 0.42f).coerceAtMost(w * 0.15f)
        val outline = Path().apply {
            moveTo(bevel, 0f)
            lineTo(w - bevel, 0f)
            lineTo(w, h * 0.5f)
            lineTo(w - bevel, h)
            lineTo(bevel, h)
            lineTo(0f, h * 0.5f)
            close()
        }
        drawPath(outline, color = trackColor)
        val innerPad = 1.5.dp.toPx()
        val usableW = (w - innerPad * 2f).coerceAtLeast(0f)
        val fillW = usableW * clamped
        if (fillW > 1f) {
            val left = innerPad
            val right = innerPad + fillW
            val top = innerPad
            val bot = h - innerPad
            val mid = h * 0.5f
            val ib = (bevel - innerPad * 0.6f).coerceAtLeast(0f)
            val fillPath = Path().apply {
                moveTo((left + ib).coerceAtMost(right), top)
                lineTo((right - if (clamped > 0.96f) ib else 0f).coerceAtLeast(left), top)
                lineTo(right, mid)
                lineTo((right - if (clamped > 0.96f) ib else 0f).coerceAtLeast(left), bot)
                lineTo((left + ib).coerceAtMost(right), bot)
                lineTo(left, mid)
                close()
            }
            drawPath(fillPath, brush = fillBrush)
            drawLine(
                color = sheenColor,
                start = Offset((left + ib).coerceAtMost(right), top + 0.8.dp.toPx()),
                end = Offset((right - 1.dp.toPx()).coerceAtLeast(left), top + 0.8.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }
        drawPath(outline, color = borderColor, style = Stroke(width = 1.1.dp.toPx()))
    }
}

/**
 * Recessed dark-medieval square slot for both equipment and bag items.
 * Displays the item level badge (`Ур.N`) in the bottom-right corner and a thin durability strip.
 */
@Composable
fun InventoryItemSlot(
    item: GearItem?,
    emptySlot: EquipSlot? = null,
    onClick: (() -> Unit)? = null,
    tag: String = "",
    modifier: Modifier = Modifier
) {
    val rarityColor = item?.rarity?.composeColor() ?: RustedOutline
    val borderColor = when {
        item == null -> BrassDim.copy(alpha = 0.42f)
        item.isBroken -> CrimsonBright.copy(alpha = 0.90f)
        else -> rarityColor.copy(alpha = 0.78f)
    }
    val emptyDesc = if (emptySlot != null) {
        "${emptySlot.label}: ${stringResource(R.string.inventory_empty_slot)}"
    } else {
        stringResource(R.string.inventory_empty_slot)
    }
    val desc = item?.let {
        "${it.displayName}, ${stringResource(R.string.inventory_item_level_label, it.itemLevel)}"
    } ?: emptyDesc

    val interactiveMod = if (item != null && onClick != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(interactiveMod)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(
                if (item != null) {
                    Brush.radialGradient(
                        colors = listOf(
                            rarityColor.copy(alpha = 0.22f),
                            DeepSoot.copy(alpha = 0.92f),
                            ObsidianVoid.copy(alpha = 0.98f)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            ObsidianVoid.copy(alpha = 0.92f),
                            DeepSoot.copy(alpha = 0.88f)
                        )
                    )
                }
            )
            .border(width = if (item != null) 1.2.dp else 0.9.dp, color = borderColor, shape = RoundedCornerShape(3.dp))
            .semantics { contentDescription = desc }
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        // Subtle inner recessed shadow line
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(1.5.dp)
                .border(0.6.dp, ObsidianVoid.copy(alpha = 0.85f), RoundedCornerShape(2.dp))
        )

        if (item != null) {
            GearItemIcon(
                item = item,
                framed = false,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 10.dp)
            )
            // Item level badge in the bottom-right corner
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 3.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ObsidianVoid.copy(alpha = 0.82f))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
            ) {
                Text(
                    text = stringResource(R.string.inventory_item_level_short, item.itemLevel),
                    color = ParchmentInk,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            // Thin durability strip along the bottom edge
            DurabilityMeter(
                item = item,
                height = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 1.dp)
            )
        } else if (emptySlot != null) {
            EmptySlotIcon(
                slot = emptySlot,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(11.dp)
            )
        }
    }
}

@Composable
fun DurabilityMeter(
    item: GearItem,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp
) {
    val color = durabilityColor(item)
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(2.dp))
            .background(ObsidianVoid)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(item.durabilityRatio)
                .fillMaxHeight()
                .background(color)
        )
    }
}

fun durabilityColor(item: GearItem): Color = when {
    item.durabilityRatio >= 0.70f -> PositiveGreen
    item.durabilityRatio >= 0.35f -> TorchEmber
    else -> CrimsonBright
}

fun fmtFloat(value: Float, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", value)

fun itemSalvageGold(item: GearItem, floorNumber: Int): Int =
    (item.rarity.salvageGold * (1f + (floorNumber - 1) * 0.08f)).roundToInt().coerceAtLeast(0)
