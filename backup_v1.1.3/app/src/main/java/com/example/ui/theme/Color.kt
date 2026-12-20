package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.model.ItemRarity

val ObsidianVoid = Color(0xFF090707)
val DeepSoot = Color(0xFF0E0B0A)
val HammeredStone = Color(0xFF15110F)
val CharcoalIron = Color(0xFF211A16)
val RaisedIron = Color(0xFF2C231E)

val BloodCrimson = Color(0xFFB83227)
val CrimsonBright = Color(0xFFD94436)
val CrimsonDark = Color(0xFF5E1712)

val AntiqueBrass = Color(0xFFC6923A)
val BrassBright = Color(0xFFE3B662)
val BrassDim = Color(0xFF6E5020)

val TorchEmber = Color(0xFFD9772B)
val StaminaOlive = Color(0xFF5C8A58)
val StaminaDark = Color(0xFF243A23)
val IronOreBlue = Color(0xFF93A5B5)

val ParchmentInk = Color(0xFFE8DEC8)
val AshLinen = Color(0xFFA39480)
val MutedAsh = Color(0xFF706456)
val RustedOutline = Color(0xFF3F322A)

val PositiveGreen = Color(0xFF6FA868)
val NegativeRed = Color(0xFFD65448)

// Stage 1 greybox sandbox palette (technical prototype mode)
val GreyboxVoid = Color(0xFF141619)
val GreyboxSurface = Color(0xFF1E2126)
val GreyboxOutline = Color(0xFF3A404A)
val GreyboxHeroAmber = Color(0xFFE09F3E)
val GreyboxText = Color(0xFFEAECEF)
val GreyboxMuted = Color(0xFF9AA3B2)
val GreyboxWallHit = Color(0xFFF25248)

fun ItemRarity.composeColor(): Color = Color(colorHex)
