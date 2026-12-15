package app.oyster.terminal.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private class Notice(val name: String, val license: String, val source: String, val note: String? = null)

private val NOTICES = listOf(
    Notice(
        "Oyster", "GNU General Public License v3.0",
        "https://github.com/masud70/Oyster",
        "This app. Its source code and the licence text are at the link.",
    ),
    Notice(
        "Terminal emulator and view (from Termux)", "Apache License 2.0",
        "https://github.com/termux/termux-app",
        "Based on Jack Palevich's Android Terminal Emulator.",
    ),
    Notice(
        "PRoot (Termux build)", "GNU General Public License v2.0",
        "https://github.com/termux/proot",
        "Termux's build (proot 5.1.107.105 from packages.termux.dev), run as a separate program. "+
            "Only its library names and search path were changed, with patchelf; the program code is unchanged.",
    ),
    Notice("talloc", "GNU Lesser General Public License v3.0", "https://talloc.samba.org", "Used by PRoot."),
    Notice("libandroid-shmem", "BSD 3-Clause License", "https://github.com/termux/libandroid-shmem", "Used by PRoot."),
    Notice(
        "Debian GNU/Linux", "Various free software licences",
        "https://www.debian.org/legal/licenses/",
        "Downloaded if you install it, from Debian's official images; each package's licence is in " +
            "/usr/share/doc inside Debian.",
    ),
    Notice(
        "Ubuntu", "Various free software licences",
        "https://ubuntu.com/legal/intellectual-property-policy",
        "Downloaded if you install it, from Ubuntu's official base images; each package's licence is in " +
            "/usr/share/doc inside Ubuntu. Ubuntu is a registered trademark of Canonical Ltd.",
    ),
    Notice(
        "Fedora", "Various free software licences",
        "https://docs.fedoraproject.org/en-US/legal/",
        "Downloaded if you install it, from Fedora's official container image; each package's licence is in " +
            "/usr/share/licenses inside Fedora. Fedora is a trademark of Red Hat, Inc.",
    ),
    Notice(
        "Alpine Linux", "Various free software licences",
        "https://alpinelinux.org",
        "Downloaded if you install it, from Alpine's official mini root filesystem. BusyBox is GPL-2.0 and " +
            "musl is MIT; every package's licence is listed at pkgs.alpinelinux.org.",
    ),
    Notice(
        "Dracula, Tokyo Night, Catppuccin and Gruvbox themes", "MIT License",
        "draculatheme.com · github.com/enkia/tokyo-night-vscode-theme · catppuccin.com · github.com/morhetz/gruvbox",
        "Colour palettes used in Appearance.",
    ),
    Notice("Apache Commons Compress", "Apache License 2.0", "https://commons.apache.org/proper/commons-compress/"),
    Notice("AndroidX and Jetpack Compose", "Apache License 2.0", "https://developer.android.com/jetpack/androidx"),
    Notice("Kotlin and kotlinx.coroutines", "Apache License 2.0", "https://kotlinlang.org"),
)

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    SubScreen("Open-source licences", onBack) {
        for (n in NOTICES) {
            Section(n.name) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(n.license, style = MaterialTheme.typography.bodyLarge)
                    Text(n.source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    if (n.note != null) {
                        Text(n.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
