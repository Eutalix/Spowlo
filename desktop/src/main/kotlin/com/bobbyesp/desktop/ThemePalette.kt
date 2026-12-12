package com.bobbyesp.desktop

import com.bobbyesp.spowlo.resources.Res
import com.bobbyesp.spowlo.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kyant.monet.LocalTonalPalettes
import com.kyant.monet.PaletteStyle
import com.kyant.monet.TonalPalettes
import com.kyant.monet.TonalPalettes.Companion.toTonalPalettes
import com.kyant.monet.dynamicColorScheme
import io.material.hct.Hct

private val accentHues: List<Color> =
    ((4..10) + (1..3)).map { it * 35.0 }.map { Color(Hct.from(it, 40.0, 40.0).toInt()) }

private val hueStyleIndices = listOf(0, 1, 2, 3, 4, 6)
private const val MONOCHROME_STYLE_INDEX = 5

@Composable
fun ThemeSwatch(seedColor: Long, paletteStyle: Int, isLight: Boolean) {
    val seed = Color(seedColor)
    val style = desktopPalettes[paletteStyle] ?: PaletteStyle.TonalSpot
    val palettes = remember(seed, style) { seed.toTonalPalettes(style) }
    PaletteStrip(
        modifier = Modifier.size(width = 56.dp, height = 32.dp),
        palettes = palettes,
        isLight = isLight,
        shape = RoundedCornerShape(8.dp),
    )
}

@Composable
private fun PaletteStrip(
    modifier: Modifier,
    palettes: TonalPalettes,
    isLight: Boolean,
    shape: Shape = RoundedCornerShape(14.dp),
    selected: Boolean = false,
) {
    CompositionLocalProvider(LocalTonalPalettes provides palettes) {
        val scheme = dynamicColorScheme(isLight)
        Row(
            modifier = modifier
                .clip(shape)
                .background(scheme.surfaceContainer)
                .then(
                    if (selected) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, shape)
                    } else {
                        Modifier
                    }
                ),
        ) {
            listOf(
                scheme.primary,
                scheme.secondary,
                scheme.tertiary,
                scheme.surfaceContainerHighest,
            ).forEach { color ->
                Box(Modifier.weight(1f).fillMaxHeight().background(color))
            }
        }
    }
}

@Composable
fun AccentColorDialog(
    seedColor: Long,
    selectedStyle: Int,
    isLight: Boolean,
    onDismissRequest: () -> Unit,
    onSelect: (argb: Int, style: Int) -> Unit,
) {
    val seed = Color(seedColor)
    var hue by remember(seed) { mutableStateOf(nearestHue(seed)) }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(
                    text = stringResource(Res.string.accent_color),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(Res.string.accent_color_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    accentHues.forEach { candidate ->
                        HueSwatch(
                            modifier = Modifier.weight(1f),
                            color = candidate,
                            selected = candidate.toArgb() == hue.toArgb(),
                            onClick = { hue = candidate },
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                hueStyleIndices.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { styleIndex ->
                            StylePreview(
                                modifier = Modifier.weight(1f),
                                color = hue,
                                styleIndex = styleIndex,
                                isLight = isLight,
                                selected = seed.toArgb() == hue.toArgb() && selectedStyle == styleIndex,
                                onClick = { onSelect(hue.toArgb(), styleIndex) },
                            )
                        }
                        repeat(3 - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Spacer(Modifier.height(8.dp))
                MonochromeOption(
                    color = hue,
                    isLight = isLight,
                    selected = selectedStyle == MONOCHROME_STYLE_INDEX && seed.toArgb() == hue.toArgb(),
                    onClick = { onSelect(hue.toArgb(), MONOCHROME_STYLE_INDEX) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismissRequest) {
                        Text(stringResource(Res.string.done))
                    }
                }
            }
        }
    }
}

@Composable
private fun HueSwatch(
    modifier: Modifier,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(color)
            .then(
                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                else Modifier
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.85f)),
            )
        }
    }
}

@Composable
private fun StylePreview(
    modifier: Modifier,
    color: Color,
    styleIndex: Int,
    isLight: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val style = desktopPalettes[styleIndex] ?: PaletteStyle.TonalSpot
    val palettes = remember(color, style) { color.toTonalPalettes(style) }
    Column(modifier) {
        PaletteStrip(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clickable(onClick = onClick),
            palettes = palettes,
            isLight = isLight,
            selected = selected,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = paletteStyleName(styleIndex),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun MonochromeOption(
    color: Color,
    isLight: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palettes = remember(color) { color.toTonalPalettes(PaletteStyle.Monochrome) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaletteStrip(
            modifier = Modifier.size(width = 64.dp, height = 44.dp),
            palettes = palettes,
            isLight = isLight,
            shape = RoundedCornerShape(10.dp),
            selected = selected,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = stringResource(Res.string.palette_monochrome),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun paletteStyleName(index: Int): String = stringResource(
    when (index) {
        0 -> Res.string.palette_tonal
        1 -> Res.string.palette_spritz
        2 -> Res.string.palette_fruit_salad
        3 -> Res.string.palette_vibrant
        4 -> Res.string.palette_spotify
        6 -> Res.string.palette_rainbow
        else -> Res.string.palette_monochrome
    }
)

private fun nearestHue(color: Color): Color {
    val hue = Hct.fromInt(color.toArgb()).hue
    return accentHues.minByOrNull { candidate ->
        val delta = kotlin.math.abs(Hct.fromInt(candidate.toArgb()).hue - hue) % 360.0
        if (delta > 180.0) 360.0 - delta else delta
    } ?: accentHues.first()
}
