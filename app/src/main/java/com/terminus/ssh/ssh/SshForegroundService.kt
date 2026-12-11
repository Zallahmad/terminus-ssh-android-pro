package com.terminus.ssh.ssh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.terminus.ssh.MainActivity

class SshForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val sessions = intent?.getIntExtra(EXTRA_SESSION_COUNT, 1) ?: 1
        val tunnels = intent?.getIntExtra(EXTRA_TUNNEL_COUNT, 0) ?: 0
        createChannelIfNeeded()
        startForeground(NOTIFICATION_ID, buildNotification(sessions, tunnels))
        return START_STICKY
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Terminus SSH Active Sessions",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(sessions: Int, tunnels: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val subtitle = buildString {
            append("$sessions sesi SSH aktif")
            if (tunnels > 0) append(" • $tunnels tunnel aktif")
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Terminus SSH berjalan di latar belakang")
            .setContentText(subtitle)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .setContentIntent(openPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "terminus_ssh_keepalive"
        private const val NOTIFICATION_ID = 7022
        const val ACTION_STOP = "com.terminus.ssh.STOP_KEEPALIVE"
        const val EXTRA_SESSION_COUNT = "session_count"
        const val EXTRA_TUNNEL_COUNT = "tunnel_count"

        fun updateStatus(context: Context, sessions: Int, tunnels: Int) {
            if (sessions <= 0 && tunnels <= 0) {
                val stopIntent = Intent(context, SshForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                runCatching { context.startService(stopIntent) }
                return
            }
            val intent = Intent(context, SshForegroundService::class.java).apply {
                putExtra(EXTRA_SESSION_COUNT, sessions)
                putExtra(EXTRA_TUNNEL_COUNT, tunnels)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
