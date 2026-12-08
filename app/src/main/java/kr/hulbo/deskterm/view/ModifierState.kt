package kr.hulbo.deskterm.view

import kr.hulbo.deskterm.terminal.KeyEncoder

/**
 * 화면 특수키 줄의 Ctrl/Alt 상태.
 * 한 번 누르면 다음 키 한 번에만 적용(1), 한 번 더 누르면 고정(2), 또 누르면 해제(0).
 */
class ModifierState {
    var ctrl = 0
        private set
    var alt = 0
        private set
    var onChange: (() -> Unit)? = null

    fun mods(): Int =
        (if (ctrl > 0) KeyEncoder.MOD_CTRL else 0) or (if (alt > 0) KeyEncoder.MOD_ALT else 0)

    /** 현재 수정자를 돌려주고 한 번용은 해제한다. */
    fun consume(): Int {
        val m = mods()
        var changed = false
        if (ctrl == 1) { ctrl = 0; changed = true }
        if (alt == 1) { alt = 0; changed = true }
        if (changed) onChange?.invoke()
        return m
    }

    fun cycleCtrl() { ctrl = (ctrl + 1) % 3; onChange?.invoke() }
    fun cycleAlt() { alt = (alt + 1) % 3; onChange?.invoke() }
}
