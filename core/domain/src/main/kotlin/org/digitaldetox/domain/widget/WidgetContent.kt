package org.digitaldetox.domain.widget

import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.repository.TrackerRepository
import java.time.Instant

/** One eligible active streak shown by a widget. */
data class WidgetStreak(
    val trackerId: String,
    val trackerName: String,
    val startUtc: Instant,
)

/** Widget content provider port (ARCHITECTURE §3, §7). Future widget content adds a provider, not a new widget type. */
interface WidgetContentProvider {
    /** Eligible streaks, latest start first. Hidden trackers and hidden categories are excluded. */
    suspend fun content(): List<WidgetStreak>
}

/** FR-050/FR-051: active streaks of visible trackers with "Counts as video" enabled, most recent start first. */
class LatestVideoStreakProvider(private val repository: TrackerRepository) : WidgetContentProvider {
    override suspend fun content(): List<WidgetStreak> {
        val categories = repository.categories().associateBy { it.id }
        val trackers = repository.trackers().associateBy { it.id }
        val active = repository.streaks().filter { it.isActive }
        return active.mapNotNull { streak: Streak ->
            val tracker = trackers[streak.trackerId] ?: return@mapNotNull null
            val category = categories[tracker.categoryId] ?: return@mapNotNull null
            if (tracker.hidden || category.hidden || !tracker.countsAsVideo) return@mapNotNull null
            WidgetStreak(tracker.id, tracker.name, streak.startUtc)
        }.sortedByDescending { it.startUtc }
    }
}
