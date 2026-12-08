package kr.hulbo.deskterm.terminal

/** 터미널 색 구성. [palette] 는 256색 + 기본 전경/배경/커서(ARGB). */
class ColorScheme(val id: String, val label: String, val palette: IntArray) {
    val background: Int get() = palette[TextStyle.COLOR_BG]
    val foreground: Int get() = palette[TextStyle.COLOR_FG]
}

object ColorSchemes {

    private fun build(ansi16: IntArray, fg: Int, bg: Int, cursor: Int): IntArray {
        val p = IntArray(TextStyle.PALETTE_SIZE)
        for (i in 0 until 16) p[i] = 0xFF000000.toInt() or ansi16[i]
        // 16..231: 6x6x6 색 큐브
        val levels = intArrayOf(0, 95, 135, 175, 215, 255)
        var i = 16
        for (r in 0 until 6) for (g in 0 until 6) for (b in 0 until 6) {
            p[i++] = (0xFF shl 24) or (levels[r] shl 16) or (levels[g] shl 8) or levels[b]
        }
        // 232..255: 회색조
        for (k in 0 until 24) {
            val v = 8 + k * 10
            p[232 + k] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        p[TextStyle.COLOR_FG] = 0xFF000000.toInt() or fg
        p[TextStyle.COLOR_BG] = 0xFF000000.toInt() or bg
        p[TextStyle.COLOR_CURSOR] = 0xFF000000.toInt() or cursor
        return p
    }

    val DEFAULT = ColorScheme(
        "deskterm", "DeskTerm 다크",
        build(
            intArrayOf(
                0x2E3436, 0xCC0000, 0x4E9A06, 0xC4A000, 0x3465A4, 0x75507B, 0x06989A, 0xD3D7CF,
                0x555753, 0xEF2929, 0x8AE234, 0xFCE94F, 0x729FCF, 0xAD7FA8, 0x34E2E2, 0xEEEEEC,
            ),
            fg = 0xE0E0E0, bg = 0x141414, cursor = 0x8AE234,
        ),
    )

    val PUTTY = ColorScheme(
        "putty", "PuTTY 클래식",
        build(
            intArrayOf(
                0x000000, 0xBB0000, 0x00BB00, 0xBBBB00, 0x0000BB, 0xBB00BB, 0x00BBBB, 0xBBBBBB,
                0x555555, 0xFF5555, 0x55FF55, 0xFFFF55, 0x5555FF, 0xFF55FF, 0x55FFFF, 0xFFFFFF,
            ),
            fg = 0xBBBBBB, bg = 0x000000, cursor = 0x00FF00,
        ),
    )

    val SOLARIZED_DARK = ColorScheme(
        "solarized_dark", "Solarized 다크",
        build(
            intArrayOf(
                0x073642, 0xDC322F, 0x859900, 0xB58900, 0x268BD2, 0xD33682, 0x2AA198, 0xEEE8D5,
                0x002B36, 0xCB4B16, 0x586E75, 0x657B83, 0x839496, 0x6C71C4, 0x93A1A1, 0xFDF6E3,
            ),
            fg = 0x93A1A1, bg = 0x002B36, cursor = 0x93A1A1,
        ),
    )

    val ONE_DARK = ColorScheme(
        "one_dark", "One 다크",
        build(
            intArrayOf(
                0x3F4451, 0xE06C75, 0x98C379, 0xE5C07B, 0x61AFEF, 0xC678DD, 0x56B6C2, 0xABB2BF,
                0x5C6370, 0xFF7A85, 0xB5E890, 0xFFD68A, 0x8CC8FF, 0xDE9BF0, 0x7FD4DE, 0xFFFFFF,
            ),
            fg = 0xC8CCD4, bg = 0x21252B, cursor = 0x61AFEF,
        ),
    )

    val SOLARIZED_LIGHT = ColorScheme(
        "solarized_light", "Solarized 라이트",
        build(
            intArrayOf(
                0x073642, 0xDC322F, 0x859900, 0xB58900, 0x268BD2, 0xD33682, 0x2AA198, 0xEEE8D5,
                0x002B36, 0xCB4B16, 0x586E75, 0x657B83, 0x839496, 0x6C71C4, 0x93A1A1, 0xFDF6E3,
            ),
            fg = 0x586E75, bg = 0xFDF6E3, cursor = 0x586E75,
        ),
    )

    val ALL = listOf(DEFAULT, PUTTY, SOLARIZED_DARK, ONE_DARK, SOLARIZED_LIGHT)

    fun byId(id: String?): ColorScheme = ALL.firstOrNull { it.id == id } ?: DEFAULT
}
