package app.oyster.terminal

import android.content.Context
import android.system.Os
import app.oyster.terminal.runtime.Distro
import java.io.File

/** Every location Oyster uses, all inside the app's private storage. */
class AppPaths(context: Context) {
    val files: File = context.filesDir
    private val cacheDir: File = context.cacheDir

    /** A Linux system's root filesystem, a folder named after its [Distro.id]. */
    fun rootfs(distro: Distro) = File(files, distro.id)

    /** Where a fresh install or restore is unpacked before it replaces [rootfs]. */
    fun rootfsStaging(distro: Distro) = File(files, "${distro.id}.partial")

    /** Marker written last by a successful install, so a half-finished one is never used. */
    fun installedMarker(distro: Distro) = File(rootfs(distro), ".oyster-installed")

    fun isInstalled(distro: Distro): Boolean = installedMarker(distro).exists()

    /** Installed Linux systems, in catalogue order. */
    val installedDistros: List<Distro> get() = Distro.entries.filter(::isInstalled)

    /** The image being downloaded; kept between attempts so a download can resume. */
    fun download(distro: Distro) = File(cacheDir, "rootfs-${distro.id}.tar.gz")

    /** PRoot's scratch directory. */
    val tmp = File(files, "tmp")

    /** Sockets the app serves to Linux; mounted at /run/oyster inside each system. */
    val run = File(files, "run")
    val agentSocket = File(run, "agent.sock")

    /** How prompts look (see Settings.writePromptStyle); shells read it at each prompt. */
    val promptPathFile = File(run, "prompt-path")

    /**
     * Encrypted secrets. Deliberately outside every [rootfs] (so Linux cannot see it) and kept
     * read-only between writes (so `rm -rf` from an Android session fails).
     */
    val vault = File(files, "vault")

    /** The terminal's background image, if one is chosen in Appearance. */
    val backgroundImage = File(files, "background.jpg")

    /** Stand-ins for /proc files Android hides from apps. */
    val fakeProc = File(files, "fakeproc")

    /** HOME for the Android system shell. */
    val androidHome = File(files, "home")

    val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
    val proot: File get() = File(nativeLibDir, "libproot.so")
    val prootLoader: File get() = File(nativeLibDir, "libproot-loader.so")


    fun ensureDirs() {
        for (dir in listOf(tmp, run, androidHome, fakeProc)) dir.mkdirs()
        // Owner-only, whatever created them.
        for (dir in listOf(files, tmp, run, androidHome, fakeProc)) {
            try { Os.chmod(dir.path, 0x1C0) } catch (_: Exception) {}
        }
    }
}
