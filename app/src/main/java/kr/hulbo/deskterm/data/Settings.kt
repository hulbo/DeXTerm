package kr.hulbo.deskterm.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 앱 전체 설정. 값이 바뀌면 [version] 이 올라가서 화면들이 다시 읽는다. */
class Settings(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun changed() { _version.value = _version.value + 1 }

    /** 글자 크기(sp). */
    var fontSize: Float
        get() = sp.getFloat("fontSize", 14f)
        set(v) { sp.edit().putFloat("fontSize", v.coerceIn(MIN_FONT, MAX_FONT)).apply(); changed() }

    var colorScheme: String
        get() = sp.getString("colorScheme", "deskterm")!!
        set(v) { sp.edit().putString("colorScheme", v).apply(); changed() }

    var scrollback: Int
        get() = sp.getInt("scrollback", 5000)
        set(v) { sp.edit().putInt("scrollback", v.coerceIn(100, 100_000)).apply(); changed() }

    /** PuTTY 처럼 마우스로 드래그해 선택하면 바로 클립보드에 복사. */
    var copyOnSelect: Boolean
        get() = sp.getBoolean("copyOnSelect", true)
        set(v) { sp.edit().putBoolean("copyOnSelect", v).apply(); changed() }

    /** 마우스 오른쪽 버튼: [RIGHT_PASTE](PuTTY 기본) 또는 [RIGHT_MENU]. */
    var rightClick: String
        get() = sp.getString("rightClick", RIGHT_PASTE)!!
        set(v) { sp.edit().putString("rightClick", v).apply(); changed() }

    /** 화면 아래 특수키 줄: [EXTRA_AUTO](휴대폰 터치에서만, 덱스·물리 키보드에서는 숨김) / [EXTRA_ALWAYS] / [EXTRA_NEVER]. */
    var extraKeys: String
        get() = sp.getString("extraKeys", EXTRA_AUTO)!!
        set(v) { sp.edit().putString("extraKeys", v).apply(); changed() }

    var keepScreenOn: Boolean
        get() = sp.getBoolean("keepScreenOn", false)
        set(v) { sp.edit().putBoolean("keepScreenOn", v).apply(); changed() }

    var vibrateOnBell: Boolean
        get() = sp.getBoolean("vibrateOnBell", true)
        set(v) { sp.edit().putBoolean("vibrateOnBell", v).apply(); changed() }

    /** 여러 줄을 붙여넣기 전에 확인. */
    var confirmMultilinePaste: Boolean
        get() = sp.getBoolean("confirmMultilinePaste", false)
        set(v) { sp.edit().putBoolean("confirmMultilinePaste", v).apply(); changed() }

    /** 원격 프로그램(OSC 52)이 클립보드에 쓰는 것을 허용. */
    var allowRemoteClipboard: Boolean
        get() = sp.getBoolean("allowRemoteClipboard", true)
        set(v) { sp.edit().putBoolean("allowRemoteClipboard", v).apply(); changed() }

    /** 소프트 키보드 입력 방식: [IME_NORMAL](한글 조합 가능) / [IME_ASCII](자동완성 없는 영문 전용). */
    var imeMode: String
        get() = sp.getString("imeMode", IME_NORMAL)!!
        set(v) { sp.edit().putString("imeMode", v).apply(); changed() }

    /** 사용자가 불러온 글꼴 파일 경로. null 이면 시스템 고정폭 글꼴. */
    var fontPath: String?
        get() = sp.getString("fontPath", null)
        set(v) { sp.edit().putString("fontPath", v).apply(); changed() }

    var fontName: String?
        get() = sp.getString("fontName", null)
        set(v) { sp.edit().putString("fontName", v).apply(); changed() }

    var boldIsBright: Boolean
        get() = sp.getBoolean("boldIsBright", true)
        set(v) { sp.edit().putBoolean("boldIsBright", v).apply(); changed() }

    companion object {
        const val MIN_FONT = 6f
        const val MAX_FONT = 40f
        const val RIGHT_PASTE = "paste"
        const val RIGHT_MENU = "menu"
        const val EXTRA_AUTO = "auto"
        const val EXTRA_ALWAYS = "always"
        const val EXTRA_NEVER = "never"
        const val IME_NORMAL = "normal"
        const val IME_ASCII = "ascii"
    }
}
