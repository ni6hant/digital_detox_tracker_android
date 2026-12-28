package org.digitaldetox.app

import android.content.Context
import org.digitaldetox.domain.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Debug-only clock wrapper. A persisted offset lets the developer test reminders at future times
 * without changing the phone's clock or time zone (phone safety rules). Never used in release builds.
 */
class DebugClock(private val context: Context, private val base: Clock) : Clock {
    private val prefs = context.getSharedPreferences("debug_clock", Context.MODE_PRIVATE)

    override fun now(): Instant {
        val offsetSeconds = prefs.getLong(KEY_OFFSET_SECONDS, 0L)
        return if (offsetSeconds == 0L) base.now() else base.now().plus(Duration.ofSeconds(offsetSeconds))
    }

    fun setOffsetSeconds(seconds: Long) {
        prefs.edit().putLong(KEY_OFFSET_SECONDS, seconds).apply()
    }

    fun clearOffset() {
        prefs.edit().remove(KEY_OFFSET_SECONDS).apply()
    }

    companion object {
        const val KEY_OFFSET_SECONDS = "offset_seconds"
    }
}
