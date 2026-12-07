package io.github.mostodont01.console

import android.content.Context
import com.termux.terminal.TerminalSession
import java.io.File

/** Settings, saved tabs, the SSH key and the live sessions (which outlive the activity). */
object Store {
    val sessions = mutableMapOf<Int, TerminalSession>()
    /** The connection behind each tab's session, to ask why it failed. */
    val transports = mutableMapOf<Int, SshTransport>()

    fun prefs(context: Context) = context.getSharedPreferences("console", Context.MODE_PRIVATE)

    fun tabs(context: Context) = Tabs.load(prefs(context).getString("tabs", null))
    fun saveTabs(context: Context, tabs: List<Tab>) = prefs(context).edit().putString("tabs", Tabs.save(tabs)).apply()

    fun keys(context: Context): List<Key> {
        val prefs = prefs(context)
        val saved = prefs.getString("keys", null)
        if (saved != null && !prefs.getBoolean("tildeAdded", false)) {
            saveKeys(context, Keys.withTilde(Keys.load(saved)))
        }
        prefs.edit().putBoolean("tildeAdded", true).apply()
        // Paste is in the text selection menu, so the key was dropped.
        val now = prefs.getString("keys", null)
        if (now != null && !prefs.getBoolean("pasteRemoved", false)) {
            saveKeys(context, Keys.load(now).filter { it.special != Special.PASTE })
        }
        prefs.edit().putBoolean("pasteRemoved", true).apply()
        return Keys.load(prefs.getString("keys", null))
    }

    fun saveKeys(context: Context, keys: List<Key>) = prefs(context).edit().putString("keys", Keys.save(keys)).apply()

    fun keysPerRow(context: Context) = prefs(context).getInt("perRow", 8)

    /** null until the laptop is filled in. */
    fun server(context: Context, target: Target): Server? {
        if (target == Target.PHONE) return Server("127.0.0.1", 8022, "plum")
        val host = prefs(context).getString("laptopHost", "")!!
        val user = prefs(context).getString("laptopUser", "")!!
        return if (host.isBlank() || user.isBlank()) null else Server(host, 22, user, shortcut = true)
    }

    fun hosts(context: Context): PinnedHosts {
        val saved = context.applicationContext.getSharedPreferences("hosts", Context.MODE_PRIVATE)
        return PinnedHosts({ saved.getString(it, null) }, { host, key -> saved.edit().putString(host, key).apply() })
    }

    /** Generated on first use; takes a moment, so call it off the main thread. */
    @Synchronized
    fun identity(context: Context): Identity {
        val private = File(context.filesDir, "id_rsa")
        val public = File(context.filesDir, "id_rsa.pub")
        if (private.exists() && public.exists()) return Identity(private.readBytes(), public.readText())
        return Identity.generate().also {
            private.writeBytes(it.privateKey)
            public.writeText(it.publicKey)
        }
    }
}
