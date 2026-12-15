package app.oyster.terminal.ui

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.oyster.terminal.OysterApp
import app.oyster.terminal.vault.SecretStore
import app.oyster.terminal.vault.SshKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VaultScreen(app: OysterApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val secure = remember { context.getSystemService(KeyguardManager::class.java).isDeviceSecure }
    var unlocked by remember { mutableStateOf(!secure) }
    var authError by remember { mutableStateOf<String?>(null) }

    fun authenticate() {
        authError = null
        val prompt = BiometricPrompt(
            activity, ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked = true }
                override fun onAuthenticationError(code: Int, message: CharSequence) { authError = message.toString() }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Open the key vault")
                .setSubtitle("Confirm it's you")
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
                .build(),
        )
    }

    LaunchedEffect(Unit) { if (!unlocked) authenticate() }

    SubScreen("Key vault", onBack) {
        if (!unlocked) {
            Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(OysterIcons.Key, contentDescription = null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("The vault is locked", style = MaterialTheme.typography.titleMedium)
                authError?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = { authenticate() }) { Text("Unlock") }
            }
        } else {
            VaultContent(app, secure)
        }
    }
}

@Composable
private fun VaultContent(app: OysterApp, secure: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var keys by remember { mutableStateOf<List<SshKeyStore.SshKey>>(emptyList()) }
    var secretNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var dialog by remember { mutableStateOf<VaultDialog?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf<CharArray?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(version) {
        val (k, s) = withContext(Dispatchers.IO) {
            runCatching { app.sshKeys.list() }.getOrDefault(emptyList()) to
                runCatching { app.secrets.names() }.getOrDefault(emptyList())
        }
        keys = k
        secretNames = s
    }

    fun work(label: String, block: suspend () -> String?) {
        busy = label
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: CancellationException) {
                throw e // left the screen: nothing to report
            } catch (e: Exception) {
                e.message ?: "Something went wrong."
            }
            busy = null
            version++
            if (message != null) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pass = pendingExport
        pendingExport = null
        if (uri != null && pass != null) {
            work("Encrypting") {
                val data = try { app.secrets.export(pass) } finally { pass.fill('\u0000') }
                context.contentResolver.openOutputStream(uri)?.use { it.write(data) } ?: error("Cannot write that file.")
                "Secrets exported. Keep the file and passphrase safe."
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            dialog = VaultDialog.ImportPassphrase
        }
    }

    BodyText(
        "SSH keys are created inside your phone's secure hardware and can never be copied out, not even by " +
            "Oyster. Linux uses them through the SSH agent, so ssh and git work without key files.\n\n" +
            "Secrets are encrypted and stored outside Linux, where rm can't reach them. Commands read them with " +
            "oy vault get NAME.",
    )
    if (!secure) {
        Text(
            "Your phone has no screen lock, so anyone holding it can open the vault. Set a screen lock in Android settings.",
            Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    busy?.let { Progress(it) }

    Section("SSH keys") {
        if (keys.isEmpty()) BodyText("No keys yet.")
        keys.forEachIndexed { i, key ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, bottom = 4.dp, end = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(key.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            key.type.label + if (key.hardwareBacked) " · secure hardware" else " · software key store",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { copy(context, "SSH public key", key.publicLine, sensitive = false) }) {
                        Icon(OysterIcons.Copy, contentDescription = "Copy public key of ${key.name}", Modifier.size(20.dp))
                    }
                    IconButton(onClick = { dialog = VaultDialog.DeleteKey(key) }) {
                        Icon(OysterIcons.Trash, contentDescription = "Delete ${key.name}", Modifier.size(20.dp))
                    }
                }
                Text(
                    key.fingerprint,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ActionRow("New SSH key", "Then copy its public key to GitHub, a server's authorized_keys, …") {
            dialog = VaultDialog.NewKey
        }
    }

    Section("Secrets") {
        if (secretNames.isEmpty()) BodyText("No secrets yet.")
        secretNames.forEachIndexed { i, name ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                IconButton(onClick = {
                    work("Reading") { app.secrets.get(name)?.let { copy(context, name, it, sensitive = true) }; null }
                }) { Icon(OysterIcons.Copy, contentDescription = "Copy value of $name", Modifier.size(20.dp)) }
                IconButton(onClick = { dialog = VaultDialog.EditSecret(name) }) {
                    Icon(OysterIcons.Edit, contentDescription = "Change $name", Modifier.size(20.dp))
                }
                IconButton(onClick = { dialog = VaultDialog.DeleteSecret(name) }) {
                    Icon(OysterIcons.Trash, contentDescription = "Delete $name", Modifier.size(20.dp))
                }
            }
        }
        ActionRow("Add secret", "An API token, password or other value") { dialog = VaultDialog.EditSecret(null) }
    }

    Section("Back up secrets") {
        BodyText(
            "Uninstalling Oyster or clearing its storage erases the vault. Export your secrets to a file protected " +
                "by a passphrase. SSH keys can't be exported; if you lose them, make new ones and add their public keys again.",
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { dialog = VaultDialog.ExportPassphrase }, enabled = secretNames.isNotEmpty()) { Text("Export") }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("Import") }
        }
    }

    when (val d = dialog) {
        null -> Unit
        VaultDialog.NewKey -> NewKeyDialog(onDismiss = { dialog = null }) { name, type ->
            dialog = null
            work("Creating key") { app.sshKeys.generate(name, type); "Key \"$name\" created." }
        }
        is VaultDialog.DeleteKey -> ConfirmDialog(
            "Delete \"${d.key.name}\"?",
            "The private key is destroyed and cannot be recovered. Servers that trust it will no longer accept it.",
            "Delete",
            destructive = true,
            onDismiss = { dialog = null },
        ) {
            dialog = null
            work("Deleting") { app.sshKeys.delete(d.key.alias); null }
        }
        is VaultDialog.EditSecret -> SecretDialog(d.name, onDismiss = { dialog = null }) { name, value ->
            dialog = null
            work("Saving") {
                app.secrets.put(name, value)
                if (d.name != null && d.name != name.trim()) app.secrets.remove(d.name)
                null
            }
        }
        is VaultDialog.DeleteSecret -> ConfirmDialog(
            "Delete \"${d.name}\"?", "This cannot be undone.", "Delete", destructive = true, onDismiss = { dialog = null },
        ) {
            dialog = null
            work("Deleting") { app.secrets.remove(d.name); null }
        }
        VaultDialog.ExportPassphrase -> PassphraseDialog(confirm = true, onDismiss = { dialog = null }) { pass ->
            dialog = null
            pendingExport = pass
            exportLauncher.launch("oyster-secrets.bin")
        }
        VaultDialog.ImportPassphrase -> PassphraseDialog(confirm = false, onDismiss = { dialog = null; pendingImportUri = null }) { pass ->
            dialog = null
            val uri = pendingImportUri ?: return@PassphraseDialog
            pendingImportUri = null
            work("Decrypting") {
                val data = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: run { pass.fill('\u0000'); error("Cannot read that file.") }
                val n = try { app.secrets.import(data, pass) } finally { pass.fill('\u0000') }
                "Imported $n secret" + if (n == 1) "." else "s."
            }
        }
    }
}

private sealed interface VaultDialog {
    data object NewKey : VaultDialog
    data class DeleteKey(val key: SshKeyStore.SshKey) : VaultDialog
    data class EditSecret(val name: String?) : VaultDialog
    data class DeleteSecret(val name: String) : VaultDialog
    data object ExportPassphrase : VaultDialog
    data object ImportPassphrase : VaultDialog
}

private fun copy(context: Context, label: String, text: String, sensitive: Boolean) {
    val clip = ClipData.newPlainText(label, text)
    if (sensitive && Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    }
    ContextCompat.getMainExecutor(context).execute {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun NewKeyDialog(onDismiss: () -> Unit, onCreate: (String, SshKeyStore.Type) -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(SshKeyStore.Type.ECDSA) }
    val valid = SshKeyStore.NAME_PATTERN.matches(name.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New SSH key") },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name, e.g. github") },
                    singleLine = true, isError = name.isNotEmpty() && !valid,
                    supportingText = { Text("Letters, numbers, dots, dashes and underscores") },
                )
                for (t in SshKeyStore.Type.entries) {
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = type == t, role = Role.RadioButton) { type = t },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = type == t, onClick = null)
                        Column(Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp)) {
                            Text(t.label)
                            Text(
                                if (t == SshKeyStore.Type.ECDSA) "Recommended. Works with GitHub, GitLab and OpenSSH." else "For older servers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.trim(), type) }, enabled = valid) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SecretDialog(existing: String?, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf(existing ?: "") }
    var value by remember { mutableStateOf("") }
    val valid = SecretStore.NAME_PATTERN.matches(name.trim()) && value.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add secret" else "Change \"$existing\"") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name, e.g. GITHUB_TOKEN") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                PasswordField(value, { value = it }, if (existing == null) "Value" else "New value")
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, value) }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PassphraseDialog(confirm: Boolean, onDismiss: () -> Unit, onDone: (CharArray) -> Unit) {
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val valid = pass.length >= 8 && (!confirm || pass == again)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (confirm) "Choose a passphrase" else "Enter the passphrase") },
        text = {
            Column {
                PasswordField(pass, { pass = it }, "Passphrase (8+ characters)")
                if (confirm) {
                    Spacer(Modifier.height(8.dp))
                    PasswordField(again, { again = it }, "Repeat passphrase", isError = again.isNotEmpty() && again != pass)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDone(pass.toCharArray()) }, enabled = valid) { Text("Continue") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * A hidden-text field for secrets: it blocks copying, and the password keyboard type asks
 * the keyboard not to suggest or learn what is typed. (Material's SecureTextField does the
 * same but adds a second text-input stack, about 80 KB, to the APK.)
 */
@Suppress("DEPRECATION")
@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String, isError: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    )
}
