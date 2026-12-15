package app.oyster.terminal.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.oyster.terminal.BackgroundImage
import app.oyster.terminal.BackgroundStyle
import app.oyster.terminal.PromptPath
import app.oyster.terminal.Settings
import app.oyster.terminal.TerminalTheme
import app.oyster.terminal.TerminalThemes
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun AppearanceScreen(settings: Settings, backgroundImage: File, onBack: () -> Unit) {
    // A theme open in the editor, and whether it is a new one.
    var editing by remember { mutableStateOf<Pair<TerminalTheme, Boolean>?>(null) }
    // Kept here so the list returns to the same place after editing a theme.
    val scroll = rememberScrollState()
    editing?.let { (theme, isNew) ->
        ThemeEditor(
            initial = theme,
            isNew = isNew,
            onSave = { saved ->
                settings.saveCustomTheme(saved)
                settings.themeId = saved.id
                editing = null
            },
            onDelete = {
                settings.deleteCustomTheme(theme.id)
                editing = null
            },
            onBack = { editing = null },
        )
        return
    }

    SubScreen("Appearance", onBack, scroll) {
        Section("Theme") {
            val cards: List<TerminalTheme?> = TerminalThemes.all + settings.customThemes + null // null: "New theme"
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (pair in cards.chunked(2)) {
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (theme in pair) {
                            if (theme == null) {
                                NewThemeCard(Modifier.weight(1f)) {
                                    val base = settings.theme
                                    val id = TerminalTheme.CUSTOM_PREFIX + UUID.randomUUID().toString().take(8)
                                    val name = generateSequence(1) { it + 1 }
                                        .map { if (it == 1) "My theme" else "My theme $it" }
                                        .first { n -> settings.customThemes.none { it.name == n } }
                                    editing = TerminalTheme.custom(
                                        id, name, base.background, base.foreground, base.cursor, base.accent, base.ansi,
                                    ) to true
                                }
                            } else {
                                ThemeCard(
                                    theme,
                                    selected = theme.id == settings.themeId,
                                    Modifier.weight(1f),
                                    onEdit = if (theme.isCustom) ({ editing = theme to false }) else null,
                                ) { settings.themeId = theme.id }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        BackgroundSection(settings, backgroundImage)

        Section("Text") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Size", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${settings.fontSizeSp}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                SettingSlider(
                    value = settings.fontSizeSp.toFloat(),
                    onValueChange = { settings.fontSizeSp = it.roundToInt() },
                    valueRange = Settings.MIN_FONT_SP.toFloat()..Settings.MAX_FONT_SP.toFloat(),
                    steps = Settings.MAX_FONT_SP - Settings.MIN_FONT_SP - 1,
                )
                Text(
                    "Pinch the terminal to zoom",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Section("Prompt") {
            // Examples for the folder /root/projects, in the user's order of the options.
            val options = listOf(
                Triple(PromptPath.NAME, "Folder name", "projects"),
                Triple(PromptPath.FULL, "Full path", "/root/projects"),
                Triple(PromptPath.SHORT, "Short path", "~/projects"),
            )
            Column(Modifier.selectableGroup()) {
                for ((value, label, example) in options) {
                    PromptOption(label, example, settings.promptShowsUser, selected = settings.promptPath == value) { settings.promptPath = value }
                }
            }
            SwitchRow(
                "Show user name",
                if (settings.promptShowsUser) "root@oyster: and android:" else "Folder only",
                settings.promptShowsUser,
            ) { settings.promptShowsUser = it }
            SwitchRow("Prompt at bottom", "Next to the keyboard", settings.promptAtBottom) { settings.promptAtBottom = it }
        }

        Section("Cursor") {
            val styles = listOf("Block", "Underline", "Bar")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                styles.forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = settings.cursorStyle == i,
                        onClick = { settings.cursorStyle = i },
                        shape = SegmentedButtonDefaults.itemShape(i, styles.size),
                    ) { Text(label) }
                }
            }
        }
    }
}

@Composable
private fun PromptOption(label: String, example: String, showUser: Boolean, selected: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(buildAnnotatedString {
                if (showUser) withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append("root@oyster:") }
                withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) { append(example) }
                withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append("#") }
            }, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
        }
    }
}

/** A theme to choose, with a pencil for custom themes. */
@Composable
private fun ThemeCard(theme: TerminalTheme, selected: Boolean, modifier: Modifier, onEdit: (() -> Unit)?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) colors.primary else colors.outlineVariant,
                MaterialTheme.shapes.medium,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected },
    ) {
        ThemePreview(theme)
        Row(
            Modifier.fillMaxWidth().background(colors.surfaceContainerHigh).padding(start = 10.dp, end = 2.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(theme.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Icon(OysterIcons.Check, contentDescription = null, Modifier.size(16.dp), tint = colors.primary)
            }
            if (onEdit != null) {
                IconButton(onClick = onEdit, Modifier.size(36.dp)) {
                    Icon(OysterIcons.Edit, contentDescription = "Edit ${theme.name}", Modifier.size(18.dp))
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

/** Starts a new theme from the current one. */
@Composable
private fun NewThemeCard(modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .border(1.dp, colors.outline, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .fillMaxHeight()
            .heightIn(min = 110.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(OysterIcons.Add, contentDescription = null, Modifier.size(28.dp), tint = colors.primary)
        Spacer(Modifier.height(6.dp))
        Text("New theme", style = MaterialTheme.typography.labelLarge)
        Text("Your own colours", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

/** A small terminal drawn in [theme]'s colours. */
@Composable
fun ThemePreview(theme: TerminalTheme) {
    val a = theme.ansi
    fun c(i: Int) = Color(a[i])
    val fg = Color(theme.foreground)
    Column(
        Modifier.fillMaxWidth().background(Color(theme.background)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = c(4), fontWeight = FontWeight.Bold)) { append("projects") }
            withStyle(SpanStyle(color = fg)) { append("# ") }
            withStyle(SpanStyle(color = c(6))) { append("ls") }
        }, style = mono, maxLines = 1)
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = c(4), fontWeight = FontWeight.Bold)) { append("src ") }
            withStyle(SpanStyle(color = c(2), fontWeight = FontWeight.Bold)) { append("run.sh ") }
            withStyle(SpanStyle(color = c(1))) { append("a.zip") }
        }, style = mono, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(buildAnnotatedString {
                withStyle(SpanStyle(color = c(4), fontWeight = FontWeight.Bold)) { append("projects") }
                withStyle(SpanStyle(color = fg)) { append("# ") }
            }, style = mono, maxLines = 1)
            Box(Modifier.size(width = 6.dp, height = 11.dp).background(Color(theme.cursor)))
        }
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 1..6) Box(Modifier.size(10.dp).clip(MaterialTheme.shapes.extraSmall).background(c(i)))
        }
    }
}

@Composable
private fun BackgroundSection(settings: Settings, file: File) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            failed = !BackgroundImage.import(context, uri, file)
            if (!failed) {
                settings.backgroundVersion = (settings.backgroundVersion % 1_000_000) + 1
                settings.backgroundStyle = BackgroundStyle.PHOTO
            }
        }
    }
    fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    val version = settings.backgroundVersion
    val theme = settings.theme
    val style = settings.backgroundStyle
    val photo = rememberBackgroundPhoto(file, version, shown = style == BackgroundStyle.PHOTO)

    Section("Background") {
        val styles = listOf(BackgroundStyle.PEARL to "Pearl", BackgroundStyle.PHOTO to "Photo", BackgroundStyle.NONE to "None")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            styles.forEachIndexed { i, (value, label) ->
                SegmentedButton(
                    selected = style == value,
                    onClick = {
                        // Photo with no photo yet goes straight to the picker.
                        if (value == BackgroundStyle.PHOTO && (version == 0 || !file.exists())) pick() else settings.backgroundStyle = value
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, styles.size),
                ) { Text(label) }
            }
        }
        if (style == BackgroundStyle.PEARL || photo != null) {
            // The background as it looks behind the terminal at the chosen strength.
            val strength = if (photo != null) settings.backgroundOpacity else settings.pearlStrength
            Box(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().aspectRatio(0.9f)
                    .clip(MaterialTheme.shapes.medium).background(Color(theme.background)),
            ) {
                if (photo != null) {
                    Image(photo, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alpha = strength)
                } else {
                    PearlBackdrop(theme, strength, Modifier.matchParentSize())
                }
                Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                    Text(buildAnnotatedString {
                        withStyle(SpanStyle(color = Color(theme.ansi[4]), fontWeight = FontWeight.Bold)) { append("projects") }
                        withStyle(SpanStyle(color = Color(theme.foreground))) { append("# ") }
                        withStyle(SpanStyle(color = Color(theme.ansi[6]))) { append("ls") }
                    }, style = mono)
                    Text("notes.txt  run.sh", style = mono, color = Color(theme.foreground))
                }
            }
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Strength", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${(strength * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                SettingSlider(
                    value = strength,
                    onValueChange = {
                        val v = (it * 20).roundToInt() / 20f // 5% steps, without tick marks
                        if (photo != null) settings.backgroundOpacity = v else settings.pearlStrength = v
                    },
                    valueRange = 0.05f..1f,
                )
            }
        }
        if (photo != null) {
            ActionRow("Choose another photo") { pick() }
            ActionRow("Remove photo") {
                settings.backgroundStyle = BackgroundStyle.PEARL
                settings.backgroundVersion = 0
                file.delete()
            }
        } else if (failed) {
            BodyText("That image could not be opened.")
        }
    }
}
