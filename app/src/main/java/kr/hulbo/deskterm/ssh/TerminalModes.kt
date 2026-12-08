package kr.hulbo.deskterm.ssh

import java.io.ByteArrayOutputStream

/**
 * PTY 요청 때 서버에 보내는 터미널 모드(RFC 4254 8절) — PuTTY 기본값과 같다.
 *
 * 모드를 비워 보내면 서버가 자기 기본값을 쓰는데, 일부 서버(임베디드 장비, Windows, Java 기반 서버 등)는
 * Enter(CR)를 줄바꿈으로 바꾸지 않거나 입력을 되돌려 보여 주지 않는다. 또 UTF-8 일 때 IUTF8 을 켜야
 * 서버 쪽 줄 편집(cat, read 등)에서 백스페이스가 한글 한 글자를 통째로 지운다.
 */
object TerminalModes {
    private const val TTY_OP_END = 0
    private const val VINTR = 1
    private const val VQUIT = 2
    private const val VERASE = 3
    private const val VKILL = 4
    private const val VEOF = 5
    private const val VSUSP = 10
    private const val ICRNL = 36
    private const val IUTF8 = 42
    private const val ISIG = 50
    private const val ICANON = 51
    private const val ECHO = 53
    private const val ECHOE = 54
    private const val ECHOK = 55
    private const val IEXTEN = 59
    private const val OPOST = 70
    private const val ONLCR = 72
    private const val TTY_OP_ISPEED = 128
    private const val TTY_OP_OSPEED = 129

    fun encode(utf8: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        fun put(op: Int, v: Int) {
            out.write(op)
            out.write(v ushr 24 and 0xFF); out.write(v ushr 16 and 0xFF); out.write(v ushr 8 and 0xFF); out.write(v and 0xFF)
        }
        put(VINTR, 3)      // ^C
        put(VQUIT, 28)     // ^\
        put(VERASE, 127)   // ^? (백스페이스 키가 보내는 값)
        put(VKILL, 21)     // ^U
        put(VEOF, 4)       // ^D
        put(VSUSP, 26)     // ^Z
        put(ICRNL, 1)
        put(IUTF8, if (utf8) 1 else 0)
        put(ISIG, 1)
        put(ICANON, 1)
        put(ECHO, 1)
        put(ECHOE, 1)
        put(ECHOK, 1)
        put(IEXTEN, 1)
        put(OPOST, 1)
        put(ONLCR, 1)
        put(TTY_OP_ISPEED, 38400)
        put(TTY_OP_OSPEED, 38400)
        out.write(TTY_OP_END)
        return out.toByteArray()
    }
}
