package org.digitaldetox.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.runBlocking

/**
 * Debug-only test hooks (debug variant only, never in release).
 * Lets the developer advance the injected clock, reconcile reminders and post a test notification
 * without changing the phone's clock, time zone or system settings.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val graph = (context.applicationContext as DetoxApp).graph
        val pending = goAsync()
        Thread {
            try {
                when (intent?.action) {
                    ACTION_SET_OFFSET -> (graph.clock as? DebugClock)?.setOffsetSeconds(intent.getLongExtra("seconds", 0L))
                    ACTION_CLEAR_OFFSET -> (graph.clock as? DebugClock)?.clearOffset()
                    ACTION_TEST_NOTIFICATION -> runBlocking { graph.coordinator.sendTestNotification() }
                    ACTION_RECONCILE -> runBlocking { graph.coordinator.reconcile() }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_SET_OFFSET = "org.digitaldetox.debug.SET_CLOCK_OFFSET"
        const val ACTION_CLEAR_OFFSET = "org.digitaldetox.debug.CLEAR_CLOCK_OFFSET"
        const val ACTION_TEST_NOTIFICATION = "org.digitaldetox.debug.TEST_NOTIFICATION"
        const val ACTION_RECONCILE = "org.digitaldetox.debug.RECONCILE"
    }
}
