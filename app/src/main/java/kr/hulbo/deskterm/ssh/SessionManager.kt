package kr.hulbo.deskterm.ssh

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kr.hulbo.deskterm.App
import kr.hulbo.deskterm.data.HostProfile

/**
 * 열려 있는 모든 SSH 세션. 화면(액티비티)과 수명이 분리되어 있어서
 * 창을 닫거나 덱스↔휴대폰 화면을 오가도 연결이 끊기지 않는다(포그라운드 서비스가 프로세스를 지킨다).
 *
 * 메인 스레드에서만 다룬다.
 */
object SessionManager {
    private val list = ArrayList<SshSession>()
    private var nextId = 1

    private val _sessions = MutableStateFlow<List<SshSession>>(emptyList())
    val sessions: StateFlow<List<SshSession>> = _sessions

    /** 세션의 상태·제목이 바뀔 때마다 오른다(목록 화면 갱신용). */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    fun all(): List<SshSession> = list.toList()

    fun get(id: Int): SshSession? = list.firstOrNull { it.id == id }

    fun open(context: Context, profile: HostProfile): SshSession {
        val s = SshSession(nextId++, profile)
        list.add(s)
        SshService.start(context)
        s.connect()
        changed()
        return s
    }

    fun close(session: SshSession) {
        session.close()
        list.remove(session)
        changed()
        if (list.isEmpty()) SshService.stop(App.context)
    }

    fun closeAll() {
        list.toList().forEach { it.close() }
        list.clear()
        changed()
        SshService.stop(App.context)
    }

    internal fun changed() {
        _sessions.value = list.toList()
        _revision.value = _revision.value + 1
        SshService.refresh(App.context)
    }
}
