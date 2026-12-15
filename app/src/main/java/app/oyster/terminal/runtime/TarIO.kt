package app.oyster.terminal.runtime

import android.system.Os
import android.system.OsConstants
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Reads and writes the gzip-compressed tar archives used for Linux images and for backups.
 *
 * Android does not let apps create hard links, so hard links are unpacked as relative symlinks,
 * the way PRoot's --link2symlink stores the ones made later. Copies would cost too much:
 * Ubuntu's coreutils is one 10 MB program with over a hundred hard links.
 * Device files and FIFOs are skipped; PRoot provides /dev from the host.
 */
object TarIO {

    class Progress(val entries: Int)

    fun extractTarGz(input: InputStream, dest: File, onProgress: (Progress) -> Unit = {}) {
        dest.mkdirs()
        val dirModes = ArrayList<Triple<File, Int, Long>>()
        val hardLinks = ArrayList<Pair<File, String>>()
        var count = 0

        TarArchiveInputStream(GZIPInputStream(BufferedInputStream(input, 1 shl 16), 1 shl 16)).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                val name = normalize(entry.name) ?: continue
                // An archive could put a symlink to elsewhere at "a", then a file at "a/x".
                if (throughSymlink(dest, name)) continue
                val out = File(dest, name)
                when {
                    entry.isDirectory -> {
                        out.mkdirs()
                        dirModes += Triple(out, entry.mode, entry.modTime.time)
                    }
                    entry.isSymbolicLink -> {
                        out.parentFile?.mkdirs()
                        deleteIfPresent(out)
                        Os.symlink(entry.linkName, out.path)
                    }
                    entry.isLink -> {
                        hardLinks += out to entry.linkName
                    }
                    entry.isFile -> {
                        out.parentFile?.mkdirs()
                        deleteIfPresent(out)
                        FileOutputStream(out).use { tar.copyTo(it, 1 shl 16) }
                        chmod(out, entry.mode or 0x180 /* 0600: owner can always read/write */)
                        out.setLastModified(entry.modTime.time)
                    }
                    else -> Unit // character/block devices, FIFOs
                }
                count++
                if (count % 200 == 0) onProgress(Progress(count))
            }
        }

        for ((out, target) in hardLinks) {
            val sourceName = normalize(target) ?: continue
            val source = File(dest, sourceName)
            if (out == source || throughSymlink(dest, sourceName) || isSymlink(source) || !source.isFile) continue
            val parent = out.parentFile ?: continue
            parent.mkdirs()
            deleteIfPresent(out)
            Os.symlink(parent.toPath().relativize(source.toPath()).toString(), out.path)
        }
        // Directory permissions and times last: writing into a directory
        // changes its time, and read-only directories would block unpacking.
        for ((dir, mode, mtime) in dirModes.asReversed()) {
            if (isSymlink(dir)) continue // replaced by a later entry: leave what it points to alone
            dir.setLastModified(mtime)
            chmod(dir, mode or 0x1C0 /* 0700 */)
        }
        onProgress(Progress(count))
    }

    /** Writes [src] as a .tar.gz, keeping symlinks and permissions. */
    fun archiveTarGz(src: File, output: OutputStream, onProgress: (Progress) -> Unit = {}) {
        var count = 0
        TarArchiveOutputStream(GZIPOutputStream(BufferedOutputStream(output, 1 shl 16), 1 shl 16)).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)

            fun walk(dir: File, prefix: String) {
                val children = dir.list()?.sorted() ?: return
                for (child in children) {
                    val file = File(dir, child)
                    val name = prefix + child
                    val st = try { Os.lstat(file.path) } catch (e: Exception) { continue }
                    val perm = st.st_mode and 0xFFF
                    when {
                        OsConstants.S_ISLNK(st.st_mode) -> {
                            val entry = TarArchiveEntry(name, TarConstants.LF_SYMLINK)
                            entry.linkName = Os.readlink(file.path)
                            entry.mode = 0xA000 or perm
                            tar.putArchiveEntry(entry)
                            tar.closeArchiveEntry()
                        }
                        OsConstants.S_ISDIR(st.st_mode) -> {
                            val entry = TarArchiveEntry("$name/")
                            entry.mode = 0x4000 or perm
                            entry.setModTime(st.st_mtime * 1000)
                            tar.putArchiveEntry(entry)
                            tar.closeArchiveEntry()
                            walk(file, "$name/")
                        }
                        OsConstants.S_ISREG(st.st_mode) -> {
                            val entry = TarArchiveEntry(name)
                            entry.size = st.st_size
                            entry.mode = 0x8000 or perm
                            entry.setModTime(st.st_mtime * 1000)
                            tar.putArchiveEntry(entry)
                            FileInputStream(file).use { it.copyTo(tar, 1 shl 16) }
                            tar.closeArchiveEntry()
                        }
                        else -> continue
                    }
                    count++
                    if (count % 200 == 0) onProgress(Progress(count))
                }
            }
            walk(src, "")
        }
        onProgress(Progress(count))
    }

    /** Bytes [file] occupies on disk, like `du`, without following symlinks. */
    fun diskUsage(file: File): Long {
        val st = try { Os.lstat(file.path) } catch (e: Exception) { return 0 }
        var total = st.st_blocks * 512
        if (OsConstants.S_ISDIR(st.st_mode)) file.list()?.forEach { total += diskUsage(File(file, it)) }
        return total
    }

    /** Recursively deletes [file] without following symlinks out of it. */
    fun deleteRecursively(file: File) {
        val st = try { Os.lstat(file.path) } catch (e: Exception) { return }
        if (OsConstants.S_ISDIR(st.st_mode)) {
            // Make sure we can enter and modify read-only directories.
            try { Os.chmod(file.path, (st.st_mode and 0xFFF) or 0x1C0) } catch (_: Exception) {}
            file.list()?.forEach { deleteRecursively(File(file, it)) }
        }
        if (!file.delete() && file.exists()) throw IOException("Could not delete ${file.path}")
    }

    /** Rejects absolute paths and `..` segments so an archive cannot write outside its folder. */
    internal fun normalize(raw: String): String? {
        val parts = raw.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }

    private fun deleteIfPresent(file: File) {
        try {
            Os.lstat(file.path)
        } catch (e: Exception) {
            return
        }
        if (file.isDirectory && !isSymlink(file)) deleteRecursively(file) else file.delete()
    }

    /** True if a folder on the way from [dest] to [name] is a symlink, so writing there could leave [dest]. */
    private fun throughSymlink(dest: File, name: String): Boolean {
        var dir = dest
        for (part in name.split('/').dropLast(1)) {
            dir = File(dir, part)
            if (isSymlink(dir)) return true
        }
        return false
    }

    fun isSymlink(file: File): Boolean =
        try { OsConstants.S_ISLNK(Os.lstat(file.path).st_mode) } catch (e: Exception) { false }

    private fun chmod(file: File, mode: Int) {
        // Only rwx bits: setuid/setgid/sticky are refused inside the app sandbox, and a failed
        // chmod would leave the file without its execute bit.
        try { Os.chmod(file.path, mode and 0x1FF) } catch (_: Exception) {}
    }
}
