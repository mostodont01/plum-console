package io.github.mostodont01.console

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import com.termux.terminal.Transport
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64

data class Server(val host: String, val port: Int, val user: String)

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

private fun open(server: Server, identity: Identity, hosts: HostKeyRepository): Session {
    val jsch = JSch()
    jsch.hostKeyRepository = hosts
    jsch.addIdentity("plum", identity.privateKey, null, null)
    return jsch.getSession(server.user, server.host, server.port).apply {
        setConfig("StrictHostKeyChecking", "yes")
        setConfig("PreferredAuthentications", "publickey")
        serverAliveInterval = 15_000
        connect(10_000)
    }
}

/** Runs one command without a terminal, for closing a tab's tmux session. */
fun runOnce(server: Server, identity: Identity, hosts: HostKeyRepository, command: String) {
    val session = open(server, identity, hosts)
    try {
        val channel = session.openChannel("exec") as ChannelExec
        channel.setCommand(command)
        val output = channel.inputStream
        channel.connect(10_000)
        output.readBytes()
        channel.disconnect()
    } finally {
        session.disconnect()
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
    private lateinit var incoming: InputStream
    private lateinit var outgoing: OutputStream

    override fun connect() {
        val opened = open(server, identity(), hosts)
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
