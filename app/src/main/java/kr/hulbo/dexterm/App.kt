package kr.hulbo.dexterm

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import kr.hulbo.dexterm.data.HostRepository
import kr.hulbo.dexterm.data.KeyRepository
import kr.hulbo.dexterm.data.KnownHostsStore
import kr.hulbo.dexterm.data.Settings
import java.io.File

/** 앱 전역 저장소. 프로세스가 살아 있는 동안 하나씩만 있다. */
object App {
    lateinit var context: Context
        private set
    lateinit var hosts: HostRepository
        private set
    lateinit var keys: KeyRepository
        private set
    lateinit var knownHosts: KnownHostsStore
        private set
    lateinit var settings: Settings
        private set

    const val CHANNEL_SESSIONS = "sessions"

    fun init(ctx: Context) {
        context = ctx.applicationContext
        val dir = ctx.filesDir
        hosts = HostRepository(File(dir, "hosts.json"))
        keys = KeyRepository(File(dir, "keys"))
        knownHosts = KnownHostsStore(File(dir, "known_hosts"))
        settings = Settings(ctx)
    }
}

class DeskTermApp : Application() {
    override fun onCreate() {
        super.onCreate()
        App.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(App.CHANNEL_SESSIONS, getString(R.string.channel_sessions), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
    }
}
