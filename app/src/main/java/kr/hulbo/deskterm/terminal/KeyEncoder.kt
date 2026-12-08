package kr.hulbo.deskterm.terminal

import android.view.KeyEvent

/**
 * 키 입력 → 서버로 보낼 바이트(xterm 규칙).
 *
 * 방향키·기능키에 Shift/Alt/Ctrl 이 붙으면 `ESC [1;<mod>A` 처럼 수정자 번호를 실어 보낸다
 * (mod = 1 + Shift(1) + Alt(2) + Ctrl(4)). vim·tmux·emacs 가 이 형식을 안다.
 */
object KeyEncoder {
    const val MOD_SHIFT = 1
    const val MOD_ALT = 2
    const val MOD_CTRL = 4

    fun modifiers(metaState: Int): Int {
        var m = 0
        if (metaState and KeyEvent.META_SHIFT_ON != 0) m = m or MOD_SHIFT
        if (metaState and KeyEvent.META_ALT_ON != 0) m = m or MOD_ALT
        if (metaState and KeyEvent.META_CTRL_ON != 0) m = m or MOD_CTRL
        return m
    }

    /**
     * 글자가 아닌 키(방향키, 기능키, Enter 등)의 시퀀스. 글자 키면 null.
     */
    fun special(keyCode: Int, mods: Int, appCursor: Boolean, appKeypad: Boolean): String? {
        val m = if (mods == 0) 0 else mods + 1
        val alt = mods and MOD_ALT != 0
        val esc = if (alt) "\u001b" else ""
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> cursor('A', m, appCursor)
            KeyEvent.KEYCODE_DPAD_DOWN -> cursor('B', m, appCursor)
            KeyEvent.KEYCODE_DPAD_RIGHT -> cursor('C', m, appCursor)
            KeyEvent.KEYCODE_DPAD_LEFT -> cursor('D', m, appCursor)
            KeyEvent.KEYCODE_MOVE_HOME -> cursor('H', m, appCursor)
            KeyEvent.KEYCODE_MOVE_END -> cursor('F', m, appCursor)
            KeyEvent.KEYCODE_INSERT -> tilde(2, m)
            KeyEvent.KEYCODE_FORWARD_DEL -> tilde(3, m)
            KeyEvent.KEYCODE_PAGE_UP -> tilde(5, m)
            KeyEvent.KEYCODE_PAGE_DOWN -> tilde(6, m)
            KeyEvent.KEYCODE_F1 -> ss3('P', m)
            KeyEvent.KEYCODE_F2 -> ss3('Q', m)
            KeyEvent.KEYCODE_F3 -> ss3('R', m)
            KeyEvent.KEYCODE_F4 -> ss3('S', m)
            KeyEvent.KEYCODE_F5 -> tilde(15, m)
            KeyEvent.KEYCODE_F6 -> tilde(17, m)
            KeyEvent.KEYCODE_F7 -> tilde(18, m)
            KeyEvent.KEYCODE_F8 -> tilde(19, m)
            KeyEvent.KEYCODE_F9 -> tilde(20, m)
            KeyEvent.KEYCODE_F10 -> tilde(21, m)
            KeyEvent.KEYCODE_F11 -> tilde(23, m)
            KeyEvent.KEYCODE_F12 -> tilde(24, m)
            KeyEvent.KEYCODE_ESCAPE -> esc + "\u001b"
            KeyEvent.KEYCODE_TAB -> if (mods and MOD_SHIFT != 0) "\u001b[Z" else "$esc\t"
            KeyEvent.KEYCODE_ENTER -> "$esc\r"
            KeyEvent.KEYCODE_NUMPAD_ENTER -> if (appKeypad) "\u001bOM" else "$esc\r"
            KeyEvent.KEYCODE_DEL -> esc + if (mods and MOD_CTRL != 0) "\u0008" else "\u007f"
            else -> null
        }
    }

    private fun cursor(c: Char, m: Int, app: Boolean): String = when {
        m != 0 -> "\u001b[1;$m$c"
        app -> "\u001bO$c"
        else -> "\u001b[$c"
    }

    private fun ss3(c: Char, m: Int): String = if (m == 0) "\u001bO$c" else "\u001b[1;$m$c"

    private fun tilde(n: Int, m: Int): String = if (m == 0) "\u001b[$n~" else "\u001b[$n;$m~"

    /** Ctrl+문자 → 제어 코드. 대응이 없으면 -1. */
    fun ctrlCode(cp: Int): Int = when (cp) {
        in 'a'.code..'z'.code -> cp - 'a'.code + 1
        in 'A'.code..'Z'.code -> cp - 'A'.code + 1
        ' '.code, '2'.code, '@'.code -> 0
        '['.code, '3'.code -> 27
        '\\'.code, '4'.code -> 28
        ']'.code, '5'.code -> 29
        '^'.code, '6'.code, '~'.code -> 30
        '_'.code, '7'.code, '/'.code, '-'.code -> 31
        '8'.code, '?'.code -> 127
        else -> -1
    }

    /** 글자 하나에 Ctrl/Alt 를 적용한 결과 문자열. */
    fun applyModifiers(cp: Int, ctrl: Boolean, alt: Boolean): String {
        var c = cp
        if (ctrl) {
            val cc = ctrlCode(cp)
            if (cc >= 0) c = cc
        }
        val s = String(Character.toChars(c))
        return if (alt) "\u001b$s" else s
    }
}
