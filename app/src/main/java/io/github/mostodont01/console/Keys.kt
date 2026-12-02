package io.github.mostodont01.console

/** One button of the extra key row: either a special key or a piece of text to type. */
data class Key(val label: String, val special: Special? = null, val text: String = "", val enter: Boolean = false)

enum class Special(val label: String) {
    ESC("Esc"), TAB("Tab"), CTRL("Ctrl"), ALT("Alt"), LEFT("←"), DOWN("↓"), UP("↑"), RIGHT("→"),
    HOME("Home"), END("End"), PGUP("PgUp"), PGDN("PgDn"), ENTER("Enter"), CTRL_C("^C"), PASTE("Paste")
}

object Keys {
    fun special(s: Special) = Key(s.label, special = s)
    fun text(label: String, text: String, enter: Boolean = false) = Key(label, text = text, enter = enter)

    val DEFAULT: List<Key> = listOf(
        special(Special.ESC), special(Special.TAB), special(Special.CTRL), special(Special.LEFT),
        special(Special.DOWN), special(Special.UP), special(Special.RIGHT),
        special(Special.ALT), special(Special.CTRL_C), text("~", "~"), text("/", "/"), text("-", "-"), text("|", "|"),
        text("claude", "claude", enter = true), special(Special.PASTE),
    )

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    fun save(keys: List<Key>): String = keys.joinToString("\n") {
        if (it.special != null) "S\t${it.special.name}"
        else "T\t${clean(it.label)}\t${clean(it.text)}\t${if (it.enter) 1 else 0}"
    }

    /** null means nothing was saved yet; broken lines are skipped. */
    fun load(saved: String?): List<Key> {
        if (saved == null) return DEFAULT
        return saved.split('\n').mapNotNull { line ->
            val f = line.split('\t')
            when {
                f[0] == "S" && f.size == 2 -> Special.values().find { it.name == f[1] }?.let(::special)
                f[0] == "T" && f.size == 4 -> text(f[1], f[2], f[3] == "1")
                else -> null
            }
        }
    }

    fun withTilde(keys: List<Key>): List<Key> = if (keys.any { it.text == "~" }) keys else keys + text("~", "~")

    /** The grid position under a point, for dropping a dragged key. */
    fun slot(x: Float, y: Float, cellWidth: Float, cellHeight: Float, perRow: Int, count: Int): Int {
        val column = (x / cellWidth).toInt().coerceIn(0, perRow - 1)
        val row = (y / cellHeight).toInt().coerceAtLeast(0)
        return (row * perRow + column).coerceIn(0, count - 1)
    }

    fun <T> move(items: List<T>, from: Int, to: Int): List<T> {
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }
}
