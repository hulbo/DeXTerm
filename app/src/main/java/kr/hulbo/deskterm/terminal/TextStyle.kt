package kr.hulbo.deskterm.terminal

/**
 * 셀 하나의 표시 속성을 Long 하나에 접어 담는다(셀마다 객체를 만들지 않기 위해).
 *
 * ```
 * bit  0..7   효과(굵게·흐리게·기울임·밑줄·깜빡임·반전·숨김·취소선)
 * bit  8..32  전경색 25비트
 * bit 33..57  배경색 25비트
 * ```
 * 색 값: 0..255 = 팔레트 번호, [COLOR_FG]/[COLOR_BG] = 기본색, [TRUECOLOR] 비트가 켜지면 하위 24비트가 RGB.
 */
object TextStyle {
    const val BOLD = 1
    const val DIM = 2
    const val ITALIC = 4
    const val UNDERLINE = 8
    const val BLINK = 16
    const val INVERSE = 32
    const val INVISIBLE = 64
    const val STRIKE = 128

    const val COLOR_FG = 256
    const val COLOR_BG = 257
    const val COLOR_CURSOR = 258
    const val PALETTE_SIZE = 259

    const val TRUECOLOR = 0x1000000

    private const val COLOR_MASK = 0x1FFFFFFL

    fun encode(fg: Int, bg: Int, effects: Int): Long =
        (effects.toLong() and 0xFF) or
            ((fg.toLong() and COLOR_MASK) shl 8) or
            ((bg.toLong() and COLOR_MASK) shl 33)

    fun fg(style: Long): Int = ((style ushr 8) and COLOR_MASK).toInt()
    fun bg(style: Long): Int = ((style ushr 33) and COLOR_MASK).toInt()
    fun effects(style: Long): Int = (style and 0xFF).toInt()

    fun rgb(r: Int, g: Int, b: Int): Int =
        TRUECOLOR or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    val NORMAL: Long = encode(COLOR_FG, COLOR_BG, 0)
}
