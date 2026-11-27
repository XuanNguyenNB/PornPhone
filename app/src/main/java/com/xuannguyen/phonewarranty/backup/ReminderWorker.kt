package com.xuannguyen.phonewarranty.backup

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
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.R
import com.xuannguyen.phonewarranty.logic.DepositStatus
import com.xuannguyen.phonewarranty.logic.InstallmentState
import com.xuannguyen.phonewarranty.logic.depositExpired
import com.xuannguyen.phonewarranty.logic.installmentState
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.ui.MainActivity
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** What needs doing today; also drives the Tổng quan banner so phone and notification agree. */
data class Todo(val dueSoon: Int, val overdue: Int, val expiredDeposits: Int) {
    val isEmpty get() = dueSoon == 0 && overdue == 0 && expiredDeposits == 0
    fun text() = listOfNotNull(
        dueSoon.takeIf { it > 0 }?.let { "$it kỳ trả góp sắp đến hạn" },
        overdue.takeIf { it > 0 }?.let { "$it kỳ quá hạn" },
        expiredDeposits.takeIf { it > 0 }?.let { "$it cọc hết hạn giữ máy" },
    ).joinToString(" · ")
}

/** Morning nudge (8:00) for installments and deposits. Silent in blank mode and when there's nothing to do. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        if (app.decoy) return Result.success()
        val db = app.realDb()
        val now = today()
        val states = db.installments().observeRows().first().map { installmentState(it.item.dueOn, it.item.amount, it.item.paid, now) }
        val todo = Todo(
            states.count { it == InstallmentState.DUE_SOON }, states.count { it == InstallmentState.OVERDUE },
            db.deposits().observeRows().first().count { depositExpired(DepositStatus.valueOf(it.deposit.status), it.deposit.holdUntil, now) },
        )
        if (!todo.isEmpty) notify(app, todo)
        return Result.success()
    }

    private fun notify(context: Context, todo: Todo) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Nhắc việc hằng ngày", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        // Generic title on purpose: the lock screen shouldn't show customers or amounts.
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Việc cần làm hôm nay")
            .setContentText(todo.text())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(1, n)
    }

    companion object {
        private const val CHANNEL = "todo"
        private const val WORK = "morning-reminder"

        fun schedule(context: Context) = runCatching { // WorkManager isn't initialized in JVM tests.
            val now = LocalDateTime.now()
            var next = now.withHour(8).withMinute(0).withSecond(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
