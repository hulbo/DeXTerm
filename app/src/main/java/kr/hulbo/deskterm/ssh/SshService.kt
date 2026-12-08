package kr.hulbo.deskterm.ssh

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kr.hulbo.deskterm.App
import kr.hulbo.deskterm.R
import kr.hulbo.deskterm.TerminalActivity

/**
 * 세션이 하나라도 열려 있는 동안 떠 있는 포그라운드 서비스.
 * 앱 화면을 닫거나 다른 앱으로 가도 안드로이드가 프로세스(=SSH 연결)를 죽이지 않게 한다.
 */
class SshService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = build(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
        if (intent?.action == ACTION_DISCONNECT_ALL) {
            SessionManager.closeAll()
            stopSelf()
        } else if (SessionManager.all().isEmpty()) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_DISCONNECT_ALL = "kr.hulbo.deskterm.DISCONNECT_ALL"

        @Volatile
        private var running = false

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, SshService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SshService::class.java))
        }

        fun refresh(context: Context) {
            if (!running) return
            runCatching {
                context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(context))
            }
        }

        private fun build(context: Context): Notification {
            val all = SessionManager.all()
            val connected = all.count { it.state == SshSession.State.CONNECTED }
            val text = when {
                all.isEmpty() -> context.getString(R.string.notif_no_sessions)
                all.size == 1 -> "${all[0].profile.displayName} — " +
                    if (connected == 1) context.getString(R.string.state_connected) else context.getString(R.string.state_not_connected)
                else -> context.getString(R.string.notif_sessions, all.size, connected)
            }
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, TerminalActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val stop = PendingIntent.getService(
                context, 1,
                Intent(context, SshService::class.java).setAction(ACTION_DISCONNECT_ALL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(context, App.CHANNEL_SESSIONS)
                .setSmallIcon(R.drawable.ic_stat_terminal)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setShowWhen(false)
                .addAction(Notification.Action.Builder(null, context.getString(R.string.disconnect_all), stop).build())
                .build()
        }
    }
}
