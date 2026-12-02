package io.github.mostodont01.console

import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.thread

/** Prints the command and the terminal width, then echoes one line. */
private class Echo(private val command: String) : Command {
    private lateinit var input: InputStream
    private lateinit var output: OutputStream
    private lateinit var exit: ExitCallback
    override fun setInputStream(stream: InputStream) { input = stream }
    override fun setOutputStream(stream: OutputStream) { output = stream }
    override fun setErrorStream(stream: OutputStream) {}
    override fun setExitCallback(callback: ExitCallback) { exit = callback }
    override fun start(channel: ChannelSession, env: Environment) {
        thread {
            output.write("$command ${env.env["COLUMNS"]}\n".toByteArray())
            output.flush()
            val line = input.bufferedReader().readLine()
            output.write("got $line\n".toByteArray())
            output.flush()
            exit.onExit(0)
        }
    }
    override fun destroy(channel: ChannelSession) {}
}

class SshTest {
    private val identity = Identity.generate()
    private val server = SshServer.setUpDefaultServer()
    private val saved = mutableMapOf<String, String>()
    private val hosts = PinnedHosts(saved::get) { h, k -> saved[h] = k }

    @Before fun start() {
        server.port = 0
        server.host = "127.0.0.1"
        server.keyPairProvider = SimpleGeneratorHostKeyProvider()
        server.setPublickeyAuthenticator { _, _, _ -> true }
        server.setCommandFactory { _, command -> Echo(command) }
        server.start()
    }

    @After fun stop() = server.stop(true)

    @Test fun connectsWithAGeneratedKeyAndTalksBothWays() {
        val transport = SshTransport(Server("127.0.0.1", server.port, "u"), { identity }, hosts, "hello")
        transport.resize(42, 10, 0, 0)
        transport.connect()
        val reader = transport.input().bufferedReader()
        assertEquals("hello 42", reader.readLine())
        transport.output().apply { write("ping\n".toByteArray()); flush() }
        assertEquals("got ping", reader.readLine())
        transport.close()
        assertEquals(1, saved.size)
    }
}
