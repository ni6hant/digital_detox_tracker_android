package org.digitaldetox.platform.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.runBlocking
import org.digitaldetox.domain.repository.ReminderScheduler
import java.time.Instant
import java.util.concurrent.TimeUnit

/** One pending inexact alarm for the whole app (ARCHITECTURE §6). */
class AndroidReminderScheduler(private val context: Context) : ReminderScheduler {

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMINDER),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    override fun schedule(wakeAt: Instant?) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (wakeAt == null) {
            manager.cancel(pendingIntent())
            return
        }
        // Inexact, no exact-alarm permission. Delivery within minutes is good enough for encouragement.
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wakeAt.toEpochMilli(), pendingIntent())
    }

    override fun cancel() {
        schedule(null)
    }

    companion object {
        const val REQUEST_CODE = 4201
        const val ACTION_REMINDER = "org.digitaldetox.action.REMINDER"
    }
}

/** Resolves the coordinator without a DI framework in this module. */
object CoordinatorLocator {
    @Volatile
    var coordinator: ReminderCoordinator? = null

    fun reconcileBlocking(context: Context) {
        val coordinator = coordinator ?: return
        runBlocking { coordinator.reconcile() }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != AndroidReminderScheduler.ACTION_REMINDER) return
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                CoordinatorLocator.reconcileBlocking(appContext)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Reschedules after reboot, time/time-zone change and app update (FR-033). */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                val pending = goAsync()
                val appContext = context.applicationContext
                Thread {
                    try {
                        CoordinatorLocator.reconcileBlocking(appContext)
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
        }
    }
}

/** Daily WorkManager safety net (ARCHITECTURE §1, §6). */
class ReminderWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        CoordinatorLocator.reconcileBlocking(applicationContext)
        return Result.success()
    }
}

object ReminderWork {
    private const val UNIQUE_NAME = "daily-reminder-reconcile"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS, 1, TimeUnit.HOURS).build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
