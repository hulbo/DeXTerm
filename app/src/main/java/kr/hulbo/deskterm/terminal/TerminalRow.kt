package kr.hulbo.deskterm.terminal

/**
 * 화면(또는 스크롤백) 한 줄.
 *
 * - [text] 에는 셀마다 유니코드 코드포인트가 들어간다. 빈 칸은 공백(0x20).
 * - 폭 2 문자(한글·한자 등)는 앞 칸에 문자, 뒤 칸에 [WIDE_TAIL] 을 둔다.
 * - [wrapped] 는 "이 줄이 오른쪽 끝에서 자동 줄바꿈되어 다음 줄로 이어진다"는 뜻이다.
 *   복사할 때 이 줄 끝에는 개행을 넣지 않는다.
 */
class TerminalRow(cols: Int, style: Long) {
    var text: IntArray = IntArray(cols) { BLANK }
        private set
    var styles: LongArray = LongArray(cols) { style }
        private set
    var wrapped: Boolean = false

    /** 마지막 칸이 "폭 2 문자가 들어갈 자리가 없어 다음 줄로 넘기며 남긴 빈 칸"인지(복사할 때 뺀다). */
    var padded: Boolean = false

    val cols: Int get() = text.size

    fun clear(style: Long) {
        text.fill(BLANK)
        styles.fill(style)
        wrapped = false
        padded = false
    }

    /** [from] 이상 [to] 미만 칸을 지운다. */
    fun clear(from: Int, to: Int, style: Long) {
        val s = from.coerceIn(0, cols)
        val e = to.coerceIn(0, cols)
        if (s >= e) return
        // 폭 2 문자의 반쪽만 지워지는 경우 나머지 반쪽도 공백으로 만든다.
        if (s > 0 && text[s] == WIDE_TAIL) text[s - 1] = BLANK
        if (e < cols && text[e] == WIDE_TAIL) text[e] = BLANK
        text.fill(BLANK, s, e)
        styles.fill(style, s, e)
    }

    fun resize(newCols: Int, style: Long) {
        val oldCols = cols
        if (newCols == oldCols) return
        padded = false
        // 잘리는 경계에 폭 2 문자가 걸치면 남는 앞 반쪽을 공백으로 바꾼다.
        val cutsWide = newCols in 1 until oldCols && text[newCols] == WIDE_TAIL
        text = text.copyOf(newCols)
        styles = styles.copyOf(newCols)
        if (newCols > oldCols) {
            text.fill(BLANK, oldCols, newCols)
            styles.fill(style, oldCols, newCols)
        }
        if (cutsWide) text[newCols - 1] = BLANK
    }

    /** [at] 자리에 빈 칸 [n] 개를 끼워 넣고 오른쪽을 민다(넘치는 칸은 버린다). */
    fun insertCells(at: Int, n: Int, style: Long) {
        if (at !in 0 until cols || n <= 0) return
        val count = minOf(n, cols - at)
        if (text[at] == WIDE_TAIL && at > 0) {
            text[at - 1] = BLANK
            text[at] = BLANK
        }
        System.arraycopy(text, at, text, at + count, cols - at - count)
        System.arraycopy(styles, at, styles, at + count, cols - at - count)
        text.fill(BLANK, at, at + count)
        styles.fill(style, at, at + count)
        // 오른쪽 끝으로 밀린 폭 2 문자는 뒤 반쪽을 잃으므로 지운다.
        if (WcWidth.width(text[cols - 1]) == 2) text[cols - 1] = BLANK
    }

    /** [at] 자리부터 [n] 칸을 지우고 오른쪽을 당긴다(끝에는 빈 칸이 생긴다). */
    fun deleteCells(at: Int, n: Int, style: Long) {
        if (at !in 0 until cols || n <= 0) return
        val count = minOf(n, cols - at)
        if (text[at] == WIDE_TAIL && at > 0) text[at - 1] = BLANK
        System.arraycopy(text, at + count, text, at, cols - at - count)
        System.arraycopy(styles, at + count, styles, at, cols - at - count)
        text.fill(BLANK, cols - count, cols)
        styles.fill(style, cols - count, cols)
        if (text[at] == WIDE_TAIL) text[at] = BLANK
    }

    fun isBlank(): Boolean {
        for (c in text) if (c != BLANK && c != WIDE_TAIL) return false
        return true
    }

    /** 오른쪽 끝의 공백을 뺀 실제 내용의 길이(칸 수). */
    fun contentLength(): Int {
        var n = cols
        while (n > 0 && (text[n - 1] == BLANK || text[n - 1] == WIDE_TAIL)) n--
        // 폭 2 문자 뒤 칸까지 포함
        if (n > 0 && n < cols && text[n] == WIDE_TAIL) n++
        return n
    }

    fun copyFrom(other: TerminalRow) {
        if (other.cols == cols) {
            other.text.copyInto(text)
            other.styles.copyInto(styles)
        } else {
            val n = minOf(cols, other.cols)
            other.text.copyInto(text, 0, 0, n)
            other.styles.copyInto(styles, 0, 0, n)
        }
        wrapped = other.wrapped
        padded = other.padded
    }

    /** 텍스트로 꺼낸다. [WIDE_TAIL] 은 건너뛴다. */
    fun toText(from: Int = 0, to: Int = cols): String {
        val sb = StringBuilder()
        val e = to.coerceAtMost(cols)
        var i = from.coerceAtLeast(0)
        while (i < e) {
            val c = text[i]
            if (c != WIDE_TAIL) sb.appendCodePoint(c)
            i++
        }
        return sb.toString()
    }

    companion object {
        const val BLANK = ' '.code
        const val WIDE_TAIL = 0
    }
}
