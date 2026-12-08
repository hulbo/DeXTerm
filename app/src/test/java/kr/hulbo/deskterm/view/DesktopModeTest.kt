package kr.hulbo.deskterm.view

import android.content.res.Configuration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopModeTest {

    /** 덱스·PC 화면에서는 키보드 상태와 상관없이 특수키 줄을 숨긴다. */
    @Test
    fun desktopAlwaysHidesExtraKeys() {
        assertFalse(DesktopMode.autoShowExtraKeys(desktop = true, hardwareKeyboard = true, softKeyboardDocked = false))
        assertFalse(DesktopMode.autoShowExtraKeys(desktop = true, hardwareKeyboard = true, softKeyboardDocked = true))
        assertFalse(DesktopMode.autoShowExtraKeys(desktop = true, hardwareKeyboard = false, softKeyboardDocked = true))
    }

    /** 물리 키보드가 없는 휴대폰은 항상 보인다. */
    @Test
    fun phoneWithoutKeyboardShowsExtraKeys() {
        assertTrue(DesktopMode.autoShowExtraKeys(desktop = false, hardwareKeyboard = false, softKeyboardDocked = false))
        assertTrue(DesktopMode.autoShowExtraKeys(desktop = false, hardwareKeyboard = false, softKeyboardDocked = true))
    }

    /** 물리 키보드가 있으면 숨기되, 자판 크기의 화면 키보드로 치는 중이면 보인다. */
    @Test
    fun hardwareKeyboardHidesUnlessSoftKeyboardDocked() {
        assertFalse(DesktopMode.autoShowExtraKeys(desktop = false, hardwareKeyboard = true, softKeyboardDocked = false))
        assertTrue(DesktopMode.autoShowExtraKeys(desktop = false, hardwareKeyboard = true, softKeyboardDocked = true))
    }

    /** 삼성 전용 필드가 없는(일반 안드로이드) Configuration 은 덱스가 아니다. */
    @Test
    fun plainConfigurationIsNotDex() {
        assertFalse(DesktopMode.isSamsungDex(Configuration()))
    }
}
