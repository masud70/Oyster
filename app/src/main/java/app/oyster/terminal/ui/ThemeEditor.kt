package app.oyster.terminal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import app.oyster.terminal.TerminalTheme
import kotlin.math.roundToInt

private val COLOUR_NAMES = listOf("Black", "Red", "Green", "Yellow", "Blue", "Magenta", "Cyan", "White")

/** Text below this contrast with the background is hard to read. */
private const val READABLE_CONTRAST = 3.0

/** Edits a custom theme, starting from [initial]. Changes show in the preview until saved. */
@Composable
fun ThemeEditor(
    initial: TerminalTheme,
    isNew: Boolean,
    onSave: (TerminalTheme) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var name by remember { mutableStateOf(initial.name) }
    var background by remember { mutableIntStateOf(initial.background) }
    var foreground by remember { mutableIntStateOf(initial.foreground) }
    var cursor by remember { mutableIntStateOf(initial.cursor) }
    var accent by remember { mutableIntStateOf(initial.accent) }
    val ansi = remember { mutableStateListOf(*initial.ansi.toTypedArray()) }
    /** The colour being picked: -1 background, -2 text, -3 cursor, -4 accent, 0..15 ANSI. */
    var picking by remember { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val theme = TerminalTheme.custom(
        initial.id, name.trim().ifEmpty { "My theme" }, background, foreground, cursor, accent, ansi.toIntArray(),
    )

    SubScreen(if (isNew) "New theme" else "Edit theme", onBack) {
        Box(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
        ) { ThemePreview(theme) }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(30) },
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )

        Section("Main colours") {
            ColourRow("Background", background, contrast = null) { picking = -1 }
            ColourRow("Text", foreground, contrast(foreground, background)) { picking = -2 }
            ColourRow("Cursor", cursor, contrast(cursor, background)) { picking = -3 }
            ColourRow("Accent", accent, contrast = null, note = "Buttons and highlights") { picking = -4 }
        }

        Section("Terminal colours") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((label, offset) in listOf("Normal" to 0, "Bright" to 8)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in offset until offset + 8) {
                            val readable = i % 8 == 0 || contrast(ansi[i], background) >= READABLE_CONTRAST
                            Swatch(
                                ansi[i], background, readable,
                                description = (if (offset == 8) "Bright " else "") + COLOUR_NAMES[i % 8],
                                modifier = Modifier.weight(1f),
                            ) { picking = i }
                        }
                    }
                }
                Text(
                    "A dot marks colours that are hard to read on the background.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!isNew) {
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onBack) { Text("Cancel") }
            Button(onClick = { onSave(theme) }) { Text("Save") }
        }
        Spacer(Modifier.height(8.dp))
    }

    picking?.let { which ->
        val (title, current) = when (which) {
            -1 -> "Background" to background
            -2 -> "Text" to foreground
            -3 -> "Cursor" to cursor
            -4 -> "Accent" to accent
            else -> ((if (which >= 8) "Bright " else "") + COLOUR_NAMES[which % 8].lowercase()).replaceFirstChar { it.uppercase() } to ansi[which]
        }
        ColourPicker(
            title = title,
            initial = current,
            against = if (which == -1 || which == -4) null else background,
            onDismiss = { picking = null },
        ) { picked ->
            when (which) {
                -1 -> background = picked
                -2 -> foreground = picked
                -3 -> cursor = picked
                -4 -> accent = picked
                else -> ansi[which] = picked
            }
            picking = null
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete ${initial.name}?",
            text = null,
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { confirmDelete = false },
        ) {
            confirmDelete = false
            onDelete()
        }
    }
}

private fun contrast(colour: Int, background: Int) = ColorUtils.calculateContrast(colour or OPAQUE, background or OPAQUE)
private const val OPAQUE = 0xFF000000.toInt()
private fun hex(colour: Int) = "#%06X".format(colour and 0xFFFFFF)

@Composable
private fun ColourRow(label: String, colour: Int, contrast: Double?, note: String? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(Color(colour))
                .border(1.dp, colors.outline, CircleShape),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            val detail = when {
                contrast != null && contrast < READABLE_CONTRAST -> "Hard to read: contrast %.1f:1".format(contrast)
                contrast != null -> "Contrast %.1f:1".format(contrast)
                else -> note
            }
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (contrast != null && contrast < READABLE_CONTRAST) colors.error else colors.onSurfaceVariant,
                )
            }
        }
        Text(hex(colour), style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = colors.onSurfaceVariant)
    }
}

@Composable
private fun Swatch(colour: Int, background: Int, readable: Boolean, description: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .background(Color(background))
            .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description + if (readable) "" else ", hard to read" },
        contentAlignment = Alignment.Center,
    ) {
        // Shown as a block on the theme's background, the way it appears in the terminal.
        Box(Modifier.fillMaxSize(0.62f).clip(CircleShape).background(Color(colour)))
        if (!readable) {
            Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(7.dp).clip(CircleShape).background(colors.error))
        }
    }
}

/** Picks a colour by hue, saturation and brightness, or by typing its hex code. */
@Composable
private fun ColourPicker(title: String, initial: Int, against: Int?, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    val colour = Color.hsv(hue, saturation, brightness)
    var hexText by remember { mutableStateOf(hex(initial).drop(1)) }
    fun syncHex(c: Color) { hexText = hex(c.toArgb()).drop(1) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Before and after, side by side.
                    Box(Modifier.size(width = 36.dp, height = 44.dp).background(Color(initial), MaterialTheme.shapes.small.copy(topEnd = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))))
                    Box(Modifier.size(width = 52.dp, height = 44.dp).background(colour, MaterialTheme.shapes.small.copy(topStart = CornerSize(0.dp), bottomStart = CornerSize(0.dp))))
                    Spacer(Modifier.width(16.dp))
                    OutlinedTextField(
                        value = hexText,
                        onValueChange = { text ->
                            val clean = text.removePrefix("#").filter { it.isLetterOrDigit() }.take(6)
                            hexText = clean
                            if (clean.length == 6) clean.toIntOrNull(16)?.let { value ->
                                android.graphics.Color.colorToHSV(value or OPAQUE, hsv)
                                hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2]
                            }
                        },
                        prefix = { Text("#") },
                        singleLine = true,
                        isError = hexText.length != 6 || hexText.toIntOrNull(16) == null,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        modifier = Modifier.weight(1f),
                    )
                }
                LabelledBar("Hue") {
                    GradientBar(hue / 360f, Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }), Color.hsv(hue, 1f, 1f)) {
                        hue = (it * 360f).coerceIn(0f, 359.9f); syncHex(Color.hsv(hue, saturation, brightness))
                    }
                }
                LabelledBar("Saturation") {
                    GradientBar(saturation, Brush.horizontalGradient(listOf(Color.hsv(hue, 0f, brightness), Color.hsv(hue, 1f, brightness))), colour) {
                        saturation = it; syncHex(Color.hsv(hue, saturation, brightness))
                    }
                }
                LabelledBar("Brightness") {
                    GradientBar(brightness, Brush.horizontalGradient(listOf(Color.Black, Color.hsv(hue, saturation, 1f))), colour) {
                        brightness = it; syncHex(Color.hsv(hue, saturation, brightness))
                    }
                }
                if (against != null) {
                    val ratio = contrast(colour.toArgb(), against)
                    Text(
                        (if (ratio < READABLE_CONTRAST) "Hard to read on the background: " else "Contrast with the background: ") + "%.1f:1".format(ratio),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ratio < READABLE_CONTRAST) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(colour.toArgb()) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LabelledBar(label: String, bar: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        bar()
    }
}

/** A colour track with a round handle; tap or drag anywhere on it. [value] is 0..1. */
@Composable
private fun GradientBar(value: Float, brush: Brush, handle: Color, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val handleSize = 28.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(handleSize)) {
        val density = LocalDensity.current
        val handlePx = with(density) { handleSize.toPx() }
        val widthPx = constraints.maxWidth.toFloat()
        fun valueAt(x: Float) = ((x - handlePx / 2) / (widthPx - handlePx)).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxSize()
                .padding(vertical = 6.dp)
                .clip(CircleShape)
                .background(brush),
        )
        Box(
            Modifier
                .offset { IntOffset((value.coerceIn(0f, 1f) * (widthPx - handlePx)).roundToInt(), 0) }
                .size(handleSize)
                .clip(CircleShape)
                .background(handle)
                .border(3.dp, Color.White, CircleShape)
                .border(4.dp, Color.Black.copy(alpha = 0.25f), CircleShape),
        )
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(widthPx) { detectTapGestures { change(valueAt(it.x)) } }
                .pointerInput(widthPx) { detectHorizontalDragGestures { pointer, _ -> change(valueAt(pointer.position.x)) } },
        )
    }
}
