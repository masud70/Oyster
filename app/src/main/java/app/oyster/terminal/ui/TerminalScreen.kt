package app.oyster.terminal.ui

import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.oyster.terminal.BackgroundStyle
import app.oyster.terminal.Settings
import app.oyster.terminal.runtime.Distro
import app.oyster.terminal.runtime.ShellKind
import app.oyster.terminal.session.OysterSession
import app.oyster.terminal.session.TerminalService
import com.termux.view.TerminalView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun TerminalScreen(
    service: TerminalService,
    controller: TerminalController,
    settings: Settings,
    /** Installed Linux systems that sessions can start in now. */
    linuxSystems: List<Distro>,
    canInstallMore: Boolean,
    backgroundImage: File,
    onInstallLinux: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val current = service.current
    val colors = MaterialTheme.colorScheme

    fun closeDrawer() = scope.launch { drawerState.close() }
    fun newSession(kind: ShellKind) {
        service.createSession(kind)
        closeDrawer()
    }

    // Closing a running session ends whatever runs in it, so ask first; an ended one just goes.
    var closing by remember { mutableStateOf<OysterSession?>(null) }
    fun requestClose(session: OysterSession) {
        if (session.running) closing = session else service.close(session)
    }
    closing?.let { session ->
        ConfirmDialog(
            title = "Close ${session.label}?",
            text = "Anything still running in it will stop.",
            confirmLabel = "Close",
            destructive = true,
            onDismiss = { closing = null },
            onConfirm = { closing = null; service.close(session) },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = colors.surfaceContainerLow,
                modifier = Modifier.width(300.dp),
            ) {
                Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OysterMark(36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Oyster", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (linuxSystems.isEmpty()) "No Linux system installed"
                                else linuxSystems.joinToString(" · ") { it.shortName },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    DrawerLabel("Sessions")
                    service.sessions.forEachIndexed { index, session ->
                        SessionItem(
                            session = session,
                            selected = index == service.currentIndex,
                            onSelect = { service.select(session); closeDrawer() },
                            onClose = { requestClose(session) },
                        )
                    }
                    var drawerMenu by remember { mutableStateOf(false) }
                    Box {
                        DrawerItem(OysterIcons.Add, "New session") { drawerMenu = true }
                        NewSessionMenu(
                            expanded = drawerMenu,
                            onDismiss = { drawerMenu = false },
                            linuxSystems = linuxSystems,
                            canInstallMore = canInstallMore,
                            onNew = ::newSession,
                            onInstallLinux = { closeDrawer(); onInstallLinux() },
                            offset = DpOffset(28.dp, 0.dp),
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp, horizontal = 28.dp), color = colors.outlineVariant)
                    DrawerItem(OysterIcons.Palette, "Appearance") { closeDrawer(); onOpenAppearance() }
                    DrawerItem(OysterIcons.Key, "Key vault") { closeDrawer(); onOpenVault() }
                    DrawerItem(OysterIcons.Settings, "Settings") { closeDrawer(); onOpenSettings() }
                    DrawerItem(OysterIcons.Info, "About") { closeDrawer(); onOpenAbout() }
                }
            }
        },
    ) {
        // Bars and keys use a raised tone so they stand apart from the terminal itself.
        Column(Modifier.fillMaxSize().background(colors.surfaceContainer).safeDrawingPadding()) {
          CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            TopBar(
                service = service,
                onMenu = {
                    controller.hideKeyboard()
                    scope.launch { drawerState.open() }
                },
                linuxSystems = linuxSystems,
                canInstallMore = canInstallMore,
                onNew = ::newSession,
                onInstallLinux = onInstallLinux,
                onClose = ::requestClose,
            )
            HorizontalDivider(color = colors.outlineVariant)
            Box(Modifier.weight(1f).fillMaxWidth().background(colors.background)) {
                val style = settings.backgroundStyle
                val photo = rememberBackgroundPhoto(
                    backgroundImage, settings.backgroundVersion, shown = style == BackgroundStyle.PHOTO,
                )
                if (style == BackgroundStyle.PEARL) {
                    PearlBackdrop(settings.theme, settings.pearlStrength, Modifier.matchParentSize())
                }
                photo?.let {
                    Image(
                        it, contentDescription = null, Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop, alpha = settings.backgroundOpacity,
                    )
                }
                val seeThrough = style == BackgroundStyle.PEARL || photo != null
                if (current == null) {
                    EmptyState(linuxSystems, onNew = ::newSession, onInstall = onInstallLinux)
                } else {
                    val fontSize = settings.fontSizeSp
                    val keepOn = settings.keepScreenOn
                    val atBottom = settings.promptAtBottom
                    // With a background, cells in the default colour are left clear so it shows through.
                    val background = if (seeThrough) android.graphics.Color.TRANSPARENT else colors.background.toArgb()
                    AndroidView(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                        factory = { context ->
                            TerminalView(context, null).apply {
                                setTerminalViewClient(controller)
                                isFocusable = true
                                isFocusableInTouchMode = true
                                controller.view = this
                                // Creates the renderer (monospace); must come before anything that uses it.
                                controller.applyFontSize()
                                tag = fontSize
                            }
                        },
                        update = { view ->
                            if (view.currentSession !== current.terminal) {
                                view.attachSession(current.terminal)
                                // After layout, so focus (and hardware-keyboard input) lands on the terminal.
                                view.post { view.requestFocus() }
                            }
                            view.keepScreenOn = keepOn
                            view.setBottomAnchored(atBottom)
                            view.setBackgroundColor(background)
                            if (view.tag != fontSize) {
                                view.tag = fontSize
                                controller.applyFontSize()
                            }
                        },
                        onRelease = { view -> if (controller.view === view) controller.view = null },
                    )
                }
            }
            if (settings.extraKeys && current != null) {
                HorizontalDivider(color = colors.outlineVariant)
                ExtraKeys(controller)
            }
          }
        }
    }
}

@Composable
private fun TopBar(
    service: TerminalService,
    onMenu: () -> Unit,
    linuxSystems: List<Distro>,
    canInstallMore: Boolean,
    onNew: (ShellKind) -> Unit,
    onInstallLinux: () -> Unit,
    onClose: (OysterSession) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tabs = rememberLazyListState()
    LaunchedEffect(service.currentIndex, service.sessions.size) {
        if (service.currentIndex >= 0) tabs.animateScrollToItem(service.currentIndex)
    }
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onMenu) {
            Icon(OysterIcons.Menu, contentDescription = "Sessions and menu", tint = colors.onSurfaceVariant)
        }
        LazyRow(
            Modifier.weight(1f),
            state = tabs,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(service.sessions, key = { _, s -> "${s.kind.label} ${s.number}" }) { index, session ->
                SessionTab(
                    session,
                    selected = index == service.currentIndex,
                    onClick = { service.select(session) },
                    onClose = { onClose(session) },
                )
            }
        }
        if (service.current != null) {
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(OysterIcons.Add, contentDescription = "New session", tint = colors.onSurfaceVariant)
                }
                NewSessionMenu(
                    expanded = menu,
                    onDismiss = { menu = false },
                    linuxSystems = linuxSystems,
                    canInstallMore = canInstallMore,
                    onNew = onNew,
                    onInstallLinux = onInstallLinux,
                )
            }
        }
    }
}

@Composable
private fun SessionTab(session: OysterSession, selected: Boolean, onClick: () -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val running = session.running
    Row(
        Modifier
            .clip(SessionShape)
            .background(if (selected) colors.surfaceContainerHighest else Color.Transparent)
            .then(if (selected) Modifier else Modifier.border(1.dp, colors.outlineVariant, SessionShape))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A session is running unless it says otherwise, so only "ended" is shown.
        Text(
            session.label + if (running) "" else " (ended)",
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !running -> colors.outline
                selected -> colors.onSurface
                else -> colors.onSurfaceVariant
            },
            maxLines = 1,
        )
        Box(
            Modifier
                .padding(start = 2.dp)
                .size(32.dp)
                .clip(SessionShape)
                .clickable(role = Role.Button, onClick = onClose)
                .semantics { contentDescription = "Close ${session.label}" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(OysterIcons.Close, contentDescription = null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
        }
    }
}

/** Lets the person pick which kind of session to open: an installed Linux system or Android. */
@Composable
private fun NewSessionMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    linuxSystems: List<Distro>,
    canInstallMore: Boolean,
    onNew: (ShellKind) -> Unit,
    onInstallLinux: () -> Unit,
    offset: DpOffset = DpOffset.Zero,
) {
    @Composable
    fun Item(label: String, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, Modifier.size(20.dp)) },
        onClick = { onDismiss(); action() },
    )
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, offset = offset, shape = SessionShape) {
        for (distro in linuxSystems) Item(distro.label, OysterIcons.Package) { onNew(ShellKind.Linux(distro)) }
        Item("Android", OysterIcons.Phone) { onNew(ShellKind.Android) }
        when {
            linuxSystems.isEmpty() -> Item("Install Linux", OysterIcons.Add, onInstallLinux)
            canInstallMore -> Item("Install another Linux", OysterIcons.Add, onInstallLinux)
        }
    }
}

/** Sessions are drawn as rectangles with only slightly rounded corners. */
private val SessionShape = RoundedCornerShape(4.dp)

@Composable
private fun SessionItem(session: OysterSession, selected: Boolean, onSelect: () -> Unit, onClose: () -> Unit) {
    NavigationDrawerItem(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .then(if (selected) Modifier else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, SessionShape)),
        icon = {
            Icon(
                if (session.kind is ShellKind.Linux) OysterIcons.Package else OysterIcons.Phone,
                contentDescription = null,
                Modifier.size(20.dp),
            )
        },
        label = {
            Column {
                Text(session.label, maxLines = 1)
                // Running is the normal state, so the second line shows only a title or "Ended".
                val sub = if (!session.running) "Ended"
                    else session.title?.takeIf { it.isNotBlank() }
                if (sub != null) {
                    Text(
                        sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        selected = selected,
        onClick = onSelect,
        shape = SessionShape,
        colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
        badge = {
            IconButton(onClick = onClose, Modifier.size(32.dp)) {
                Icon(OysterIcons.Close, contentDescription = "Close ${session.label}", Modifier.size(16.dp))
            }
        },
    )
}

@Composable
private fun DrawerItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    NavigationDrawerItem(
        modifier = Modifier.padding(horizontal = 12.dp),
        icon = { Icon(icon, contentDescription = null, Modifier.size(20.dp)) },
        label = { Text(label) },
        selected = false,
        onClick = onClick,
    )
}

@Composable
private fun DrawerLabel(text: String) {
    Text(
        text,
        Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun EmptyState(linuxSystems: List<Distro>, onNew: (ShellKind) -> Unit, onInstall: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OysterMark(72.dp)
        Spacer(Modifier.height(20.dp))
        Text("No sessions open", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(20.dp))
        if (linuxSystems.isEmpty()) {
            Button(onClick = onInstall) { Text("Install Linux") }
        }
        linuxSystems.forEachIndexed { i, distro ->
            val label = "New ${distro.label} session"
            if (i == 0) Button(onClick = { onNew(ShellKind.Linux(distro)) }) { Text(label) }
            else OutlinedButton(onClick = { onNew(ShellKind.Linux(distro)) }) { Text(label) }
            Spacer(Modifier.height(8.dp))
        }
        if (linuxSystems.isEmpty()) Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { onNew(ShellKind.Android) }) { Text("New Android session") }
    }
}

// ---- Extra keys ---------------------------------------------------------------------------

private sealed interface ExtraKey {
    val label: String
    val description: String
    data class Special(override val label: String, override val description: String, val keyCode: Int) : ExtraKey
    data class Typed(override val label: String, override val description: String) : ExtraKey
    data class Toggle(override val label: String, override val description: String, val isCtrl: Boolean) : ExtraKey
}

private val EXTRA_KEY_ROWS = listOf(
    listOf(
        ExtraKey.Special("ESC", "Escape", KeyEvent.KEYCODE_ESCAPE),
        ExtraKey.Typed("/", "Slash"),
        ExtraKey.Typed("-", "Dash"),
        ExtraKey.Special("HOME", "Home", KeyEvent.KEYCODE_MOVE_HOME),
        ExtraKey.Special("↑", "Up", KeyEvent.KEYCODE_DPAD_UP),
        ExtraKey.Special("END", "End", KeyEvent.KEYCODE_MOVE_END),
        ExtraKey.Special("PGUP", "Page up", KeyEvent.KEYCODE_PAGE_UP),
    ),
    listOf(
        ExtraKey.Special("TAB", "Tab", KeyEvent.KEYCODE_TAB),
        ExtraKey.Toggle("CTRL", "Control", isCtrl = true),
        ExtraKey.Toggle("ALT", "Alt", isCtrl = false),
        ExtraKey.Special("←", "Left", KeyEvent.KEYCODE_DPAD_LEFT),
        ExtraKey.Special("↓", "Down", KeyEvent.KEYCODE_DPAD_DOWN),
        ExtraKey.Special("→", "Right", KeyEvent.KEYCODE_DPAD_RIGHT),
        ExtraKey.Special("PGDN", "Page down", KeyEvent.KEYCODE_PAGE_DOWN),
    ),
)

@Composable
private fun ExtraKeys(controller: TerminalController) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            for (row in EXTRA_KEY_ROWS) {
                Row(Modifier.fillMaxWidth().height(40.dp)) {
                    for (key in row) {
                        val active = key is ExtraKey.Toggle && (if (key.isCtrl) controller.ctrl else controller.alt)
                        val repeats = key is ExtraKey.Special && key.label in setOf("↑", "↓", "←", "→", "PGUP", "PGDN")
                        val press: () -> Unit = {
                            when (key) {
                                is ExtraKey.Special -> controller.sendKey(key.keyCode)
                                is ExtraKey.Typed -> controller.sendText(key.label)
                                is ExtraKey.Toggle -> if (key.isCtrl) controller.ctrl = !controller.ctrl else controller.alt = !controller.alt
                            }
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(2.dp)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .background(if (active) colors.primary else colors.surfaceContainerHighest)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = if (key is ExtraKey.Toggle) {
                                        key.description + if (active) ", on" else ", off"
                                    } else {
                                        key.description
                                    }
                                }
                                .pointerInput(key) {
                                    awaitEachGesture {
                                        awaitFirstDown()
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        press()
                                        var repeater: Job? = null
                                        if (repeats) {
                                            repeater = scope.launch {
                                                delay(400)
                                                while (true) { press(); delay(50) }
                                            }
                                        }
                                        waitForUpOrCancellation()
                                        repeater?.cancel()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                key.label,
                                color = if (active) colors.onPrimary else colors.onSurface,
                                fontFamily = FontFamily.Monospace,
                                fontSize = if (key.label.length > 1) 12.sp else 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}
