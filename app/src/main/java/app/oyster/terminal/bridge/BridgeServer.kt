package app.oyster.terminal.bridge

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import app.oyster.terminal.AppPaths
import app.oyster.terminal.Notifications
import app.oyster.terminal.runtime.Distro
import app.oyster.terminal.vault.SecretStore
import app.oyster.terminal.vault.SshKeyStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Lets the `oy` command inside a terminal session ask the app for things (vault secrets,
 * opening links, the clipboard). Listens on 127.0.0.1 only, and every request must carry
 * [token], a random secret passed only to Oyster's own sessions, so other apps on the
 * phone cannot use it.
 *
 * Protocol, one request per connection:
 *   -> "<token>\n<command> <base64 argument> <system id>\n"   (the Linux system it runs in)
 *   <- "OK <base64 result>\n" or "ERR <message>\n"
 */
class BridgeServer(
    private val context: Context,
    private val paths: AppPaths,
    private val secrets: SecretStore,
    private val sshKeys: SshKeyStore,
    private val isSharedStorageOn: () -> Boolean,
) {
    val token: String = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = server.localPort
    private val main = Handler(Looper.getMainLooper())

    fun start() {
        thread(name = "oy-bridge", isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: Exception) { break }
                thread(name = "oy-bridge-client", isDaemon = true) { serve(socket) }
            }
        }
    }

    fun stop() {
        try { server.close() } catch (e: Exception) { /* already closed */ }
    }

    /** One connection. Nothing a client sends may escape this thread: that would end the app. */
    private fun serve(socket: Socket) = try {
        socket.use { serveOne(it) }
    } catch (e: Exception) {
        Log.i(TAG, "bridge connection dropped: ${e.message}")
    }

    private fun serveOne(socket: Socket) {
        socket.soTimeout = 10_000
        val input = socket.getInputStream().buffered()
        val out = socket.getOutputStream()
        fun reply(line: String) {
            out.write((line + "\n").toByteArray(Charsets.UTF_8))
            out.flush()
        }
        val presented = readLine(input, MAX_TOKEN_LINE) ?: return
        if (!MessageDigest.isEqual(presented.toByteArray(), token.toByteArray())) {
            reply("ERR not authorised")
            return
        }
        val request = readLine(input, MAX_REQUEST_LINE) ?: return
        val fields = request.split(' ')
        val command = fields[0]
        try {
            val argument = fields.getOrElse(1) { "" }.let {
                if (it.isEmpty()) "" else String(Base64.getDecoder().decode(it), Charsets.UTF_8)
            }
            val system = Distro.byId(fields.getOrElse(2) { "" })
            val result = handle(command, argument, system)
            reply("OK " + Base64.getEncoder().encodeToString(result.toByteArray(Charsets.UTF_8)))
        } catch (e: Exception) {
            Log.i(TAG, "bridge request '$command' failed: ${e.message}")
            reply("ERR " + (e.message ?: "failed").replace('\n', ' '))
        }
    }

    /** Reads one line of at most [max] bytes, so a client cannot fill the app's memory. */
    private fun readLine(input: InputStream, max: Int): String? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (bytes.size() == 0) null else bytes.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) return bytes.toString(Charsets.UTF_8.name())
            if (bytes.size() >= max) throw IllegalArgumentException("request too long")
            bytes.write(b)
        }
    }

    private fun handle(command: String, arg: String, system: Distro?): String = when (command) {
        "vault-get" -> secrets.get(arg) ?: throw IllegalArgumentException("no secret named '$arg' (add it in the app: menu > Key vault)")
        "vault-list" -> secrets.names().joinToString("\n")
        "ssh-keys" -> sshKeys.list().joinToString("\n") { it.publicLine }
        "open" -> { open(arg, system); "" }
        "clip-get" -> onMain { clipboard().primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: "" }
        "clip-set" -> { onMain { clipboard().setPrimaryClip(ClipData.newPlainText("Oyster", arg)) }; "" }
        "notify" -> { Notifications.showMessage(context, arg); "" }
        else -> throw IllegalArgumentException("unknown command '$command'")
    }

    private fun open(target: String, system: Distro?) {
        val intent = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(target) && !target.startsWith("/")) {
            Intent(Intent.ACTION_VIEW, target.toUri())
        } else {
            val file = hostFile(target, system ?: throw IllegalArgumentException("files open from a Linux session"))
            if (!file.isFile) throw IllegalArgumentException("not a file: $target")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val ext = file.extension.lowercase()
            val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "text/plain"
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        onMain { context.startActivity(chooser) }
    }

    /** Maps a path inside a Linux system to the real file; it may not lead out of the system. */
    private fun hostFile(linuxPath: String, system: Distro): File {
        val storagePrefix = "/root/storage"
        val (base, relative) =
            if (isSharedStorageOn() && (linuxPath == storagePrefix || linuxPath.startsWith("$storagePrefix/"))) {
                Environment.getExternalStorageDirectory() to linuxPath.removePrefix(storagePrefix)
            } else {
                paths.rootfs(system) to linuxPath
            }
        val file = File(base, relative.removePrefix("/")).canonicalFile
        val root = base.canonicalFile
        if (file != root && !file.path.startsWith(root.path + File.separator)) {
            throw IllegalArgumentException("not a file: $linuxPath")
        }
        return file
    }

    private fun clipboard() = context.getSystemService(ClipboardManager::class.java)

    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        var result: Result<T>? = null
        val latch = CountDownLatch(1)
        main.post { result = runCatching(block); latch.countDown() }
        if (!latch.await(5, TimeUnit.SECONDS)) throw IllegalStateException("the app did not respond")
        return result!!.getOrThrow()
    }

    companion object {
        private const val TAG = "OysterBridge"
        private const val MAX_TOKEN_LINE = 256
        /** Clipboard text and file paths fit easily; base64 adds a third. */
        private const val MAX_REQUEST_LINE = 4 * 1024 * 1024
    }
}
