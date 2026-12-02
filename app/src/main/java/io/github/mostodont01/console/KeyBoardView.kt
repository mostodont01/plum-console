package io.github.mostodont01.console

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.hypot

/** The key row as it looks in the console: drag a key to move it, tap it to change or remove it. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class KeyBoardView(
    context: Context,
    keys: List<Key>,
    private val perRow: Int,
    private val tapped: (Int) -> Unit,
    private val moved: (List<Key>) -> Unit,
) : ViewGroup(context) {
    private var order = keys
    private val cellHeight = context.dp(46)
    private val gap = context.dp(2)
    private var dragged: View? = null

    private val buttons = keys.map { key ->
        context.label(key.label, 13f).apply {
            gravity = Gravity.CENTER
            isSingleLine = true
            background = context.rounded(CHIP, 7)
            contentDescription = key.label
        }
    }.toMutableList()

    init {
        setBackgroundColor(BLACK)
        buttons.forEach { button ->
            addView(button)
            var startX = 0f
            var startY = 0f
            var originX = 0f
            var originY = 0f
            var dragging = false
            button.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = e.rawX
                        startY = e.rawY
                        originX = v.translationX
                        originY = v.translationY
                        dragging = false
                        v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - startX
                        val dy = e.rawY - startY
                        if (!dragging && hypot(dx, dy) > ViewConfiguration.get(context).scaledTouchSlop) {
                            dragging = true
                            dragged = v
                            v.animate().cancel()
                            v.elevation = context.dp(8).toFloat()
                            v.background = context.rounded(ORANGE, 7)
                        }
                        if (dragging) {
                            v.translationX = originX + dx
                            v.translationY = originY + dy
                            hover(v)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (dragging) {
                            dragged = null
                            v.elevation = 0f
                            v.background = context.rounded(CHIP, 7)
                            place(animate = true)
                            moved(order)
                        } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                            tapped(buttons.indexOf(v))
                        }
                    }
                }
                true
            }
        }
    }

    /** Makes room under the dragged key. */
    private fun hover(view: View) {
        val from = buttons.indexOf(view)
        val to = Keys.slot(
            view.x + view.width / 2f, view.y + view.height / 2f,
            width / perRow.toFloat(), cellHeight.toFloat(), perRow, buttons.size,
        )
        if (from == to) return
        order = Keys.move(order, from, to)
        buttons.add(to, buttons.removeAt(from))
        place(animate = true)
    }

    /** Every button is laid out in the first cell and shifted to its place. */
    private fun place(animate: Boolean) {
        buttons.forEachIndexed { i, button ->
            if (button === dragged) return@forEachIndexed
            val x = (i % perRow) * (width / perRow.toFloat())
            val y = (i / perRow) * cellHeight.toFloat()
            if (animate) {
                button.animate().translationX(x).translationY(y).setDuration(120).start()
            } else {
                button.translationX = x
                button.translationY = y
            }
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val rows = (buttons.size + perRow - 1) / perRow
        buttons.forEach {
            it.measure(
                MeasureSpec.makeMeasureSpec(width / perRow - 2 * gap, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellHeight - 2 * gap, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(width, rows * cellHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        buttons.forEach { it.layout(gap, gap, gap + it.measuredWidth, gap + it.measuredHeight) }
        if (dragged == null) place(animate = false)
    }
}
