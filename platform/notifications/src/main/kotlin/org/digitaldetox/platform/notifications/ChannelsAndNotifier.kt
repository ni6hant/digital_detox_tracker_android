package org.digitaldetox.platform.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.digitaldetox.domain.model.NotificationKind
import org.digitaldetox.domain.reminder.ReminderMessages
import org.digitaldetox.domain.repository.Notifier

/** FR-034: one Android notification channel per kind of reminder. */
object NotificationChannels {
    const val RECURRING = "recurring"
    const val MILESTONE = "milestone"
    const val ACHIEVEMENT = "achievement"
    const val SUMMARY = "summary"
    const val TEST = "test"

    fun channelId(kind: NotificationKind): String = when (kind) {
        NotificationKind.RECURRING -> RECURRING
        NotificationKind.MILESTONE -> MILESTONE
        NotificationKind.ACHIEVEMENT, NotificationKind.OVERFLOW -> ACHIEVEMENT
        NotificationKind.SUMMARY -> SUMMARY
        NotificationKind.TEST -> TEST
    }

    val allChannels: List<Pair<String, String>> = listOf(
        RECURRING to "Recurring encouragement",
        MILESTONE to "Milestones",
        ACHIEVEMENT to "Achievements",
        SUMMARY to "Daily summary",
        TEST to "Test notifications",
    )

    fun createAll(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        for ((id, name) in allChannels) {
            val channel = NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Positive reminders from Digital Detox Tracker"
            }
            manager.createNotificationChannel(channel)
        }
    }

    /** True when the user blocked this kind's channel in system settings. */
    fun isBlocked(context: Context, kind: NotificationKind): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(channelId(kind)) ?: return true
        return channel.importance == NotificationManager.IMPORTANCE_NONE
    }
}

class AndroidNotifier(private val context: Context) : Notifier {

    override fun post(notificationId: Int, kind: NotificationKind, title: String, body: String, showNamesOnLockScreen: Boolean) {
        NotificationChannels.createAll(context)
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent().setPackage(context.packageName)
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, NotificationChannels.channelId(kind))
            .setSmallIcon(R.drawable.ic_stat_detox)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (!showNamesOnLockScreen && kind != NotificationKind.TEST) {
            // SRS §5.3: generic public version on the lock screen unless the user enables tracker names.
            val publicBuilder = NotificationCompat.Builder(context, NotificationChannels.channelId(kind))
                .setSmallIcon(R.drawable.ic_stat_detox)
                .setContentTitle("Digital Detox")
                .setContentText("You have a new encouraging update.")
            builder.setPublicVersion(publicBuilder.build())
        }
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post; the coordinator records nothing sensitive.
        }
    }

    companion object {
        fun idFor(key: String): Int = key.hashCode()
        fun testTitle(): String = ReminderMessages.TITLE_TEST
    }
}
