package app.oyster.terminal.runtime

import android.content.Context
import android.net.ConnectivityManager
import app.oyster.terminal.AppPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

sealed interface InstallState {
    data object Idle : InstallState
    data class Downloading(val bytes: Long, val total: Long) : InstallState
    data object Verifying : InstallState
    data class Unpacking(val entries: Int, val label: String = "Unpacking") : InstallState
    data object Configuring : InstallState
    data object Done : InstallState
    data class Failed(val message: String) : InstallState
}

/** True while a job runs; Compose can watch this, unlike the job itself. */
val InstallState.isWorking: Boolean
    get() = this !is InstallState.Idle && this !is InstallState.Done && this !is InstallState.Failed

/**
 * Downloads, verifies and unpacks Linux systems, and backs them up and restores them.
 * One job runs at a time, for one system ([target]). Runs in the application scope so it
 * continues while the screen rotates or closes.
 */
class RootfsInstaller(private val context: Context, private val paths: AppPaths, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state
    private var job: Job? = null
    private val _target = MutableStateFlow<Distro?>(null)
    private val _replacing = MutableStateFlow<Distro?>(null)

    /** The system the current or last job is about. */
    val target: StateFlow<Distro?> = _target

    /** The system being installed, restored or removed: no session may start in it then. */
    val replacing: StateFlow<Distro?> = _replacing

    private val isBusy: Boolean get() = job?.isActive == true

    fun isOnMeteredNetwork(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm?.isActiveNetworkMetered ?: false
    }

    fun install(distro: Distro, onInstalled: () -> Unit = {}) = run(distro, onInstalled, replaces = true) {
        val file = paths.download(distro)
        download(distro, file)
        _state.value = InstallState.Verifying
        if (sha256(file) != distro.sha256) {
            file.delete()
            throw IOException("The download did not match the expected checksum. Please try again.")
        }
        FileInputStream(file).use { unpack(distro, it, "Unpacking") }
        file.delete()
    }

    /** [onRestored] runs on the main thread once the restored system is in place. */
    fun restore(distro: Distro, open: () -> InputStream, onRestored: () -> Unit = {}) =
        run(distro, onRestored, replaces = true) {
            open().use { unpack(distro, it, "Restoring") }
        }

    fun backup(distro: Distro, open: () -> OutputStream) = run(distro) {
        _state.value = InstallState.Unpacking(0, "Backing up")
        open().use { out ->
            TarIO.archiveTarGz(paths.rootfs(distro), out) { _state.value = InstallState.Unpacking(it.entries, "Backing up") }
        }
    }

    /**
     * Frees space the package manager can rebuild: downloaded package lists and packages.
     * Folders and lock files stay, so the package manager finds its layout as it left it.
     */
    fun cleanUp(distro: Distro, onDone: () -> Unit = {}) = run(distro, onDone) {
        _state.value = InstallState.Unpacking(0, "Cleaning up")
        val rootfs = paths.rootfs(distro)
        for (cache in distro.packages.caches) emptyFiles(File(rootfs, cache))
    }

    private fun emptyFiles(dir: File) {
        for (file in dir.listFiles() ?: return) {
            when {
                TarIO.isSymlink(file) -> file.delete()
                file.isDirectory -> emptyFiles(file)
                file.name != "lock" -> file.delete()
            }
        }
    }

    /** Disk space used by [distro], in bytes. Walks every file: call off the main thread. */
    fun diskUsage(distro: Distro): Long = TarIO.diskUsage(paths.rootfs(distro))

    /** Deletes [distro] and everything in it. */
    fun uninstall(distro: Distro, onRemoved: () -> Unit = {}) = run(distro, onRemoved, replaces = true) {
        _state.value = InstallState.Unpacking(0, "Removing")
        // The marker first, so a removal cut short never leaves a system that looks installed.
        paths.installedMarker(distro).delete()
        TarIO.deleteRecursively(paths.rootfs(distro))
        TarIO.deleteRecursively(paths.rootfsStaging(distro))
        paths.download(distro).delete()
    }

    fun reset() {
        if (!isBusy) {
            _state.value = InstallState.Idle
            _target.value = null
        }
    }

    private fun run(distro: Distro, onSuccess: () -> Unit = {}, replaces: Boolean = false, block: suspend () -> Unit) {
        if (isBusy) return
        _target.value = distro
        if (replaces) _replacing.value = distro
        job = scope.launch(Dispatchers.IO) {
            try {
                block()
                _replacing.value = null
                _state.value = InstallState.Done
                withContext(Dispatchers.Main) { onSuccess() }
            } catch (e: Exception) {
                _state.value = InstallState.Failed(e.message ?: e.javaClass.simpleName)
            } finally {
                _replacing.value = null
            }
        }
    }

    /** Unpacks into a staging folder and swaps it in only when complete. */
    private fun unpack(distro: Distro, input: InputStream, label: String) {
        val staging = paths.rootfsStaging(distro)
        val rootfs = paths.rootfs(distro)
        _state.value = InstallState.Unpacking(0, label)
        TarIO.deleteRecursively(staging)
        TarIO.extractTarGz(input, staging) { _state.value = InstallState.Unpacking(it.entries, label) }
        if (!File(staging, "bin").exists() && !File(staging, "usr/bin").exists()) {
            TarIO.deleteRecursively(staging)
            throw IOException("That file does not contain a Linux system.")
        }
        _state.value = InstallState.Configuring
        RootfsSetup.configure(staging, distro)
        TarIO.deleteRecursively(rootfs)
        if (!staging.renameTo(rootfs)) throw IOException("Could not move the new system into place.")
        paths.installedMarker(distro).writeText(distro.fullName + "\n")
    }

    private suspend fun download(distro: Distro, target: File) {
        var existing = if (target.exists()) target.length() else 0L
        if (existing >= distro.sizeBytes) existing = 0L.also { target.delete() }

        val conn = (URL(distro.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        try {
            val code = conn.responseCode
            val resuming = code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && !resuming) throw IOException("Download failed (HTTP $code).")
            if (!resuming) existing = 0
            var done = existing
            _state.value = InstallState.Downloading(done, distro.sizeBytes)
            conn.inputStream.use { input ->
                FileOutputStream(target, resuming).use { out ->
                    val buf = ByteArray(1 shl 16)
                    var lastReport = 0L
                    while (true) {
                        if (!coroutineContext.isActive) throw IOException("Cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastReport > 256 * 1024) {
                            lastReport = done
                            _state.value = InstallState.Downloading(done, distro.sizeBytes)
                        }
                    }
                }
            }
        } catch (e: IOException) {
            throw IOException(
                if (e.message?.startsWith("Download failed") == true) e.message
                else "Download interrupted. Check your connection and try again; it will resume where it stopped.",
                e,
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
