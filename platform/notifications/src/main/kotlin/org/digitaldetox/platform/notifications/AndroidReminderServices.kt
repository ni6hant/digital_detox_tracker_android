package org.digitaldetox.platform.notifications

import android.content.Context
import org.digitaldetox.domain.model.NotificationKind
import org.digitaldetox.domain.repository.ReminderDiagnostics
import org.digitaldetox.domain.repository.ReminderTester

class AndroidReminderServices(
    private val context: Context,
    private val coordinator: ReminderCoordinator,
) : ReminderTester, ReminderDiagnostics {
    override suspend fun sendTest() = coordinator.sendTestNotification()

    override suspend fun diagnostics(): List<String> = coordinator.diagnostics()

    override fun isChannelBlocked(kind: NotificationKind): Boolean = NotificationChannels.isBlocked(context, kind)
}
