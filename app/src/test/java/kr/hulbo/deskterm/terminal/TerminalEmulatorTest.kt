package kr.hulbo.deskterm.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalEmulatorTest {

    private class Recorder : TerminalEmulator.Client {
        val responses = StringBuilder()
        var title = ""
        var clipboard: String? = null
        var bells = 0
        override fun onResponse(data: ByteArray) { responses.append(String(data, Charsets.ISO_8859_1)) }
        override fun onTitleChanged(title: String) { this.title = title }
        override fun onBell() { bells++ }
        override fun onClipboardWrite(text: String) { clipboard = text }
    }

    private val rec = Recorder()

    private fun emu(cols: Int = 20, rows: Int = 5, history: Int = 100) =
        TerminalEmulator(cols, rows, history, rec)

    private fun TerminalEmulator.line(r: Int): String = screen.row(r).toText().trimEnd()

    @Test
    fun plainTextAndCrLf() {
        val e = emu()
        e.process("hello\r\nworld")
        assertEquals("hello", e.line(0))
        assertEquals("world", e.line(1))
        assertEquals(5, e.cursorX)
        assertEquals(1, e.cursorY)
    }

    @Test
    fun autoWrapMarksRowAndCopyJoins() {
        val e = emu(cols = 10)
        e.process("0123456789AB")
        assertEquals("0123456789", e.line(0))
        assertEquals("AB", e.line(1))
        assertTrue(e.screen.row(0).wrapped)
        assertEquals("0123456789AB", e.getText(0, 0, 1, 9))
    }

    @Test
    fun pendingWrapDoesNotWrapOnCr() {
        val e = emu(cols = 10)
        e.process("0123456789\r\nx")
        assertEquals("0123456789", e.line(0))
        assertEquals("x", e.line(1))
        assertFalse(e.screen.row(0).wrapped)
    }

    @Test
    fun hangulTakesTwoCells() {
        val e = emu(cols = 10)
        e.process("가나a")
        val row = e.screen.row(0)
        assertEquals('가'.code, row.text[0])
        assertEquals(TerminalRow.WIDE_TAIL, row.text[1])
        assertEquals('나'.code, row.text[2])
        assertEquals('a'.code, row.text[4])
        assertEquals(5, e.cursorX)
        assertEquals("가나a", e.line(0))
    }

    @Test
    fun wideCharWrapsWhenNoRoom() {
        val e = emu(cols = 5)
        e.process("abcd한")
        assertEquals("abcd", e.line(0))
        assertEquals("한", e.line(1))
        assertEquals("abcd한", e.getText(0, 0, 1, 4))
    }

    @Test
    fun realSpaceAtWrapBoundaryIsKept() {
        // 마지막 칸의 공백이 진짜 글자면 복사할 때 남아야 한다(빈 칸 채움과 구별).
        val e = emu(cols = 5)
        e.process("abcd 한글")
        assertEquals("abcd ", e.screen.row(0).toText(0, 5))
        assertEquals("abcd 한글", e.getText(0, 0, 1, 4))
    }

    @Test
    fun overwritingHalfOfWideCharClearsOtherHalf() {
        val e = emu(cols = 10)
        e.process("한글\u001b[2Gx")
        assertEquals(TerminalRow.BLANK, e.screen.row(0).text[0])
        assertEquals("x".codePointAt(0), e.screen.row(0).text[1])
        assertEquals(" x글", e.line(0))
    }

    @Test
    fun nfdHangulJamoComposes() {
        val e = emu()
        e.process("한")
        assertEquals('한'.code, e.screen.row(0).text[0])
        assertEquals(2, e.cursorX)
    }

    @Test
    fun cursorPositionAndErase() {
        val e = emu()
        e.process("aaaaa\r\nbbbbb\r\nccccc")
        e.process("\u001b[2;3H\u001b[K")
        assertEquals("bb", e.line(1))
        e.process("\u001b[1;1H\u001b[2K")
        assertEquals("", e.line(0))
        e.process("\u001b[J")
        assertEquals("", e.line(2))
    }

    @Test
    fun sgrColors() {
        val e = emu()
        e.process("\u001b[1;31mA\u001b[38;5;200mB\u001b[38;2;10;20;30mC\u001b[48:2::1:2:3mD\u001b[0mE")
        val s = e.screen.row(0).styles
        assertEquals(1, TextStyle.fg(s[0]))
        assertTrue(TextStyle.effects(s[0]) and TextStyle.BOLD != 0)
        assertEquals(200, TextStyle.fg(s[1]))
        assertEquals(TextStyle.rgb(10, 20, 30), TextStyle.fg(s[2]))
        assertEquals(TextStyle.rgb(1, 2, 3), TextStyle.bg(s[3]))
        assertEquals(TextStyle.NORMAL, s[4])
    }

    @Test
    fun scrollbackGrows() {
        val e = emu(rows = 3)
        for (i in 1..10) e.process("line$i\r\n")
        // 10 줄 + 마지막 빈 줄 = 11 줄 중 화면 3 줄
        assertEquals(8, e.screen.history)
        assertEquals("line10", e.line(1))
        assertEquals("line1", e.screen.row(-8).toText().trimEnd())
    }

    @Test
    fun scrollRegionDoesNotTouchOutside() {
        val e = emu(rows = 5)
        e.process("top\r\n1\r\n2\r\n3\r\nbottom")
        e.process("\u001b[2;4r\u001b[4;1H\n\n")
        assertEquals("top", e.line(0))
        assertEquals("3", e.line(1))
        assertEquals("", e.line(2))
        assertEquals("", e.line(3))
        assertEquals("bottom", e.line(4))
        assertEquals(0, e.screen.history)
    }

    @Test
    fun alternateScreenRestoresMain() {
        val e = emu()
        e.process("shell$ ")
        e.process("\u001b[?1049h\u001b[Hvim stuff")
        assertTrue(e.isAltScreen)
        assertEquals("vim stuff", e.line(0))
        e.process("\u001b[?1049l")
        assertFalse(e.isAltScreen)
        assertEquals("shell$", e.line(0))
        assertEquals(7, e.cursorX)
    }

    @Test
    fun cursorPositionReport() {
        val e = emu()
        e.process("\u001b[3;7H\u001b[6n")
        assertEquals("\u001b[3;7R", rec.responses.toString())
    }

    @Test
    fun insertAndDeleteChars() {
        val e = emu()
        e.process("abcdef\u001b[1;3H\u001b[2@")
        assertEquals("ab  cdef", e.line(0))
        e.process("\u001b[3P")
        assertEquals("abdef", e.line(0))
    }

    @Test
    fun insertAndDeleteLines() {
        val e = emu(rows = 4)
        e.process("a\r\nb\r\nc\r\nd\u001b[2;1H\u001b[L")
        assertEquals(listOf("a", "", "b", "c"), (0..3).map { e.line(it) })
        e.process("\u001b[2M")
        assertEquals(listOf("a", "c", "", ""), (0..3).map { e.line(it) })
    }

    @Test
    fun decSpecialGraphics() {
        val e = emu()
        e.process("\u001b(0lqk\u001b(B")
        assertEquals("┌─┐", e.line(0))
    }

    @Test
    fun tabStops() {
        val e = emu(cols = 30)
        e.process("a\tb\tc")
        assertEquals(17, e.cursorX)
        assertEquals('b'.code, e.screen.row(0).text[8])
    }

    @Test
    fun oscTitleAndClipboard() {
        val e = emu()
        e.process("\u001b]0;my title\u0007")
        assertEquals("my title", rec.title)
        val b64 = java.util.Base64.getEncoder().encodeToString("복사됨".toByteArray())
        e.process("\u001b]52;c;$b64\u001b\\")
        assertEquals("복사됨", rec.clipboard)
    }

    @Test
    fun oscBackgroundQuery() {
        val e = emu()
        e.process("\u001b]11;?\u001b\\")
        assertTrue(rec.responses.toString().startsWith("\u001b]11;rgb:"))
    }

    @Test
    fun bracketedPaste() {
        val e = emu()
        assertEquals("a\rb", e.preparePaste("a\r\nb"))
        e.process("\u001b[?2004h")
        assertEquals("\u001b[200~a\rb\u001b[201~", e.preparePaste("a\nb"))
    }

    @Test
    fun resizeKeepsCursorLine() {
        val e = emu(cols = 10, rows = 5)
        e.process("1\r\n2\r\n3\r\n4\r\n5")
        e.resize(10, 3)
        assertEquals("5", e.line(e.cursorY))
        assertEquals(2, e.screen.history)
        e.resize(10, 5)
        assertEquals("1", e.line(0))
        assertEquals("5", e.line(4))
        assertEquals(4, e.cursorY)
    }

    @Test
    fun resizeShrinkDropsBlankLinesBelowCursorFirst() {
        val e = emu(cols = 10, rows = 6)
        e.process("a\r\nb")
        e.resize(10, 3)
        assertEquals("a", e.line(0))
        assertEquals("b", e.line(1))
        assertEquals(0, e.screen.history)
    }

    @Test
    fun clearScreenPushesToScrollback() {
        val e = emu(rows = 3)
        e.process("x\r\ny\u001b[H\u001b[2J")
        assertEquals(2, e.screen.history)
        assertEquals("", e.line(0))
        assertEquals("x", e.screen.row(-2).toText().trimEnd())
    }

    @Test
    fun mouseReportSgr() {
        val e = emu()
        assertFalse(e.sendMouse(0, 1, 1, pressed = true, motion = false))
        e.process("\u001b[?1000h\u001b[?1006h")
        assertTrue(e.sendMouse(0, 4, 2, pressed = true, motion = false))
        e.sendMouse(0, 4, 2, pressed = false, motion = false)
        assertEquals("\u001b[<0;5;3M\u001b[<0;5;3m", rec.responses.toString())
    }

    @Test
    fun repeatLastChar() {
        val e = emu()
        e.process("x\u001b[3b")
        assertEquals("xxxx", e.line(0))
    }

    @Test
    fun malformedSequencesAreIgnored() {
        val e = emu()
        e.process("\u001b[?999;1234567890zok\u001bP1;2q junk \u001b\\fine")
        assertEquals("okfine", e.line(0))
    }

    @Test
    fun keyEncoderModifiers() {
        assertEquals("\u001b[A", KeyEncoder.special(android.view.KeyEvent.KEYCODE_DPAD_UP, 0, false, false))
        assertEquals("\u001bOA", KeyEncoder.special(android.view.KeyEvent.KEYCODE_DPAD_UP, 0, true, false))
        assertEquals("\u001b[1;5C", KeyEncoder.special(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, KeyEncoder.MOD_CTRL, false, false))
        assertEquals("\u001b[5;3~", KeyEncoder.special(android.view.KeyEvent.KEYCODE_PAGE_UP, KeyEncoder.MOD_ALT, false, false))
        assertEquals("\u0003", KeyEncoder.applyModifiers('c'.code, ctrl = true, alt = false))
        assertEquals("\u001bx", KeyEncoder.applyModifiers('x'.code, ctrl = false, alt = true))
    }
}
