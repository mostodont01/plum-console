package io.github.mostodont01.console

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.concurrent.thread

class SettingsActivity : Activity() {
    private lateinit var keyList: LinearLayout
    private lateinit var host: EditText
    private lateinit var user: EditText

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        page.addView(heading("Extra keys"))
        keyList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(keyList)
        page.addView(button("Add a special key") {
            val all = Special.values()
            choose("Special key", all.map { it.label }) { change(Store.keys(this) + Keys.special(all[it])) }
        })
        page.addView(button("Add your own key") { edit(null) })
        page.addView(button("Keys per row") {
            val sizes = (4..9).toList()
            choose("Keys per row", sizes.map(Int::toString)) {
                Store.prefs(this).edit().putInt("perRow", sizes[it]).apply()
            }
        })
        page.addView(button("Reset keys") {
            Store.prefs(this).edit().remove("keys").remove("perRow").apply()
            showKeys()
        })

        page.addView(heading("Laptop"))
        host = field(Store.prefs(this).getString("laptopHost", "")!!, "Address, e.g. its Tailscale name")
        user = field(Store.prefs(this).getString("laptopUser", "")!!, "User name")
        page.addView(host)
        page.addView(user)

        page.addView(heading("SSH setup"))
        page.addView(label("Once per machine: copy the command, then run it in Termux (phone) or a laptop terminal.", 13f))
        page.addView(button("Copy setup command for the phone") { copySetup(Target.PHONE) })
        page.addView(button("Copy setup command for the laptop") { copySetup(Target.LAPTOP) })
        page.addView(button("Forget saved server keys") {
            AlertDialog.Builder(this)
                .setMessage("Only do this if you reinstalled a machine. The next key seen is trusted.")
                .setPositiveButton("Forget") { _, _ -> getSharedPreferences("hosts", Context.MODE_PRIVATE).edit().clear().apply() }
                .setNegativeButton("Cancel", null).show()
        })
        setContentView(ScrollView(this).apply {
            setBackgroundColor(BAR)
            addView(page)
        })
        showKeys()
    }

    override fun onPause() {
        Store.prefs(this).edit()
            .putString("laptopHost", host.text.toString().trim())
            .putString("laptopUser", user.text.toString().trim())
            .apply()
        super.onPause()
    }

    private fun heading(text: String) = label(text, 20f).apply {
        setTextColor(ORANGE)
        setPadding(0, dp(18), 0, dp(8))
    }

    private fun button(text: String, action: () -> Unit) = label(text, 15f).apply {
        gravity = Gravity.CENTER
        background = rounded(CHIP)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        setOnClickListener { action() }
    }

    private fun change(keys: List<Key>) {
        Store.saveKeys(this, keys)
        showKeys()
    }

    private fun showKeys() {
        keyList.removeAllViews()
        val keys = Store.keys(this)
        keys.forEachIndexed { i, key ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val description = when {
                key.special != null -> key.label
                else -> "${key.label}   types “${key.text}”" + if (key.enter) " + Enter" else ""
            }
            row.addView(label(description, 15f).apply {
                setPadding(0, dp(10), 0, dp(10))
                if (key.special == null) setOnClickListener { edit(i) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            fun icon(text: String, name: String, action: () -> Unit): View = label(text, 18f).apply {
                gravity = Gravity.CENTER
                contentDescription = name
                setOnClickListener { action() }
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            }
            row.addView(icon("↑", "Move earlier") { change(Keys.move(keys, i, -1)) })
            row.addView(icon("↓", "Move later") { change(Keys.move(keys, i, 1)) })
            row.addView(icon("✕", "Remove") { change(keys.filterIndexed { j, _ -> j != i }) })
            keyList.addView(row)
        }
    }

    private fun edit(index: Int?) {
        val old = index?.let { Store.keys(this)[it] }
        val name = field(old?.label.orEmpty(), "Label on the button")
        val text = field(old?.text.orEmpty(), "Text it types")
        val enter = CheckBox(this).apply {
            this.text = "Press Enter afterwards"
            isChecked = old?.enter == true
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(name)
            addView(text)
            addView(enter)
        }
        AlertDialog.Builder(this).setTitle(if (old == null) "New key" else "Edit key").setView(form)
            .setPositiveButton("Save") { _, _ ->
                val typed = text.text.toString()
                if (typed.isEmpty()) return@setPositiveButton
                val key = Keys.text(name.text.toString().ifBlank { typed }, typed, enter.isChecked)
                val keys = Store.keys(this).toMutableList()
                if (index == null) keys.add(key) else keys[index] = key
                change(keys)
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun copySetup(target: Target) {
        val app = applicationContext
        thread {
            val command = Tabs.setupCommand(Store.identity(app).publicKey, target)
            runOnUiThread {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("setup", command))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
