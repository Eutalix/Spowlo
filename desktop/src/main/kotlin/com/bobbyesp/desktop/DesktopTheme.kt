package com.bobbyesp.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun spowloDark() = darkColorScheme(
    primary = Color(0xFF7FD0EE),
    onPrimary = Color(0xFF003545),
    primaryContainer = Color(0xFF004E63),
    onPrimaryContainer = Color(0xFFB7EAFF),
    secondary = Color(0xFFB2CBD5),
    onSecondary = Color(0xFF1D343C),
    secondaryContainer = Color(0xFF344B53),
    onSecondaryContainer = Color(0xFFCEE7F1),
    tertiary = Color(0xFFB9C8E9),
    onTertiary = Color(0xFF233253),
    tertiaryContainer = Color(0xFF39486B),
    onTertiaryContainer = Color(0xFFD5E3FF),
    background = Color(0xFF0E1417),
    onBackground = Color(0xFFDEE3E6),
    surface = Color(0xFF0E1417),
    onSurface = Color(0xFFDEE3E6),
    surfaceVariant = Color(0xFF3F484B),
    onSurfaceVariant = Color(0xFFBEC8CB),
    outline = Color(0xFF899296),
    outlineVariant = Color(0xFF3F484B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private fun spowloLight() = lightColorScheme(
    primary = Color(0xFF006782),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB7EAFF),
    onPrimaryContainer = Color(0xFF001F29),
    secondary = Color(0xFF4C626B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFE6F1),
    onSecondaryContainer = Color(0xFF071E26),
    tertiary = Color(0xFF5E5C7E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE4E0FF),
    onTertiaryContainer = Color(0xFF1B1A37),
    background = Color(0xFFF6FAFC),
    onBackground = Color(0xFF171C1F),
    surface = Color(0xFFF6FAFC),
    onSurface = Color(0xFF171C1F),
    surfaceVariant = Color(0xFFDBE4E8),
    onSurfaceVariant = Color(0xFF3F484B),
    outline = Color(0xFF6F797C),
    outlineVariant = Color(0xFFBEC8CB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
)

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

@Composable
fun SpowloTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) spowloDark() else spowloLight(),
        typography = SpowloTypography,
        content = content,
    )
}
