package io.github.mostodont01.console

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import com.termux.terminal.Transport
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64

/** [shortcut]: look for a direct route on the local network once connected. */
data class Server(val host: String, val port: Int, val user: String, val shortcut: Boolean = false)

private val PRIVATE = Regex("""(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)[0-9.]+""")

/** The local-network IPv4 addresses in the output of `hostname -I`. */
fun localAddresses(output: String): List<String> = output.split(Regex("\\s+")).filter(PRIVATE::matches)

private fun answers(host: String, port: Int): Boolean = try {
    Socket().use { it.connect(InetSocketAddress(host, port), 800) }
    true
} catch (e: IOException) {
    false
}

/** Waits up to [millis] for something to listen there. */
fun waitForServer(host: String, port: Int, millis: Long): Boolean {
    val end = System.nanoTime() + millis * 1_000_000
    do {
        if (answers(host, port)) return true
        Thread.sleep(250)
    } while (System.nanoTime() < end)
    return false
}

class Identity(val privateKey: ByteArray, val publicKey: String) {
    companion object {
        fun generate(): Identity {
            val pair = KeyPair.genKeyPair(JSch(), KeyPair.RSA, 3072)
            val private = ByteArrayOutputStream().also { pair.writePrivateKey(it) }
            val public = ByteArrayOutputStream().also { pair.writePublicKey(it, "plum-console") }
            pair.dispose()
            return Identity(private.toByteArray(), public.toString("UTF-8").trim())
        }
    }
}

/** Nothing listens on this phone: Termux was closed or the phone restarted. */
const val NO_SSHD = "Termux isn't running sshd"

/** Trusts a server's key the first time and refuses a different one afterwards. */
class PinnedHosts(private val read: (String) -> String?, private val write: (String, String) -> Unit) : HostKeyRepository {
    override fun check(host: String, key: ByteArray): Int {
        val offered = Base64.getEncoder().encodeToString(key)
        return when (read(host)) {
            null -> { write(host, offered); HostKeyRepository.OK }
            offered -> HostKeyRepository.OK
            else -> HostKeyRepository.CHANGED
        }
    }

    override fun add(hostkey: HostKey, ui: UserInfo?) {}
    override fun remove(host: String?, type: String?) {}
    override fun remove(host: String?, type: String?, key: ByteArray?) {}
    override fun getKnownHostsRepositoryID() = "plum"
    override fun getHostKey(): Array<HostKey> = emptyArray()
    override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
}

private fun open(server: Server, identity: Identity, hosts: HostKeyRepository, address: String = server.host): Session {
    val jsch = JSch()
    jsch.hostKeyRepository = hosts
    jsch.addIdentity("plum", identity.privateKey, null, null)
    return jsch.getSession(server.user, address, server.port).apply {
        // The same machine whichever way we reach it, so a stranger at a local address is refused.
        hostKeyAlias = server.host
        setConfig("StrictHostKeyChecking", "yes")
        setConfig("PreferredAuthentications", "publickey")
        serverAliveInterval = 15_000
        connect(20_000)
    }
}

private fun capture(session: Session, command: String): String {
    val channel = session.openChannel("exec") as ChannelExec
    channel.setCommand(command)
    val output = channel.inputStream
    channel.connect(10_000)
    return output.readBytes().toString(Charsets.UTF_8).also { channel.disconnect() }
}

/** Runs one command without a terminal, for closing a tab's tmux session. */
fun runOnce(server: Server, identity: Identity, hosts: HostKeyRepository, command: String) {
    val session = open(server, identity, hosts)
    try {
        capture(session, command)
    } finally {
        session.disconnect()
    }
}

/** Local addresses that refused us, so later tabs don't spend time on them again. */
private val refused = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

/** A Tailscale route can go through a far away relay even with both machines in one room. */
private fun shortest(server: Server, identity: Identity, hosts: HostKeyRepository): Session {
    val first = open(server, identity, hosts)
    if (!server.shortcut) return first
    return try {
        val local = localAddresses(capture(first, "hostname -I")).find { it !in refused && answers(it, server.port) }
        if (local == null) {
            first
        } else {
            try {
                open(server, identity, hosts, local).also { first.disconnect() }
            } catch (e: Exception) {
                refused.add(local)
                first
            }
        }
    } catch (e: Exception) {
        first
    }
}

class SshTransport(
    private val server: Server,
    private val identity: () -> Identity,
    private val hosts: HostKeyRepository,
    private val command: String,
) : Transport {
    private var session: Session? = null
    private var channel: ChannelExec? = null
    private var columns = 80
    private var rows = 24
    private var width = 0
    private var height = 0
    private var closed = false
    /** Set when connecting failed because there is no SSH server on this phone. */
    @Volatile var noSshd = false
        private set
    private lateinit var incoming: InputStream
    private lateinit var outgoing: OutputStream

    override fun connect() {
        val key = identity()
        // A mobile network can miss once; anything lasting fails the second time too.
        val opened = try {
            try {
                shortest(server, key, hosts)
            } catch (e: JSchException) {
                if (e.message?.contains("Auth") == true) throw e
                shortest(server, key, hosts)
            }
        } catch (e: JSchException) {
            if (server.host != "127.0.0.1" || answers(server.host, server.port)) throw e
            noSshd = true
            throw IOException(NO_SSHD, e)
        }
        synchronized(this) {
            if (closed) {
                opened.disconnect()
                return
            }
            session = opened
        }
        val exec = opened.openChannel("exec") as ChannelExec
        exec.setCommand(command)
        exec.setPty(true)
        synchronized(this) { exec.setPtyType("xterm-256color", columns, rows, width, height) }
        incoming = exec.inputStream
        outgoing = exec.outputStream
        exec.connect(10_000)
        synchronized(this) {
            channel = exec
            // The size may have changed while connecting.
            exec.setPtySize(columns, rows, width, height)
        }
    }

    override fun input() = incoming
    override fun output() = outgoing

    @Synchronized
    override fun resize(columns: Int, rows: Int, widthPixels: Int, heightPixels: Int) {
        this.columns = columns
        this.rows = rows
        width = widthPixels
        height = heightPixels
        channel?.setPtySize(columns, rows, width, height)
    }

    @Synchronized
    override fun close() {
        closed = true
        channel?.disconnect()
        session?.disconnect()
    }
}
