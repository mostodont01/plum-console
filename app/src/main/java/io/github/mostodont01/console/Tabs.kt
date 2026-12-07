package io.github.mostodont01.console

enum class Target(val label: String) { PHONE("Phone"), LAPTOP("Laptop") }

/**
 * A tab is a tmux session on the phone or the laptop; [name] is empty until renamed. [id] is never
 * reused, so a new tab can't land in an old session; [number] is what you see, and is.
 */
data class Tab(val id: Int, val target: Target, val name: String = "", val number: Int = id) {
    val session get() = "plum-$id"
}

object Tabs {
    fun save(tabs: List<Tab>): String = tabs.joinToString("\n") {
        "${it.id}\t${it.target.name}\t${it.name.replace('\t', ' ').replace('\n', ' ')}\t${it.number}"
    }

    /** The lowest number no open tab has. */
    fun freeNumber(tabs: List<Tab>): Int = generateSequence(1) { it + 1 }.first { n -> tabs.none { it.number == n } }

    fun load(saved: String?): List<Tab> {
        val tabs = mutableListOf<Tab>()
        saved.orEmpty().split('\n').forEach { line ->
            val f = line.split('\t')
            val id = f[0].toIntOrNull()
            val target = Target.values().find { it.name == f.getOrNull(1) }
            // Tabs saved before they had numbers are numbered again from 1.
            if (id != null && target != null) {
                tabs.add(Tab(id, target, f.getOrElse(2) { "" }, f.getOrNull(3)?.toIntOrNull() ?: freeNumber(tabs)))
            }
        }
        return tabs
    }

    /** Joins the tab's tmux session, or opens a plain shell where tmux is not installed. */
    fun startCommand(tab: Tab): String =
        "export LANG=\"\${LANG:-C.UTF-8}\"; if command -v tmux >/dev/null 2>&1; then " +
            "exec tmux -u new-session -A -s ${tab.session} \\; set-option status off \\; set-option mouse on " +
            "\\; set-option set-titles on \\; set-option set-titles-string '#{pane_current_command} · #{b:pane_current_path}'; " +
            "else exec \"\${SHELL:-sh}\" -l; fi"

    fun killCommand(tab: Tab): String = "tmux kill-session -t ${tab.session}"

    /** The last [lines] lines with something on them, for a tab's preview card. */
    fun preview(transcript: String, lines: Int): String =
        transcript.trimEnd().split('\n').takeLast(lines).joinToString("\n")

    fun setupCommand(publicKey: String, target: Target): String =
        (if (target == Target.PHONE) "pkg install -y openssh tmux && " else "") +
            "mkdir -p ~/.ssh && chmod 700 ~/.ssh && echo '${publicKey.trim()}' >> ~/.ssh/authorized_keys && " +
            "chmod 600 ~/.ssh/authorized_keys" + (if (target == Target.PHONE) " && $ALLOW_APPS && sshd" else "")

    /** Lets Console ask Termux to start sshd; adds the line only once. */
    private const val ALLOW_APPS = "mkdir -p ~/.termux && " +
        "{ grep -qx allow-external-apps=true ~/.termux/termux.properties 2>/dev/null || " +
        "printf '\\nallow-external-apps=true\\n' >> ~/.termux/termux.properties; }"
}
