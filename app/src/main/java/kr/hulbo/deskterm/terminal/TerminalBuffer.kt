package kr.hulbo.deskterm.terminal

/**
 * 화면 + 스크롤백을 담는 원형 버퍼.
 *
 * 행 번호는 "외부 행"으로 다룬다: 0..rows-1 이 현재 화면, -1..-history 가 스크롤백(위로 갈수록 오래됨).
 * 화면 전체가 한 줄 올라갈 때는 행을 복사하지 않고 시작 위치만 한 칸 돌린다 — 대량 출력에서도 빠르다.
 */
class TerminalBuffer(cols: Int, rows: Int, val maxHistory: Int) {
    var cols: Int = cols
        private set
    var rows: Int = rows
        private set

    private var capacity = rows + maxHistory
    private var lines: Array<TerminalRow?> = arrayOfNulls(capacity)
    private var first = 0

    /** 지금 쌓여 있는 스크롤백 줄 수. */
    var history: Int = 0
        private set

    /** 지금까지 스크롤백으로 밀려 올라간 줄의 누적 수 — 선택 영역을 출력이 늘어도 같은 글자에 고정하는 데 쓴다. */
    var scrollCounter: Long = 0
        private set

    private fun index(extRow: Int): Int {
        var i = (first + extRow) % capacity
        if (i < 0) i += capacity
        return i
    }

    fun row(extRow: Int): TerminalRow {
        val i = index(extRow)
        val r = lines[i]
        if (r == null) {
            val n = TerminalRow(cols, TextStyle.NORMAL)
            lines[i] = n
            return n
        }
        if (r.cols != cols) r.resize(cols, TextStyle.NORMAL)
        return r
    }

    private fun rawRow(extRow: Int): TerminalRow? = lines[index(extRow)]
    private fun setRaw(extRow: Int, r: TerminalRow?) { lines[index(extRow)] = r }

    /**
     * [top] 이상 [bottom] 미만 영역을 한 줄 위로 올리고 맨 아래에 빈 줄을 만든다.
     * [saveHistory] 이면 맨 윗줄을 스크롤백으로 보낸다(영역 위쪽이 화면 맨 위일 때만 의미가 있다).
     */
    fun scrollUp(top: Int, bottom: Int, style: Long, saveHistory: Boolean) {
        if (top >= bottom) return
        if (saveHistory && top == 0 && maxHistory > 0) {
            first = (first + 1) % capacity
            if (history < maxHistory) history++
            scrollCounter++
            if (bottom == rows) {
                row(rows - 1).clear(style)
            } else {
                // 영역 아래의 고정 줄(상태 표시줄 등)은 제자리에 돌려 놓는다.
                val recycled = rawRow(rows - 1)
                for (i in rows - 1 downTo bottom) setRaw(i, rawRow(i - 1))
                setRaw(bottom - 1, recycled)
                row(bottom - 1).clear(style)
            }
            return
        }
        val tmp = rawRow(top)
        for (i in top until bottom - 1) setRaw(i, rawRow(i + 1))
        setRaw(bottom - 1, tmp)
        row(bottom - 1).clear(style)
    }

    /** [top] 이상 [bottom] 미만 영역을 한 줄 아래로 내리고 맨 위에 빈 줄을 만든다. */
    fun scrollDown(top: Int, bottom: Int, style: Long) {
        if (top >= bottom) return
        val tmp = rawRow(bottom - 1)
        for (i in bottom - 1 downTo top + 1) setRaw(i, rawRow(i - 1))
        setRaw(top, tmp)
        row(top).clear(style)
    }

    fun clearScreen(style: Long) {
        for (i in 0 until rows) row(i).clear(style)
    }

    fun clearHistory() {
        for (i in 1..history) setRaw(-i, null)
        history = 0
    }

    /**
     * 크기를 바꾼다. 줄을 다시 접지(reflow)는 않는다 — PuTTY·xterm 과 같은 방식.
     * 줄 수가 줄면 커서 아래 빈 줄부터 버리고, 그래도 넘치면 위쪽 줄을 스크롤백으로 보낸다.
     * 줄 수가 늘면 스크롤백에서 줄을 되돌려 화면을 채운다.
     *
     * @return 새 커서 행
     */
    fun resize(newCols: Int, newRows: Int, cursorRow: Int): Int {
        if (newRows == rows) {
            cols = newCols
            return cursorRow
        }
        val all = ArrayList<TerminalRow>(history + rows + 8)
        for (r in -history until rows) all.add(rawRow(r) ?: TerminalRow(cols, TextStyle.NORMAL))
        val cursorIndex = history + cursorRow.coerceIn(0, rows - 1)

        if (newRows < rows) {
            var excess = rows - newRows
            while (excess > 0 && all.size - 1 > cursorIndex && all.last().isBlank()) {
                all.removeAt(all.size - 1)
                excess--
            }
        } else {
            val grow = newRows - rows
            val pull = minOf(history, grow)
            repeat(grow - pull) { all.add(TerminalRow(newCols, TextStyle.NORMAL)) }
        }
        while (all.size < newRows) all.add(TerminalRow(newCols, TextStyle.NORMAL))

        val newHistory = minOf(all.size - newRows, maxHistory)
        val start = all.size - newRows - newHistory
        cols = newCols
        rows = newRows
        capacity = newRows + maxHistory
        lines = arrayOfNulls(capacity)
        for (i in 0 until newHistory + newRows) lines[i] = all[start + i]
        first = newHistory
        history = newHistory
        return (cursorIndex - start - newHistory).coerceIn(0, newRows - 1)
    }
}
