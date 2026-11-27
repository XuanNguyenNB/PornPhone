package com.xuannguyen.phonewarranty.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xuannguyen.phonewarranty.R
import com.xuannguyen.phonewarranty.ui.MainActivity
import java.util.concurrent.TimeUnit

/** Once a day, online: is there a newer release? On Wi-Fi it also downloads it, so "Cài" is instant. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!Updater.enabled(context)) return Result.success()
        // Offline or a bad latest.json: try again tomorrow rather than retrying through the day.
        val info = runCatching { Updater.check(context) }.getOrNull() ?: return Result.success()
        if (Updater.onUnmeteredNetwork(context)) runCatching { Updater.download(context, info) }
        val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
        if (prefs.getLong("notified", 0) != info.versionCode) {
            notify(context, info)
            prefs.edit { putLong("notified", info.versionCode) }
        }
        return Result.success()
    }

    private fun notify(context: Context, info: UpdateInfo) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Cập nhật ứng dụng", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Có bản PornPhone mới ${info.versionName}")
            .setContentText("Mở app, chạm Cài để cập nhật.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(2, n)
    }

    companion object {
        private const val CHANNEL = "update"
        private const val WORK = "update-check"

        fun schedule(context: Context) = runCatching { // WorkManager isn't initialized in JVM tests.
            if (!Updater.enabled(context)) return@runCatching
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) = runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
    }
}
