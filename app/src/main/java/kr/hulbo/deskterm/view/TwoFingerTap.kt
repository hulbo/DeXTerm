package kr.hulbo.deskterm.view

import kotlin.math.hypot

/**
 * 두 손가락으로 톡 치는 동작을 알아챈다. 노트북 트랙패드와 덱스 터치패드에서 오른쪽 클릭에 해당하는 제스처라서
 * 터치 화면에서도 PuTTY 의 "오른쪽 클릭 = 바로 붙여넣기" 를 똑같이 쓸 수 있게 한다.
 *
 * 안드로이드 MotionEvent 에 묶이지 않도록 포인터 번호·좌표·시간만 받는다(단위 테스트용).
 *
 * 탭으로 인정하는 조건:
 * - 두 번째 손가락이 첫 손가락이 닿은 뒤 [maxDownGapMs] 안에 닿는다.
 * - 세 번째 손가락은 닿지 않는다.
 * - 어느 손가락도 처음 닿은 곳에서 [slop] 이상 움직이지 않는다(핀치 확대·스크롤과 구별).
 * - 첫 손가락이 닿은 뒤 [maxDurationMs] 안에 모든 손가락이 떨어진다(길게 누르기와 구별).
 */
class TwoFingerTap(
    private val slop: Float,
    private val maxDownGapMs: Long = 250,
    private val maxDurationMs: Long = 450,
) {
    private val startX = HashMap<Int, Float>()
    private val startY = HashMap<Int, Float>()
    private var firstDownAt = 0L
    private var pointers = 0
    private var sawSecond = false
    private var valid = false

    /** 첫 손가락이 닿음(ACTION_DOWN). 이전 상태는 버린다. */
    fun onDown(id: Int, x: Float, y: Float, time: Long) {
        startX.clear(); startY.clear()
        startX[id] = x; startY[id] = y
        firstDownAt = time
        pointers = 1
        sawSecond = false
        valid = true
    }

    /** 손가락이 더 닿음(ACTION_POINTER_DOWN). */
    fun onPointerDown(id: Int, x: Float, y: Float, time: Long) {
        startX[id] = x; startY[id] = y
        pointers++
        if (pointers == 2 && !sawSecond) {
            sawSecond = true
            if (time - firstDownAt > maxDownGapMs) valid = false
        } else {
            // 세 손가락이거나, 한 손가락을 뗐다가 다시 댄 경우
            valid = false
        }
    }

    /** 손가락이 움직임(ACTION_MOVE 의 각 포인터). */
    fun onMove(id: Int, x: Float, y: Float) {
        if (!valid) return
        val sx = startX[id] ?: return
        val sy = startY[id] ?: return
        if (hypot(x - sx, y - sy) > slop) valid = false
    }

    /** 손가락 하나가 떨어짐(ACTION_POINTER_UP). */
    fun onPointerUp(time: Long) {
        pointers--
        if (time - firstDownAt > maxDurationMs) valid = false
    }

    /** 마지막 손가락이 떨어짐(ACTION_UP). 두 손가락 탭이었으면 true. */
    fun onUp(time: Long): Boolean {
        val tap = valid && sawSecond && time - firstDownAt <= maxDurationMs
        cancel()
        return tap
    }

    /** 핀치 확대가 시작되었거나 이벤트가 취소됨. */
    fun cancel() {
        valid = false
        sawSecond = false
        pointers = 0
    }

    /** 지금 두 손가락 탭이 될 수도 있는 상태인가(두 번째 손가락이 닿아 있고 아직 조건을 어기지 않음). */
    val pending: Boolean get() = valid && sawSecond
}
