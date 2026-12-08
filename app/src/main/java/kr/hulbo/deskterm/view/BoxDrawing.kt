package kr.hulbo.deskterm.view

import android.graphics.Canvas
import android.graphics.Paint

/**
 * 상자 그리기 문자(─│┌┐ 등)와 블록 문자(█▀▄░▒▓)를 글꼴 대신 선과 사각형으로 직접 그린다.
 * 글꼴로 그리면 줄 사이에 틈이 생기거나 폭이 어긋나서 htop·tmux·mc 의 테두리가 끊겨 보인다.
 */
object BoxDrawing {

    // U+2500..U+257F 각 문자의 (위, 아래, 왼쪽, 오른쪽) 선 굵기. 0=없음 1=얇게 2=굵게 3=이중. 빈 칸은 글꼴로 그린다.
    private val LINES: Array<String?> = arrayOf(
        // 2500
        "0011", "0022", "1100", "2200", "0011", "0022", "1100", "2200",
        "0011", "0022", "1100", "2200", "0101", "0102", "0201", "0202",
        // 2510
        "0110", "0120", "0210", "0220", "1001", "1002", "2001", "2002",
        "1010", "1020", "2010", "2020", "1101", "1102", "2101", "1201",
        // 2520
        "2201", "2102", "1202", "2202", "1110", "1120", "2110", "1210",
        "2210", "2120", "1220", "2220", "0111", "0121", "0112", "0122",
        // 2530
        "0211", "0221", "0212", "0222", "1011", "1021", "1012", "1022",
        "2011", "2021", "2012", "2022", "1111", "1121", "1112", "1122",
        // 2540
        "2111", "1211", "2211", "2121", "2112", "1221", "1212", "2122",
        "1222", "2221", "2212", "2222", "0011", "0022", "1100", "2200",
        // 2550
        "0033", "3300", "0103", "0301", "0303", "0130", "0310", "0330",
        "1003", "3001", "3003", "1030", "3010", "3030", "1103", "3301",
        // 2560
        "3303", "1130", "3310", "3330", "0133", "0311", "0333", "1033",
        "3011", "3033", "1133", "3311", "3333", "0101", "0110", "1010",
        // 2570
        "1001", null, null, null, "0010", "1000", "0001", "0100",
        "0020", "2000", "0002", "0200", "0012", "1200", "0021", "2100",
    )

    fun handles(cp: Int): Boolean =
        (cp in 0x2500..0x257F && LINES[cp - 0x2500] != null) || cp in 0x2580..0x259F

    /**
     * @return 직접 그렸으면 true, 글꼴로 그려야 하면 false
     */
    fun draw(canvas: Canvas, cp: Int, left: Float, top: Float, w: Float, h: Float, paint: Paint): Boolean {
        if (cp in 0x2580..0x259F) {
            drawBlock(canvas, cp, left, top, w, h, paint)
            return true
        }
        if (cp !in 0x2500..0x257F) return false
        val spec = LINES[cp - 0x2500] ?: return false
        val up = spec[0] - '0'
        val down = spec[1] - '0'
        val lft = spec[2] - '0'
        val rgt = spec[3] - '0'

        val light = maxOf(1f, (w / 8f).let { kotlin.math.floor(it) })
        val heavy = light * 2f
        val gap = maxOf(light, kotlin.math.floor(w / 6f))
        val cx = left + w / 2f
        val cy = top + h / 2f
        val right = left + w
        val bottom = top + h
        val oldStyle = paint.style
        paint.style = Paint.Style.FILL

        fun hLine(x0: Float, x1: Float, y: Float, t: Float) =
            canvas.drawRect(minOf(x0, x1), y - t / 2f, maxOf(x0, x1), y + t / 2f, paint)
        fun vLine(y0: Float, y1: Float, x: Float, t: Float) =
            canvas.drawRect(x - t / 2f, minOf(y0, y1), x + t / 2f, maxOf(y0, y1), paint)

        val vDouble = up == 3 || down == 3
        val hDouble = lft == 3 || rgt == 3
        val vMax = maxOf(if (up == 3) 0 else up, if (down == 3) 0 else down)
        val hMax = maxOf(if (lft == 3) 0 else lft, if (rgt == 3) 0 else rgt)
        // 한 줄짜리 선이 중심을 지나 반대편 선과 맞물리도록 살짝 더 그린다.
        val vReach = if (vMax == 2) heavy / 2f else light / 2f
        val hReach = if (hMax == 2) heavy / 2f else light / 2f

        // 왼쪽
        when (lft) {
            1, 2 -> hLine(left, if (vDouble) cx + gap else cx + vReach, cy, if (lft == 2) heavy else light)
            3 -> {
                hLine(left, if (up == 3) cx - gap else if (vDouble) cx + gap else cx + vReach, cy - gap, light)
                hLine(left, if (down == 3) cx - gap else if (vDouble) cx + gap else cx + vReach, cy + gap, light)
            }
        }
        // 오른쪽
        when (rgt) {
            1, 2 -> hLine(if (vDouble) cx - gap else cx - vReach, right, cy, if (rgt == 2) heavy else light)
            3 -> {
                hLine(if (up == 3) cx + gap else if (vDouble) cx - gap else cx - vReach, right, cy - gap, light)
                hLine(if (down == 3) cx + gap else if (vDouble) cx - gap else cx - vReach, right, cy + gap, light)
            }
        }
        // 위
        when (up) {
            1, 2 -> vLine(top, if (hDouble) cy + gap else cy + hReach, cx, if (up == 2) heavy else light)
            3 -> {
                vLine(top, if (lft == 3) cy - gap else if (hDouble) cy + gap else cy + hReach, cx - gap, light)
                vLine(top, if (rgt == 3) cy - gap else if (hDouble) cy + gap else cy + hReach, cx + gap, light)
            }
        }
        // 아래
        when (down) {
            1, 2 -> vLine(if (hDouble) cy - gap else cy - hReach, bottom, cx, if (down == 2) heavy else light)
            3 -> {
                vLine(if (lft == 3) cy + gap else if (hDouble) cy - gap else cy - hReach, bottom, cx - gap, light)
                vLine(if (rgt == 3) cy + gap else if (hDouble) cy - gap else cy - hReach, bottom, cx + gap, light)
            }
        }
        paint.style = oldStyle
        return true
    }

    private fun drawBlock(canvas: Canvas, cp: Int, l: Float, t: Float, w: Float, h: Float, paint: Paint) {
        val r = l + w
        val b = t + h
        val mx = l + w / 2f
        val my = t + h / 2f
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float) = canvas.drawRect(x0, y0, x1, y1, paint)
        when (cp) {
            0x2580 -> rect(l, t, r, my)
            in 0x2581..0x2588 -> rect(l, b - h * (cp - 0x2580) / 8f, r, b)
            in 0x2589..0x258F -> rect(l, t, l + w * (0x2590 - cp) / 8f, b)
            0x2590 -> rect(mx, t, r, b)
            0x2591, 0x2592, 0x2593 -> {
                val alpha = paint.alpha
                paint.alpha = alpha * (cp - 0x2590) / 4
                rect(l, t, r, b)
                paint.alpha = alpha
            }
            0x2594 -> rect(l, t, r, t + h / 8f)
            0x2595 -> rect(r - w / 8f, t, r, b)
            else -> {
                // 사분면 블록 U+2596..U+259F: 비트 = 좌상(1) 우상(2) 좌하(4) 우하(8)
                val q = when (cp) {
                    0x2596 -> 4; 0x2597 -> 8; 0x2598 -> 1; 0x2599 -> 1 or 4 or 8
                    0x259A -> 1 or 8; 0x259B -> 1 or 2 or 4; 0x259C -> 1 or 2 or 8
                    0x259D -> 2; 0x259E -> 2 or 4; 0x259F -> 2 or 4 or 8
                    else -> 0
                }
                if (q and 1 != 0) rect(l, t, mx, my)
                if (q and 2 != 0) rect(mx, t, r, my)
                if (q and 4 != 0) rect(l, my, mx, b)
                if (q and 8 != 0) rect(mx, my, r, b)
            }
        }
    }
}
