package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Hexagon
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.MinimapSnapshot
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BloodCrimson
import com.example.ui.theme.BrassBright
import com.example.ui.theme.BrassDim
import com.example.ui.theme.CharcoalIron
import com.example.ui.theme.CrimsonBright
import com.example.ui.theme.CrimsonDark
import com.example.ui.theme.HammeredStone
import com.example.ui.theme.IronOreBlue
import com.example.ui.theme.MutedAsh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk
import com.example.ui.theme.RustedOutline
import com.example.ui.theme.TorchEmber
import kotlin.math.hypot

@Composable
fun GothicPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = RustedOutline,
    backgroundColor: Color = HammeredStone.copy(alpha = 0.94f),
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        color = backgroundColor,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun GothicDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, BrassDim, AntiqueBrass, BrassDim, Color.Transparent)
                )
            )
    )
}

@Composable
fun CurrencyPill(
    gold: Int,
    iron: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Surface(
        modifier = modifier,
        color = ObsidianVoid.copy(alpha = 0.78f),
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(1.dp, BrassDim.copy(alpha = 0.8f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    imageVector = Icons.Filled.MonetizationOn,
                    contentDescription = stringResource(R.string.currency_gold),
                    tint = BrassBright,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
                Text(
                    text = gold.toString(),
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = BrassBright,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    imageVector = Icons.Filled.Hexagon,
                    contentDescription = stringResource(R.string.currency_iron),
                    tint = IronOreBlue,
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
                Text(
                    text = iron.toString(),
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = IronOreBlue,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun IronPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tag: String = ""
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 50.dp)
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = BloodCrimson,
            contentColor = ParchmentInk,
            disabledContainerColor = CharcoalIron,
            disabledContentColor = MutedAsh
        ),
        border = BorderStroke(1.dp, if (enabled) AntiqueBrass else RustedOutline),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun IronSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    borderColor: Color = AntiqueBrass.copy(alpha = 0.7f),
    icon: ImageVector? = null,
    tag: String = ""
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = CharcoalIron.copy(alpha = 0.85f),
            contentColor = ParchmentInk,
            disabledContentColor = MutedAsh
        ),
        border = BorderStroke(1.dp, if (enabled) borderColor else RustedOutline),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp), tint = if (enabled) AntiqueBrass else MutedAsh)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GothicTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("top_bar_back")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = ParchmentInk
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = ParchmentInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        )
        trailing?.invoke()
    }
}

@Composable
fun GothicBar(
    fraction: Float,
    fillColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
    borderColor: Color = RustedOutline,
    label: String? = null
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(3.dp))
            .background(trackColor)
            .border(1.dp, borderColor, RoundedCornerShape(3.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped)
                .align(Alignment.CenterStart)
                .background(
                    Brush.verticalGradient(
                        listOf(fillColor.copy(alpha = 1f), fillColor.copy(alpha = 0.72f))
                    )
                )
        )
        if (label != null) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = ParchmentInk
            )
        }
    }
}

@Composable
fun DungeonMinimap(
    snapshot: MinimapSnapshot,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 96.dp
) {
    val cd = stringResource(R.string.cd_minimap)
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(6.dp))
            .background(ObsidianVoid.copy(alpha = 0.78f))
            .border(1.dp, BrassDim, RoundedCornerShape(6.dp))
            .semantics { contentDescription = cd }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
            val viewTiles = 26f
            val cell = size.width / viewTiles
            val half = viewTiles * 0.5f
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f

            val minX = (snapshot.heroX - half).toInt().coerceAtLeast(0)
            val maxX = (snapshot.heroX + half).toInt().coerceAtMost(snapshot.width - 1)
            val minZ = (snapshot.heroZ - half).toInt().coerceAtLeast(0)
            val maxZ = (snapshot.heroZ + half).toInt().coerceAtMost(snapshot.height - 1)

            // Rotate coordinates by -45° so minimap aligns visually with the isometric camera!
            val cosR = 0.7071f
            val sinR = 0.7071f
            fun toMap(wx: Float, wz: Float): Offset {
                val dx = wx - snapshot.heroX
                val dz = wz - snapshot.heroZ
                // Screen right = (+dx - dz), screen down = (+dx + dz)
                val sx = (dx - dz) * cosR * cell * 0.85f
                val sy = (dx + dz) * sinR * cell * 0.85f
                return Offset(cx + sx, cy + sy)
            }

            val tileDraw = cell * 0.92f
            for (z in minZ..maxZ) {
                for (x in minX..maxX) {
                    val v = snapshot.explored[z * snapshot.width + x]
                    if (v == 0.toByte()) continue
                    val pt = toMap(x + 0.5f, z + 0.5f)
                    if (pt.x < -tileDraw || pt.x > size.width + tileDraw || pt.y < -tileDraw || pt.y > size.height + tileDraw) continue
                    val col = if (v == 2.toByte()) Color(0xFF5D4E42) else Color(0xFF2B2420)
                    drawRect(col, topLeft = Offset(pt.x - tileDraw * 0.5f, pt.y - tileDraw * 0.5f), size = Size(tileDraw, tileDraw))
                }
            }

            // Anvil
            if (snapshot.anvilExplored && snapshot.anvilX != null && snapshot.anvilZ != null) {
                drawCircle(TorchEmber, radius = 3.6f, center = toMap(snapshot.anvilX, snapshot.anvilZ))
            }

            // Stairs
            if (snapshot.stairsExplored) {
                val sp = toMap(snapshot.stairsX, snapshot.stairsZ)
                drawRect(BrassBright, topLeft = Offset(sp.x - 3.5f, sp.y - 3.5f), size = Size(7f, 7f))
            }

            // Enemies
            var i = 0
            while (i + 1 < snapshot.enemyCoords.size) {
                val ep = toMap(snapshot.enemyCoords[i], snapshot.enemyCoords[i + 1])
                drawCircle(CrimsonBright, radius = 2.6f, center = ep)
                i += 2
            }

            // Boss marker (even faintly pulsing)
            snapshot.bossCoord?.let { (bx, bz) ->
                val bp = toMap(bx, bz)
                drawCircle(CrimsonBright, radius = 5.0f, center = bp)
                drawCircle(ParchmentInk, radius = 5.0f, center = bp, style = Stroke(width = 1.2f))
            }

            // Hero dot
            drawCircle(ParchmentInk, radius = 3.8f, center = Offset(cx, cy))
            drawCircle(ObsidianVoid, radius = 1.4f, center = Offset(cx, cy))
        }
    }
}

@Composable
fun VirtualThumbstick(
    onMove: (sx: Float, sy: Float) -> Unit,
    modifier: Modifier = Modifier,
    baseSize: Dp = 128.dp,
    deadzoneFraction: Float = 0f
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var active by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(baseSize)
            .pointerInput(Unit) {
                val maxRadius = size.width * 0.38f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val anchor = down.position
                    active = true
                    fun updateFrom(pos: Offset) {
                        val dx = pos.x - anchor.x
                        val dy = pos.y - anchor.y
                        val dist = hypot(dx, dy)
                        val clamped = dist.coerceAtMost(maxRadius)
                        val nx = if (dist > 1f) (dx / dist) * clamped else 0f
                        val ny = if (dist > 1f) (dy / dist) * clamped else 0f
                        knobOffset = Offset(nx, ny)
                        // sy = +1 means screen UP
                        onMove((nx / maxRadius), (-ny / maxRadius))
                    }
                    updateFrom(down.position)
                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            break
                        }
                        updateFrom(change.position)
                        change.consume()
                    }
                    active = false
                    knobOffset = Offset.Zero
                    onMove(0f, 0f)
                }
            }
            .testTag("virtual_thumbstick"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val r = size.minDimension * 0.45f
            drawCircle(
                color = ObsidianVoid.copy(alpha = if (active) 0.56f else 0.38f),
                radius = r,
                center = c
            )
            drawCircle(
                color = if (active) AntiqueBrass.copy(alpha = 0.85f) else RustedOutline.copy(alpha = 0.7f),
                radius = r,
                center = c,
                style = Stroke(width = 2.dp.toPx())
            )
            if (deadzoneFraction > 0f) {
                val maxRadius = size.width * 0.38f
                drawCircle(
                    color = AshLinen.copy(alpha = if (active) 0.55f else 0.30f),
                    radius = (maxRadius * deadzoneFraction).coerceAtLeast(4.dp.toPx()),
                    center = c,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            val knobCenter = c + knobOffset
            val knobR = size.minDimension * 0.19f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (active) BrassBright else AshLinen.copy(alpha = 0.85f),
                        if (active) BrassDim else CharcoalIron
                    ),
                    center = knobCenter,
                    radius = knobR
                ),
                radius = knobR,
                center = knobCenter
            )
            drawCircle(
                color = ParchmentInk.copy(alpha = if (active) 0.8f else 0.4f),
                radius = knobR,
                center = knobCenter,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

@Composable
fun CombatActionButton(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    sizeDp: Dp,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    onHoldChanged: ((Boolean) -> Unit)? = null,
    accentColor: Color = AntiqueBrass,
    fillColor: Color = CharcoalIron,
    cooldownFraction: Float = 0f,
    activeFraction: Float = 0f,
    enabled: Boolean = true,
    dimOnCooldown: Boolean = true,
    badge: String? = null,
    tag: String = ""
) {
    var pressed by remember { mutableStateOf(false) }
    val ready = (!dimOnCooldown || cooldownFraction <= 0.01f) && enabled
    val currentOnPress = androidx.compose.runtime.rememberUpdatedState(onPress)
    val currentOnHoldChanged = androidx.compose.runtime.rememberUpdatedState(onHoldChanged)

    Box(
        modifier = modifier
            .size(sizeDp.coerceAtLeast(48.dp))
            .semantics { contentDescription = contentDesc }
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    currentOnPress.value()
                    currentOnHoldChanged.value?.invoke(true)
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                    }
                    pressed = false
                    currentOnHoldChanged.value?.invoke(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val bg = when {
            pressed -> fillColor.copy(alpha = 0.98f)
            ready -> fillColor.copy(alpha = 0.84f)
            else -> ObsidianVoid.copy(alpha = 0.72f)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(bg)
                .border(
                    width = if (pressed || activeFraction > 0f) 2.5.dp else 1.5.dp,
                    color = when {
                        activeFraction > 0f -> BrassBright
                        pressed -> ParchmentInk
                        ready -> accentColor
                        else -> RustedOutline
                    },
                    shape = CircleShape
                )
        )
        if (cooldownFraction > 0.01f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawArc(
                    color = ObsidianVoid.copy(alpha = if (dimOnCooldown) 0.72f else 0.42f),
                    startAngle = -90f,
                    sweepAngle = 360f * cooldownFraction.coerceIn(0f, 1f),
                    useCenter = true
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (ready) ParchmentInk else MutedAsh,
                modifier = Modifier.size((sizeDp * 0.36f).coerceIn(18.dp, 30.dp))
            )
            if (label.isNotEmpty() && sizeDp >= 52.dp) {
                Text(
                    text = label,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ready) ParchmentInk.copy(alpha = 0.9f) else MutedAsh,
                    maxLines = 1
                )
            }
        }
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(CrimsonDark)
                    .border(1.dp, AntiqueBrass, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = ParchmentInk
                )
            }
        }
    }
}

@Composable
fun GothicClickableCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentBorder: Color = AntiqueBrass,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        color = if (selected) CharcoalIron.copy(alpha = 0.95f) else HammeredStone.copy(alpha = 0.86f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accentBorder else RustedOutline)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}
