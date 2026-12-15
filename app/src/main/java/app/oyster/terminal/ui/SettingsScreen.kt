package app.oyster.terminal.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.oyster.terminal.BuildConfig
import app.oyster.terminal.OysterApp
import app.oyster.terminal.runtime.Distro
import app.oyster.terminal.runtime.InstallState
import app.oyster.terminal.runtime.ShellKind
import app.oyster.terminal.runtime.StorageAccess
import app.oyster.terminal.runtime.isWorking
import app.oyster.terminal.session.TerminalService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.provider.Settings as AndroidSettings

private const val PHANTOM_COMMAND = "adb shell settings put global settings_enable_monitor_phantom_procs false"

@Composable
fun SettingsScreen(
    app: OysterApp,
    service: TerminalService,
    installState: InstallState,
    /** The system the installer is working on, or last worked on. */
    installTarget: Distro?,
    installed: List<Distro>,
    onRestore: (Distro) -> Unit,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onInstall: (Distro) -> Unit,
    onReinstall: (Distro) -> Unit,
) {
    val context = LocalContext.current
    val settings = app.settings
    val installer = app.installer
    val busy = installState.isWorking

    // Re-check permissions when returning from system settings.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycle = (LocalActivity.current as LifecycleOwner).lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val storageGranted = remember(resumeTick) { StorageAccess.isGranted(context) }

    var confirm by remember { mutableStateOf<ConfirmRequest?>(null) }

    val legacyStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) settings.sharedStorage = true
    }
    var backingUp by rememberSaveable { mutableStateOf<Distro?>(null) }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) { uri ->
        val distro = backingUp ?: return@rememberLauncherForActivityResult
        backingUp = null
        if (uri != null) installer.backup(distro) { context.contentResolver.openOutputStream(uri) ?: error("Cannot write that file.") }
    }

    // Each system's size on disk, measured again after each install, backup or clean-up.
    val sizes by produceState(emptyMap<Distro, Long>(), installState, installed) {
        value = withContext(Dispatchers.IO) { installed.associateWith { installer.diskUsage(it) } }
    }

    SubScreen("Settings", onBack) {
        Section("Terminal") {
            SwitchRow("Extra keys", "Esc, Ctrl, Tab and arrows", settings.extraKeys) { settings.extraKeys = it }
            SwitchRow("Keep screen on", null, settings.keepScreenOn) { settings.keepScreenOn = it }
            SwitchRow("Vibrate on bell", null, settings.bellVibrates) { settings.bellVibrates = it }
        }

        Section("Storage") {
            SwitchRow(
                "Phone storage in Linux",
                when {
                    settings.sharedStorage && storageGranted -> "At ~/storage"
                    settings.sharedStorage -> "Needs permission. Tap to grant."
                    else -> "Off"
                },
                settings.sharedStorage && storageGranted,
            ) { on ->
                if (!on) {
                    settings.sharedStorage = false
                } else {
                    confirm = ConfirmRequest(
                        title = "Share phone storage?",
                        text = "Linux will see your shared files (Downloads, Pictures…) at ~/storage. " +
                            "Commands like rm can delete them.",
                        confirmLabel = "Allow",
                    ) {
                        if (StorageAccess.isGranted(context)) {
                            settings.sharedStorage = true
                        } else {
                            val intent = StorageAccess.settingsIntent(context)
                            if (intent != null) {
                                settings.sharedStorage = true
                                context.startActivity(intent)
                            } else {
                                legacyStorage.launch(StorageAccess.legacyPermissions)
                            }
                        }
                    }
                }
            }
        }

        Section("Background") {
            SwitchRow(
                "Wake lock",
                if (service.sessions.isEmpty()) "Open a session first" else "Keep running with the screen off",
                service.wakeLockHeld,
            ) { service.setWakeLock(it) }
            ActionRow("Battery", "Allow unrestricted use") {
                context.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
            if (Build.VERSION.SDK_INT >= 31) {
                ActionRow("Jobs ending with \"signal 9\"", "Copy the adb fix for Android's process limit") {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("adb command", PHANTOM_COMMAND))
                    Toast.makeText(context, "Copied. Run it from a computer with adb.", Toast.LENGTH_LONG).show()
                }
            }
        }

        for (distro in installed) {
            Section(distro.fullName) {
                val sessionsOpen = service.sessions.any { it.kind == ShellKind.Linux(distro) }
                val closes = if (sessionsOpen) " Its open sessions will close." else ""
                InfoRow("Storage used", sizes[distro]?.let(::formatSize) ?: "Measuring…")
                if (installTarget == distro) JobStatus(installState)
                ActionRow("Back up", "Save as .tar.gz", enabled = !busy) {
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                    installer.reset()
                    backingUp = distro
                    backupLauncher.launch("oyster-${distro.id}-$stamp.tar.gz")
                }
                ActionRow("Restore", "From a backup file", enabled = !busy) {
                    confirm = ConfirmRequest(
                        "Restore a backup?",
                        "This replaces ${distro.label} and everything in it.$closes",
                        "Choose file",
                        destructive = true,
                    ) { onRestore(distro) }
                }
                ActionRow("Free up space", "Clear ${distro.packages.command}'s package lists and cache", enabled = !busy) {
                    confirm = ConfirmRequest(
                        "Free up space?",
                        distro.packages.cacheNote,
                        "Clear",
                    ) {
                        installer.reset()
                        installer.cleanUp(distro) {
                            Toast.makeText(context, "Cleared", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                ActionRow("Reinstall", "Erase it and start fresh", enabled = !busy) {
                    confirm = ConfirmRequest(
                        "Reinstall ${distro.label}?",
                        "Everything inside ${distro.label} will be deleted. The key vault is kept.$closes",
                        "Reinstall",
                        destructive = true,
                    ) {
                        closeLinuxSessions(service, distro)
                        onReinstall(distro)
                    }
                }
                ActionRow("Remove", "Delete it and free its storage", enabled = !busy) {
                    confirm = ConfirmRequest(
                        "Remove ${distro.label}?",
                        "Everything inside ${distro.label} will be deleted. The key vault is kept.$closes",
                        "Remove",
                        destructive = true,
                    ) {
                        closeLinuxSessions(service, distro)
                        installer.reset()
                        installer.uninstall(distro)
                    }
                }
            }
        }

        val available = Distro.entries.filter { it !in installed }
        if (available.isNotEmpty()) {
            Section(if (installed.isEmpty()) "Linux" else "More Linux systems") {
                for (distro in available) {
                    ActionRow(
                        distro.fullName,
                        "${distro.summary} · ${distro.downloadMb} MB download",
                        enabled = !busy || installTarget == distro,
                    ) { onInstall(distro) }
                    if (installTarget == distro) JobStatus(installState)
                }
            }
        }

        Section("About") {
            InfoRow("Version", BuildConfig.VERSION_NAME)
            ActionRow("Open-source licences", onClick = onOpenLicenses)
        }
    }

    confirm?.let { req ->
        ConfirmDialog(req.title, req.text, req.confirmLabel, req.destructive, onDismiss = { confirm = null }) {
            confirm = null
            req.onConfirm()
        }
    }
}

/** Progress or failure of the install job, under the system it is for. */
@Composable
private fun JobStatus(state: InstallState) {
    val status = when (state) {
        is InstallState.Unpacking -> "${state.label}… ${state.entries} files"
        is InstallState.Downloading -> "Downloading %.1f of %.1f MB".format(state.bytes / 1e6, state.total / 1e6)
        InstallState.Configuring, InstallState.Verifying -> "Working…"
        is InstallState.Failed -> "Failed: ${state.message}"
        else -> return
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (state is InstallState.Failed) BodyText(status) else Progress(status)
    }
}

private fun closeLinuxSessions(service: TerminalService, distro: Distro) {
    service.sessions.filter { it.kind == ShellKind.Linux(distro) }.forEach { service.close(it) }
}

private val BACKUP_TYPES = arrayOf("application/gzip", "application/x-gzip", "application/octet-stream", "*/*")

/**
 * Picks a backup file and restores it into a Linux system, replacing what is there. Lives
 * with the app's root so both setup and settings can use it.
 */
@Composable
fun rememberRestoreLauncher(app: OysterApp, service: TerminalService): (Distro) -> Unit {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<Distro?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val distro = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (uri != null) {
            // Only once a file is chosen: cancelling the picker leaves everything as it was.
            closeLinuxSessions(service, distro)
            app.installer.restore(
                distro,
                open = { context.contentResolver.openInputStream(uri) ?: error("Cannot read that file.") },
                onRestored = { service.ensureSession(ShellKind.Linux(distro)) },
            )
        }
    }
    return { distro ->
        pending = distro
        app.installer.reset()
        launcher.launch(BACKUP_TYPES)
    }
}

private class ConfirmRequest(
    val title: String,
    val text: String,
    val confirmLabel: String,
    val destructive: Boolean = false,
    val onConfirm: () -> Unit,
)

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(Locale.US, bytes / (1L shl 30).toDouble())
    else -> "${bytes / (1L shl 20)} MB"
}
