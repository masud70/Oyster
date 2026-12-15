package app.oyster.terminal.vault

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import kotlin.concurrent.thread

/**
 * An ssh-agent (draft-miller-ssh-agent) served on a Unix socket inside the app's private storage,
 * mounted into each Linux system at /run/oyster/agent.sock. Only processes running as this app can reach it.
 */
class SshAgentServer(private val socketFile: File, private val keys: SshKeyStore) {
    @Volatile private var server: LocalServerSocket? = null
    @Volatile private var bound: LocalSocket? = null

    fun start() {
        socketFile.parentFile?.mkdirs()
        socketFile.delete()
        val socket = LocalSocket(LocalSocket.SOCKET_STREAM)
        socket.bind(LocalSocketAddress(socketFile.path, LocalSocketAddress.Namespace.FILESYSTEM))
        val listener = LocalServerSocket(socket.fileDescriptor)
        bound = socket
        server = listener
        thread(name = "ssh-agent", isDaemon = true) {
            while (server != null) {
                val client = try { listener.accept() } catch (e: Exception) { break }
                thread(name = "ssh-agent-client", isDaemon = true) { serve(client) }
            }
        }
    }

    fun stop() {
        val s = server
        server = null
        // Closing a server built from a file descriptor does not wake a blocked accept();
        // shutting the socket down does, so the listening thread ends.
        try { bound?.fileDescriptor?.let { Os.shutdown(it, OsConstants.SHUT_RDWR) } } catch (e: Exception) { /* not connected */ }
        for (c in listOf<Closeable?>(s, bound)) {
            try { c?.close() } catch (e: Exception) { /* already closed */ }
        }
        socketFile.delete()
    }

    private fun serve(client: LocalSocket) {
        client.use {
            val input = DataInputStream(client.inputStream.buffered())
            val output = DataOutputStream(client.outputStream.buffered())
            try {
                while (true) {
                    val length = input.readInt()
                    if (length <= 0 || length > MAX_MESSAGE) return
                    val message = ByteArray(length).also { input.readFully(it) }
                    val reply = handle(message)
                    output.writeInt(reply.size)
                    output.write(reply)
                    output.flush()
                }
            } catch (_: EOFException) {
            } catch (e: Exception) {
                Log.w(TAG, "agent client error", e)
            }
        }
    }

    internal fun handle(message: ByteArray): ByteArray = try {
        when (message[0].toInt()) {
            REQUEST_IDENTITIES -> {
                val list = keys.list()
                val w = SshWriter().byte(IDENTITIES_ANSWER).u32(list.size)
                for (key in list) w.string(key.blob).string("${key.name}@oyster")
                w.bytes()
            }
            SIGN_REQUEST -> {
                val r = SshReader(message, 1)
                val blob = r.string()
                val data = r.string()
                val flags = r.u32()
                val signature = keys.sign(blob, data, flags)
                if (signature == null) failure() else SshWriter().byte(SIGN_RESPONSE).string(signature).bytes()
            }
            else -> failure()
        }
    } catch (e: Exception) {
        Log.w(TAG, "agent request failed", e)
        failure()
    }

    private fun failure() = byteArrayOf(FAILURE.toByte())

    companion object {
        private const val TAG = "SshAgent"
        private const val MAX_MESSAGE = 256 * 1024
        const val FAILURE = 5
        const val REQUEST_IDENTITIES = 11
        const val IDENTITIES_ANSWER = 12
        const val SIGN_REQUEST = 13
        const val SIGN_RESPONSE = 14
    }
}
