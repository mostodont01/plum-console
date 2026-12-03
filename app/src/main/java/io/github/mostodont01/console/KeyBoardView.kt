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
    private var rows = Keys.rows(keys.size, perRow)
    private val bin = context.label("Drop here to remove", 13f).apply {
        gravity = Gravity.CENTER
        background = context.rounded(0xFFC01C28.toInt(), 7)
        visibility = View.INVISIBLE
    }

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
        addView(bin)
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
                        if (!dragging && hypot(dx, dy) > 2 * ViewConfiguration.get(context).scaledTouchSlop) {
                            dragging = true
                            dragged = v
                            v.animate().cancel()
                            v.elevation = context.dp(8).toFloat()
                            v.background = context.rounded(BLUE, 7)
                            bin.visibility = View.VISIBLE
                        }
                        if (dragging) {
                            v.translationX = originX + dx
                            v.translationY = originY + dy
                            if (!overBin(v)) hover(v)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (dragging) {
                            dragged = null
                            v.elevation = 0f
                            v.background = context.rounded(CHIP, 7)
                            bin.visibility = View.INVISIBLE
                            val result = if (e.actionMasked == MotionEvent.ACTION_UP && overBin(v)) {
                                order.filterIndexed { i, _ -> i != buttons.indexOf(v) }
                            } else {
                                place(animate = true)
                                order
                            }
                            // Later: the caller rebuilds this view, which must not happen mid-touch.
                            post { moved(result) }
                        } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                            tapped(buttons.indexOf(v))
                        }
                    }
                }
                true
            }
        }
    }

    private fun overBin(view: View) = view.y + view.height / 2f > rows.size * cellHeight

    /** Where key [i] goes: its left edge, top and width. */
    private fun spot(i: Int): Triple<Float, Float, Int> {
        var first = 0
        for ((row, size) in rows.withIndex()) {
            if (i < first + size) {
                val cell = width / size.toFloat()
                return Triple((i - first) * cell, row * cellHeight.toFloat(), cell.toInt())
            }
            first += size
        }
        return Triple(0f, 0f, 0)
    }

    /** Makes room under the dragged key. */
    private fun hover(view: View) {
        val from = buttons.indexOf(view)
        val to = Keys.slot(
            view.x + view.width / 2f, view.y + view.height / 2f,
            width.toFloat(), cellHeight.toFloat(), rows,
        )
        if (from == to) return
        order = Keys.move(order, from, to)
        buttons.add(to, buttons.removeAt(from))
        place(animate = true)
    }

    /** Every button is laid out in the corner and shifted to its place. */
    private fun place(animate: Boolean) {
        buttons.forEachIndexed { i, button ->
            if (button === dragged) return@forEachIndexed
            val (x, y, cell) = spot(i)
            // Rows can hold different numbers of keys, so the width follows the place.
            measureButton(button, cell)
            button.layout(gap, gap, gap + button.measuredWidth, gap + button.measuredHeight)
            if (animate) {
                button.animate().translationX(x).translationY(y).setDuration(120).start()
            } else {
                button.translationX = x
                button.translationY = y
            }
        }
    }

    private fun measureButton(button: View, cell: Int) = button.measure(
        MeasureSpec.makeMeasureSpec((cell - 2 * gap).coerceAtLeast(0), MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(cellHeight - 2 * gap, MeasureSpec.EXACTLY),
    )

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        buttons.forEach { measureButton(it, width / perRow) }
        bin.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY),
        )
        setMeasuredDimension(width, (rows.size + 1) * cellHeight)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        bin.layout(0, rows.size * cellHeight, width, (rows.size + 1) * cellHeight)
        if (dragged == null) place(animate = false)
    }
}
