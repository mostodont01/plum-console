package io.github.mostodont01.console

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.widget.EditText
import android.widget.TextView

const val ORANGE = 0xFFE95420.toInt()
const val AUBERGINE = 0xFF300A24.toInt()
const val BAR = 0xFF1E1E1E.toInt()
const val CHIP = 0xFF383838.toInt()

private var font: Typeface? = null

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(text: String, size: Float) = TextView(this).apply {
    this.text = text
    textSize = size
    typeface = font ?: Typeface.createFromAsset(assets, "ubuntu.ttf").also { font = it }
    setTextColor(Color.WHITE)
}

fun Context.rounded(color: Int, radius: Int = 12) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

fun Context.field(value: String, hint: String) = EditText(this).apply {
    setText(value)
    this.hint = hint
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
}

fun Context.choose(title: String, options: List<String>, picked: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(title)
        .setItems(options.toTypedArray()) { _, i -> picked(i) }.show()
}
