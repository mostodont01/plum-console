package io.github.mostodont01.console

import com.jcraft.jsch.JSchException
import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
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
            if (command == "keys") {
                // Echo byte by byte, like a terminal does while you type.
                while (true) {
                    val key = input.read()
                    if (key == -1 || key == 'q'.code) break
                    output.write(key)
                    output.flush()
                }
            }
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

    @Test fun saysSoWhenNothingListensOnThePhone() {
        val port = server.port
        server.stop(true)
        val transport = SshTransport(Server("127.0.0.1", port, "u"), { identity }, hosts, "hello")
        val error = assertThrows(IOException::class.java) { transport.connect() }
        assertEquals(NO_SSHD, error.message)
        assertTrue(transport.noSshd)
    }

    @Test fun waitsForTheServerToAnswer() {
        assertTrue(waitForServer("127.0.0.1", server.port, 1000))
        val port = server.port
        server.stop(true)
        assertFalse(waitForServer("127.0.0.1", port, 300))
    }

    @Test fun otherFailuresKeepTheirOwnMessage() {
        server.setPublickeyAuthenticator { _, _, _ -> false }
        val transport = SshTransport(Server("127.0.0.1", server.port, "u"), { identity }, hosts, "hello")
        assertThrows(JSchException::class.java) { transport.connect() }
        assertFalse(transport.noSshd)
    }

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

    @Test fun aTypedKeyComesBackQuickly() {
        val transport = SshTransport(Server("127.0.0.1", server.port, "u"), { identity }, hosts, "keys")
        transport.connect()
        val input = transport.input()
        val buffer = ByteArray(4096)
        input.read(buffer) // the greeting
        var slowest = 0L
        repeat(10) {
            Thread.sleep(150)
            val reading = java.util.concurrent.CompletableFuture.supplyAsync { input.read(buffer) }
            Thread.sleep(50) // the reader is already waiting, as in the app
            val start = System.nanoTime()
            transport.output().apply { write('a'.code); flush() }
            reading.get()
            slowest = maxOf(slowest, (System.nanoTime() - start) / 1_000_000)
        }
        transport.close()
        org.junit.Assert.assertTrue("slowest echo took $slowest ms", slowest < 300)
    }
}
