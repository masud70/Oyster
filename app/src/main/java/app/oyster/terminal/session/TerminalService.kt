package app.oyster.terminal.session

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.oyster.terminal.Notifications
import app.oyster.terminal.OysterApp
import app.oyster.terminal.bridge.BridgeServer
import app.oyster.terminal.runtime.ShellKind
import app.oyster.terminal.runtime.ShellLauncher
import app.oyster.terminal.vault.SshAgentServer
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient

/** One terminal tab. */
class OysterSession(val kind: ShellKind, val number: Int, val terminal: TerminalSession) {
    val label: String get() = "${kind.label} $number"

    /** Compose state mirrors of the terminal's own fields, so tabs redraw when they change. */
    var running by mutableStateOf(true)
        internal set
    var title by mutableStateOf<String?>(null)
        internal set
}

/**
 * Owns the terminal sessions so they keep running when the screen is closed. Runs as a
 * foreground service (with a notification) while any session is open.
 */
class TerminalService : Service() {

    inner class LocalBinder : Binder() {
        val service: TerminalService get() = this@TerminalService
    }

    private val binder = LocalBinder()
    private val app get() = application as OysterApp

    val sessions = mutableStateListOf<OysterSession>()
    var currentIndex by mutableIntStateOf(0)
    var wakeLockHeld by mutableStateOf(false)
        private set

    /** Set by the visible activity to receive screen updates; sessions keep running without it. */
    var uiClient: TerminalSessionClient? = null

    /** Called when a session ends because Android killed it, so the UI can explain why. */
    var onSessionKilled: ((OysterSession) -> Unit)? = null

    private lateinit var bridge: BridgeServer
    private lateinit var agent: SshAgentServer
    private lateinit var launcher: ShellLauncher
    private var wakeLock: PowerManager.WakeLock? = null
    private var foreground = false

    override fun onCreate() {
        super.onCreate()
        launcher = ShellLauncher(this, app.paths, app.settings)
        bridge = BridgeServer(this, app.paths, app.secrets, app.sshKeys) { app.settings.sharedStorage }.also { it.start() }
        agent = SshAgentServer(app.paths.agentSocket, app.sshKeys)
        try {
            agent.start()
        } catch (e: Exception) {
            Log.e(TAG, "could not start the SSH agent", e)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                closeAll()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_WAKE_LOCK -> setWakeLock(!wakeLockHeld)
        }
        goForeground()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        sessions.toList().forEach { it.terminal.finishIfRunning() }
        sessions.clear()
        setWakeLock(false)
        bridge.stop()
        agent.stop()
        super.onDestroy()
    }

    val current: OysterSession? get() = sessions.getOrNull(currentIndex)

    /** Opens a session. If it cannot start (a full disk, say), says why and returns null. */
    fun createSession(kind: ShellKind): OysterSession? {
        val spec = try {
            launcher.build(kind, bridge.port, bridge.token)
        } catch (e: Exception) {
            Log.e(TAG, "could not start a ${kind.label} session", e)
            Toast.makeText(this, "Could not start ${kind.label}: ${e.message}", Toast.LENGTH_LONG).show()
            return null
        }
        // The lowest number not in use, so a fresh start is "Debian 1" again; counted per kind.
        val used = sessions.filter { it.kind == kind }.map { it.number }.toSet()
        val number = generateSequence(1) { it + 1 }.first { it !in used }
        if (kind is ShellKind.Linux) app.settings.lastLinux = kind.distro.id
        val terminal = TerminalSession(spec.executable, spec.cwd, spec.args, spec.env, TRANSCRIPT_ROWS, sessionClient)
        val created = OysterSession(kind, number, terminal)
        terminal.mSessionName = created.label
        sessions += created
        currentIndex = sessions.lastIndex
        // Keep the process alive in the background while sessions exist. Android 12+ refuses
        // this while the app is in the background; the session still works while it is open.
        try {
            ContextCompat.startForegroundService(this, Intent(this, TerminalService::class.java))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "could not start in the foreground", e)
        }
        updateNotification()
        return created
    }

    /** Opens a session of [kind] unless one is already open. */
    fun ensureSession(kind: ShellKind) {
        if (sessions.none { it.kind == kind }) createSession(kind)
    }

    fun select(session: OysterSession) {
        val i = sessions.indexOf(session)
        if (i >= 0) currentIndex = i
    }

    fun close(session: OysterSession) {
        session.terminal.finishIfRunning()
        remove(session)
    }

    fun closeAll() {
        sessions.toList().forEach { it.terminal.finishIfRunning() }
        sessions.clear()
        currentIndex = 0
        stopIfIdle()
    }

    /** Holds the CPU awake for running sessions; with none open there is nothing to keep. */
    fun setWakeLock(on: Boolean) {
        if (on && sessions.isEmpty()) return
        if (on && wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "oyster:sessions")
                .apply { acquire() }
        } else if (!on) {
            wakeLock?.takeIf { it.isHeld }?.release()
            wakeLock = null
        }
        wakeLockHeld = on
        updateNotification()
    }

    private fun remove(session: OysterSession) {
        val i = sessions.indexOf(session)
        if (i < 0) return
        sessions.removeAt(i)
        if (currentIndex >= sessions.size) currentIndex = (sessions.size - 1).coerceAtLeast(0)
        updateNotification()
        stopIfIdle()
    }

    private fun stopIfIdle() {
        if (sessions.isEmpty()) {
            setWakeLock(false)
            if (foreground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                foreground = false
            }
            stopSelf()
        }
    }

    private fun goForeground() {
        val notification = Notifications.serviceNotification(this, sessions.size, wakeLockHeld)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, Notifications.ID_SERVICE, notification, type)
            foreground = true
        } catch (e: Exception) {
            Log.w(TAG, "could not enter the foreground", e)
        }
    }

    private fun updateNotification() {
        if (foreground && sessions.isNotEmpty()) goForeground()
    }

    private fun find(terminal: TerminalSession) = sessions.firstOrNull { it.terminal === terminal }

    /** Receives events from every session and forwards them to the visible screen, if any. */
    private val sessionClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) { uiClient?.onTextChanged(changedSession) }
        override fun onTitleChanged(changedSession: TerminalSession) {
            find(changedSession)?.title = changedSession.title
            uiClient?.onTitleChanged(changedSession)
        }
        override fun onSessionFinished(finishedSession: TerminalSession) {
            uiClient?.onSessionFinished(finishedSession)
            val session = find(finishedSession) ?: return
            session.running = false
            // Exit status -9 means SIGKILL: on Android 12+ usually the "phantom process" killer.
            if (finishedSession.exitStatus == -9) onSessionKilled?.invoke(session)
        }
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) { uiClient?.onCopyTextToClipboard(session, text) }
        override fun onPasteTextFromClipboard(session: TerminalSession?) { uiClient?.onPasteTextFromClipboard(session) }
        override fun onBell(session: TerminalSession) { uiClient?.onBell(session) }
        override fun onColorsChanged(session: TerminalSession) { uiClient?.onColorsChanged(session) }
        override fun onTerminalCursorStateChange(state: Boolean) { uiClient?.onTerminalCursorStateChange(state) }
        override fun setTerminalShellPid(session: TerminalSession, pid: Int) {}
        override fun getTerminalCursorStyle(): Int = (application as OysterApp).settings.cursorStyle
        override fun logError(tag: String?, message: String?) { Log.e(tag, message ?: "") }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag, message ?: "") }
        override fun logInfo(tag: String?, message: String?) { Log.i(tag, message ?: "") }
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "error", e) }
        override fun hasLogLevelDebug() = false
        override fun hasLogLevelVerbose() = false
    }

    /** Called by the screen when the user dismisses a finished session (Enter after exit). */
    fun dismissFinished(terminal: TerminalSession) {
        find(terminal)?.let { remove(it) }
    }

    companion object {
        private const val TAG = "OysterService"
        private const val TRANSCRIPT_ROWS = 5000
        const val ACTION_STOP = "app.oyster.terminal.STOP"
        const val ACTION_TOGGLE_WAKE_LOCK = "app.oyster.terminal.TOGGLE_WAKE_LOCK"
    }
}
