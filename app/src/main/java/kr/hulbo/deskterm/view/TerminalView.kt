package kr.hulbo.deskterm.view

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.text.InputType
import android.util.AttributeSet
import android.view.ActionMode
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kr.hulbo.deskterm.App
import kr.hulbo.deskterm.R
import kr.hulbo.deskterm.data.Settings
import kr.hulbo.deskterm.ssh.SshSession
import kr.hulbo.deskterm.terminal.ColorSchemes
import kr.hulbo.deskterm.terminal.KeyEncoder
import kr.hulbo.deskterm.terminal.TerminalEmulator
import kr.hulbo.deskterm.terminal.TerminalRow
import kr.hulbo.deskterm.terminal.TextStyle
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * 터미널 화면.
 *
 * 마우스(덱스): 왼쪽 드래그 = 선택(놓으면 자동 복사), 더블클릭 = 단어, 트리플클릭 = 줄,
 *               오른쪽 클릭 = 붙여넣기(PuTTY 와 같음), 가운데 클릭 = 붙여넣기, Ctrl+휠 = 글자 크기.
 * 키보드: Ctrl+Shift+C/V, Ctrl+Insert/Shift+Insert = 복사/붙여넣기, Shift+PgUp/PgDn = 스크롤.
 * 터치: 길게 누르기/두 번 탭 = 단어 선택(핸들로 범위 조절), 드래그 = 스크롤, 두 손가락 벌리기 = 확대/축소,
 *       두 손가락으로 톡 = 바로 붙여넣기(트랙패드의 오른쪽 클릭과 같은 제스처라 PuTTY 처럼 동작).
 */
class TerminalView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs), SshSession.Listener {

    interface Host {
        fun onNewSessionRequested()
        fun onCloseSessionRequested()
        fun onSwitchTab(delta: Int)
        fun onShowContextMenu(x: Float, y: Float)
        fun onConfirmPaste(text: String, proceed: () -> Unit)
        fun onSessionStateChanged(session: SshSession)
        fun onSessionTitleChanged(session: SshSession)
        fun onBell(session: SshSession)
        fun onFontSizeChanged(sizeSp: Float)
        /** 편집 모드(터미널 내용을 일반 텍스트로 보고 선택·복사, 입력란에서 편집 후 보내기)를 연다. [selected] 는 미리 고를 글자. */
        fun onEditModeRequested(selected: String?)
        fun showMessage(text: String)
    }

    var host: Host? = null
    val modifiers = ModifierState()

    var session: SshSession? = null
        private set

    private val renderer = TerminalRenderer()
    private var fontSizeSp = 14f
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val imm = context.getSystemService(InputMethodManager::class.java)

    private var scrollOffset = 0
    private var scrollRemainder = 0f
    private var lastScrollCounter = 0L
    private var lastAlt = false
    private val scroller = OverScroller(context)

    // ── 선택 ──
    private var selActive = false
    private var anchorAbs = 0L
    private var anchorCol = 0
    private var headAbs = 0L
    private var headCol = 0
    private var touchSelection = false
    private var draggingHandle = 0
    private var dragMovesAnchor = false
    private var actionMode: ActionMode? = null
    private var clearingSelection = false
    /** 길게 누른 뒤 손가락을 떼지 않고 끌어 범위를 넓히는 중. */
    private var longPressDragging = false
    private var wordStartAbs = 0L
    private var wordStartCol = 0
    private var wordEndAbs = 0L
    private var wordEndCol = 0

    // ── 마우스 ──
    private var mouseSelecting = false
    private var mouseReporting = false
    private var mouseButton = 0
    private var lastClickTime = 0L
    private var clickCount = 0
    private var lastClickCol = -1
    private var lastClickAbs = Long.MIN_VALUE

    // ── 입력기 ──
    private var composing = ""

    private var scaling = false
    private var scaleAccum = 1f
    private val twoFingerTap = TwoFingerTap(
        slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat(),
        maxDurationMs = maxOf(450L, ViewConfiguration.getLongPressTimeout().toLong()),
    )

    private val density = resources.displayMetrics.density
    private val handleRadius = 11f * density
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF33B5E5.toInt() }
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isHapticFeedbackEnabled = true
        applySettings()
    }

    // ════════════════════════════════════════════════════════════════════
    //  세션 / 설정
    // ════════════════════════════════════════════════════════════════════

    fun attachSession(s: SshSession?) {
        if (s === session) return
        session?.removeListener(this)
        clearSelection()
        session = s
        scrollOffset = 0
        composing = ""
        if (s != null) {
            if (isAttachedToWindow) s.addListener(this)
            s.emulator.setBasePalette(ColorSchemes.byId(App.settings.colorScheme).palette)
            lastAlt = s.emulator.isAltScreen
            lastScrollCounter = s.emulator.screen.scrollCounter
            updateSize()
        }
        invalidate()
    }

    /** 글꼴·색 등 설정을 다시 읽는다. */
    fun applySettings() {
        val st = App.settings
        fontSizeSp = st.fontSize
        renderer.boldIsBright = st.boldIsBright
        session?.emulator?.setBasePalette(ColorSchemes.byId(st.colorScheme).palette)
        configureFont()
        invalidate()
    }

    /** 터미널이 쓰는 글꼴(편집 모드도 같은 글꼴로 보여 준다). */
    fun terminalTypeface(): Typeface = loadTypeface()

    private fun loadTypeface(): Typeface {
        val path = App.settings.fontPath ?: return Typeface.MONOSPACE
        return runCatching { if (File(path).exists()) Typeface.createFromFile(path) else null }.getOrNull()
            ?: Typeface.MONOSPACE
    }

    private fun configureFont() {
        val px = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, fontSizeSp, resources.displayMetrics,
        )
        renderer.configure(loadTypeface(), px)
        updateSize()
    }

    fun setFontSize(sp: Float) {
        val v = sp.coerceIn(Settings.MIN_FONT, Settings.MAX_FONT)
        if (v == fontSizeSp) return
        fontSizeSp = v
        configureFont()
        invalidate()
        host?.onFontSizeChanged(v)
    }

    fun zoom(step: Int) = setFontSize(fontSizeSp + step)

    val fontSize: Float get() = fontSizeSp

    private fun updateSize() {
        val s = session ?: return
        if (width == 0 || height == 0) return
        val cols = ((width - paddingLeft - paddingRight) / renderer.cellW).toInt().coerceAtLeast(4)
        val rows = ((height - paddingTop - paddingBottom) / renderer.cellH).coerceAtLeast(2)
        s.resize(cols, rows, width, height)
        scrollOffset = scrollOffset.coerceIn(0, s.emulator.screen.history)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateSize()
        actionMode?.invalidateContentRect()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        session?.addListener(this)
    }

    override fun onDetachedFromWindow() {
        session?.removeListener(this)
        finishActionMode()
        super.onDetachedFromWindow()
    }

    // ── SshSession.Listener ──

    override fun onScreenChanged(session: SshSession) {
        if (session !== this.session) return
        postInvalidateOnAnimation()
    }

    override fun onStateChanged(session: SshSession) {
        host?.onSessionStateChanged(session)
        invalidate()
    }

    override fun onTitleChanged(session: SshSession) {
        host?.onSessionTitleChanged(session)
    }

    override fun onBell(session: SshSession) {
        host?.onBell(session)
    }

    override fun onPrompt(session: SshSession) {
        // 비밀번호 등을 물을 때 화면 키보드를 띄운다. 물리 키보드가 있거나 덱스·PC 화면이면 띄우지 않는다.
        if (session === this.session && !hasHardwareKeyboard() && !DesktopMode.isDesktop(context)) showKeyboard()
    }

    override fun onRemoteClipboard(session: SshSession, text: String) {
        if (Build.VERSION.SDK_INT < 33) host?.showMessage(context.getString(R.string.copied_remote))
    }

    // ════════════════════════════════════════════════════════════════════
    //  그리기
    // ════════════════════════════════════════════════════════════════════

    override fun onDraw(canvas: Canvas) {
        val s = session
        if (s == null) {
            val pal = ColorSchemes.byId(App.settings.colorScheme).palette
            canvas.drawColor(pal[TextStyle.COLOR_BG])
            overlayPaint.color = pal[TextStyle.COLOR_FG]
            overlayPaint.textSize = 16f * density
            overlayPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(context.getString(R.string.no_session), width / 2f, height / 2f, overlayPaint)
            return
        }
        val emu = s.emulator
        syncScroll(emu)
        val sel = selectionRange(emu)
        renderer.draw(
            canvas, emu, scrollOffset, paddingLeft.toFloat(), paddingTop.toFloat(), sel,
            TerminalRenderer.CursorInfo(emu.cursorVisible, isFocused && hasWindowFocus(), emu.cursorStyle),
            composing,
        )
        if (touchSelection && sel != null) drawHandles(canvas, sel)
        if (scrollOffset > 0) drawScrollbar(canvas, emu)
    }

    private fun syncScroll(emu: TerminalEmulator) {
        val screen = emu.screen
        if (emu.isAltScreen != lastAlt) {
            lastAlt = emu.isAltScreen
            lastScrollCounter = screen.scrollCounter
            scrollOffset = 0
            clearSelection()
        }
        val sc = screen.scrollCounter
        if (sc != lastScrollCounter) {
            // 스크롤해서 과거를 보고 있으면 새 출력이 와도 보던 자리에 머문다.
            if (scrollOffset > 0) scrollOffset += (sc - lastScrollCounter).toInt()
            lastScrollCounter = sc
        }
        scrollOffset = scrollOffset.coerceIn(0, screen.history)
    }

    private fun drawScrollbar(canvas: Canvas, emu: TerminalEmulator) {
        val total = emu.screen.history + emu.rows
        val viewH = height - paddingTop - paddingBottom
        val thumbH = maxOf(24f * density, viewH * emu.rows.toFloat() / total)
        val pos = (emu.screen.history - scrollOffset).toFloat() / maxOf(1, emu.screen.history)
        val top = paddingTop + (viewH - thumbH) * pos
        overlayPaint.color = 0x88AAAAAA.toInt()
        val w = 4f * density
        canvas.drawRoundRect(width - w - 2 * density, top, width - 2 * density, top + thumbH, w, w, overlayPaint)
    }

    private fun drawHandles(canvas: Canvas, sel: TerminalRenderer.Selection) {
        startHandlePos(sel)?.let { (x, y) -> drawHandle(canvas, x, y) }
        endHandlePos(sel)?.let { (x, y) -> drawHandle(canvas, x, y) }
    }

    private fun drawHandle(canvas: Canvas, x: Float, y: Float) {
        canvas.drawRect(x - density, y - renderer.cellH, x + density, y, handlePaint)
        canvas.drawCircle(x, y + handleRadius, handleRadius, handlePaint)
    }

    private fun rowTop(ext: Int): Float = paddingTop + (ext + scrollOffset) * renderer.cellH.toFloat()

    private fun startHandlePos(sel: TerminalRenderer.Selection): Pair<Float, Float>? {
        val y = rowTop(sel.startRow) + renderer.cellH
        if (y < paddingTop || y > height + renderer.cellH) return null
        return (paddingLeft + sel.startCol * renderer.cellW) to y
    }

    private fun endHandlePos(sel: TerminalRenderer.Selection): Pair<Float, Float>? {
        val y = rowTop(sel.endRow) + renderer.cellH
        if (y < paddingTop || y > height + renderer.cellH) return null
        return (paddingLeft + (sel.endCol + 1) * renderer.cellW) to y
    }

    // ════════════════════════════════════════════════════════════════════
    //  선택 / 복사 / 붙여넣기
    // ════════════════════════════════════════════════════════════════════

    private fun selectionRange(emu: TerminalEmulator): TerminalRenderer.Selection? {
        if (!selActive) return null
        val sc = emu.screen.scrollCounter
        val a = (anchorAbs - sc).toInt()
        val h = (headAbs - sc).toInt()
        var sr: Int; var scol: Int; var er: Int; var ecol: Int
        if (a < h || (a == h && anchorCol <= headCol)) {
            sr = a; scol = anchorCol; er = h; ecol = headCol
        } else {
            sr = h; scol = headCol; er = a; ecol = anchorCol
        }
        val minRow = -emu.screen.history
        if (er < minRow) return null
        if (sr < minRow) { sr = minRow; scol = 0 }
        er = er.coerceAtMost(emu.rows - 1)
        // 폭 2 문자의 반쪽만 걸치지 않게 넓힌다.
        val startRow = emu.screen.row(sr)
        if (scol in 1 until startRow.cols && startRow.text[scol] == TerminalRow.WIDE_TAIL) scol--
        val endRow = emu.screen.row(er)
        if (ecol + 1 < endRow.cols && endRow.text[ecol + 1] == TerminalRow.WIDE_TAIL) ecol++
        return TerminalRenderer.Selection(sr, scol, er, ecol)
    }

    val hasSelection: Boolean get() = selActive

    private fun setSelection(r1: Int, c1: Int, r2: Int, c2: Int) {
        val sc = session?.emulator?.screen?.scrollCounter ?: return
        anchorAbs = r1 + sc; anchorCol = c1
        headAbs = r2 + sc; headCol = c2
        selActive = true
        invalidate()
    }

    fun clearSelection() {
        if (clearingSelection) return
        clearingSelection = true
        val had = selActive || touchSelection
        selActive = false
        touchSelection = false
        mouseSelecting = false
        finishActionMode()
        clearingSelection = false
        if (had) invalidate()
    }

    fun selectAll() {
        val emu = session?.emulator ?: return
        setSelection(-emu.screen.history, 0, emu.rows - 1, emu.cols - 1)
        actionMode?.invalidateContentRect()
    }

    private fun isWordChar(cp: Int): Boolean =
        cp == TerminalRow.WIDE_TAIL || (cp > 0x20 && (Character.isLetterOrDigit(cp) || WORD_EXTRA.indexOf(cp.toChar()) >= 0))

    private fun selectWord(ext: Int, col: Int) {
        val emu = session?.emulator ?: return
        val row = emu.screen.row(ext)
        var c = col.coerceIn(0, row.cols - 1)
        if (row.text[c] == TerminalRow.WIDE_TAIL && c > 0) c--
        if (!isWordChar(row.text[c]) || row.text[c] == TerminalRow.BLANK) {
            setSelection(ext, c, ext, c)
            return
        }
        var s = c
        while (s > 0 && isWordChar(row.text[s - 1])) s--
        var e = c
        while (e < row.cols - 1 && isWordChar(row.text[e + 1])) e++
        setSelection(ext, s, ext, e)
    }

    private fun selectLine(ext: Int) {
        val emu = session?.emulator ?: return
        var start = ext
        while (start > -emu.screen.history && emu.screen.row(start - 1).wrapped) start--
        var end = ext
        while (end < emu.rows - 1 && emu.screen.row(end).wrapped) end++
        setSelection(start, 0, end, emu.cols - 1)
    }

    /** 지금 선택한 글자(없으면 null). */
    fun selectedText(): String? {
        val emu = session?.emulator ?: return null
        val r = selectionRange(emu) ?: return null
        return emu.getText(r.startRow, r.startCol, r.endRow, r.endCol).takeIf { it.isNotEmpty() }
    }

    /** 스크롤백을 포함한 터미널 전체 내용(끝의 빈 줄 제외). 편집 모드에서 쓴다. */
    fun transcript(): String {
        val emu = session?.emulator ?: return ""
        return emu.getText(-emu.screen.history, 0, emu.rows - 1, emu.cols - 1).trimEnd('\n', ' ')
    }

    /** 선택한 글자를 클립보드로. */
    fun copySelection(showToast: Boolean = true): Boolean {
        val emu = session?.emulator ?: return false
        val r = selectionRange(emu) ?: return false
        val text = emu.getText(r.startRow, r.startCol, r.endRow, r.endCol)
        if (text.isEmpty()) return false
        clipboard.setPrimaryClip(ClipData.newPlainText("DeskTerm", text))
        // 안드로이드 13 부터는 시스템이 복사 알림을 직접 띄운다.
        if (showToast && Build.VERSION.SDK_INT < 33) host?.showMessage(context.getString(R.string.copied))
        return true
    }

    /** 클립보드 내용을 서버로 보낸다. */
    fun paste() {
        val s = session ?: return
        val clip = clipboard.primaryClip
        val text = if (clip == null || clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) {
            host?.showMessage(context.getString(R.string.clipboard_empty))
            return
        }
        val go = {
            if (s.isPrompting) s.write(text) else s.write(s.emulator.preparePaste(text))
            scrollToBottom()
        }
        if (App.settings.confirmMultilinePaste && !s.isPrompting && text.trimEnd().contains('\n')) {
            host?.onConfirmPaste(text, go)
        } else {
            go()
        }
    }

    private fun finishActionMode() {
        val m = actionMode ?: return
        actionMode = null
        m.finish()
    }

    private fun startSelectionActionMode() {
        if (actionMode != null) {
            actionMode?.invalidateContentRect()
            return
        }
        actionMode = startActionMode(object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                menu.add(0, ID_COPY, 0, R.string.copy)
                menu.add(0, ID_PASTE, 1, R.string.paste)
                menu.add(0, ID_SELECT_ALL, 2, R.string.select_all)
                menu.add(0, ID_EDIT_MODE, 3, R.string.edit_mode)
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                when (item.itemId) {
                    ID_COPY -> { copySelection(); clearSelection() }
                    ID_PASTE -> { clearSelection(); paste() }
                    ID_SELECT_ALL -> { selectAll(); return true }
                    ID_EDIT_MODE -> {
                        val sel = selectedText()
                        clearSelection()
                        host?.onEditModeRequested(sel)
                    }
                }
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                if (actionMode === mode) {
                    actionMode = null
                    clearSelection()
                }
            }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
                val emu = session?.emulator
                val sel = emu?.let { selectionRange(it) }
                if (sel == null) {
                    outRect.set(0, 0, width, height / 3)
                    return
                }
                val top = rowTop(sel.startRow).coerceIn(0f, height.toFloat())
                val bottom = (rowTop(sel.endRow) + renderer.cellH + handleRadius * 2).coerceIn(top, height.toFloat())
                val l = if (sel.startRow == sel.endRow) paddingLeft + sel.startCol * renderer.cellW else 0f
                val r = if (sel.startRow == sel.endRow) paddingLeft + (sel.endCol + 1) * renderer.cellW else width.toFloat()
                outRect.set(l.toInt(), top.toInt(), r.toInt(), bottom.toInt())
            }
        }, ActionMode.TYPE_FLOATING)
    }

    // ════════════════════════════════════════════════════════════════════
    //  스크롤
    // ════════════════════════════════════════════════════════════════════

    fun scrollToBottom() {
        scroller.forceFinished(true)
        if (scrollOffset != 0) {
            scrollOffset = 0
            invalidate()
        }
    }

    /** 양수 = 과거 쪽(위)으로. */
    private fun scrollBy(lines: Int) {
        val emu = session?.emulator ?: return
        val n = (scrollOffset + lines).coerceIn(0, emu.screen.history)
        if (n != scrollOffset) {
            scrollOffset = n
            invalidate()
        }
    }

    /** 휠/드래그 한 단위. 양수 = 위로. 전체화면 프로그램이면 그쪽에 보낸다. */
    private fun wheel(lines: Int, x: Float, y: Float) {
        val s = session ?: return
        val emu = s.emulator
        if (lines == 0) return
        if (emu.mouseTracking != TerminalEmulator.MOUSE_NONE) {
            val col = colAt(x); val row = screenRowAt(y)
            repeat(abs(lines)) { emu.sendMouse(if (lines > 0) 64 else 65, col, row, pressed = true, motion = false) }
            return
        }
        if (emu.isAltScreen) {
            if (emu.alternateScroll) {
                val seq = if (lines > 0) (if (emu.appCursorKeys) "\u001bOA" else "\u001b[A")
                else (if (emu.appCursorKeys) "\u001bOB" else "\u001b[B")
                s.write(seq.repeat(abs(lines)))
            }
            return
        }
        scrollBy(lines)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            val emu = session?.emulator ?: return
            scrollOffset = (scroller.currY / renderer.cellH).coerceIn(0, emu.screen.history)
            postInvalidateOnAnimation()
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  좌표
    // ════════════════════════════════════════════════════════════════════

    private fun colAt(x: Float): Int {
        val cols = session?.emulator?.cols ?: 1
        return floor((x - paddingLeft) / renderer.cellW).toInt().coerceIn(0, cols - 1)
    }

    private fun screenRowAt(y: Float): Int {
        val rows = session?.emulator?.rows ?: 1
        return floor((y - paddingTop) / renderer.cellH).toInt().coerceIn(0, rows - 1)
    }

    private fun absOf(ext: Int): Long = ext + (session?.emulator?.screen?.scrollCounter ?: 0L)

    // ════════════════════════════════════════════════════════════════════
    //  마우스
    // ════════════════════════════════════════════════════════════════════

    override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): PointerIcon =
        PointerIcon.getSystemIcon(context, PointerIcon.TYPE_TEXT)

    private fun mouseMods(e: MotionEvent): Int {
        var m = 0
        if ((e.metaState and KeyEvent.META_SHIFT_ON != 0)) m = m or 4
        if (e.metaState and KeyEvent.META_ALT_ON != 0) m = m or 8
        if ((e.metaState and KeyEvent.META_CTRL_ON != 0)) m = m or 16
        return m
    }

    private fun onMouseEvent(e: MotionEvent, s: SshSession): Boolean {
        val emu = s.emulator
        val col = colAt(e.x)
        val srow = screenRowAt(e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!isFocused) requestFocus()
                val b = e.buttonState
                mouseButton = when {
                    b and MotionEvent.BUTTON_SECONDARY != 0 -> 2
                    b and MotionEvent.BUTTON_TERTIARY != 0 -> 1
                    else -> 0
                }
                // 서버 프로그램이 마우스를 쓰면(vim, htop, mc …) 클릭을 그쪽에 보낸다. Shift 를 누르면 선택이 우선.
                if (emu.mouseTracking != TerminalEmulator.MOUSE_NONE && !(e.metaState and KeyEvent.META_SHIFT_ON != 0)) {
                    emu.sendMouse(mouseButton, col, srow, pressed = true, motion = false, modifiers = mouseMods(e))
                    mouseReporting = true
                    return true
                }
                if (mouseButton == 2) {
                    if (App.settings.rightClick == Settings.RIGHT_MENU) host?.onShowContextMenu(e.x, e.y) else paste()
                    return true
                }
                if (mouseButton == 1) {
                    paste()
                    return true
                }
                val ext = srow - scrollOffset
                val abs = absOf(ext)
                clickCount = if (e.eventTime - lastClickTime < DOUBLE_CLICK_MS && col == lastClickCol && abs == lastClickAbs) {
                    clickCount % 3 + 1
                } else 1
                lastClickTime = e.eventTime
                lastClickCol = col
                lastClickAbs = abs
                touchSelection = false
                finishActionMode()
                when (clickCount) {
                    1 -> {
                        selActive = false
                        anchorAbs = abs; anchorCol = col
                        headAbs = abs; headCol = col
                    }
                    2 -> selectWord(ext, col)
                    else -> selectLine(ext)
                }
                mouseSelecting = true
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (mouseReporting) {
                    if (emu.mouseTracking == TerminalEmulator.MOUSE_BUTTON || emu.mouseTracking == TerminalEmulator.MOUSE_ANY) {
                        emu.sendMouse(mouseButton, col, srow, pressed = true, motion = true, modifiers = mouseMods(e))
                    }
                    return true
                }
                if (mouseSelecting) {
                    if (e.y < paddingTop) scrollBy(1) else if (e.y > height - paddingBottom) scrollBy(-1)
                    val ext = screenRowAt(e.y) - scrollOffset
                    val a = absOf(ext)
                    if (clickCount == 1) {
                        if (a != headAbs || col != headCol) {
                            headAbs = a; headCol = col
                            if (headAbs != anchorAbs || headCol != anchorCol) selActive = true
                        }
                    } else {
                        // 단어/줄 선택 뒤 끌면 그 지점까지 넓힌다.
                        headAbs = a
                        headCol = if (clickCount == 3) emu.cols - 1 else col
                    }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (mouseReporting) {
                    emu.sendMouse(mouseButton, col, srow, pressed = false, motion = false, modifiers = mouseMods(e))
                    mouseReporting = false
                    return true
                }
                if (mouseSelecting) {
                    mouseSelecting = false
                    if (selActive && App.settings.copyOnSelect) copySelection(showToast = true)
                }
                return true
            }
        }
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        val s = session ?: return super.onGenericMotionEvent(e)
        if (e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) {
            when (e.actionMasked) {
                MotionEvent.ACTION_SCROLL -> {
                    val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    if (v == 0f) return super.onGenericMotionEvent(e)
                    if ((e.metaState and KeyEvent.META_CTRL_ON != 0)) {
                        zoom(if (v > 0) 1 else -1)
                        return true
                    }
                    var lines = (v * 3).roundToInt()
                    if (lines == 0) lines = sign(v).toInt()
                    wheel(lines, e.x, e.y)
                    return true
                }
                MotionEvent.ACTION_HOVER_MOVE -> {
                    val emu = s.emulator
                    if (emu.mouseTracking == TerminalEmulator.MOUSE_ANY) {
                        emu.sendMouse(3, colAt(e.x), screenRowAt(e.y), pressed = true, motion = true, modifiers = mouseMods(e))
                    }
                    return true
                }
                MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE -> return true
            }
        }
        return super.onGenericMotionEvent(e)
    }

    // ════════════════════════════════════════════════════════════════════
    //  터치
    // ════════════════════════════════════════════════════════════════════

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            val s = session ?: return true
            if (selActive || touchSelection) {
                clearSelection()
                return true
            }
            val emu = s.emulator
            if (emu.mouseTracking != TerminalEmulator.MOUSE_NONE) {
                val col = colAt(e.x); val row = screenRowAt(e.y)
                emu.sendMouse(0, col, row, pressed = true, motion = false)
                emu.sendMouse(0, col, row, pressed = false, motion = false)
            }
            showKeyboard()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            beginTouchSelection(e)
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            if (scaling) return
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            beginTouchSelection(e)
            // 손가락을 떼지 않고 끌면 거기까지 넓힌다(윈도우 터미널·PuTTY 의 드래그 선택과 같은 모양).
            longPressDragging = selActive
            wordStartAbs = anchorAbs; wordStartCol = anchorCol
            wordEndAbs = headAbs; wordEndCol = headCol
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (scaling) return true
            scrollRemainder += dy
            val lines = (scrollRemainder / renderer.cellH).toInt()
            if (lines != 0) {
                scrollRemainder -= lines * renderer.cellH
                wheel(-lines, e2.x, e2.y)
            }
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            val emu = session?.emulator ?: return true
            if (scaling || emu.isAltScreen || emu.mouseTracking != TerminalEmulator.MOUSE_NONE) return true
            scroller.fling(0, scrollOffset * renderer.cellH, 0, vy.toInt(), 0, 0, 0, emu.screen.history * renderer.cellH)
            postInvalidateOnAnimation()
            return true
        }
    })

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            scaling = true
            scaleAccum = 1f
            twoFingerTap.cancel()
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            scaleAccum *= detector.scaleFactor
            if (abs(scaleAccum - 1f) > 0.08f) {
                setFontSize((fontSizeSp * scaleAccum).roundToInt().toFloat().let { if (it == fontSizeSp) fontSizeSp + sign(scaleAccum - 1f) else it })
                scaleAccum = 1f
            }
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            scaling = false
        }
    })

    private fun beginTouchSelection(e: MotionEvent) {
        val ext = screenRowAt(e.y) - scrollOffset
        selectWord(ext, colAt(e.x))
        touchSelection = true
        startSelectionActionMode()
        invalidate()
    }

    private fun hitHandle(x: Float, y: Float): Int {
        val emu = session?.emulator ?: return 0
        val sel = selectionRange(emu) ?: return 0
        val slop = handleRadius * 2.6f
        val sp = startHandlePos(sel)
        val ep = endHandlePos(sel)
        val ds = sp?.let { hypot(x - it.first, y - (it.second + handleRadius)) } ?: Float.MAX_VALUE
        val de = ep?.let { hypot(x - it.first, y - (it.second + handleRadius)) } ?: Float.MAX_VALUE
        return when {
            ds > slop && de > slop -> 0
            ds <= de -> 1
            else -> 2
        }
    }

    private fun moveHandle(x: Float, y: Float) {
        val emu = session?.emulator ?: return
        val targetY = y - handleRadius - renderer.cellH / 2f
        if (targetY < paddingTop) scrollBy(1) else if (y > height - paddingBottom) scrollBy(-1)
        val ext = screenRowAt(targetY) - scrollOffset
        val a = absOf(ext)
        var col = colAt(x + if (draggingHandle == 2) -renderer.cellW / 2 else renderer.cellW / 2)
        if (draggingHandle == 2) col = col.coerceAtMost(emu.cols - 1)
        if (dragMovesAnchor) { anchorAbs = a; anchorCol = col } else { headAbs = a; headCol = col }
        invalidate()
    }

    /** 두 손가락 탭 감지기에 이벤트를 넘기고, 방금 손가락이 다 떨어지며 탭이 완성되었으면 true. */
    private fun feedTwoFingerTap(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> twoFingerTap.onDown(e.getPointerId(0), e.x, e.y, e.eventTime)
            MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                twoFingerTap.onPointerDown(e.getPointerId(i), e.getX(i), e.getY(i), e.eventTime)
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) twoFingerTap.onMove(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_POINTER_UP -> twoFingerTap.onPointerUp(e.eventTime)
            MotionEvent.ACTION_UP -> return twoFingerTap.onUp(e.eventTime)
            MotionEvent.ACTION_CANCEL -> twoFingerTap.cancel()
        }
        return false
    }

    /** 두 손가락 탭 = PuTTY 의 오른쪽 클릭. 설정의 "오른쪽 클릭" 동작(바로 붙여넣기 / 메뉴)을 그대로 따른다. */
    private fun onTwoFingerTap(x: Float, y: Float) {
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        if (selActive || touchSelection) clearSelection()
        if (App.settings.rightClick == Settings.RIGHT_MENU) host?.onShowContextMenu(x, y) else paste()
    }

    /** 길게 누른 채 끄는 동안: 처음 잡은 단어를 기준으로 손가락 위치까지 선택을 넓힌다. */
    private fun extendDragSelection(x: Float, y: Float) {
        if (session == null) return
        if (actionMode != null) finishActionMode() // 끄는 동안에는 메뉴가 글자를 가리지 않게 숨긴다
        if (y < paddingTop) scrollBy(1) else if (y > height - paddingBottom) scrollBy(-1)
        val a = absOf(screenRowAt(y) - scrollOffset)
        val c = colAt(x)
        val beforeWord = a < wordStartAbs || (a == wordStartAbs && c < wordStartCol)
        val afterWord = a > wordEndAbs || (a == wordEndAbs && c > wordEndCol)
        when {
            beforeWord -> { anchorAbs = wordEndAbs; anchorCol = wordEndCol; headAbs = a; headCol = c }
            afterWord -> { anchorAbs = wordStartAbs; anchorCol = wordStartCol; headAbs = a; headCol = c }
            else -> { anchorAbs = wordStartAbs; anchorCol = wordStartCol; headAbs = wordEndAbs; headCol = wordEndCol }
        }
        selActive = true
        invalidate()
    }

    /** 손가락으로 고르기를 마쳤을 때: 설정이 켜져 있으면 PuTTY 처럼 바로 복사하고, 복사/붙여넣기 메뉴를 띄운다. */
    private fun touchSelectionFinished() {
        if (selActive && App.settings.copyOnSelect) copySelection(showToast = true)
        startSelectionActionMode()
    }

    private fun onTouch(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        if (feedTwoFingerTap(e)) {
            draggingHandle = 0
            longPressDragging = false
            gestures.onTouchEvent(e) // 두 번째 손가락이 닿을 때 탭·길게 누르기는 이미 취소되었으므로 상태만 정리된다.
            onTwoFingerTap(e.x, e.y)
            return true
        }
        if (longPressDragging && e.actionMasked != MotionEvent.ACTION_DOWN) {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1) extendDragSelection(e.x, e.y)
                MotionEvent.ACTION_UP -> { longPressDragging = false; touchSelectionFinished() }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> longPressDragging = false
            }
            gestures.onTouchEvent(e) // 길게 누르기 중의 움직임은 무시하고, 손을 떼면 상태를 정리한다
            return true
        }
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            longPressDragging = false
            scroller.forceFinished(true)
            scrollRemainder = 0f
            draggingHandle = if (touchSelection && selActive) hitHandle(e.x, e.y) else 0
            if (draggingHandle != 0) {
                val anchorFirst = anchorAbs < headAbs || (anchorAbs == headAbs && anchorCol <= headCol)
                // 시작 핸들을 잡았으면 둘 중 앞쪽 점을, 끝 핸들이면 뒤쪽 점을 움직인다.
                dragMovesAnchor = if (draggingHandle == 1) anchorFirst else !anchorFirst
            }
        }
        if (draggingHandle != 0) {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> moveHandle(e.x, e.y)
                MotionEvent.ACTION_UP -> {
                    draggingHandle = 0
                    touchSelectionFinished()
                }
                MotionEvent.ACTION_CANCEL -> {
                    draggingHandle = 0
                    if (actionMode == null) startSelectionActionMode() else actionMode?.invalidateContentRect()
                }
            }
            return true
        }
        if (!scaling || e.actionMasked == MotionEvent.ACTION_UP) gestures.onTouchEvent(e)
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = session ?: return super.onTouchEvent(e)
        return if (e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) onMouseEvent(e, s) else onTouch(e)
    }

    // ════════════════════════════════════════════════════════════════════
    //  키보드
    // ════════════════════════════════════════════════════════════════════

    fun hasHardwareKeyboard(): Boolean {
        val c = resources.configuration
        return c.keyboard == Configuration.KEYBOARD_QWERTY && c.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    }

    fun showKeyboard() {
        requestFocus()
        imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    fun toggleKeyboard() {
        val visible = ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (visible) imm.hideSoftInputFromWindow(windowToken, 0) else showKeyboard()
    }

    /** 서버로 보낸다(선택 해제·맨 아래로 스크롤 포함). */
    private fun send(text: String) {
        val s = session ?: return
        if (selActive && !mouseSelecting) clearSelection()
        scrollToBottom()
        s.write(text)
    }

    /** 글자 입력(소프트 키보드·특수키 줄). 특수키 줄의 Ctrl/Alt 가 켜져 있으면 적용한다. */
    fun sendText(text: String) {
        if (text.isEmpty()) return
        val t = text.replace("\r\n", "\r").replace('\n', '\r')
        val mods = modifiers.consume()
        if (mods != 0 && t.codePointCount(0, t.length) == 1) {
            send(KeyEncoder.applyModifiers(t.codePointAt(0), mods and KeyEncoder.MOD_CTRL != 0, mods and KeyEncoder.MOD_ALT != 0))
        } else {
            send(t)
        }
    }

    /** 특수키(방향키 등) — 특수키 줄에서 부른다. */
    fun sendKeyCode(keyCode: Int) {
        val emu = session?.emulator ?: return
        val mods = modifiers.consume()
        KeyEncoder.special(keyCode, mods, emu.appCursorKeys, emu.appKeypad)?.let { send(it) }
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = if (App.settings.imeMode == Settings.IME_ASCII) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION
        return TerminalInputConnection()
    }

    /**
     * 소프트 키보드 연결. 한글은 조합 중인 글자를 커서 자리에 미리 보여 주고([composing]),
     * 조합이 끝나 확정될 때 서버로 보낸다.
     */
    private inner class TerminalInputConnection : BaseInputConnection(this@TerminalView, true) {

        private fun flush() {
            val ed = editable ?: return
            val text = ed.toString()
            if (text.isNotEmpty()) sendText(text)
            ed.clear()
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            super.commitText(text, newCursorPosition)
            composing = ""
            flush()
            invalidate()
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            super.setComposingText(text, newCursorPosition)
            composing = text?.toString().orEmpty()
            if (composing.isNotEmpty()) scrollToBottom()
            invalidate()
            return true
        }

        override fun finishComposingText(): Boolean {
            super.finishComposingText()
            composing = ""
            flush()
            invalidate()
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            val ed = editable
            if (ed == null || ed.isEmpty()) {
                // 보낼 글자가 남아 있지 않으면 서버 쪽 글자를 지운다(백스페이스).
                repeat(beforeLength.coerceAtMost(64)) { send("\u007f") }
                return true
            }
            return super.deleteSurroundingText(beforeLength, afterLength)
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            flush()
            send("\r")
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            // 조합 중에 특수키가 오면 조합을 먼저 확정한다.
            if (event.action == KeyEvent.ACTION_DOWN && composing.isNotEmpty()) finishComposingText()
            return super.sendKeyEvent(event)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (handleShortcut(keyCode, event)) return true
        val s = session ?: return super.onKeyDown(keyCode, event)
        if (event.isSystem && keyCode != KeyEvent.KEYCODE_ESCAPE) return super.onKeyDown(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)

        val emu = s.emulator
        val mods = KeyEncoder.modifiers(event.metaState) or modifiers.mods()
        KeyEncoder.special(keyCode, mods, emu.appCursorKeys, emu.appKeypad)?.let {
            modifiers.consume()
            send(it)
            return true
        }
        val stripped = event.metaState and
            (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_MASK or KeyEvent.META_META_MASK).inv()
        val cp = event.getUnicodeChar(stripped)
        if (cp == 0) return super.onKeyDown(keyCode, event)
        if (cp and KeyCharacterMap.COMBINING_ACCENT != 0) return true
        val m = modifiers.consume()
        val ctrl = event.isCtrlPressed || m and KeyEncoder.MOD_CTRL != 0
        val alt = event.isAltPressed || m and KeyEncoder.MOD_ALT != 0
        send(KeyEncoder.applyModifiers(cp, ctrl, alt))
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (session == null || event.isSystem || keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyUp(keyCode, event)
        return true
    }

    override fun onKeyMultiple(keyCode: Int, repeatCount: Int, event: KeyEvent): Boolean {
        // 일부 입력기는 여러 글자를 한꺼번에 이 방식으로 보낸다.
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN && event.characters != null) {
            sendText(event.characters)
            return true
        }
        return super.onKeyMultiple(keyCode, repeatCount, event)
    }

    private fun handleShortcut(keyCode: Int, e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN) return false
        val ctrl = (e.metaState and KeyEvent.META_CTRL_ON != 0)
        val shift = (e.metaState and KeyEvent.META_SHIFT_ON != 0)
        val alt = e.isAltPressed
        if (ctrl && shift && !alt) {
            when (keyCode) {
                KeyEvent.KEYCODE_C -> { copySelection(); return true }
                KeyEvent.KEYCODE_V -> { paste(); return true }
                KeyEvent.KEYCODE_A -> { selectAll(); return true }
                KeyEvent.KEYCODE_T -> { host?.onNewSessionRequested(); return true }
                KeyEvent.KEYCODE_E -> { host?.onEditModeRequested(selectedText()); return true }
                KeyEvent.KEYCODE_W -> { host?.onCloseSessionRequested(); return true }
                KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> { zoom(1); return true }
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> { zoom(-1); return true }
                KeyEvent.KEYCODE_0 -> { setFontSize(14f); return true }
            }
        }
        if (ctrl && !alt && keyCode == KeyEvent.KEYCODE_TAB) {
            host?.onSwitchTab(if (shift) -1 else 1)
            return true
        }
        if (ctrl && !shift && !alt && keyCode == KeyEvent.KEYCODE_INSERT) {
            copySelection()
            return true
        }
        if (shift && !ctrl && !alt) {
            val emu = session?.emulator
            when (keyCode) {
                KeyEvent.KEYCODE_INSERT -> { paste(); return true }
                KeyEvent.KEYCODE_PAGE_UP -> if (emu != null && !emu.isAltScreen) { scrollBy(emu.rows - 1); return true }
                KeyEvent.KEYCODE_PAGE_DOWN -> if (emu != null && !emu.isAltScreen) { scrollBy(-(emu.rows - 1)); return true }
            }
        }
        return false
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        session?.emulator?.sendFocus(gainFocus)
        invalidate()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        invalidate()
    }

    companion object {
        private const val DOUBLE_CLICK_MS = 400L
        private const val ID_COPY = 1
        private const val ID_PASTE = 2
        private const val ID_SELECT_ALL = 3
        private const val ID_EDIT_MODE = 4
        /** 단어 선택에 포함할 기호 — 경로와 URL 이 한 번에 잡히도록. */
        private const val WORD_EXTRA = "-_.~/@:%+#?&=$*!"
    }
}
