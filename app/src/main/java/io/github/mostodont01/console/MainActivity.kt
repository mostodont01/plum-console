package io.github.mostodont01.console

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlin.concurrent.thread
import kotlin.math.abs

private const val RUN_COMMAND = "com.termux.permission.RUN_COMMAND"

class MainActivity : Activity(), TerminalViewClient, TerminalSessionClient {
    private lateinit var page: FrameLayout
    private var stayPut = false
    private var visible = false
    private var goingHome = false
    private lateinit var terminal: TerminalView
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var count: TextView
    private lateinit var keyRows: LinearLayout
    private lateinit var sshdHint: LinearLayout
    private var askedTermux = false
    private var sshdAsked = 0L
    private lateinit var main: LinearLayout
    private lateinit var overview: LinearLayout
    private lateinit var grid: LinearLayout
    private var tabs = listOf<Tab>()
    private var current = -1
    private var ctrl = false
    private var alt = false
    private var textSize = 0

    private val tab get() = tabs.find { it.id == current }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_BACKGROUND] = BLACK
        textSize = Store.prefs(this).getInt("textSize", dp(13))
        main = buildMain()
        overview = buildOverview()
        overview.visibility = View.GONE
        page = FrameLayout(this).apply {
            addView(main)
            addView(overview)
        }
        // Starts off screen to the right; onStart slides it in.
        page.translationX = resources.displayMetrics.widthPixels.toFloat()
        setContentView(page)
        tabs = Store.tabs(this)
        current = Store.prefs(this).getInt("current", -1)
        if (tabs.isEmpty()) newTab(Target.PHONE) else select(tab?.id ?: tabs.first().id)
        openFrom(intent)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    /** A tapped notification names its tab. */
    private fun openFrom(intent: Intent) {
        val id = intent.getIntExtra(EXTRA_TAB, -1)
        if (tabs.any { it.id == id }) {
            hideOverview()
            select(id)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        stayPut = false
        goingHome = false
        visible = true
        clearBell(this, current)
    }

    /** The system's own opening animation is over, so ours isn't mixed with it. */
    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        slideIn()
    }

    /** Safe to call any time: a see-through console left off screen would swallow every touch. */
    private fun slideIn() {
        if (!goingHome && page.translationX != 0f) slideTo(0f)
    }

    private var userLeft = false

    /** The home gesture or switching apps; not called when the screen just turns off. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        userLeft = true
    }

    override fun onStop() {
        super.onStop()
        visible = false
        if (userLeft && !stayPut) finishAndRemoveTask()
        userLeft = false
        // Ready to slide in again next time; not after a visit to our own settings.
        if (!stayPut) {
            page.translationX = resources.displayMetrics.widthPixels.toFloat()
            bars(Color.TRANSPARENT)
        }
    }

    private fun slideTo(x: Float, then: () -> Unit = {}) {
        if (x != 0f) bars(Color.TRANSPARENT)
        page.animate().translationX(x).setDuration(220).setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (x == 0f) bars(BAR)
                then()
            }.start()
    }

    /**
     * Android moves our see-through window up from the bottom while opening it, so the system bars'
     * backgrounds are only painted once we are in place; otherwise they cross the screen as a strip.
     */
    private fun bars(color: Int) {
        window.statusBarColor = color
        window.navigationBarColor = color
    }

    override fun onResume() {
        super.onResume()
        // A permission dialog counts as leaving, but we are still here.
        userLeft = false
        goingHome = false
        // In case the system never reports the end of its animation.
        page.postDelayed({ slideIn() }, 400)
        showKeys()
        val session = Store.sessions[current]
        // Android drops connections of apps in the background; tmux has kept the work.
        if (session != null && !session.isRunning) reconnect() else terminal.onScreenUpdated()
    }

    private fun barButton(text: String, size: Float, action: () -> Unit) = label(text, size).apply {
        gravity = Gravity.CENTER
        minWidth = dp(44)
        minHeight = dp(44)
        setOnClickListener { action() }
    }

    private fun buildMain() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(BLACK)
        addView(LinearLayout(context).apply {
            setBackgroundColor(BAR)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(6), dp(6), dp(6))
            val names = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setOnClickListener { rename() }
            }
            title = label("", 16f).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
            subtitle = label("", 11f).apply { alpha = 0.6f }
            names.addView(title)
            names.addView(subtitle)
            addView(names, LinearLayout.LayoutParams(0, -2, 1f))
            addView(barButton("Laptop", 13f) { newTab(Target.LAPTOP) }.apply {
                background = rounded(CHIP)
                setPadding(dp(12), 0, dp(12), 0)
                minHeight = dp(32)
            })
            addView(barButton("＋", 20f) { newTab(Target.PHONE) }.apply { contentDescription = "New phone tab" })
            count = label("1", 13f).apply {
                gravity = Gravity.CENTER
                background = rounded(CHIP, 7).apply { setStroke(dp(2), Color.WHITE) }
            }
            addView(FrameLayout(context).apply {
                addView(count, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
                setOnClickListener { showOverview() }
                contentDescription = "Tabs"
            }, LinearLayout.LayoutParams(dp(48), dp(44)))
            addView(barButton("⋮", 20f) { openSettings() })
        })
        terminal = TerminalView(context, null).apply {
            setTerminalViewClient(this@MainActivity)
            setTextSize(textSize)
            setTypeface(Typeface.MONOSPACE)
            setBackgroundColor(BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
            keepScreenOn = false
        }
        addView(terminal, LinearLayout.LayoutParams(-1, 0, 1f))
        sshdHint = buildSshdHint()
        addView(sshdHint)
        keyRows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BAR)
        }
        addView(keyRows)
    }

    private fun buildSshdHint() = LinearLayout(this).apply {
        setBackgroundColor(BAR)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(8), dp(8), dp(8))
        visibility = View.GONE
        addView(label("$NO_SSHD. Run “sshd” there, then come back.", 13f), LinearLayout.LayoutParams(0, -2, 1f))
        addView(barButton("Open Termux", 13f) { openTermux() }.apply {
            background = rounded(BLUE)
            setPadding(dp(12), 0, dp(12), 0)
        })
    }

    private fun showSshdHint() {
        val failed = Store.transports[current]?.noSshd == true && Store.sessions[current]?.isRunning == false
        sshdHint.visibility = if (failed) View.VISIBLE else View.GONE
        if (failed) startSshd()
    }

    /**
     * Asks Termux to start sshd, then reconnects. Needs our permission to run commands there and
     * allow-external-apps in Termux; without them the hint just stays.
     */
    private fun startSshd() {
        if (!visible) return
        if (checkSelfPermission(RUN_COMMAND) != PackageManager.PERMISSION_GRANTED) {
            // Once, or a refusal would bring the question straight back. Granting it resumes us.
            if (!askedTermux) requestPermissions(arrayOf(RUN_COMMAND), 2)
            askedTermux = true
            return
        }
        // Not again right away if it did not help.
        val now = SystemClock.elapsedRealtime()
        if (sshdAsked != 0L && now - sshdAsked < 30_000) return
        sshdAsked = now
        val server = Store.server(this, Target.PHONE)!!
        try {
            startForegroundService(Intent("com.termux.RUN_COMMAND")
                .setClassName("com.termux", "com.termux.app.RunCommandService")
                .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/sshd")
                .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true))
        } catch (e: Exception) {
            Log.w("Console", "Termux would not start sshd", e)
            return
        }
        thread {
            if (waitForServer(server.host, server.port, 10_000)) runOnUiThread { reconnectWaiting() }
        }
    }

    /** Every tab that found no sshd gets a fresh session. */
    private fun reconnectWaiting() {
        if (isDestroyed) return
        val waiting = Store.transports.filter { (id, transport) ->
            transport.noSshd && Store.sessions[id]?.isRunning == false
        }.keys.toList()
        waiting.forEach { Store.sessions.remove(it) }
        if (current in waiting) select(current)
    }

    private fun openTermux() {
        val intent = packageManager.getLaunchIntentForPackage("com.termux")
        if (intent == null) {
            Toast.makeText(this, "Termux is not installed", Toast.LENGTH_LONG).show()
            return
        }
        // Stay open: coming back reconnects the tab.
        stayPut = true
        startActivity(intent)
    }

    private fun openSettings() {
        stayPut = true
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    // ---- tabs and sessions ----

    private fun titleOf(tab: Tab) =
        tab.name.ifBlank { Store.sessions[tab.id]?.title?.takeIf { it.isNotBlank() } ?: "Shell ${tab.number}" }

    private fun showTitle() {
        val tab = tab ?: return
        title.text = titleOf(tab)
        subtitle.text = tab.target.label
        count.text = tabs.size.toString()
    }

    private fun newTab(target: Target) {
        if (Store.server(this, target) == null) {
            AlertDialog.Builder(this).setMessage("Fill in the laptop's address and user in Settings first.")
                .setPositiveButton("Settings") { _, _ -> openSettings() }
                .setNegativeButton("Cancel", null).show()
            return
        }
        val id = Store.prefs(this).getInt("lastId", 0) + 1
        Store.prefs(this).edit().putInt("lastId", id).apply()
        tabs = tabs + Tab(id, target, number = Tabs.freeNumber(tabs))
        Store.saveTabs(this, tabs)
        hideOverview()
        select(id)
    }

    private fun createSession(tab: Tab): TerminalSession? {
        val server = Store.server(this, tab.target) ?: return null
        val app = applicationContext
        val transport = SshTransport(server, { Store.identity(app) }, Store.hosts(app), Tabs.startCommand(tab))
        Store.transports[tab.id] = transport
        // Started while we are on screen, as Android requires.
        KeepAlive.start(this)
        return TerminalSession(transport, 3000, this, "Connecting to the ${tab.target.label.lowercase()}…")
    }

    private fun select(id: Int) {
        current = id
        Store.prefs(this).edit().putInt("current", id).apply()
        val tab = tab ?: return
        val session = Store.sessions[id] ?: createSession(tab)?.also { Store.sessions[id] = it }
        if (session != null) {
            session.updateTerminalSessionClient(this)
            terminal.attachSession(session)
            terminal.onScreenUpdated()
        }
        clearBell(this, id)
        showTitle()
        showSshdHint()
        terminal.requestFocus()
    }

    private fun reconnect() {
        Store.sessions.remove(current)?.finishIfRunning()
        select(current)
    }

    private fun rename() {
        val tab = tab ?: return
        val input = field(tab.name, "Tab name (empty: automatic)")
        AlertDialog.Builder(this).setTitle("Rename tab").setView(input)
            .setPositiveButton("Save") { _, _ ->
                tabs = tabs.map { if (it.id == tab.id) it.copy(name = input.text.toString().trim()) else it }
                Store.saveTabs(this, tabs)
                showTitle()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun askClose(tab: Tab, card: View?) {
        AlertDialog.Builder(this).setMessage("Close “${titleOf(tab)}”? Whatever runs in it stops.")
            .setPositiveButton("Close") { _, _ -> close(tab) }
            .setNegativeButton("Cancel", null)
            .setOnDismissListener { card?.animate()?.translationX(0f)?.alpha(1f)?.start() }
            .show()
    }

    private fun close(tab: Tab) {
        Store.sessions.remove(tab.id)?.finishIfRunning()
        Store.transports.remove(tab.id)
        val server = Store.server(this, tab.target)
        val app = applicationContext
        if (server != null) thread {
            try {
                runOnce(server, Store.identity(app), Store.hosts(app), Tabs.killCommand(tab))
            } catch (e: Exception) {
                Log.w("Console", "could not end ${tab.session}", e)
            }
        }
        tabs = tabs.filter { it.id != tab.id }
        clearBell(this, tab.id)
        Store.saveTabs(this, tabs)
        if (tabs.isEmpty()) {
            newTab(Target.PHONE)
        } else {
            if (current == tab.id) select(tabs.last().id) else showTitle()
            showCards()
        }
    }

    // ---- tabs screen ----

    private fun buildOverview() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(BAR)
        isClickable = true
        setPadding(dp(8), dp(8), dp(8), dp(8))
        grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        addView(ScrollView(context).apply { addView(grid) }, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(LinearLayout(context).apply {
            for (target in Target.values()) {
                addView(barButton("＋ ${target.label}", 15f) { newTab(target) }.apply {
                    background = rounded(if (target == Target.PHONE) BLUE else CHIP)
                }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(4), dp(8), dp(4), 0) })
            }
        })
    }

    private fun showCards() {
        grid.removeAllViews()
        tabs.chunked(2).forEach { pair ->
            val row = LinearLayout(this)
            pair.forEach { row.addView(card(it), LinearLayout.LayoutParams(0, dp(220), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
            grid.addView(row)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun card(tab: Tab): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CHIP).apply { if (tab.id == this@MainActivity.current) setStroke(dp(2), BLUE) }
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        card.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, 0, 0)
            addView(label("${titleOf(tab)} · ${tab.target.label}", 12f).apply {
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(label("✕", 14f).apply {
                gravity = Gravity.CENTER
                contentDescription = "Close tab"
                setOnClickListener { askClose(tab, null) }
            }, LinearLayout.LayoutParams(dp(36), dp(32)))
        })
        val text = Store.sessions[tab.id]?.emulator?.screen?.transcriptText
        card.addView(label(if (text == null) "Tap to connect" else Tabs.preview(text, 22), 7f).apply {
            typeface = Typeface.MONOSPACE
            setBackgroundColor(BLACK)
            setPadding(dp(5), dp(5), dp(5), dp(5))
            gravity = Gravity.BOTTOM
            setHorizontallyScrolling(true)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        card.setOnClickListener { select(tab.id); hideOverview() }
        // Swipe a card sideways to close it.
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0f
        var swiping = false
        card.setOnTouchListener { v, e ->
            val dx = e.rawX - startX
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = e.rawX; swiping = false; false }
                MotionEvent.ACTION_MOVE -> {
                    if (!swiping && abs(dx) > slop) {
                        swiping = true
                        v.parent.requestDisallowInterceptTouchEvent(true)
                        v.isPressed = false
                    }
                    if (swiping) {
                        v.translationX = dx
                        v.alpha = 1 - (abs(dx) / v.width).coerceAtMost(0.8f)
                    }
                    swiping
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!swiping) return@setOnTouchListener false
                    if (e.actionMasked == MotionEvent.ACTION_UP && abs(dx) > v.width / 2) {
                        askClose(tab, v)
                    } else {
                        v.animate().translationX(0f).alpha(1f).start()
                    }
                    true
                }
                else -> false
            }
        }
        return card
    }

    private fun showOverview() {
        hideKeyboard()
        showCards()
        overview.animate().cancel()
        overview.visibility = View.VISIBLE
        overview.alpha = 0f
        overview.scaleX = 1.08f
        overview.scaleY = 1.08f
        overview.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200)
            .setInterpolator(DecelerateInterpolator()).withEndAction(null).start()
    }

    private fun hideOverview() {
        if (overview.visibility != View.VISIBLE) return
        overview.animate().alpha(0f).scaleX(1.08f).scaleY(1.08f).setDuration(160)
            .withEndAction { overview.visibility = View.GONE }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (overview.visibility == View.VISIBLE) hideOverview() else goHome()
    }

    /** Slides out to the right, then hands over to the home screen. */
    private fun goHome() {
        hideKeyboard()
        goingHome = true
        slideTo(page.width.toFloat()) {
            // Closed, not just hidden: reopening a hidden task makes Android flash a placeholder.
            // The sessions live in Store, so nothing is lost.
            finishAndRemoveTask()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    // Swiping right across the terminal drags the console off to the right.
    private var downX = 0f
    private var downY = 0f
    private var mayLeave = false
    private var leaving = false

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (page.translationX >= page.width && page.width > 0) {
                    goingHome = false
                    slideIn()
                }
                downX = event.rawX
                downY = event.rawY
                leaving = false
                val area = Rect().also { terminal.getGlobalVisibleRect(it) }
                mayLeave = overview.visibility != View.VISIBLE && !terminal.isSelectingText &&
                    area.contains(event.rawX.toInt(), event.rawY.toInt())
            }
            MotionEvent.ACTION_POINTER_DOWN -> mayLeave = false
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                if (mayLeave && !leaving && dx > dp(30) && dx > 2 * abs(event.rawY - downY)) {
                    leaving = true
                    bars(Color.TRANSPARENT)
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
                if (leaving) page.translationX = (dx - dp(30)).coerceAtLeast(0f)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (leaving) {
                leaving = false
                if (event.actionMasked == MotionEvent.ACTION_UP && page.translationX > page.width / 4) goHome() else slideTo(0f)
                return true
            }
        }
        return leaving || super.dispatchTouchEvent(event)
    }

    // ---- extra keys ----

    private fun showKeys() {
        keyRows.removeAllViews()
        val keys = Store.keys(this)
        var next = 0
        for (size in Keys.rows(keys.size, Store.keysPerRow(this))) {
            val row = LinearLayout(this)
            repeat(size) {
                val key = keys[next++]
                val button = label(key.label, 13f).apply {
                    gravity = Gravity.CENTER
                    isSingleLine = true
                    tag = key
                    paint(this)
                    setOnClickListener { press(key) }
                    if (Keys.repeats(key)) holdToRepeat(this, key)
                }
                row.addView(button, LinearLayout.LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
            }
            keyRows.addView(row)
        }
    }

    private fun paint(button: View) {
        val key = button.tag as Key
        val armed = (key.special == Special.CTRL && ctrl) || (key.special == Special.ALT && alt)
        button.background = rounded(if (armed) BLUE else CHIP, 7)
    }

    /** Recolours in place: rebuilding the row would end a key being held. */
    private fun paintKeys() {
        for (i in 0 until keyRows.childCount) {
            val row = keyRows.getChildAt(i) as LinearLayout
            for (j in 0 until row.childCount) paint(row.getChildAt(j))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun holdToRepeat(button: View, key: Key) {
        var repeated = false
        val again = object : Runnable {
            override fun run() {
                repeated = true
                press(key)
                button.postDelayed(this, 60)
            }
        }
        button.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    repeated = false
                    v.isPressed = true
                    v.postDelayed(again, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(again)
                    v.isPressed = false
                    // A short tap is one press.
                    if (!repeated && e.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                }
            }
            true
        }
    }

    private fun press(key: Key) {
        val session = Store.sessions[current] ?: return
        val special = key.special
        if (special == Special.CTRL || special == Special.ALT) {
            if (special == Special.CTRL) ctrl = !ctrl else alt = !alt
            paintKeys()
            return
        }
        if (!session.isRunning) {
            if (special == Special.ENTER) reconnect()
            return
        }
        val code = when (special) {
            Special.ESC -> KeyEvent.KEYCODE_ESCAPE
            Special.TAB -> KeyEvent.KEYCODE_TAB
            Special.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            Special.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            Special.UP -> KeyEvent.KEYCODE_DPAD_UP
            Special.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            Special.HOME -> KeyEvent.KEYCODE_MOVE_HOME
            Special.END -> KeyEvent.KEYCODE_MOVE_END
            Special.PGUP -> KeyEvent.KEYCODE_PAGE_UP
            Special.PGDN -> KeyEvent.KEYCODE_PAGE_DOWN
            Special.ENTER -> KeyEvent.KEYCODE_ENTER
            else -> null
        }
        when {
            code != null -> terminal.handleKeyCode(
                code, (if (ctrl) KeyHandler.KEYMOD_CTRL else 0) or (if (alt) KeyHandler.KEYMOD_ALT else 0)
            )
            special == Special.CTRL_C -> type(session, "\u0003")
            special == Special.PASTE -> onPasteTextFromClipboard(session)
            else -> {
                var text = key.text
                // Ctrl then a custom letter key sends the control character.
                if (ctrl && text.length == 1 && text[0].isLetter()) text = (text[0].code and 31).toChar().toString()
                if (alt) text = "\u001b$text"
                type(session, if (key.enter) "$text\r" else text)
            }
        }
        releaseModifiers()
    }

    private fun type(session: TerminalSession, text: String) {
        val bytes = text.toByteArray()
        session.write(bytes, 0, bytes.size)
    }

    private fun releaseModifiers() {
        if (!ctrl && !alt) return
        ctrl = false
        alt = false
        paintKeys()
    }

    // ---- keyboard ----

    private fun keyboard() = getSystemService(InputMethodManager::class.java)
    private fun hideKeyboard() = keyboard().hideSoftInputFromWindow(terminal.windowToken, 0)

    // ---- TerminalViewClient ----

    override fun onScale(scale: Float): Float {
        if (scale in 0.9f..1.1f) return scale
        textSize = (textSize + if (scale > 1) dp(1) else -dp(1)).coerceIn(dp(7), dp(28))
        Store.prefs(this).edit().putInt("textSize", textSize).apply()
        terminal.setTextSize(textSize)
        return 1f
    }

    override fun onSingleTapUp(e: MotionEvent) {
        terminal.requestFocus()
        keyboard().showSoftInput(terminal, 0)
    }

    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) {}

    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ENTER && !session.isRunning) {
            reconnect()
            return true
        }
        return false
    }

    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
    override fun onLongPress(event: MotionEvent) = false
    override fun readControlKey() = ctrl
    override fun readAltKey() = alt
    override fun readShiftKey() = false
    override fun readFnKey() = false

    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean {
        if ((codePoint == 13 || codePoint == 10) && !session.isRunning) {
            reconnect()
            return true
        }
        // The view has already read the modifiers for this character.
        terminal.post { releaseModifiers() }
        return false
    }

    override fun onEmulatorSet() {}

    // ---- TerminalSessionClient ----

    override fun onTextChanged(changedSession: TerminalSession) {
        if (changedSession === terminal.currentSession) terminal.onScreenUpdated()
    }

    override fun onTitleChanged(changedSession: TerminalSession) = showTitle()
    override fun onSessionFinished(finishedSession: TerminalSession) {
        showSshdHint()
        KeepAlive.stopIfIdle(this)
    }

    override fun onCopyTextToClipboard(session: TerminalSession, text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("terminal", text))
    }

    override fun onPasteTextFromClipboard(session: TerminalSession) {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return
        if (clip.itemCount > 0) session.emulator?.paste(clip.getItemAt(0).coerceToText(this).toString())
    }

    override fun onBell(session: TerminalSession) {
        val id = Store.sessions.entries.find { it.value === session }?.key ?: return
        if (visible && id == current) return
        val ringing = tabs.find { it.id == id } ?: return
        notifyBell(this, id, "${titleOf(ringing)} · ${ringing.target.label}")
    }
    override fun onColorsChanged(session: TerminalSession) = terminal.invalidate()
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun getTerminalCursorStyle(): Int? = null

    override fun logError(tag: String, message: String) { Log.e(tag, message) }
    override fun logWarn(tag: String, message: String) { Log.w(tag, message) }
    override fun logInfo(tag: String, message: String) { Log.i(tag, message) }
    override fun logDebug(tag: String, message: String) {}
    override fun logVerbose(tag: String, message: String) {}
    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) { Log.e(tag, message, e) }
    override fun logStackTrace(tag: String, e: Exception) { Log.e(tag, "", e) }
}
