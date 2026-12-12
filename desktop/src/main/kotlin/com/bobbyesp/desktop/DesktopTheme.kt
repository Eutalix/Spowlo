package com.bobbyesp.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kyant.monet.LocalTonalPalettes
import com.kyant.monet.PaletteStyle
import com.kyant.monet.TonalPalettes.Companion.toTonalPalettes
import com.kyant.monet.dynamicColorScheme

val HeroTitleStyle = TextStyle(
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.Light,
    fontSize = 32.sp,
    lineHeight = 36.sp,
    letterSpacing = (-0.4).sp,
)

private val SpowloTypography = Typography().run {
    copy(titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold))
}

val desktopPalettes: Map<Int, PaletteStyle> = mapOf(
    0 to PaletteStyle.TonalSpot,
    1 to PaletteStyle.Spritz,
    2 to PaletteStyle.FruitSalad,
    3 to PaletteStyle.Vibrant,
    4 to PaletteStyle.Spotify,
    5 to PaletteStyle.Monochrome,
    6 to PaletteStyle.Rainbow,
)

@Composable
fun SpowloTheme(
    dark: Boolean,
    seedColor: Long = 0xFF415F76,
    paletteStyle: Int = 0,
    content: @Composable () -> Unit,
) {
    val seed = Color(seedColor)
    val style = desktopPalettes[paletteStyle] ?: PaletteStyle.TonalSpot
    val palettes = remember(seed, style) { seed.toTonalPalettes(style) }
    CompositionLocalProvider(LocalTonalPalettes provides palettes) {
        MaterialTheme(
            colorScheme = dynamicColorScheme(!dark),
            typography = SpowloTypography,
            content = content,
        )
    }
}
