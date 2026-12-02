package io.github.mostodont01.console

enum class Target(val label: String) { PHONE("Phone"), LAPTOP("Laptop") }

/** A tab is a tmux session on the phone or the laptop; [name] is empty until renamed. */
data class Tab(val id: Int, val target: Target, val name: String = "") {
    val session get() = "plum-$id"
}

object Tabs {
    fun save(tabs: List<Tab>): String =
        tabs.joinToString("\n") { "${it.id}\t${it.target.name}\t${it.name.replace('\t', ' ').replace('\n', ' ')}" }

    fun load(saved: String?): List<Tab> = saved.orEmpty().split('\n').mapNotNull { line ->
        val f = line.split('\t')
        val id = f[0].toIntOrNull()
        val target = Target.values().find { it.name == f.getOrNull(1) }
        if (id == null || target == null) null else Tab(id, target, f.getOrElse(2) { "" })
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
            "chmod 600 ~/.ssh/authorized_keys" + (if (target == Target.PHONE) " && sshd" else "")
}
