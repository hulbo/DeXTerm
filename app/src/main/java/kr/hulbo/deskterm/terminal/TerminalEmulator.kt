package kr.hulbo.deskterm.terminal

import java.text.Normalizer
import java.util.Base64

/**
 * xterm-256color 호환 터미널 에뮬레이터.
 *
 * 서버가 보낸 문자(코드포인트)를 [process] 로 받아 화면 버퍼를 갱신한다. 화면에 그리는 일은 하지 않는다 —
 * 그건 `TerminalView` 몫이고, 여기는 순수 상태 기계라 JVM 단위 테스트로 검증한다.
 *
 * 모든 메서드는 한 스레드(메인 스레드)에서만 부른다.
 */
class TerminalEmulator(
    cols: Int,
    rows: Int,
    scrollback: Int,
    private val client: Client,
) {
    interface Client {
        /** 에뮬레이터가 서버에 돌려보내야 하는 응답(커서 위치 보고, 장치 속성, 마우스 이벤트 등). */
        fun onResponse(data: ByteArray)
        fun onTitleChanged(title: String) {}
        fun onBell() {}
        /** OSC 52 — 원격 프로그램(vim, tmux 등)이 클립보드에 쓰기를 요청했다. */
        fun onClipboardWrite(text: String) {}
    }

    var cols: Int = cols
        private set
    var rows: Int = rows
        private set

    val mainBuffer = TerminalBuffer(cols, rows, scrollback)
    private var altBuffer = TerminalBuffer(cols, rows, 0)

    /** 지금 보이는 버퍼(주 화면 또는 대체 화면). */
    var screen: TerminalBuffer = mainBuffer
        private set
    val isAltScreen: Boolean get() = screen !== mainBuffer

    var cursorX = 0
        private set
    var cursorY = 0
        private set
    private var aboutToWrap = false

    private var fg = TextStyle.COLOR_FG
    private var bg = TextStyle.COLOR_BG
    private var effects = 0

    private var topMargin = 0
    private var bottomMargin = rows

    var appCursorKeys = false
        private set
    var appKeypad = false
        private set
    private var originMode = false
    private var autoWrap = true
    private var insertMode = false
    var newLineMode = false
        private set
    var cursorVisible = true
        private set
    var reverseVideo = false
        private set
    var bracketedPaste = false
        private set
    var mouseTracking = MOUSE_NONE
        private set
    var sgrMouse = false
        private set
    var focusEvents = false
        private set
    var alternateScroll = true
        private set
    var cursorStyle = CURSOR_BLOCK
        private set

    private var g0Graphics = false
    private var g1Graphics = false
    private var useG1 = false

    private var tabStops = BooleanArray(cols)

    var title: String = ""
        private set

    /** 0..255 + 기본 전경/배경/커서. 화면 그리기는 이 값을 쓴다. OSC 4/10/11/12 로 서버가 바꿀 수 있다. */
    val palette = IntArray(TextStyle.PALETTE_SIZE)
    private val basePalette = IntArray(TextStyle.PALETTE_SIZE)

    private var lastPrinted = ' '.code

    private class Saved {
        var x = 0; var y = 0
        var fg = TextStyle.COLOR_FG; var bg = TextStyle.COLOR_BG; var effects = 0
        var originMode = false; var autoWrap = true
        var g0 = false; var g1 = false; var useG1 = false
        var aboutToWrap = false
    }
    private val savedMain = Saved()
    private val savedAlt = Saved()

    // ── 파서 상태 ──
    private var state = S_GROUND
    private val params = IntArray(MAX_PARAMS)
    private val subParam = BooleanArray(MAX_PARAMS)
    private var paramCount = 0
    private var curParam = -1
    private var nextIsSub = false
    private var privateMarker = 0
    private var intermediate = 0
    private val osc = StringBuilder()
    private var oscBel = false

    init {
        resetTabStops(0)
        setBasePalette(ColorSchemes.DEFAULT.palette)
    }

    fun setBasePalette(colors: IntArray) {
        colors.copyInto(basePalette, 0, 0, minOf(colors.size, basePalette.size))
        basePalette.copyInto(palette)
    }

    // ════════════════════════════════════════════════════════════════════
    //  입력
    // ════════════════════════════════════════════════════════════════════

    fun process(text: CharSequence) {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (Character.isHighSurrogate(c) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1])) {
                process(Character.toCodePoint(c, text[i + 1]))
                i += 2
            } else {
                process(c.code)
                i++
            }
        }
    }

    fun process(cp: Int) {
        when (state) {
            S_GROUND -> ground(cp)
            S_ESC -> escape(cp)
            S_ESC_INTER -> escapeIntermediate(cp)
            S_CSI -> csi(cp)
            S_CSI_IGNORE -> if (cp in 0x40..0x7E) state = S_GROUND else if (cp == 0x1B) startEscape()
            S_OSC -> oscChar(cp)
            S_OSC_ESC -> {
                if (cp == '\\'.code) {
                    finishOsc()
                } else {
                    // OSC 도중 다른 ESC 시퀀스가 시작됐다 — OSC 는 버리고 새 시퀀스로 처리한다.
                    osc.setLength(0)
                    startEscape()
                    escape(cp)
                }
            }
            S_STRING -> if (cp == 0x1B) state = S_STRING_ESC else if (cp == 0x18 || cp == 0x1A) state = S_GROUND
            S_STRING_ESC -> state = if (cp == '\\'.code) S_GROUND else S_STRING
        }
    }

    private fun ground(cp: Int) {
        if (cp < 0x20) { control(cp); return }
        if (cp == 0x7F || cp in 0x80..0x9F) return
        printChar(cp)
    }

    private fun startEscape() {
        state = S_ESC
        intermediate = 0
    }

    private fun control(cp: Int) {
        when (cp) {
            0x07 -> client.onBell()
            0x08 -> { if (cursorX > 0) cursorX--; aboutToWrap = false }
            0x09 -> tabForward(1)
            0x0A, 0x0B, 0x0C -> { lineFeed(); if (newLineMode) cursorX = 0 }
            0x0D -> { cursorX = 0; aboutToWrap = false }
            0x0E -> useG1 = true
            0x0F -> useG1 = false
            0x18, 0x1A -> state = S_GROUND
            0x1B -> startEscape()
        }
    }

    // ── 문자 출력 ──

    private fun printChar(input: Int) {
        var cp = input
        val graphics = if (useG1) g1Graphics else g0Graphics
        if (graphics && cp in 0x5F..0x7E) cp = DEC_GRAPHICS[cp - 0x5F]

        val w = WcWidth.width(cp)
        if (w == 0) { combine(cp); return }
        if (w < 0) return

        if (aboutToWrap) {
            if (autoWrap) {
                screen.row(cursorY).wrapped = true
                cursorX = 0
                lineFeed()
            }
            aboutToWrap = false
        }
        if (w == 2 && cursorX >= cols - 1) {
            if (cols < 2) return
            if (autoWrap) {
                val r = screen.row(cursorY)
                r.clear(cursorX, cols, style())
                r.wrapped = true
                r.padded = true
                cursorX = 0
                lineFeed()
            } else {
                cursorX = cols - 2
            }
        }
        val row = screen.row(cursorY)
        if (insertMode) row.insertCells(cursorX, w, eraseStyle())
        val text = row.text
        val styles = row.styles
        val x = cursorX
        // 폭 2 문자의 반쪽을 덮어쓰면 나머지 반쪽을 지운다.
        if (text[x] == TerminalRow.WIDE_TAIL && x > 0) text[x - 1] = TerminalRow.BLANK
        val end = x + w - 1
        if (end + 1 < cols && text[end + 1] == TerminalRow.WIDE_TAIL) text[end + 1] = TerminalRow.BLANK

        val st = style()
        if (x + w >= cols) row.padded = false
        text[x] = cp
        styles[x] = st
        if (w == 2) {
            text[x + 1] = TerminalRow.WIDE_TAIL
            styles[x + 1] = st
        }
        lastPrinted = cp
        val nx = x + w
        if (nx >= cols) {
            cursorX = cols - 1
            aboutToWrap = autoWrap
        } else {
            cursorX = nx
        }
    }

    /** 결합 문자(악센트, 한글 자모 중성·종성 등)를 앞 글자와 합친다. 합칠 수 없으면 버린다. */
    private fun combine(cp: Int) {
        var x = if (aboutToWrap) cursorX else cursorX - 1
        val row = screen.row(cursorY)
        if (x >= 0 && row.text[x] == TerminalRow.WIDE_TAIL) x--
        if (x < 0) return
        val base = row.text[x]
        if (base == TerminalRow.BLANK) return
        val composed = Normalizer.normalize(
            String(Character.toChars(base)) + String(Character.toChars(cp)),
            Normalizer.Form.NFC,
        )
        if (composed.codePointCount(0, composed.length) != 1) return
        val c = composed.codePointAt(0)
        if (WcWidth.width(c) == WcWidth.width(base)) row.text[x] = c
    }

    private fun style(): Long = TextStyle.encode(fg, bg, effects)
    private fun eraseStyle(): Long = TextStyle.encode(TextStyle.COLOR_FG, bg, 0)

    // ── 커서 이동 / 스크롤 ──

    private fun lineFeed() {
        aboutToWrap = false
        if (cursorY == bottomMargin - 1) {
            scrollUp()
        } else if (cursorY < rows - 1) {
            cursorY++
        }
    }

    private fun reverseIndex() {
        aboutToWrap = false
        if (cursorY == topMargin) {
            screen.scrollDown(topMargin, bottomMargin, eraseStyle())
        } else if (cursorY > 0) {
            cursorY--
        }
    }

    private fun scrollUp() {
        screen.scrollUp(topMargin, bottomMargin, eraseStyle(), saveHistory = !isAltScreen && topMargin == 0)
    }

    private fun setCursor(x: Int, y: Int) {
        cursorX = x.coerceIn(0, cols - 1)
        cursorY = y.coerceIn(0, rows - 1)
        aboutToWrap = false
    }

    private fun cursorPosition(row1: Int, col1: Int) {
        var y = row1 - 1
        if (originMode) {
            y = (y + topMargin).coerceIn(topMargin, bottomMargin - 1)
        }
        setCursor(col1 - 1, y)
    }

    private fun tabForward(n: Int) {
        var x = cursorX
        repeat(n) {
            if (x >= cols - 1) return@repeat
            x++
            while (x < cols - 1 && !tabStops[x]) x++
        }
        cursorX = x.coerceAtMost(cols - 1)
        aboutToWrap = false
    }

    private fun tabBackward(n: Int) {
        var x = cursorX
        repeat(n) {
            if (x <= 0) return@repeat
            x--
            while (x > 0 && !tabStops[x]) x--
        }
        cursorX = x.coerceAtLeast(0)
        aboutToWrap = false
    }

    private fun resetTabStops(from: Int) {
        for (i in from until tabStops.size) tabStops[i] = i % 8 == 0 && i != 0
    }

    // ════════════════════════════════════════════════════════════════════
    //  ESC 시퀀스
    // ════════════════════════════════════════════════════════════════════

    private fun escape(cp: Int) {
        if (cp < 0x20) {
            when (cp) {
                0x18, 0x1A -> state = S_GROUND
                0x1B -> startEscape()
                else -> control(cp)
            }
            return
        }
        state = S_GROUND
        when (cp.toChar()) {
            '[' -> { resetParams(); state = S_CSI }
            ']' -> { osc.setLength(0); state = S_OSC }
            'P', 'X', '^', '_' -> state = S_STRING
            '7' -> saveCursor()
            '8' -> restoreCursor()
            'D' -> lineFeed()
            'E' -> { cursorX = 0; lineFeed() }
            'H' -> if (cursorX < cols) tabStops[cursorX] = true
            'M' -> reverseIndex()
            'c' -> reset()
            '=' -> appKeypad = true
            '>' -> appKeypad = false
            '(', ')', '*', '+', '-', '.', '/', '#', '%', ' ' -> { intermediate = cp; state = S_ESC_INTER }
            else -> Unit // N, O(단일 시프트), \(ST), 6, 9 등은 무시
        }
    }

    private fun escapeIntermediate(cp: Int) {
        if (cp < 0x20) { control(cp); return }
        state = S_GROUND
        when (intermediate.toChar()) {
            '(' -> g0Graphics = cp == '0'.code
            ')' -> g1Graphics = cp == '0'.code
            '#' -> if (cp == '8'.code) screenAlignment()
            else -> Unit
        }
    }

    private fun screenAlignment() {
        for (y in 0 until rows) {
            val r = screen.row(y)
            r.text.fill('E'.code)
            r.styles.fill(TextStyle.NORMAL)
            r.wrapped = false
        }
        topMargin = 0
        bottomMargin = rows
        setCursor(0, 0)
    }

    // ════════════════════════════════════════════════════════════════════
    //  CSI 시퀀스
    // ════════════════════════════════════════════════════════════════════

    private fun resetParams() {
        paramCount = 0
        curParam = -1
        nextIsSub = false
        privateMarker = 0
        intermediate = 0
    }

    private fun pushParam() {
        if (paramCount < MAX_PARAMS) {
            params[paramCount] = curParam
            subParam[paramCount] = nextIsSub
            paramCount++
        }
        curParam = -1
    }

    private fun csi(cp: Int) {
        when {
            cp in '0'.code..'9'.code -> {
                curParam = if (curParam < 0) cp - '0'.code else minOf(curParam * 10 + (cp - '0'.code), 99999)
            }
            cp == ';'.code -> { pushParam(); nextIsSub = false }
            cp == ':'.code -> { pushParam(); nextIsSub = true }
            cp in 0x3C..0x3F -> {
                if (paramCount == 0 && curParam < 0 && privateMarker == 0) privateMarker = cp else state = S_CSI_IGNORE
            }
            cp in 0x20..0x2F -> intermediate = cp
            cp in 0x40..0x7E -> {
                if (curParam >= 0 || paramCount > 0) pushParam()
                state = S_GROUND
                dispatchCsi(cp)
            }
            cp == 0x1B -> startEscape()
            cp == 0x18 || cp == 0x1A -> state = S_GROUND
            cp < 0x20 -> control(cp)
            else -> state = S_CSI_IGNORE
        }
    }

    private fun arg(i: Int, def: Int): Int = if (i < paramCount && params[i] >= 0) params[i] else def
    /** 이동 명령의 인자 — 0 과 생략 모두 1 로 본다. */
    private fun count(i: Int = 0): Int = arg(i, 1).coerceAtLeast(1)

    private fun dispatchCsi(final: Int) {
        val f = final.toChar()
        when (privateMarker.toChar()) {
            '?' -> { dispatchPrivate(f); return }
            '>' -> {
                if (f == 'c') respond("\u001b[>41;380;0c")
                return
            }
            '<', '=' -> return
        }
        when (intermediate.toChar()) {
            ' ' -> { if (f == 'q') setCursorStyle(arg(0, 0)); return }
            '!' -> { if (f == 'p') softReset(); return }
            '$', '"', '\'', '*', '#' -> return
        }
        val es = eraseStyle()
        when (f) {
            '@' -> screen.row(cursorY).insertCells(cursorX, count(), es)
            'A' -> cursorUp(count())
            'B', 'e' -> cursorDown(count())
            'C', 'a' -> { cursorX = (cursorX + count()).coerceAtMost(cols - 1); aboutToWrap = false }
            'D' -> { cursorX = (cursorX - count()).coerceAtLeast(0); aboutToWrap = false }
            'E' -> { cursorDown(count()); cursorX = 0 }
            'F' -> { cursorUp(count()); cursorX = 0 }
            'G', '`' -> setCursor(count() - 1, cursorY)
            'H', 'f' -> cursorPosition(count(0), count(1))
            'I' -> tabForward(count())
            'J' -> eraseDisplay(arg(0, 0))
            'K' -> eraseLine(arg(0, 0))
            'L' -> if (cursorY in topMargin until bottomMargin) {
                repeat(minOf(count(), bottomMargin - cursorY)) { screen.scrollDown(cursorY, bottomMargin, es) }
                cursorX = 0; aboutToWrap = false
            }
            'M' -> if (cursorY in topMargin until bottomMargin) {
                repeat(minOf(count(), bottomMargin - cursorY)) {
                    screen.scrollUp(cursorY, bottomMargin, es, saveHistory = false)
                }
                cursorX = 0; aboutToWrap = false
            }
            'P' -> screen.row(cursorY).deleteCells(cursorX, count(), es)
            'S' -> repeat(minOf(count(), bottomMargin - topMargin)) { scrollUp() }
            'T' -> if (paramCount <= 1) {
                repeat(minOf(count(), bottomMargin - topMargin)) { screen.scrollDown(topMargin, bottomMargin, es) }
            }
            'X' -> screen.row(cursorY).clear(cursorX, cursorX + count(), es)
            'Z' -> tabBackward(count())
            'b' -> repeat(minOf(count(), 65535)) { printChar(lastPrinted) }
            'c' -> if (arg(0, 0) == 0) respond("\u001b[?62;22c")
            'd' -> {
                var y = count() - 1
                if (originMode) y = (y + topMargin).coerceIn(topMargin, bottomMargin - 1)
                setCursor(cursorX, y)
            }
            'g' -> when (arg(0, 0)) {
                0 -> if (cursorX < cols) tabStops[cursorX] = false
                3 -> tabStops.fill(false)
            }
            'h' -> for (i in 0 until maxOf(1, paramCount)) setAnsiMode(arg(i, 0), true)
            'l' -> for (i in 0 until maxOf(1, paramCount)) setAnsiMode(arg(i, 0), false)
            'm' -> sgr()
            'n' -> when (arg(0, 0)) {
                5 -> respond("\u001b[0n")
                6 -> {
                    val y = if (originMode) cursorY - topMargin else cursorY
                    respond("\u001b[${y + 1};${cursorX + 1}R")
                }
            }
            'r' -> {
                val top = (arg(0, 1).coerceAtLeast(1)) - 1
                val bottom = arg(1, rows).let { if (it <= 0 || it > rows) rows else it }
                if (bottom - top >= 2) {
                    topMargin = top
                    bottomMargin = bottom
                    setCursor(0, if (originMode) topMargin else 0)
                }
            }
            's' -> saveCursor()
            'u' -> restoreCursor()
            't' -> when (arg(0, 0)) {
                18 -> respond("\u001b[8;$rows;${cols}t")
                19 -> respond("\u001b[9;$rows;${cols}t")
            }
        }
    }

    private fun cursorUp(n: Int) {
        val minY = if (cursorY >= topMargin) topMargin else 0
        cursorY = (cursorY - n).coerceAtLeast(minY)
        aboutToWrap = false
    }

    private fun cursorDown(n: Int) {
        val maxY = if (cursorY < bottomMargin) bottomMargin - 1 else rows - 1
        cursorY = (cursorY + n).coerceAtMost(maxY)
        aboutToWrap = false
    }

    private fun eraseDisplay(mode: Int) {
        val es = eraseStyle()
        when (mode) {
            0 -> {
                screen.row(cursorY).clear(cursorX, cols, es)
                screen.row(cursorY).wrapped = false
                for (y in cursorY + 1 until rows) screen.row(y).clear(es)
            }
            1 -> {
                for (y in 0 until cursorY) screen.row(y).clear(es)
                screen.row(cursorY).clear(0, cursorX + 1, es)
            }
            2 -> {
                // PuTTY 처럼 지워지는 화면 내용을 스크롤백으로 밀어 올린다 — `clear` 해도 이전 출력이 남는다.
                if (!isAltScreen) {
                    var last = rows - 1
                    while (last >= 0 && screen.row(last).isBlank()) last--
                    repeat(last + 1) { screen.scrollUp(0, rows, es, saveHistory = true) }
                }
                screen.clearScreen(es)
            }
            3 -> if (!isAltScreen) mainBuffer.clearHistory()
        }
    }

    private fun eraseLine(mode: Int) {
        val r = screen.row(cursorY)
        val es = eraseStyle()
        when (mode) {
            0 -> { r.clear(cursorX, cols, es); r.wrapped = false }
            1 -> r.clear(0, cursorX + 1, es)
            2 -> { r.clear(0, cols, es); r.wrapped = false }
        }
    }

    private fun setAnsiMode(mode: Int, on: Boolean) {
        when (mode) {
            4 -> insertMode = on
            20 -> newLineMode = on
        }
    }

    private fun dispatchPrivate(f: Char) {
        when (f) {
            'h' -> for (i in 0 until paramCount) setDecMode(arg(i, 0), true)
            'l' -> for (i in 0 until paramCount) setDecMode(arg(i, 0), false)
            'J' -> eraseDisplay(arg(0, 0))
            'K' -> eraseLine(arg(0, 0))
            'n' -> if (arg(0, 0) == 6) {
                val y = if (originMode) cursorY - topMargin else cursorY
                respond("\u001b[?${y + 1};${cursorX + 1}R")
            }
            'p' -> if (intermediate == '$'.code) {
                val m = arg(0, 0)
                val v = decModeValue(m)
                respond("\u001b[?$m;${v}\$y")
            }
        }
    }

    private fun decModeValue(m: Int): Int {
        val on: Boolean = when (m) {
            1 -> appCursorKeys
            5 -> reverseVideo
            6 -> originMode
            7 -> autoWrap
            25 -> cursorVisible
            47, 1047, 1049 -> isAltScreen
            66 -> appKeypad
            1000, 1002, 1003 -> mouseTracking == m
            1004 -> focusEvents
            1006 -> sgrMouse
            1007 -> alternateScroll
            2004 -> bracketedPaste
            else -> return 0
        }
        return if (on) 1 else 2
    }

    private fun setDecMode(mode: Int, on: Boolean) {
        when (mode) {
            1 -> appCursorKeys = on
            5 -> reverseVideo = on
            6 -> { originMode = on; setCursor(0, if (on) topMargin else 0) }
            7 -> autoWrap = on
            25 -> cursorVisible = on
            47 -> switchScreen(on, clear = false)
            66 -> appKeypad = on
            1000, 1002, 1003 -> mouseTracking = if (on) mode else MOUSE_NONE
            1004 -> focusEvents = on
            1006 -> sgrMouse = on
            1007 -> alternateScroll = on
            1047 -> {
                if (!on && isAltScreen) altBuffer.clearScreen(eraseStyle())
                switchScreen(on, clear = false)
            }
            1048 -> if (on) saveCursor() else restoreCursor()
            1049 -> if (on) {
                saveCursor()
                switchScreen(true, clear = true)
            } else {
                switchScreen(false, clear = false)
                restoreCursor()
            }
            2004 -> bracketedPaste = on
        }
    }

    private fun switchScreen(alt: Boolean, clear: Boolean) {
        if (alt == isAltScreen) {
            if (alt && clear) altBuffer.clearScreen(eraseStyle())
            return
        }
        screen = if (alt) altBuffer else mainBuffer
        if (alt && clear) altBuffer.clearScreen(eraseStyle())
        aboutToWrap = false
    }

    private fun setCursorStyle(ps: Int) {
        cursorStyle = when (ps) {
            3, 4 -> CURSOR_UNDERLINE
            5, 6 -> CURSOR_BAR
            else -> CURSOR_BLOCK
        }
    }

    // ── SGR (글자 색·속성) ──

    private fun sgr() {
        if (paramCount == 0) { resetStyle(); return }
        var i = 0
        while (i < paramCount) {
            val p = params[i].coerceAtLeast(0)
            var consumed = 1
            when (p) {
                0 -> resetStyle()
                1 -> effects = effects or TextStyle.BOLD
                2 -> effects = effects or TextStyle.DIM
                3 -> effects = effects or TextStyle.ITALIC
                4 -> {
                    if (i + 1 < paramCount && subParam[i + 1]) {
                        effects = if (params[i + 1] == 0) effects and TextStyle.UNDERLINE.inv()
                        else effects or TextStyle.UNDERLINE
                    } else {
                        effects = effects or TextStyle.UNDERLINE
                    }
                }
                5, 6 -> effects = effects or TextStyle.BLINK
                7 -> effects = effects or TextStyle.INVERSE
                8 -> effects = effects or TextStyle.INVISIBLE
                9 -> effects = effects or TextStyle.STRIKE
                21 -> effects = effects or TextStyle.UNDERLINE
                22 -> effects = effects and (TextStyle.BOLD or TextStyle.DIM).inv()
                23 -> effects = effects and TextStyle.ITALIC.inv()
                24 -> effects = effects and TextStyle.UNDERLINE.inv()
                25 -> effects = effects and TextStyle.BLINK.inv()
                27 -> effects = effects and TextStyle.INVERSE.inv()
                28 -> effects = effects and TextStyle.INVISIBLE.inv()
                29 -> effects = effects and TextStyle.STRIKE.inv()
                in 30..37 -> fg = p - 30
                39 -> fg = TextStyle.COLOR_FG
                in 40..47 -> bg = p - 40
                49 -> bg = TextStyle.COLOR_BG
                in 90..97 -> fg = p - 90 + 8
                in 100..107 -> bg = p - 100 + 8
                38, 48, 58 -> {
                    val (color, used) = extendedColor(i)
                    consumed = used
                    if (color >= 0) {
                        if (p == 38) fg = color else if (p == 48) bg = color
                    }
                }
            }
            i += consumed
            // 처리하지 않은 하위 인자(콜론으로 붙은 것)는 건너뛴다.
            while (i < paramCount && subParam[i]) i++
        }
    }

    /** `38;5;n`, `38;2;r;g;b`, `38:5:n`, `38:2::r:g:b` 형식을 읽는다. @return (색, 소비한 인자 수) */
    private fun extendedColor(i: Int): Pair<Int, Int> {
        if (i + 1 >= paramCount) return -1 to 1
        val colon = subParam[i + 1]
        val mode = params[i + 1]
        if (colon) {
            var n = 0
            while (i + 1 + n < paramCount && subParam[i + 1 + n]) n++
            // n = mode 포함 하위 인자 개수
            return when (mode) {
                5 -> (if (n >= 2) params[i + 2].coerceIn(0, 255) else -1) to (1 + n)
                2 -> {
                    val comps = n - 1
                    val base = if (comps >= 4) i + 3 else i + 2
                    if (comps >= 3) {
                        TextStyle.rgb(params[base].coerceAtLeast(0), params[base + 1].coerceAtLeast(0), params[base + 2].coerceAtLeast(0)) to (1 + n)
                    } else -1 to (1 + n)
                }
                else -> -1 to (1 + n)
            }
        }
        return when (mode) {
            5 -> if (i + 2 < paramCount) params[i + 2].coerceIn(0, 255) to 3 else -1 to 2
            2 -> if (i + 4 < paramCount) {
                TextStyle.rgb(params[i + 2].coerceAtLeast(0), params[i + 3].coerceAtLeast(0), params[i + 4].coerceAtLeast(0)) to 5
            } else -1 to paramCount - i
            else -> -1 to 2
        }
    }

    private fun resetStyle() {
        fg = TextStyle.COLOR_FG
        bg = TextStyle.COLOR_BG
        effects = 0
    }

    // ── 커서 저장/복원 ──

    private fun saveCursor() {
        val s = if (isAltScreen) savedAlt else savedMain
        s.x = cursorX; s.y = cursorY
        s.fg = fg; s.bg = bg; s.effects = effects
        s.originMode = originMode; s.autoWrap = autoWrap
        s.g0 = g0Graphics; s.g1 = g1Graphics; s.useG1 = useG1
        s.aboutToWrap = aboutToWrap
    }

    private fun restoreCursor() {
        val s = if (isAltScreen) savedAlt else savedMain
        cursorX = s.x.coerceIn(0, cols - 1)
        cursorY = s.y.coerceIn(0, rows - 1)
        fg = s.fg; bg = s.bg; effects = s.effects
        originMode = s.originMode; autoWrap = s.autoWrap
        g0Graphics = s.g0; g1Graphics = s.g1; useG1 = s.useG1
        aboutToWrap = s.aboutToWrap && cursorX == cols - 1
    }

    // ════════════════════════════════════════════════════════════════════
    //  OSC (제목, 색, 클립보드)
    // ════════════════════════════════════════════════════════════════════

    private fun oscChar(cp: Int) {
        when (cp) {
            0x07 -> { oscBel = true; finishOsc(); oscBel = false }
            0x1B -> state = S_OSC_ESC
            0x18, 0x1A -> state = S_GROUND
            else -> if (cp >= 0x20 && osc.length < MAX_OSC) osc.appendCodePoint(cp)
        }
    }

    private fun finishOsc() {
        state = S_GROUND
        val s = osc.toString()
        osc.setLength(0)
        val semi = s.indexOf(';')
        val code = (if (semi < 0) s else s.substring(0, semi)).toIntOrNull() ?: return
        val data = if (semi < 0) "" else s.substring(semi + 1)
        when (code) {
            0, 2 -> { title = data; client.onTitleChanged(data) }
            4 -> {
                val parts = data.split(';')
                var k = 0
                while (k + 1 < parts.size) {
                    val idx = parts[k].toIntOrNull()
                    val spec = parts[k + 1]
                    if (idx != null && idx in 0..255) {
                        if (spec == "?") respondColor("4;$idx", palette[idx])
                        else parseColor(spec)?.let { palette[idx] = it }
                    }
                    k += 2
                }
            }
            10, 11, 12 -> {
                var target = code
                for (spec in data.split(';')) {
                    val slot = when (target) {
                        10 -> TextStyle.COLOR_FG
                        11 -> TextStyle.COLOR_BG
                        12 -> TextStyle.COLOR_CURSOR
                        else -> break
                    }
                    if (spec == "?") respondColor("$target", palette[slot])
                    else parseColor(spec)?.let { palette[slot] = it }
                    target++
                }
            }
            52 -> {
                val semi2 = data.indexOf(';')
                val payload = if (semi2 < 0) data else data.substring(semi2 + 1)
                if (payload != "?" && payload.isNotEmpty()) {
                    runCatching { String(Base64.getMimeDecoder().decode(payload), Charsets.UTF_8) }
                        .getOrNull()?.let { client.onClipboardWrite(it) }
                }
            }
            104 -> {
                if (data.isEmpty()) basePalette.copyInto(palette, 0, 0, 256)
                else data.split(';').mapNotNull { it.toIntOrNull() }.filter { it in 0..255 }
                    .forEach { palette[it] = basePalette[it] }
            }
            110 -> palette[TextStyle.COLOR_FG] = basePalette[TextStyle.COLOR_FG]
            111 -> palette[TextStyle.COLOR_BG] = basePalette[TextStyle.COLOR_BG]
            112 -> palette[TextStyle.COLOR_CURSOR] = basePalette[TextStyle.COLOR_CURSOR]
        }
    }

    private fun respondColor(prefix: String, argb: Int) {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val st = if (oscBel) "\u0007" else "\u001b\\"
        respond("\u001b]$prefix;rgb:%04x/%04x/%04x$st".format(r * 257, g * 257, b * 257))
    }

    private fun parseColor(spec: String): Int? {
        try {
            if (spec.startsWith("rgb:")) {
                val c = spec.substring(4).split('/')
                if (c.size != 3) return null
                fun comp(h: String): Int {
                    val v = h.toInt(16)
                    val max = (1 shl (4 * h.length)) - 1
                    return v * 255 / max
                }
                return (0xFF shl 24) or (comp(c[0]) shl 16) or (comp(c[1]) shl 8) or comp(c[2])
            }
            if (spec.startsWith("#")) {
                val h = spec.substring(1)
                return when (h.length) {
                    3 -> (0xFF shl 24) or (h.substring(0, 1).toInt(16) * 17 shl 16) or
                        (h.substring(1, 2).toInt(16) * 17 shl 8) or (h.substring(2, 3).toInt(16) * 17)
                    6 -> (0xFF shl 24) or h.toInt(16)
                    else -> null
                }
            }
        } catch (_: NumberFormatException) {
        }
        return null
    }

    // ════════════════════════════════════════════════════════════════════
    //  초기화 / 크기 변경
    // ════════════════════════════════════════════════════════════════════

    fun reset() {
        state = S_GROUND
        resetStyle()
        topMargin = 0
        bottomMargin = rows
        appCursorKeys = false
        appKeypad = false
        originMode = false
        autoWrap = true
        insertMode = false
        newLineMode = false
        cursorVisible = true
        reverseVideo = false
        bracketedPaste = false
        mouseTracking = MOUSE_NONE
        sgrMouse = false
        focusEvents = false
        alternateScroll = true
        cursorStyle = CURSOR_BLOCK
        g0Graphics = false
        g1Graphics = false
        useG1 = false
        screen = mainBuffer
        mainBuffer.clearScreen(TextStyle.NORMAL)
        altBuffer.clearScreen(TextStyle.NORMAL)
        resetTabStops(0)
        basePalette.copyInto(palette)
        setCursor(0, 0)
    }

    /** 다시 접속할 때 — 화면 내용은 두고, 이전 프로그램이 켜 둔 모드(대체 화면, 마우스 추적 등)만 끈다. */
    fun resetModes() {
        state = S_GROUND
        if (isAltScreen) switchScreen(false, clear = false)
        softReset()
        newLineMode = false
        reverseVideo = false
        bracketedPaste = false
        mouseTracking = MOUSE_NONE
        sgrMouse = false
        focusEvents = false
        cursorStyle = CURSOR_BLOCK
        basePalette.copyInto(palette)
    }

    private fun softReset() {
        cursorVisible = true
        insertMode = false
        originMode = false
        autoWrap = true
        appCursorKeys = false
        appKeypad = false
        topMargin = 0
        bottomMargin = rows
        resetStyle()
        g0Graphics = false
        g1Graphics = false
        useG1 = false
    }

    fun resize(newCols: Int, newRows: Int) {
        if (newCols == cols && newRows == rows) return
        require(newCols > 0 && newRows > 0)
        val oldCols = cols
        val wasAlt = isAltScreen
        val mainCursor = if (wasAlt) savedMain.y else cursorY
        val newMainCursor = mainBuffer.resize(newCols, newRows, mainCursor)
        val newAltCursor = altBuffer.resize(newCols, newRows, if (wasAlt) cursorY else 0)
        cols = newCols
        rows = newRows
        if (wasAlt) {
            cursorY = newAltCursor
            savedMain.y = newMainCursor
        } else {
            cursorY = newMainCursor
        }
        cursorX = cursorX.coerceIn(0, cols - 1)
        aboutToWrap = false
        topMargin = 0
        bottomMargin = rows
        tabStops = tabStops.copyOf(newCols)
        if (newCols > oldCols) resetTabStops(oldCols)
    }

    // ════════════════════════════════════════════════════════════════════
    //  보조 — 응답, 마우스, 붙여넣기, 텍스트 꺼내기
    // ════════════════════════════════════════════════════════════════════

    private fun respond(s: String) = client.onResponse(s.toByteArray(Charsets.UTF_8))

    /**
     * 마우스 이벤트를 서버로 보낸다(서버 프로그램이 마우스 추적을 켰을 때만).
     * @param button 0=왼쪽 1=가운데 2=오른쪽 64=휠 위 65=휠 아래
     * @param col 0부터 시작하는 칸, @param row 0부터 시작하는 화면 행
     * @return 보냈으면 true
     */
    fun sendMouse(button: Int, col: Int, row: Int, pressed: Boolean, motion: Boolean, modifiers: Int = 0): Boolean {
        if (mouseTracking == MOUSE_NONE) return false
        if (motion && mouseTracking == MOUSE_NORMAL) return false
        var cb = button or modifiers
        if (motion) cb += 32
        val x = col.coerceIn(0, cols - 1) + 1
        val y = row.coerceIn(0, rows - 1) + 1
        if (sgrMouse) {
            respond("\u001b[<$cb;$x;$y${if (pressed) 'M' else 'm'}")
        } else {
            if (!pressed && button < 64) cb = 3 or modifiers or (if (motion) 32 else 0)
            if (x > 223 || y > 223) return true
            client.onResponse(byteArrayOf(0x1B, '['.code.toByte(), 'M'.code.toByte(),
                (32 + cb).toByte(), (32 + x).toByte(), (32 + y).toByte()))
        }
        return true
    }

    fun sendFocus(focused: Boolean) {
        if (focusEvents) respond(if (focused) "\u001b[I" else "\u001b[O")
    }

    /** 붙여넣을 텍스트를 터미널 규칙에 맞게 바꾼다: 개행은 CR 로, 괄호 붙여넣기 모드면 감싼다. */
    fun preparePaste(text: String): String {
        var t = text.replace("\r\n", "\r").replace('\n', '\r')
        if (bracketedPaste) {
            t = t.replace("\u001b[201~", "").replace("\u001b[200~", "")
            t = "\u001b[200~$t\u001b[201~"
        }
        return t
    }

    /**
     * 화면/스크롤백의 텍스트를 꺼낸다. 행은 외부 행 번호(음수 = 스크롤백), 열은 포함 범위.
     * 자동 줄바꿈된 줄은 이어 붙이고, 각 줄 끝의 공백은 지운다.
     */
    fun getText(startRow: Int, startCol: Int, endRow: Int, endCol: Int): String {
        val sb = StringBuilder()
        val minRow = -screen.history
        for (r in startRow.coerceAtLeast(minRow)..endRow.coerceAtMost(rows - 1)) {
            val row = screen.row(r)
            val from = if (r == startRow) startCol else 0
            val to = if (r == endRow) (endCol + 1).coerceAtMost(cols) else cols
            var line = row.toText(from, to)
            val continues = row.wrapped && r != endRow
            if (!continues) {
                line = line.trimEnd(' ')
            } else if (to == cols && row.padded && line.endsWith(' ')) {
                // 폭 2 문자가 들어갈 자리가 없어 다음 줄로 넘어가며 남긴 빈 칸 — 복사에서 뺀다.
                line = line.dropLast(1)
            }
            sb.append(line)
            if (r != endRow && !continues) sb.append('\n')
        }
        return sb.toString()
    }

    companion object {
        const val MOUSE_NONE = 0
        const val MOUSE_NORMAL = 1000
        const val MOUSE_BUTTON = 1002
        const val MOUSE_ANY = 1003

        const val CURSOR_BLOCK = 0
        const val CURSOR_UNDERLINE = 1
        const val CURSOR_BAR = 2

        private const val MAX_PARAMS = 32
        private const val MAX_OSC = 1 shl 20

        private const val S_GROUND = 0
        private const val S_ESC = 1
        private const val S_ESC_INTER = 2
        private const val S_CSI = 3
        private const val S_CSI_IGNORE = 4
        private const val S_OSC = 5
        private const val S_OSC_ESC = 6
        private const val S_STRING = 7
        private const val S_STRING_ESC = 8

        /** DEC 특수 그래픽 문자 집합(ESC ( 0) — 0x5F..0x7E 를 선 그리기 문자로 바꾼다. */
        private val DEC_GRAPHICS = intArrayOf(
            0x00A0, 0x25C6, 0x2592, 0x2409, 0x240C, 0x240D, 0x240A, 0x00B0, 0x00B1, 0x2424,
            0x240B, 0x2518, 0x2510, 0x250C, 0x2514, 0x253C, 0x23BA, 0x23BB, 0x2500, 0x23BC,
            0x23BD, 0x251C, 0x2524, 0x2534, 0x252C, 0x2502, 0x2264, 0x2265, 0x03C0, 0x2260,
            0x00A3, 0x00B7,
        )
    }
}
