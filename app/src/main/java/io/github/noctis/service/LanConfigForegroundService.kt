package io.github.noctis.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import io.github.noctis.R
import io.github.noctis.ui.MainActivity

/**
 * Keeps Noctis's LAN Config HTTP Server alive while the user switches to a laptop/AI client
 * on the same Wi-Fi network, and provides a one-tap Stop action directly in the notification.
 */
class LanConfigForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            LanConfigServer.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val res = LanConfigServer.start(applicationContext)
        if (res.isFailure) {
            stopSelf()
            return START_NOT_STICKY
        }

        val urls = res.getOrDefault(emptyList())
        val notif = buildNotification(urls.firstOrNull() ?: "端口 ${LanConfigServer.state.value.port}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        LanConfigServer.stop()
        super.onDestroy()
    }

    private fun buildNotification(urlText: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(
            CHANNEL_ID,
            "局域网配置服务",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "开启局域网 AI 配置读写服务时保持连接"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LanConfigForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val modeHint = if (LanConfigServer.state.value.readOnly) "只读" else "可读写"
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_freeze)
            .setContentTitle("Noctis 局域网配置服务运行中（$modeHint）")
            .setContentText(urlText)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(
                Notification.Action.Builder(null, "停止服务", stopPi).build()
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "noctis_lan_sync"
        private const val NOTIF_ID = 42071
        const val ACTION_START = "io.github.noctis.ACTION_START_LAN_SERVER"
        const val ACTION_STOP = "io.github.noctis.ACTION_STOP_LAN_SERVER"

        fun startService(context: Context) {
            val intent = Intent(context, LanConfigForegroundService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stopService(context: Context) {
            LanConfigServer.stop()
            val intent = Intent(context, LanConfigForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }
    }
}
