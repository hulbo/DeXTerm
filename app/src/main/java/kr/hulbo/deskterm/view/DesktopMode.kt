package kr.hulbo.deskterm.view

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/**
 * 삼성 덱스나 PC(크롬북 등)처럼 마우스·물리 키보드로 쓰는 "데스크톱" 화면인지 판별한다.
 * 윈도우 PC 와 비슷한 환경이므로 화면 특수키 줄을 숨기고, 접속할 때 화면 키보드를 자동으로 띄우지 않는다.
 */
object DesktopMode {

    fun isDesktop(context: Context): Boolean =
        isSamsungDex(context.resources.configuration) ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PC)

    /**
     * 삼성 개발자 문서의 덱스 판별법: 삼성 기기의 Configuration 에만 있는 `semDesktopModeEnabled` 값을 본다.
     * 삼성이 아닌 기기에는 필드가 없으므로 false.
     */
    fun isSamsungDex(config: Configuration): Boolean = try {
        val cls = config.javaClass
        val enabled = cls.getField("SEM_DESKTOP_MODE_ENABLED").getInt(null)
        cls.getField("semDesktopModeEnabled").getInt(config) == enabled
    } catch (_: ReflectiveOperationException) {
        false
    } catch (_: RuntimeException) {
        false
    }

    /**
     * 설정이 "자동" 일 때 특수키 줄을 보일지.
     * - 덱스·PC 화면: 숨김(물리 키보드로 쓰는 환경).
     * - 물리 키보드 없음: 보임(휴대폰 터치).
     * - 물리 키보드 있음: 숨김. 다만 화면 키보드를 실제 자판 크기로 띄워 손가락으로 치는 중이면 보인다
     *   (Gboard 가 물리 키보드용으로 띄우는 작은 도구 막대는 자판이 아니므로 제외).
     */
    fun autoShowExtraKeys(desktop: Boolean, hardwareKeyboard: Boolean, softKeyboardDocked: Boolean): Boolean = when {
        desktop -> false
        !hardwareKeyboard -> true
        else -> softKeyboardDocked
    }
}
