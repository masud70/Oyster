package app.oyster.terminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The few line icons the app needs, drawn on a 24-unit grid. */
object OysterIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        ).build()

    val Menu = icon("menu") { moveTo(4f, 7f); lineTo(20f, 7f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 17f); lineTo(20f, 17f) }
    val Close = icon("close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    val Add = icon("add") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    val Back = icon("back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val Key = icon("key") {
        moveTo(7.5f, 16.5f); arcToRelative(3.5f, 3.5f, 0f, true, true, 0.01f, 0f)
        moveTo(10f, 14f); lineTo(20f, 4f); moveTo(16f, 8f); lineTo(19f, 11f); moveTo(18f, 6f); lineTo(20f, 8f)
    }
    /** Settings: three sliders. */
    val Settings = icon("settings") {
        moveTo(4f, 6f); lineTo(13f, 6f); moveTo(17f, 6f); lineTo(20f, 6f)
        moveTo(13f, 6f); arcToRelative(2f, 2f, 0f, true, true, 4f, 0f); arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)
        moveTo(4f, 12f); lineTo(6f, 12f); moveTo(10f, 12f); lineTo(20f, 12f)
        moveTo(6f, 12f); arcToRelative(2f, 2f, 0f, true, true, 4f, 0f); arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)
        moveTo(4f, 18f); lineTo(11f, 18f); moveTo(15f, 18f); lineTo(20f, 18f)
        moveTo(11f, 18f); arcToRelative(2f, 2f, 0f, true, true, 4f, 0f); arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)
    }
    /** About: an "i" in a circle. */
    val Info = icon("about") {
        moveTo(3f, 12f); arcToRelative(9f, 9f, 0f, true, true, 18f, 0f); arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
        moveTo(12f, 11f); lineTo(12f, 16.5f); moveTo(12f, 7.5f); lineTo(12.01f, 7.5f)
    }
    val Copy = icon("copy") {
        moveTo(9f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); lineTo(9f, 20f); close()
        moveTo(5f, 15f); lineTo(4f, 15f); lineTo(4f, 4f); lineTo(15f, 4f); lineTo(15f, 5f)
    }
    val Palette = icon("appearance") {
        moveTo(12f, 3f)
        arcToRelative(9f, 9f, 0f, false, false, 0f, 18f)
        curveToRelative(1.2f, 0f, 1.8f, -0.9f, 1.4f, -1.9f)
        curveToRelative(-0.5f, -1.2f, 0.3f, -2.4f, 1.6f, -2.4f)
        lineTo(17f, 16.7f)
        arcToRelative(4f, 4f, 0f, false, false, 4f, -4f)
        curveTo(21f, 7.2f, 17f, 3f, 12f, 3f)
        close()
        moveTo(7.5f, 11f); lineTo(7.51f, 11f)
        moveTo(10.5f, 7.5f); lineTo(10.51f, 7.5f)
        moveTo(15f, 8f); lineTo(15.01f, 8f)
    }
    /** Linux session: a package box. */
    val Package = icon("linux") {
        moveTo(12f, 3f); lineTo(20f, 7.5f); lineTo(20f, 16.5f); lineTo(12f, 21f); lineTo(4f, 16.5f); lineTo(4f, 7.5f); close()
        moveTo(4f, 7.5f); lineTo(12f, 12f); lineTo(20f, 7.5f); moveTo(12f, 12f); lineTo(12f, 21f)
    }
    /** Android session: a phone. */
    val Phone = icon("android") {
        moveTo(7f, 3f); lineTo(17f, 3f); lineTo(17f, 21f); lineTo(7f, 21f); close()
        moveTo(11f, 18f); lineTo(13f, 18f)
    }
    val Edit = icon("edit") {
        moveTo(4f, 20f); lineTo(8f, 19f); lineTo(19f, 8f); lineTo(16f, 5f); lineTo(5f, 16f); close()
        moveTo(14f, 7f); lineTo(17f, 10f)
    }
    val Check = icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    val Trash = icon("delete") {
        moveTo(4f, 7f); lineTo(20f, 7f); moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
        moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f)
    }
}

/** The app mark: a ">" prompt with a pearl as the cursor. */
@Composable
fun OysterMark(size: Dp, modifier: Modifier = Modifier) {
    val chevronColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val pearlEdge = androidx.compose.material3.MaterialTheme.colorScheme.outline
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 72f // icon artwork is drawn on the 72-unit visible grid
        fun p(x: Float, y: Float) = Offset((x - 18f) * u, (y - 18f) * u)
        val chevron = Path().apply {
            moveTo(p(33f, 39f).x, p(33f, 39f).y)
            lineTo(p(49f, 54f).x, p(49f, 54f).y)
            lineTo(p(33f, 69f).x, p(33f, 69f).y)
        }
        drawPath(chevron, chevronColor, style = Stroke(width = 7.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.White, 0.55f to Color(0xFFEDE6F3), 1f to Color(0xFFAFC0D4),
                center = p(64.34f, 58.58f), radius = 14.25f * u,
            ),
            radius = 9.5f * u,
            center = p(67f, 62f),
        )
        // A faint edge keeps the pearl visible on light themes.
        drawCircle(pearlEdge.copy(alpha = 0.35f), radius = 9.5f * u, center = p(67f, 62f), style = Stroke(width = 0.8f * u))
    }
}
