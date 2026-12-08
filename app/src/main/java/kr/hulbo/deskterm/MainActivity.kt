package kr.hulbo.deskterm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kr.hulbo.deskterm.data.HostProfile
import kr.hulbo.deskterm.data.QuickConnect
import kr.hulbo.deskterm.ssh.SessionManager
import kr.hulbo.deskterm.ui.DeskTermTheme
import kr.hulbo.deskterm.ui.HostEditScreen
import kr.hulbo.deskterm.ui.HostsScreen
import kr.hulbo.deskterm.ui.KeysScreen
import kr.hulbo.deskterm.ui.LicensesScreen
import kr.hulbo.deskterm.ui.SettingsScreen

/** 첫 화면: 빠른 접속 · 저장된 호스트 · 열린 세션. 키 관리와 설정도 여기서 연다. */
class MainActivity : ComponentActivity() {

    sealed interface Screen {
        data object Hosts : Screen
        data class Edit(val id: String?, val template: HostProfile? = null) : Screen
        data object Keys : Screen
        data object Settings : Screen
        data object Licenses : Screen
    }

    private var screen by mutableStateOf<Screen>(Screen.Hosts)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent { DeskTermTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        if (i.getStringExtra(EXTRA_SCREEN) == SCREEN_SETTINGS) screen = Screen.Settings
        // ssh://user@host:port 링크로 열린 경우 바로 접속한다.
        val uri = i.data
        if (i.action == Intent.ACTION_VIEW && uri?.scheme.equals("ssh", ignoreCase = true)) {
            i.data = null // 화면 회전 등으로 다시 처리하지 않도록
            QuickConnect.parse(uri.toString())?.let { t ->
                val saved = App.hosts.hosts.value.firstOrNull {
                    it.host.equals(t.host, ignoreCase = true) && it.port == t.port && (t.user.isBlank() || it.username == t.user)
                }
                connect(saved ?: HostProfile(host = t.host, port = t.port, username = t.user))
            }
        }
    }

    @Composable
    private fun Root() {
        val hosts by App.hosts.hosts.collectAsState()
        val keys by App.keys.keys.collectAsState()
        val sessions by SessionManager.sessions.collectAsState()
        val revision by SessionManager.revision.collectAsState()

        BackHandler(enabled = screen != Screen.Hosts) {
            screen = if (screen == Screen.Licenses) Screen.Settings else Screen.Hosts
        }

        when (val s = screen) {
            Screen.Hosts -> HostsScreen(
                hosts = hosts.sortedWith(compareByDescending<HostProfile> { it.lastUsed }.thenBy { it.displayName.lowercase() }),
                keys = keys,
                sessions = sessions,
                revision = revision,
                onQuickConnect = { text ->
                    val t = QuickConnect.parse(text)
                    if (t != null) connect(HostProfile(host = t.host, port = t.port, username = t.user))
                    t != null
                },
                onConnect = { p, newWindow -> connect(p, newWindow) },
                onEdit = { screen = Screen.Edit(it) },
                onDuplicate = { p -> screen = Screen.Edit(null, p.copy(id = java.util.UUID.randomUUID().toString(), name = p.displayName + " (복사본)", lastUsed = 0)) },
                onDelete = { App.hosts.delete(it.id) },
                onOpenSession = { TerminalActivity.open(this, it) },
                onCloseSession = { SessionManager.close(it) },
                onKeys = { screen = Screen.Keys },
                onSettings = { screen = Screen.Settings },
            )
            is Screen.Edit -> HostEditScreen(
                original = s.id?.let { App.hosts.get(it) } ?: s.template,
                isNew = s.id == null,
                keys = keys,
                onSave = { App.hosts.save(it); screen = Screen.Hosts },
                onSaveAndConnect = { App.hosts.save(it); screen = Screen.Hosts; connect(it) },
                onBack = { screen = Screen.Hosts },
            )
            Screen.Keys -> KeysScreen(keys = keys, onBack = { screen = Screen.Hosts })
            Screen.Settings -> SettingsScreen(
                onBack = { screen = Screen.Hosts },
                onOpenLicenses = { screen = Screen.Licenses },
            )
            Screen.Licenses -> LicensesScreen(onBack = { screen = Screen.Settings })
        }
    }

    private fun connect(p: HostProfile, newWindow: Boolean = false) {
        if (p.host.isBlank()) return
        askNotificationPermission()
        val s = SessionManager.open(this, p)
        TerminalActivity.open(this, s, newWindow)
    }

    /** 안드로이드 13+ 에서 "세션 연결 중" 알림을 보이려면 권한이 필요하다(거절해도 연결은 된다). */
    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val sp = getSharedPreferences("ui", MODE_PRIVATE)
        if (sp.getBoolean("askedNotif", false)) return
        sp.edit().putBoolean("askedNotif", true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val SCREEN_SETTINGS = "settings"
    }
}
