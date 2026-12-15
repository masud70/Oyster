package app.oyster.terminal

import android.app.Application
import app.oyster.terminal.runtime.RootfsInstaller
import app.oyster.terminal.vault.SecretStore
import app.oyster.terminal.vault.SshKeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

class OysterApp : Application() {
    val scope = CoroutineScope(SupervisorJob())
    lateinit var paths: AppPaths private set
    lateinit var settings: Settings private set
    lateinit var installer: RootfsInstaller private set
    val sshKeys by lazy { SshKeyStore() }
    val secrets by lazy { SecretStore(paths.vault) }

    override fun onCreate() {
        super.onCreate()
        paths = AppPaths(this).also { it.ensureDirs() }
        settings = Settings(this)
        installer = RootfsInstaller(this, paths, scope)
        Notifications.createChannels(this)
        applyTerminalColors()
        settings.writePromptStyle(paths)
    }

    private fun applyTerminalColors() = TerminalThemes.apply(settings.theme)
}
