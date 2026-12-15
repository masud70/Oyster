package app.oyster.terminal.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.oyster.terminal.TerminalTheme

/** Builds the app's colours from a terminal theme, so the app and terminal match. */
fun colorSchemeFor(theme: TerminalTheme): ColorScheme {
    val bg = Color(theme.background)
    val fg = Color(theme.foreground)
    val accent = Color(theme.accent)
    fun mix(amount: Float) = blend(bg, fg, amount)
    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF0B1A28) else Color.White
    val error = Color(theme.ansi[1])
    return if (theme.dark) {
        darkColorScheme(
            primary = accent, onPrimary = onAccent,
            primaryContainer = blend(bg, accent, 0.28f), onPrimaryContainer = fg,
            secondary = mix(0.7f), onSecondary = bg,
            secondaryContainer = blend(bg, accent, 0.18f), onSecondaryContainer = fg,
            tertiary = Color(theme.ansi[5]),
            background = bg, onBackground = fg,
            surface = bg, onSurface = fg,
            surfaceVariant = mix(0.12f), onSurfaceVariant = mix(0.74f),
            surfaceContainerLowest = blend(bg, Color.Black, 0.2f),
            surfaceContainerLow = mix(0.05f),
            surfaceContainer = mix(0.09f),
            surfaceContainerHigh = mix(0.13f),
            surfaceContainerHighest = mix(0.19f),
            surfaceBright = mix(0.22f), surfaceDim = bg,
            outline = mix(0.42f), outlineVariant = mix(0.22f),
            error = error, onError = bg,
            inverseSurface = fg, inverseOnSurface = bg, inversePrimary = blend(accent, bg, 0.4f),
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = onAccent,
            primaryContainer = blend(bg, accent, 0.18f), onPrimaryContainer = fg,
            secondary = mix(0.7f), onSecondary = bg,
            secondaryContainer = blend(bg, accent, 0.12f), onSecondaryContainer = fg,
            tertiary = Color(theme.ansi[5]),
            background = bg, onBackground = fg,
            surface = bg, onSurface = fg,
            surfaceVariant = mix(0.08f), onSurfaceVariant = mix(0.72f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = mix(0.03f),
            surfaceContainer = mix(0.06f),
            surfaceContainerHigh = mix(0.09f),
            surfaceContainerHighest = mix(0.14f),
            surfaceBright = bg, surfaceDim = mix(0.09f),
            outline = mix(0.42f), outlineVariant = mix(0.18f),
            error = error, onError = Color.White,
            inverseSurface = fg, inverseOnSurface = bg, inversePrimary = blend(accent, fg, 0.3f),
            scrim = Color.Black,
        )
    }
}

private val OysterShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OysterTheme(theme: TerminalTheme, content: @Composable () -> Unit) {
    val scheme = remember(theme) { colorSchemeFor(theme) } // a saved edit is a new instance
    MaterialTheme(colorScheme = scheme, shapes = OysterShapes, content = content)
}

/**
 * Mixes two colours channel by channel in sRGB. Compose's `lerp` mixes perceptually, which
 * keeps small steps from pure black almost black; surfaces need visible steps on every theme.
 */
private fun blend(from: Color, to: Color, amount: Float) = Color(
    red = from.red + (to.red - from.red) * amount,
    green = from.green + (to.green - from.green) * amount,
    blue = from.blue + (to.blue - from.blue) * amount,
)
