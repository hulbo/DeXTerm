package kr.hulbo.deskterm.view

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.Selection
import android.text.Spannable
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kr.hulbo.deskterm.R

/**
 * 편집 모드 — 모바일에서 터미널 글자를 고르고 붙여넣기 쉽게 만든 화면.
 *
 * - 위: 터미널 내용(스크롤백 포함)을 안드로이드 기본 텍스트로 보여 준다. 길게 눌러 선택하고 손잡이로 범위를 조절해
 *   복사·공유하거나, "입력란에 넣기"로 아래 입력란에 옮길 수 있다. 두 손가락으로 글자 크기를 바꾼다.
 * - 아래: 보낼 내용을 붙여넣고 고친 뒤(한글 입력도 자연스럽게) [보내기]로 터미널에 보낸다.
 */
@SuppressLint("ViewConstructor")
class EditModeView(context: Context) : LinearLayout(context) {

    interface Listener {
        /** [text] 를 터미널에 붙여넣는다. [enter] 면 끝에 Enter 를 친다. */
        fun onEditModeSend(text: String, enter: Boolean)
        fun onEditModeClose()
    }

    var listener: Listener? = null

    private val transcript: TextView
    private val scroll: ZoomScrollView
    private val input: EditText
    private val enterBox: CheckBox
    private var textSizeSp = 14f

    private val clipboard = context.getSystemService(ClipboardManager::class.java)

    init {
        orientation = VERTICAL
        setBackgroundColor(BG)
        isClickable = true // 아래 터미널로 터치가 새지 않게

        // ── 머리줄 ──
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(HEADER_BG)
            setPadding(dp(12f), 0, dp(4f), 0)
        }
        header.addView(TextView(context).apply {
            text = context.getString(R.string.edit_mode)
            setTextColor(ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
        })
        header.addView(TextView(context).apply {
            text = context.getString(R.string.edit_mode_hint)
            setTextColor(DIM)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10f), 0, dp(6f), 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val buttons = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        buttons.addView(button("가−") { setTextSizeSp(textSizeSp - 1) })
        buttons.addView(button("가+") { setTextSizeSp(textSizeSp + 1) })
        buttons.addView(button(context.getString(R.string.copy_all)) { copy(transcript.text.toString()) })
        buttons.addView(button(context.getString(R.string.close)) { listener?.onEditModeClose() })
        header.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(buttons)
        }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(44f)))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(44f)))

        // ── 터미널 내용(선택 가능) ──
        transcript = TextView(context).apply {
            setTextColor(FG)
            setHighlightColor(0x804E9A06.toInt())
            setTextIsSelectable(true)
            setPadding(dp(8f), dp(6f), dp(8f), dp(24f))
            setLineSpacing(0f, 1.1f)
            customSelectionActionModeCallback = SelectionMenu()
        }
        scroll = ZoomScrollView(context) { factor -> setTextSizeSp(textSizeSp * factor, quiet = true) }.apply {
            isFillViewport = true
            addView(transcript, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        // ── 보낼 내용 ──
        val bottom = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(HEADER_BG)
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
        }
        input = EditText(context).apply {
            hint = context.getString(R.string.edit_mode_input_hint)
            setHintTextColor(DIM)
            setTextColor(FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            minLines = 1
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            background = GradientDrawable().apply {
                setColor(INPUT_BG)
                cornerRadius = dp(6f).toFloat()
                setStroke(dp(1f), 0xFF3A3A3A.toInt())
            }
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            setOnKeyListener { _, keyCode, e ->
                // Ctrl+Enter = 보내기
                if (e.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ENTER && e.isCtrlPressed) {
                    send(); true
                } else false
            }
        }
        bottom.addView(input, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val actions = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4f), 0, 0)
        }
        enterBox = CheckBox(context).apply {
            text = context.getString(R.string.edit_mode_enter)
            setTextColor(FG)
            isChecked = true
        }
        actions.addView(enterBox, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(button(context.getString(R.string.paste)) { pasteIntoInput() })
        actions.addView(button(context.getString(R.string.clear)) { input.setText("") })
        actions.addView(button(context.getString(R.string.send), primary = true) { send() })
        bottom.addView(actions)
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** 편집 모드를 연다. [preselect] 가 있으면 그 글자를 찾아 선택해 둔다. */
    fun open(text: String, typeface: Typeface, sizeSp: Float, preselect: String?) {
        transcript.typeface = typeface
        input.typeface = typeface
        setTextSizeSp(sizeSp, quiet = true)
        transcript.text = text
        visibility = VISIBLE
        val sel = preselect?.takeIf { it.isNotBlank() }?.let { p -> text.lastIndexOf(p).takeIf { it >= 0 }?.let { it to it + p.length } }
        transcript.post {
            val layout = transcript.layout
            if (sel != null && layout != null) {
                (transcript.text as? Spannable)?.let { Selection.setSelection(it, sel.first, sel.second) }
                val y = layout.getLineTop(layout.getLineForOffset(sel.first))
                scroll.scrollTo(0, (y - scroll.height / 3).coerceAtLeast(0))
            } else {
                scroll.scrollTo(0, transcript.height)
            }
        }
    }

    fun close() {
        hideKeyboard()
        visibility = GONE
        transcript.text = ""
    }

    val isOpen: Boolean get() = visibility == VISIBLE

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE && event.action == KeyEvent.ACTION_UP) {
            listener?.onEditModeClose()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun setTextSizeSp(v: Float, quiet: Boolean = false) {
        textSizeSp = v.coerceIn(6f, 40f)
        transcript.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
        if (!quiet) Toast.makeText(context, context.getString(R.string.font_size_now, textSizeSp.toInt()), Toast.LENGTH_SHORT).show()
    }

    private fun send() {
        val t = input.text.toString()
        if (t.isEmpty() && !enterBox.isChecked) return
        listener?.onEditModeSend(t, enterBox.isChecked)
        input.setText("")
    }

    private fun pasteIntoInput() {
        val clip = clipboard?.primaryClip ?: return
        if (clip.itemCount == 0) return
        val t = clip.getItemAt(0).coerceToText(context)?.toString() ?: return
        insertIntoInput(t)
    }

    private fun insertIntoInput(t: String) {
        val start = input.selectionStart.coerceAtLeast(0)
        val end = input.selectionEnd.coerceAtLeast(0)
        input.text.replace(minOf(start, end), maxOf(start, end), t)
        input.requestFocus()
    }

    private fun copy(t: String) {
        if (t.isEmpty()) return
        clipboard?.setPrimaryClip(ClipData.newPlainText("DeskTerm", t))
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
    }

    private fun selectedTranscript(): String {
        val s = transcript.selectionStart
        val e = transcript.selectionEnd
        if (s < 0 || e < 0 || s == e) return ""
        return transcript.text.subSequence(minOf(s, e), maxOf(s, e)).toString()
    }

    /** 터미널 내용에서 글자를 고르면 뜨는 메뉴에 "입력란에 넣기 / 바로 보내기" 를 더한다. */
    private inner class SelectionMenu : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            menu.add(0, ID_TO_INPUT, 50, R.string.edit_mode_to_input)
            menu.add(0, ID_SEND, 51, R.string.edit_mode_send_now)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            val t = selectedTranscript()
            return when (item.itemId) {
                ID_TO_INPUT -> { insertIntoInput(t); mode.finish(); true }
                ID_SEND -> { mode.finish(); if (t.isNotEmpty()) listener?.onEditModeSend(t, false); true }
                else -> false
            }
        }

        override fun onDestroyActionMode(mode: ActionMode) {}
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(if (primary) 0xFF101010.toInt() else FG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            minWidth = dp(44f)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            background = GradientDrawable().apply {
                setColor(if (primary) ACCENT else 0xFF2A2A2A.toInt())
                cornerRadius = dp(6f).toFloat()
            }
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4f)
                marginEnd = dp(2f)
            }
            isFocusable = false
            setOnClickListener { onClick() }
        }

    private fun dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    /** 두 손가락으로 벌리거나 오므리면 글자 크기를 바꾸는 ScrollView. */
    private class ZoomScrollView(context: Context, private val onScale: (Float) -> Unit) : ScrollView(context) {
        private val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                onScale(d.scaleFactor)
                return true
            }
        })

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            detector.onTouchEvent(ev)
            if (ev.pointerCount > 1 || detector.isInProgress) {
                // 두 손가락 동작 중에는 스크롤·선택으로 넘기지 않는다.
                if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
                return true
            }
            return super.dispatchTouchEvent(ev)
        }
    }

    private companion object {
        const val BG = 0xFF141414.toInt()
        const val HEADER_BG = 0xFF1C1C1C.toInt()
        const val INPUT_BG = 0xFF202020.toInt()
        const val FG = 0xFFE0E0E0.toInt()
        const val DIM = 0xFF8A8A8A.toInt()
        const val ACCENT = 0xFF8AE234.toInt()
        const val ID_TO_INPUT = 0x7e01
        const val ID_SEND = 0x7e02
    }
}
