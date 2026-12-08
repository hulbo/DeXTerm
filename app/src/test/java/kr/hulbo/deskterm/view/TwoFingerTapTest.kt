package kr.hulbo.deskterm.view

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoFingerTapTest {

    private val tap = TwoFingerTap(slop = 20f, maxDownGapMs = 250, maxDurationMs = 450)

    /** 보통의 두 손가락 탭: 두 번째 손가락이 조금 늦게 닿고 거의 같이 뗀다. */
    @Test
    fun quickTwoFingerTapIsDetected() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 120f, 40)
        tap.onMove(0, 104f, 102f)       // 손가락 떨림 정도는 괜찮다
        tap.onMove(1, 297f, 121f)
        tap.onPointerUp(130)
        assertTrue(tap.onUp(150))
    }

    /** 에뮬레이터의 Ctrl+클릭처럼 두 점이 같은 순간에 닿고 떨어져도 탭이다. */
    @Test
    fun simultaneousFingersAreDetected() {
        tap.onDown(0, 500f, 500f, 1000)
        tap.onPointerDown(1, 1500f, 1500f, 1000)
        tap.onPointerUp(1080)
        assertTrue(tap.onUp(1080))
    }

    @Test
    fun singleFingerTapIsNotTwoFingerTap() {
        tap.onDown(0, 100f, 100f, 0)
        assertFalse(tap.onUp(80))
    }

    /** 핀치(벌리기/오므리기)는 손가락이 움직이므로 탭이 아니다. */
    @Test
    fun pinchIsIgnored() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 30)
        tap.onMove(1, 340f, 100f)
        tap.onPointerUp(200)
        assertFalse(tap.onUp(220))
    }

    /** 두 손가락으로 끌어 스크롤하는 것도 탭이 아니다. */
    @Test
    fun twoFingerDragIsIgnored() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 30)
        tap.onMove(0, 100f, 160f)
        tap.onMove(1, 300f, 160f)
        tap.onPointerUp(150)
        assertFalse(tap.onUp(160))
    }

    @Test
    fun longHoldIsIgnored() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 30)
        tap.onPointerUp(800)
        assertFalse(tap.onUp(820))
    }

    /** 한 손가락으로 누르고 한참 뒤 다른 손가락을 대면(길게 누르기 선택 중 등) 탭이 아니다. */
    @Test
    fun lateSecondFingerIsIgnored() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 400)
        tap.onPointerUp(430)
        assertFalse(tap.onUp(440))
    }

    @Test
    fun threeFingersAreIgnored() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 20)
        tap.onPointerDown(2, 500f, 100f, 40)
        tap.onPointerUp(100)
        tap.onPointerUp(110)
        assertFalse(tap.onUp(120))
    }

    /** 한 손가락을 뗐다가 다시 대는 것은 두 손가락 탭이 아니다. */
    @Test
    fun liftAndRetouchIsIgnored() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 20)
        tap.onPointerUp(60)
        tap.onPointerDown(2, 310f, 100f, 90)
        tap.onPointerUp(120)
        assertFalse(tap.onUp(130))
    }

    @Test
    fun cancelStopsDetection() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 30)
        assertTrue(tap.pending)
        tap.cancel() // 핀치 확대가 시작됨
        assertFalse(tap.onUp(100))
    }

    /** 실패한 동작의 상태가 다음 동작에 남지 않는다. */
    @Test
    fun stateResetsBetweenGestures() {
        tap.onDown(0, 100f, 100f, 0)
        tap.onPointerDown(1, 300f, 100f, 30)
        tap.onMove(1, 400f, 100f)
        tap.onPointerUp(100)
        assertFalse(tap.onUp(110))

        tap.onDown(0, 100f, 100f, 2000)
        tap.onPointerDown(1, 300f, 100f, 2030)
        tap.onPointerUp(2100)
        assertTrue(tap.onUp(2110))
    }
}
