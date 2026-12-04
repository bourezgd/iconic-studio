package com.iconic.studio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service that keeps the app process alive while the video export and the
 * Gemini analysis run, so the editor can leave the app. Shows progress in the status bar
 * and a "done" notification at the end.
 */
class WorkService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildProgress(this, intent?.getStringExtra(EXTRA_TEXT) ?: "جارٍ العمل…", -1)
        ServiceCompat.startForeground(
            this, ID_PROGRESS, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
        return START_NOT_STICKY
    }

    companion object {
        private const val CH_PROGRESS = "progress"
        private const val CH_DONE = "done"
        private const val ID_PROGRESS = 1
        private const val ID_DONE = 2
        private const val EXTRA_TEXT = "text"

        private fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "تقدم المعالجة", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_DONE, "انتهاء العمل", NotificationManager.IMPORTANCE_HIGH))
        }

        private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        private fun buildProgress(ctx: Context, text: String, percent: Int): Notification {
            channels(ctx)
            return NotificationCompat.Builder(ctx, CH_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle("iconic Studio")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp(ctx))
                .setProgress(100, percent.coerceAtLeast(0), percent < 0)
                .build()
        }

        private fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun start(ctx: Context, text: String) {
            channels(ctx)
            NotificationManagerCompat.from(ctx).cancel(ID_DONE)
            runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, WorkService::class.java).putExtra(EXTRA_TEXT, text))
            }
        }

        @android.annotation.SuppressLint("MissingPermission")
        fun update(ctx: Context, text: String, percent: Int) {
            if (canNotify(ctx)) NotificationManagerCompat.from(ctx).notify(ID_PROGRESS, buildProgress(ctx, text, percent))
        }

        @android.annotation.SuppressLint("MissingPermission")
        fun finish(ctx: Context, title: String, text: String) {
            ctx.stopService(Intent(ctx, WorkService::class.java))
            NotificationManagerCompat.from(ctx).cancel(ID_PROGRESS)
            if (!canNotify(ctx)) return
            channels(ctx)
            val n = NotificationCompat.Builder(ctx, CH_DONE)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openApp(ctx))
                .build()
            NotificationManagerCompat.from(ctx).notify(ID_DONE, n)
        }
    }
}
