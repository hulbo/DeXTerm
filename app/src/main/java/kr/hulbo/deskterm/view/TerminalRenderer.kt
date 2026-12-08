package kr.hulbo.deskterm.view

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import kr.hulbo.deskterm.terminal.TerminalEmulator
import kr.hulbo.deskterm.terminal.TerminalRow
import kr.hulbo.deskterm.terminal.TextStyle
import kr.hulbo.deskterm.terminal.WcWidth
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 에뮬레이터 화면 버퍼를 캔버스에 그린다.
 *
 * 모든 글자를 "칸" 위치에 맞춰 그린다 — 고정폭 글꼴에 한글이 없어서 대체 글꼴(비고정폭)로 그려지더라도
 * 한글은 정확히 두 칸, 영문은 한 칸을 차지하게 된다.
 */
class TerminalRenderer {

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
    private val fillPaint = Paint()
    private val linePaint = Paint()

    var cellW = 8f
        private set
    var cellH = 16
        private set
    private var baseline = 12f
    private var asciiRuns = true
    private var textSizePx = 16f
    private val widthCache = HashMap<Int, Float>()
    private val runChars = CharArray(1024)
    private val single = CharArray(2)

    var boldIsBright = true

    fun configure(typeface: Typeface, sizePx: Float) {
        textSizePx = sizePx
        textPaint.typeface = typeface
        textPaint.textSize = sizePx
        textPaint.isFakeBoldText = false
        textPaint.textSkewX = 0f
        cellW = textPaint.measureText("M")
        val fm = textPaint.fontMetrics
        cellH = ceil(fm.descent - fm.ascent).toInt().coerceAtLeast(1)
        baseline = -fm.ascent
        // 진짜 고정폭 글꼴이면 영문 여러 글자를 한 번에 그려도 칸이 어긋나지 않는다(빠름).
        asciiRuns = abs(textPaint.measureText("i") - cellW) < 0.01f && abs(textPaint.measureText("W") - cellW) < 0.01f
        widthCache.clear()
    }

    /** 선택 영역(외부 행 좌표, 양 끝 포함). */
    class Selection(val startRow: Int, val startCol: Int, val endRow: Int, val endCol: Int) {
        fun colsFor(row: Int, cols: Int): IntRange? {
            if (row < startRow || row > endRow) return null
            val s = if (row == startRow) startCol else 0
            val e = if (row == endRow) endCol else cols - 1
            return if (s <= e) s..e else null
        }
    }

    class CursorInfo(val visible: Boolean, val focused: Boolean, val style: Int)

    fun draw(
        canvas: Canvas,
        emu: TerminalEmulator,
        scrollOffset: Int,
        left: Float,
        top: Float,
        selection: Selection?,
        cursor: CursorInfo,
        composing: String,
    ) {
        val pal = emu.palette
        val rv = emu.reverseVideo
        val defBg = if (rv) pal[TextStyle.COLOR_FG] else pal[TextStyle.COLOR_BG]
        canvas.drawColor(defBg)
        val screen = emu.screen
        val cols = emu.cols
        for (i in 0 until emu.rows) {
            val ext = i - scrollOffset
            if (ext < -screen.history) continue
            val row = screen.row(ext)
            val y = top + i * cellH
            val sel = selection?.colsFor(ext, cols)
            val cursorCol = if (cursor.visible && ext == emu.cursorY && composing.isEmpty()) emu.cursorX else -1
            drawRow(canvas, row, cols, left, y, pal, rv, defBg, sel, cursorCol, cursor)
        }
        if (composing.isNotEmpty() && scrollOffset == 0) {
            drawComposing(canvas, emu, left, top, composing, pal)
        }
    }

    private fun resolve(idx: Int, pal: IntArray): Int =
        if (idx and TextStyle.TRUECOLOR != 0) (0xFF000000.toInt() or (idx and 0xFFFFFF))
        else pal[idx.coerceIn(0, TextStyle.PALETTE_SIZE - 1)]

    /** (전경 shl 32) or 배경 */
    private fun colors(style: Long, selected: Boolean, pal: IntArray, rv: Boolean): Long {
        var fi = TextStyle.fg(style)
        val bi = TextStyle.bg(style)
        val eff = TextStyle.effects(style)
        if (eff and TextStyle.BOLD != 0 && boldIsBright && fi < 8) fi += 8
        var f = resolve(fi, pal)
        var b = resolve(bi, pal)
        var inv = (eff and TextStyle.INVERSE != 0) != rv
        if (selected) inv = !inv
        if (inv) { val t = f; f = b; b = t }
        if (eff and TextStyle.DIM != 0) f = blend(f, b, 0.55f)
        if (eff and TextStyle.INVISIBLE != 0) f = b
        return (f.toLong() shl 32) or (b.toLong() and 0xFFFFFFFFL)
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * t + ((b shr shift) and 0xFF) * (1 - t)).roundToInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun drawRow(
        canvas: Canvas,
        row: TerminalRow,
        cols: Int,
        left: Float,
        top: Float,
        pal: IntArray,
        rv: Boolean,
        defBg: Int,
        sel: IntRange?,
        cursorCol: Int,
        cursor: CursorInfo,
    ) {
        val text = row.text
        val styles = row.styles
        val n = minOf(cols, row.cols)
        val blockCursor = cursorCol >= 0 && cursor.focused && cursor.style == TerminalEmulator.CURSOR_BLOCK
        val cursorColor = pal[TextStyle.COLOR_CURSOR]
        val cursorW = if (cursorCol in 0 until n - 1 && text[cursorCol + 1] == TerminalRow.WIDE_TAIL) 2 else 1

        // ── 1단계: 배경 ──
        var c = 0
        while (c < n) {
            val bg = cellBg(c, styles, sel, pal, rv, blockCursor, cursorCol, cursorW, cursorColor)
            var e = c + 1
            while (e < n && cellBg(e, styles, sel, pal, rv, blockCursor, cursorCol, cursorW, cursorColor) == bg) e++
            if (bg != defBg) {
                fillPaint.color = bg
                canvas.drawRect(snap(left + c * cellW), top, snap(left + e * cellW), top + cellH, fillPaint)
            }
            c = e
        }

        // ── 2단계: 글자 ──
        c = 0
        while (c < n) {
            val cp = text[c]
            if (cp == TerminalRow.WIDE_TAIL) { c++; continue }
            val w = if (c + 1 < n && text[c + 1] == TerminalRow.WIDE_TAIL) 2 else 1
            val style = styles[c]
            val eff = TextStyle.effects(style)
            val selected = sel != null && c in sel
            val isCursor = blockCursor && c == cursorCol
            var fg = (colors(style, selected, pal, rv) ushr 32).toInt()
            if (isCursor) fg = (colors(style, selected, pal, rv) and 0xFFFFFFFFL).toInt().let { if (it == cursorColor) defBg else it }
            val x = left + c * cellW

            if (cp == ' '.code || cp == TerminalRow.BLANK) {
                decorate(canvas, eff, fg, x, top, cellW * w)
                c += w
                continue
            }
            if (BoxDrawing.handles(cp)) {
                fillPaint.color = fg
                BoxDrawing.draw(canvas, cp, x, top.toFloat(), cellW * w, cellH.toFloat(), fillPaint)
                c += w
                continue
            }
            if (asciiRuns && cp in 0x21..0x7E && !isCursor) {
                var e = c
                var len = 0
                while (e < n && len < runChars.size) {
                    val t = text[e]
                    if (t !in 0x20..0x7E || styles[e] != style || e == cursorCol && blockCursor) break
                    if ((sel != null && e in sel) != selected) break
                    runChars[len++] = t.toChar()
                    e++
                }
                applyStyle(eff, fg)
                canvas.drawText(runChars, 0, len, x, top + baseline, textPaint)
                decorate(canvas, eff, fg, x, top, cellW * len)
                c = e
                continue
            }
            applyStyle(eff, fg)
            drawGlyph(canvas, cp, x, top, cellW * w)
            decorate(canvas, eff, fg, x, top, cellW * w)
            c += w
        }

        // ── 3단계: 커서(블록 외 모양 또는 포커스 없음) ──
        if (cursorCol in 0 until n && !blockCursor) {
            val x = left + cursorCol * cellW
            val cw = cellW * cursorW
            linePaint.color = cursorColor
            val t = maxOf(1f, textSizePx / 10f)
            if (!cursor.focused) {
                linePaint.style = Paint.Style.STROKE
                linePaint.strokeWidth = t
                canvas.drawRect(x + t / 2, top + t / 2, x + cw - t / 2, top + cellH - t / 2, linePaint)
                linePaint.style = Paint.Style.FILL
            } else when (cursor.style) {
                TerminalEmulator.CURSOR_UNDERLINE -> canvas.drawRect(x, top + cellH - t * 1.5f, x + cw, top + cellH.toFloat(), linePaint)
                TerminalEmulator.CURSOR_BAR -> canvas.drawRect(x, top, x + t * 1.5f, top + cellH.toFloat(), linePaint)
            }
        }
    }

    private fun cellBg(
        c: Int, styles: LongArray, sel: IntRange?, pal: IntArray, rv: Boolean,
        blockCursor: Boolean, cursorCol: Int, cursorW: Int, cursorColor: Int,
    ): Int {
        if (blockCursor && c >= cursorCol && c < cursorCol + cursorW) return cursorColor
        return (colors(styles[c], sel != null && c in sel, pal, rv) and 0xFFFFFFFFL).toInt()
    }

    private fun snap(x: Float): Float = x.roundToInt().toFloat()

    private fun applyStyle(eff: Int, fg: Int) {
        textPaint.color = fg
        textPaint.isFakeBoldText = eff and TextStyle.BOLD != 0
        textPaint.textSkewX = if (eff and TextStyle.ITALIC != 0) -0.2f else 0f
    }

    private fun decorate(canvas: Canvas, eff: Int, fg: Int, x: Float, top: Float, width: Float) {
        if (eff and (TextStyle.UNDERLINE or TextStyle.STRIKE) == 0) return
        linePaint.color = fg
        val t = maxOf(1f, textSizePx / 14f)
        if (eff and TextStyle.UNDERLINE != 0) {
            val y = minOf(top + baseline + t * 1.5f, top + cellH - t)
            canvas.drawRect(x, y, x + width, y + t, linePaint)
        }
        if (eff and TextStyle.STRIKE != 0) {
            val y = top + cellH * 0.55f
            canvas.drawRect(x, y - t / 2, x + width, y + t / 2, linePaint)
        }
    }

    /** 글자 하나를 주어진 칸 폭 안에 그린다. 넘치면 가로로 줄이고, 남으면 가운데 맞춘다. */
    private fun drawGlyph(canvas: Canvas, cp: Int, x: Float, top: Float, avail: Float) {
        val len = Character.toChars(cp, single, 0)
        val gw = widthCache.getOrPut(cp) { textPaint.measureText(single, 0, len) }
        if (gw > avail * 1.02f && gw > 0f) {
            textPaint.textScaleX = avail / gw
            canvas.drawText(single, 0, len, x, top + baseline, textPaint)
            textPaint.textScaleX = 1f
        } else {
            canvas.drawText(single, 0, len, x + (avail - gw) / 2f, top + baseline, textPaint)
        }
    }

    private fun drawComposing(canvas: Canvas, emu: TerminalEmulator, left: Float, top: Float, text: String, pal: IntArray) {
        var col = emu.cursorX
        val y = top + emu.cursorY * cellH
        val fg = pal[TextStyle.COLOR_FG]
        val bg = pal[TextStyle.COLOR_BG]
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val w = maxOf(1, WcWidth.width(cp))
            val x = left + col * cellW
            fillPaint.color = bg
            canvas.drawRect(x, y, x + cellW * w, y + cellH, fillPaint)
            applyStyle(0, fg)
            drawGlyph(canvas, cp, x, y, cellW * w)
            linePaint.color = pal[TextStyle.COLOR_CURSOR]
            val t = maxOf(2f, textSizePx / 10f)
            canvas.drawRect(x, y + cellH - t, x + cellW * w, y + cellH.toFloat(), linePaint)
            col += w
        }
    }
}
