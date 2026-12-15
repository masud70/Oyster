package app.oyster.terminal.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.oyster.terminal.BuildConfig

private const val REPO_URL = "https://github.com/masud70/Oyster"

@Composable
fun AboutScreen(onBack: () -> Unit, onOpenLicenses: () -> Unit) {
    val context = LocalContext.current
    SubScreen("About", onBack) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OysterMark(72.dp)
            Spacer(Modifier.height(12.dp))
            Text("Oyster", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Version ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Section("Help") {
            ActionRow("Support or report a problem", REPO_URL.removePrefix("https://")) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, REPO_URL.toUri()))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "No app can open links", Toast.LENGTH_SHORT).show()
                }
            }
        }
        Section("Licences") {
            InfoRow("Oyster", "GNU GPL v3.0")
            ActionRow("Open-source licences", "Software Oyster includes or downloads", onClick = onOpenLicenses)
        }
    }
}
