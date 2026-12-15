package app.oyster.terminal

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import app.oyster.terminal.runtime.Distro
import app.oyster.terminal.runtime.ShellKind
import app.oyster.terminal.session.TerminalService
import app.oyster.terminal.ui.AboutScreen
import app.oyster.terminal.ui.AppearanceScreen
import app.oyster.terminal.ui.LicensesScreen
import app.oyster.terminal.ui.OysterTheme
import app.oyster.terminal.ui.SettingsScreen
import app.oyster.terminal.ui.SetupScreen
import app.oyster.terminal.ui.TerminalController
import app.oyster.terminal.ui.TerminalScreen
import app.oyster.terminal.ui.VaultScreen
import app.oyster.terminal.ui.rememberRestoreLauncher

private enum class Screen { Terminal, Setup, Settings, Appearance, Vault, About, Licenses }

class MainActivity : FragmentActivity() {
    private val app get() = application as OysterApp
    private var service by mutableStateOf<TerminalService?>(null)
    private var killedSession by mutableStateOf<String?>(null)
    private lateinit var controller: TerminalController

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // Bound for the activity's whole life, so screens (and the result
    // launchers they own) stay composed while a picker or another app is
    // in front. Only the UI callbacks follow onStart/onStop.
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val s = (binder as TerminalService.LocalBinder).service
            service = s
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) attach(s)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            controller.service = null
            service = null
        }
    }

    private fun attach(s: TerminalService) {
        s.uiClient = controller
        s.onSessionKilled = { killedSession = it.label }
        controller.service = s
        // Output that arrived while stopped was not drawn.
        controller.view?.onScreenUpdated()
    }

    private fun detach(s: TerminalService) {
        if (s.uiClient === controller) s.uiClient = null
        s.onSessionKilled = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        controller = TerminalController(this, app.settings)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        bindService(Intent(this, TerminalService::class.java), connection, Context.BIND_AUTO_CREATE)
        setContent { OysterTheme(app.settings.theme) { Root() } }
    }

    override fun onStart() {
        super.onStart()
        service?.let(::attach)
        controller.setForeground(true)
    }

    override fun onStop() {
        service?.let(::detach)
        controller.setForeground(false)
        super.onStop()
    }

    override fun onDestroy() {
        service?.let(::detach)
        unbindService(connection)
        controller.service = null
        service = null
        super.onDestroy()
    }

    @Composable
    private fun Root() {
        // Linux systems that are installed; checked again whenever an install job changes state.
        var installed by remember { mutableStateOf(app.paths.installedDistros) }
        var screen by rememberSaveable {
            mutableStateOf(if (installed.isNotEmpty()) Screen.Terminal else Screen.Setup)
        }
        // Which system the setup screen offers first, and where it returns to.
        var setupChoice by rememberSaveable { mutableStateOf<Distro?>(null) }
        var setupFrom by rememberSaveable { mutableStateOf(Screen.Terminal) }
        fun openSetup(distro: Distro?) {
            setupChoice = distro
            setupFrom = if (screen == Screen.Setup) Screen.Terminal else screen
            screen = Screen.Setup
        }
        val svc = service
        if (svc == null) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
            return
        }
        val installState by app.installer.state.collectAsState()
        val installTarget by app.installer.target.collectAsState()
        val replacing by app.installer.replacing.collectAsState()

        LaunchedEffect(installState) { installed = app.paths.installedDistros }
        // At launch, open the Linux system used last.
        LaunchedEffect(installed.isNotEmpty()) {
            if (installed.isNotEmpty() && svc.sessions.isEmpty()) {
                val last = Distro.byId(app.settings.lastLinux)?.takeIf { it in installed }
                svc.createSession(ShellKind.Linux(last ?: installed.first()))
            }
        }
        val restore = rememberRestoreLauncher(app, svc)

        // Theme and cursor changes apply to open sessions too.
        val theme = app.settings.theme
        LaunchedEffect(theme) { // the instance changes when a custom theme is edited
            TerminalThemes.apply(theme, svc.sessions.map { it.terminal.emulator })
            controller.view?.invalidate()
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !theme.dark
                isAppearanceLightNavigationBars = !theme.dark
            }
        }
        val promptPath = app.settings.promptPath
        val promptShowsUser = app.settings.promptShowsUser
        LaunchedEffect(promptPath, promptShowsUser) { app.settings.writePromptStyle(app.paths) }
        val cursorStyle = app.settings.cursorStyle
        LaunchedEffect(cursorStyle) {
            svc.sessions.forEach { it.terminal.emulator?.setCursorStyle() }
            controller.view?.invalidate()
        }

        // The keyboard belongs to the terminal: don't leave it covering other screens.
        LaunchedEffect(screen) {
            if (screen != Screen.Terminal) {
                WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
            }
        }

        if (screen != Screen.Terminal) BackHandler {
            screen = when (screen) {
                Screen.Licenses -> Screen.About
                Screen.Setup -> setupFrom
                else -> Screen.Terminal
            }
        }

        Box(Modifier.fillMaxSize()) {
            when (screen) {
                Screen.Setup -> SetupScreen(
                    state = installState,
                    target = installTarget,
                    choices = Distro.entries.filter { it !in installed },
                    initial = setupChoice,
                    firstRun = installed.isEmpty() && svc.sessions.isEmpty(),
                    onMeteredNetwork = app.installer.isOnMeteredNetwork(),
                    onInstall = { distro -> app.installer.install(distro) },
                    onRestore = { distro -> restore(distro) },
                    onSkip = {
                        if (svc.sessions.isEmpty()) svc.createSession(ShellKind.Android)
                        screen = setupFrom
                    },
                    onDone = {
                        val done = installTarget
                        app.installer.reset()
                        installed = app.paths.installedDistros
                        if (done != null && done in installed) {
                            svc.ensureSession(ShellKind.Linux(done))
                            screen = Screen.Terminal
                        }
                    },
                )
                Screen.Terminal -> TerminalScreen(
                    service = svc,
                    controller = controller,
                    settings = app.settings,
                    // A system being replaced has no files to start a session from.
                    linuxSystems = installed.filter { it != replacing },
                    canInstallMore = installed.size < Distro.entries.size,
                    backgroundImage = app.paths.backgroundImage,
                    onInstallLinux = { openSetup(null) },
                    onOpenAppearance = { screen = Screen.Appearance },
                    onOpenVault = { screen = Screen.Vault },
                    onOpenSettings = { screen = Screen.Settings },
                    onOpenAbout = { screen = Screen.About },
                )
                Screen.Settings -> SettingsScreen(
                    app = app,
                    service = svc,
                    installState = installState,
                    installTarget = installTarget,
                    installed = installed,
                    onRestore = { distro -> restore(distro) },
                    onBack = { screen = Screen.Terminal },
                    onInstall = { distro -> openSetup(distro) },
                    onReinstall = { distro ->
                        app.installer.reset()
                        app.installer.uninstall(distro)
                        openSetup(distro)
                    },
                )
                Screen.Appearance -> AppearanceScreen(app.settings, app.paths.backgroundImage, onBack = { screen = Screen.Terminal })
                Screen.Vault -> VaultScreen(app, onBack = { screen = Screen.Terminal })
                Screen.About -> AboutScreen(onBack = { screen = Screen.Terminal }, onOpenLicenses = { screen = Screen.Licenses })
                Screen.Licenses -> LicensesScreen(onBack = { screen = Screen.About })
            }
        }

        killedSession?.let { label ->
            AlertDialog(
                onDismissRequest = { killedSession = null },
                title = { Text("Android stopped $label") },
                text = {
                    Text(
                        "Android ended it (signal 9). On Android 12+ this is its background process limit. " +
                            "Settings > Background has the fix.",
                    )
                },
                confirmButton = { TextButton(onClick = { killedSession = null; screen = Screen.Settings }) { Text("Open settings") } },
                dismissButton = { TextButton(onClick = { killedSession = null }) { Text("OK") } },
            )
        }
    }
}
