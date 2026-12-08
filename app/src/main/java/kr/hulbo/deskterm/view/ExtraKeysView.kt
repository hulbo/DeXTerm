package kr.hulbo.deskterm.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 소프트 키보드에 없는 키들을 화면 아래에 두 줄로 보여 준다(ESC, Tab, Ctrl, Alt, 방향키, F1~F12 …).
 * 물리 키보드가 연결되면(덱스) 기본 설정에서는 숨는다.
 */
class ExtraKeysView(context: Context) : LinearLayout(context) {

    var terminal: TerminalView? = null
        set(value) {
            field = value
            value?.modifiers?.onChange = { refreshModifiers() }
            refreshModifiers()
        }

    private sealed class Key(val label: String, val repeat: Boolean = false) {
        class Code(label: String, val keyCode: Int, repeat: Boolean = false) : Key(label, repeat)
        class Text(label: String, val text: String) : Key(label)
        object Ctrl : Key("CTRL")
        object Alt : Key("ALT")
        object Fn : Key("Fn")
        object Paste : Key("붙여넣기")
        object Keyboard : Key("⌨")
    }

    private val normalRows: List<List<Key>> = listOf(
        listOf(
            Key.Code("ESC", KeyEvent.KEYCODE_ESCAPE), Key.Text("/", "/"), Key.Text("-", "-"), Key.Text("|", "|"),
            Key.Code("HOME", KeyEvent.KEYCODE_MOVE_HOME), Key.Code("↑", KeyEvent.KEYCODE_DPAD_UP, true),
            Key.Code("END", KeyEvent.KEYCODE_MOVE_END), Key.Code("PGUP", KeyEvent.KEYCODE_PAGE_UP, true), Key.Fn,
        ),
        listOf(
            Key.Code("TAB", KeyEvent.KEYCODE_TAB), Key.Ctrl, Key.Alt, Key.Text("~", "~"),
            Key.Code("←", KeyEvent.KEYCODE_DPAD_LEFT, true), Key.Code("↓", KeyEvent.KEYCODE_DPAD_DOWN, true),
            Key.Code("→", KeyEvent.KEYCODE_DPAD_RIGHT, true), Key.Code("PGDN", KeyEvent.KEYCODE_PAGE_DOWN, true), Key.Paste,
        ),
    )

    private val fnRows: List<List<Key>> = listOf(
        listOf(
            Key.Code("F1", KeyEvent.KEYCODE_F1), Key.Code("F2", KeyEvent.KEYCODE_F2), Key.Code("F3", KeyEvent.KEYCODE_F3),
            Key.Code("F4", KeyEvent.KEYCODE_F4), Key.Code("F5", KeyEvent.KEYCODE_F5), Key.Code("F6", KeyEvent.KEYCODE_F6),
            Key.Code("INS", KeyEvent.KEYCODE_INSERT), Key.Code("DEL", KeyEvent.KEYCODE_FORWARD_DEL, true), Key.Fn,
        ),
        listOf(
            Key.Code("F7", KeyEvent.KEYCODE_F7), Key.Code("F8", KeyEvent.KEYCODE_F8), Key.Code("F9", KeyEvent.KEYCODE_F9),
            Key.Code("F10", KeyEvent.KEYCODE_F10), Key.Code("F11", KeyEvent.KEYCODE_F11), Key.Code("F12", KeyEvent.KEYCODE_F12),
            Key.Text("\\", "\\"), Key.Text("`", "`"), Key.Keyboard,
        ),
    )

    private var fnMode = false
    private val handler = Handler(Looper.getMainLooper())
    private val ctrlViews = ArrayList<TextView>()
    private val altViews = ArrayList<TextView>()
    private val fnViews = ArrayList<TextView>()

    private val bgNormal = 0xFF1E1E1E.toInt()
    private val bgPressed = 0xFF3A3A3A.toInt()
    private val bgActive = 0xFF2E6B8A.toInt()
    private val bgLocked = 0xFF4E9A06.toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(0xFF121212.toInt())
        build()
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun build() {
        removeAllViews()
        ctrlViews.clear(); altViews.clear(); fnViews.clear()
        val rows = if (fnMode) fnRows else normalRows
        for (row in rows) {
            val line = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (k in row) line.addView(makeKey(k), LayoutParams(0, dp(40f).toInt(), 1f))
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        refreshModifiers()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeKey(k: Key): TextView {
        val tv = TextView(context).apply {
            text = k.label
            gravity = Gravity.CENTER
            setTextColor(0xFFE0E0E0.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (k.label.length > 3) 11f else 13f)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(bgNormal)
            isFocusable = false
            isSoundEffectsEnabled = false
            contentDescription = k.label
        }
        when (k) {
            Key.Ctrl -> ctrlViews.add(tv)
            Key.Alt -> altViews.add(tv)
            Key.Fn -> fnViews.add(tv)
            else -> Unit
        }
        var repeater: Runnable? = null
        tv.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    if (k !is Key.Ctrl && k !is Key.Alt && k !is Key.Fn) v.setBackgroundColor(bgPressed)
                    fire(k)
                    if (k.repeat) {
                        val r = object : Runnable {
                            override fun run() {
                                fire(k)
                                handler.postDelayed(this, 50)
                            }
                        }
                        repeater = r
                        handler.postDelayed(r, 400)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    repeater?.let { handler.removeCallbacks(it) }
                    repeater = null
                    if (k !is Key.Ctrl && k !is Key.Alt && k !is Key.Fn) v.setBackgroundColor(bgNormal)
                }
            }
            true
        }
        return tv
    }

    private fun fire(k: Key) {
        val t = terminal ?: return
        when (k) {
            is Key.Code -> t.sendKeyCode(k.keyCode)
            is Key.Text -> t.sendText(k.text)
            Key.Ctrl -> t.modifiers.cycleCtrl()
            Key.Alt -> t.modifiers.cycleAlt()
            Key.Fn -> { fnMode = !fnMode; post { build() } }
            Key.Paste -> t.paste()
            Key.Keyboard -> t.toggleKeyboard()
        }
    }

    private fun refreshModifiers() {
        val m = terminal?.modifiers
        val c = m?.ctrl ?: 0
        val a = m?.alt ?: 0
        fun color(state: Int) = when (state) { 1 -> bgActive; 2 -> bgLocked; else -> bgNormal }
        ctrlViews.forEach { it.setBackgroundColor(color(c)) }
        altViews.forEach { it.setBackgroundColor(color(a)) }
        fnViews.forEach { it.setBackgroundColor(if (fnMode) bgActive else bgNormal) }
    }
}
