package app.oyster.terminal.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.oyster.terminal.runtime.Distro
import app.oyster.terminal.runtime.InstallState

@Composable
fun SetupScreen(
    state: InstallState,
    /** The system the installer is working on, if any. */
    target: Distro?,
    /** Systems that can be installed (those not installed yet). */
    choices: List<Distro>,
    initial: Distro?,
    /** Nothing is open yet: skipping opens an Android session. */
    firstRun: Boolean,
    onMeteredNetwork: Boolean,
    onInstall: (Distro) -> Unit,
    onRestore: (Distro) -> Unit,
    onSkip: () -> Unit,
    onDone: () -> Unit,
) {
    LaunchedEffect(state) { if (state is InstallState.Done) onDone() }
    var chosen by rememberSaveable(choices) { mutableStateOf(initial?.takeIf { it in choices } ?: choices.firstOrNull()) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            OysterMark(if (firstRun) 96.dp else 64.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                if (firstRun) "Oyster" else "Add a Linux system",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (firstRun) {
                Text(
                    "A Linux terminal for your phone",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(28.dp))
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val pick = chosen
                when (state) {
                    InstallState.Idle, is InstallState.Failed, InstallState.Done -> if (pick == null) {
                        BodyText("Every Linux system Oyster offers is installed.")
                        Spacer(Modifier.height(16.dp))
                        TextButton(onClick = onSkip) { Text("Back") }
                    } else {
                        Text(
                            "Choose a Linux system. Oyster runs it inside the app, so you can install git, " +
                                "Python, ssh and thousands of other tools. Nothing outside the app is changed.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(20.dp))
                        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (distro in choices) DistroChoice(distro, distro == pick) { chosen = distro }
                        }
                        if (onMeteredNetwork) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "You're on mobile data. The download is ${pick.downloadMb} MB.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (state is InstallState.Failed) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = { onInstall(pick) }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (state is InstallState.Failed && target == pick) "Try again" else "Download and install")
                        }
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = { onRestore(pick) }) { Text("Restore a backup instead") }
                        TextButton(onClick = onSkip) { Text(if (firstRun) "Use Android for now" else "Cancel") }
                    }
                    is InstallState.Downloading -> Progress(
                        "${target?.shortName ?: "Linux"}: downloading %.1f of %.1f MB".format(state.bytes / 1e6, state.total / 1e6),
                        fraction = state.bytes.toFloat() / state.total,
                    )
                    InstallState.Verifying -> Progress("Checking the download")
                    is InstallState.Unpacking -> Progress("${state.label}: ${state.entries} files")
                    InstallState.Configuring -> Progress("Setting up ${target?.shortName ?: "Linux"}")
                }
            }
        }
    }
}

@Composable
private fun DistroChoice(distro: Distro, selected: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(distro.fullName, style = MaterialTheme.typography.titleMedium)
            Text(distro.summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Text(
                "${distro.downloadMb} MB download · about ${distro.installedMb} MB installed",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun Progress(label: String, fraction: Float? = null) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
