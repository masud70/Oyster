package app.oyster.terminal

import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.oyster.terminal.runtime.TarIO
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

/** Tar archives on a real file system: backup and restore, links, and archives that try to escape. */
@RunWith(AndroidJUnit4::class)
class TarIODeviceTest {
    private val root = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "tario-test")

    @After
    fun cleanUp() = TarIO.deleteRecursively(root)

    @Test
    fun archiveThenExtractKeepsTheTree() {
        val src = File(root, "src").apply { mkdirs() }
        val script = File(src, "usr/bin/hello").apply { parentFile!!.mkdirs(); writeText("#!/bin/sh\necho hi\n") }
        Os.chmod(script.path, "755".toInt(8))
        val config = File(src, "etc/secret.conf").apply { parentFile!!.mkdirs(); writeText("x=1\n") }
        Os.chmod(config.path, "600".toInt(8))
        Os.symlink("usr/bin", File(src, "bin").path)
        val oldTime = 1_600_000_000_000L
        script.setLastModified(oldTime)
        File(src, "etc").setLastModified(oldTime)

        val archive = ByteArrayOutputStream().also { TarIO.archiveTarGz(src, it) }.toByteArray()
        val dest = File(root, "dest")
        TarIO.extractTarGz(ByteArrayInputStream(archive), dest)

        val hello = File(dest, "usr/bin/hello")
        assertEquals("#!/bin/sh\necho hi\n", hello.readText())
        assertEquals("755".toInt(8), Os.stat(hello.path).st_mode and 0xFFF)
        assertEquals("600".toInt(8), Os.stat(File(dest, "etc/secret.conf").path).st_mode and 0xFFF)
        assertEquals(oldTime, hello.lastModified())
        assertEquals(oldTime, File(dest, "etc").lastModified())

        val link = File(dest, "bin")
        assertTrue(OsConstants.S_ISLNK(Os.lstat(link.path).st_mode))
        assertEquals("usr/bin", Os.readlink(link.path))
        assertEquals("x=1\n", File(dest, "etc/secret.conf").readText())
    }

    @Test
    fun anArchiveCannotWriteThroughItsOwnSymlink() {
        val outside = File(root, "outside").apply { mkdirs() }
        val archive = ByteArrayOutputStream().also { bytes ->
            TarArchiveOutputStream(GZIPOutputStream(bytes)).use { tar ->
                tar.putArchiveEntry(TarArchiveEntry("escape", TarConstants.LF_SYMLINK).apply { linkName = outside.path })
                tar.closeArchiveEntry()
                val data = "planted".toByteArray()
                tar.putArchiveEntry(TarArchiveEntry("escape/planted.txt").apply { size = data.size.toLong() })
                tar.write(data)
                tar.closeArchiveEntry()
                tar.putArchiveEntry(TarArchiveEntry("escape/sub/"))
                tar.closeArchiveEntry()
            }
        }.toByteArray()

        TarIO.extractTarGz(ByteArrayInputStream(archive), File(root, "dest"))

        assertEquals(emptyList<String>(), outside.list()!!.toList())
    }

    @Test
    fun hardLinksBecomeRelativeSymlinks() {
        val archive = ByteArrayOutputStream().also { bytes ->
            TarArchiveOutputStream(GZIPOutputStream(bytes)).use { tar ->
                val data = "multicall".toByteArray()
                tar.putArchiveEntry(TarArchiveEntry("usr/bin/coreutils").apply { size = data.size.toLong(); mode = "100755".toInt(8) })
                tar.write(data)
                tar.closeArchiveEntry()
                for (name in listOf("usr/bin/ls", "usr/sbin/chroot")) {
                    tar.putArchiveEntry(TarArchiveEntry(name, TarConstants.LF_LINK).apply { linkName = "usr/bin/coreutils" })
                    tar.closeArchiveEntry()
                }
            }
        }.toByteArray()
        val dest = File(root, "dest")

        TarIO.extractTarGz(ByteArrayInputStream(archive), dest)

        assertEquals("coreutils", Os.readlink(File(dest, "usr/bin/ls").path))
        assertEquals("../bin/coreutils", Os.readlink(File(dest, "usr/sbin/chroot").path))
        assertEquals("multicall", File(dest, "usr/sbin/chroot").readText())
    }
}
