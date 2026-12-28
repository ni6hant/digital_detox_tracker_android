package org.digitaldetox.data

import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.Tracker

/** Built-in categories and the 21 trackers from README (FR-001). Stable IDs; FR-051 default video eligibility. */
object SeedData {
    val categories: List<Category> = listOf(
        Category("social", "Social Media", 0, builtin = true),
        Category("shortform", "Short Form Video", 1, builtin = true),
        Category("games", "Video Games", 2, builtin = true),
        Category("other", "Other Digital Entertainment", 3, builtin = true),
    )

    val trackers: List<Tracker> = listOf(
        // Social Media
        Tracker("social.youtube", "social", "YouTube (except Shorts)", 0, true, countsAsVideo = true),
        Tracker("social.twitter", "social", "Twitter", 1, true, countsAsVideo = false),
        Tracker("social.reddit", "social", "Reddit", 2, true, countsAsVideo = false),
        Tracker("social.twitch", "social", "Twitch", 3, true, countsAsVideo = true),
        Tracker("social.linkedin", "social", "LinkedIn", 4, true, countsAsVideo = false),
        // Short Form Video
        Tracker("shortform.youtube_shorts", "shortform", "YouTube Shorts", 0, true, countsAsVideo = true),
        Tracker("shortform.tiktok", "shortform", "TikTok", 1, true, countsAsVideo = true),
        Tracker("shortform.facebook", "shortform", "Facebook", 2, true, countsAsVideo = true),
        Tracker("shortform.instagram", "shortform", "Instagram", 3, true, countsAsVideo = true),
        // Video Games
        Tracker("games.no_pvp", "games", "No PvP", 0, true, countsAsVideo = false),
        Tracker("games.no_roguelikes", "games", "No Roguelikes", 1, true, countsAsVideo = false),
        Tracker("games.no_roguelites", "games", "No Roguelites", 2, true, countsAsVideo = false),
        Tracker("games.no_live_service", "games", "No Live Service", 3, true, countsAsVideo = false),
        Tracker("games.no_deck_builders", "games", "No Deck Builders", 4, true, countsAsVideo = false),
        Tracker("games.no_mmorpg", "games", "No MMORPG", 5, true, countsAsVideo = false),
        Tracker("games.no_management", "games", "No Management Games", 6, true, countsAsVideo = false),
        Tracker("games.no_video_games", "games", "No Video Games At All", 7, true, countsAsVideo = false),
        // Other Digital Entertainment
        Tracker("other.movies", "other", "Movies", 0, true, countsAsVideo = true),
        Tracker("other.tv_shows", "other", "TV Shows", 1, true, countsAsVideo = true),
        Tracker("other.live_tv", "other", "Live TV", 2, true, countsAsVideo = true),
        Tracker("other.all_other_tv", "other", "All Other Forms of TV", 3, true, countsAsVideo = true),
    )
}

/** Inserts only missing built-in IDs and never overwrites user edits (ARCHITECTURE §4, FR-001). */
class Seeder(private val dao: AppDao) {
    suspend fun seedIfNeeded() {
        val existingCategories = dao.categories().map { it.id }.toSet()
        val existingTrackers = dao.trackers().map { it.id }.toSet()
        val newCategories = SeedData.categories.filter { it.id !in existingCategories }.map {
            CategoryEntity(it.id, it.name, it.sortOrder, it.builtin, it.hidden)
        }
        val newTrackers = SeedData.trackers.filter { it.id !in existingTrackers }.map {
            TrackerEntity(it.id, it.categoryId, it.name, it.sortOrder, it.builtin, it.hidden, it.countsAsVideo)
        }
        for (c in newCategories) dao.upsertCategory(c)
        for (t in newTrackers) dao.upsertTracker(t)
    }
}
