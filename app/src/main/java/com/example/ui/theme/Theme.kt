package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val IronVowColorScheme = darkColorScheme(
    primary = BloodCrimson,
    onPrimary = ParchmentInk,
    primaryContainer = CrimsonDark,
    onPrimaryContainer = ParchmentInk,
    secondary = AntiqueBrass,
    onSecondary = ObsidianVoid,
    secondaryContainer = BrassDim,
    onSecondaryContainer = ParchmentInk,
    tertiary = TorchEmber,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = ParchmentInk,
    surface = HammeredStone,
    onSurface = ParchmentInk,
    surfaceVariant = CharcoalIron,
    onSurfaceVariant = AshLinen,
    outline = RustedOutline,
    outlineVariant = BrassDim
)

private val IronVowShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(5.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp)
)

@Composable
fun IronVowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IronVowColorScheme,
        typography = IronVowTypography,
        shapes = IronVowShapes,
        content = content
    )
}
