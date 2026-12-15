package app.oyster.terminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import app.oyster.terminal.BackgroundImage
import app.oyster.terminal.TerminalTheme
import java.io.File
import kotlin.math.min

/**
 * Oyster's own background: the app icon (a ">" prompt with a pearl as the cursor) resting
 * in rings of water, tinted with [theme]'s colours so it suits every theme. It is drawn
 * rather than stored as a picture, so it is sharp on any screen and costs no space.
 *
 * Sized from the width and anchored to the top, so it does not jump when the keyboard
 * opens; it fades out lower down, where commands and output are usually read.
 */
@Composable
fun PearlBackdrop(theme: TerminalTheme, strength: Float, modifier: Modifier = Modifier) {
    val fg = Color(theme.foreground)
    val accent = Color(theme.accent)
    Canvas(
        modifier.graphicsLayer {
            alpha = strength.coerceIn(0f, 1f)
            compositingStrategy = CompositingStrategy.Offscreen // for the fade below
        },
    ) {
        val w = size.width
        val base = min(w, size.height * 1.25f)
        // The icon is drawn on a 108-unit grid; its artwork spans x 33..76.5 and y 39..71.5.
        val u = base * 0.40f / 43.5f
        val centre = Offset(w * 0.52f, base * 0.62f)
        fun p(x: Float, y: Float) = Offset(centre.x + (x - 54.75f) * u, centre.y + (y - 55.25f) * u)
        val pearl = p(67f, 62f)
        val r = 9.5f * u

        // Mother-of-pearl sheen across the top.
        drawRect(
            Brush.linearGradient(
                0f to Color(0xFFF5B8D9).copy(alpha = 0.07f),
                0.5f to accent.copy(alpha = 0.06f),
                1f to Color(0xFFB9B4F5).copy(alpha = 0f),
                start = Offset.Zero, end = Offset(w, base * 1.3f),
            ),
        )
        // Glow around the pearl.
        drawCircle(
            Brush.radialGradient(
                0f to accent.copy(alpha = 0.30f), 0.35f to accent.copy(alpha = 0.10f), 1f to Color.Transparent,
                center = pearl, radius = r * 9f,
            ),
            radius = r * 9f, center = pearl,
        )
        // Ripples spreading from the pearl.
        val ripples = listOf(1.9f to 0.10f, 2.9f to 0.085f, 4.3f to 0.07f, 6.2f to 0.055f, 8.7f to 0.045f, 12f to 0.035f, 16f to 0.025f)
        for ((scale, alpha) in ripples) {
            drawCircle(fg.copy(alpha = alpha), radius = r * scale, center = pearl, style = Stroke(width = u * 0.26f))
        }
        // A trail of bubbles rising from the pearl.
        for (i in 0 until 9) {
            val t = (i + 1) / 9f
            val bubble = Offset(
                pearl.x + r * 1.1f + t * base * 0.30f + kotlin.math.sin(t * 9f) * r * 0.6f,
                pearl.y - r * 1.6f - t * base * 0.62f,
            )
            drawCircle(
                fg.copy(alpha = 0.20f - t * 0.11f),
                radius = u * (1.3f - t * 0.75f), center = bubble, style = Stroke(width = u * 0.22f),
            )
        }
        // The prompt chevron.
        val chevron = Path().apply {
            p(33f, 39f).let { moveTo(it.x, it.y) }
            p(49f, 54f).let { lineTo(it.x, it.y) }
            p(33f, 69f).let { lineTo(it.x, it.y) }
        }
        drawPath(
            chevron,
            Brush.linearGradient(
                0f to fg.copy(alpha = 0.55f), 1f to accent.copy(alpha = 0.45f),
                start = p(33f, 39f), end = p(33f, 69f),
            ),
            style = Stroke(width = 7.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // The pearl, as in the icon, with its highlight.
        drawCircle(
            Brush.radialGradient(
                0f to Color.White, 0.55f to Color(0xFFEDE6F3), 1f to Color(0xFFAFC0D4),
                center = p(64.34f, 58.58f), radius = 14.25f * u,
            ),
            // Light text can pass over it: at the default strength it stays readable (about 5:1).
            radius = r, center = pearl, alpha = 0.5f,
        )
        val highlight = p(64f, 58.6f)
        drawOval(
            Color.White.copy(alpha = 0.55f),
            topLeft = Offset(highlight.x - 3f * u, highlight.y - 2f * u),
            size = Size(6f * u, 4f * u),
        )

        // Fade out towards the bottom, where most text is.
        drawRect(
            Brush.verticalGradient(
                0f to Color.Black, 1f to Color.Transparent,
                startY = centre.y + base * 0.45f, endY = centre.y + base * 1.25f,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
}

/**
 * The chosen background photo, decoded only while it is shown. One decoded copy is kept, so
 * moving between the terminal and Appearance does not decode the file again.
 */
@Composable
fun rememberBackgroundPhoto(file: File, version: Int, shown: Boolean): ImageBitmap? {
    val wanted = shown && version != 0
    if (!wanted) PhotoCache.clear()
    val photo by produceState(PhotoCache.get(version).takeIf { wanted }, version, wanted) {
        value = if (!wanted) null else PhotoCache.get(version)
            ?: BackgroundImage.load(file)?.asImageBitmap()?.also { PhotoCache.put(version, it) }
    }
    return photo
}

private object PhotoCache {
    private var version = 0
    private var bitmap: ImageBitmap? = null

    fun get(v: Int): ImageBitmap? = bitmap.takeIf { version == v }
    fun put(v: Int, b: ImageBitmap) { version = v; bitmap = b }
    fun clear() { version = 0; bitmap = null }
}
