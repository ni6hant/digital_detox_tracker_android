package org.digitaldetox.domain.reminder

import org.digitaldetox.domain.model.NotificationKind

/**
 * All notification wording (FR-030, SRS §5.3). Supportive only: praise what was achieved,
 * never guilt, shame, threats, comparisons, loss or past resets.
 */
object ReminderMessages {

    val recurringTemplates: List<String> = listOf(
        "Nice work. You have kept away from {tracker} for {duration}.",
        "{duration} without {tracker}. That is a strong choice.",
        "You are doing well. {tracker} stays out of your day for {duration}.",
        "{duration} of focus. You have kept {tracker} away.",
        "A calm mind thanks you: {duration} without {tracker}.",
        "You chose your time well. {duration} away from {tracker}.",
        "Steady progress: {duration} without {tracker}. Go at your own pace.",
        "{tracker} is resting, and so are you. {duration} and counting.",
        "Your attention is yours. {duration} without {tracker}.",
        "One good choice after another: {duration} free of {tracker}.",
        "You are building something valuable. {duration} without {tracker}.",
        "Keep going your way. {duration} without {tracker}.",
    )

    const val TITLE_RECURRING = "Digital Detox"
    const val TITLE_MILESTONE = "Milestone reached"
    const val TITLE_ACHIEVEMENT = "Achievement unlocked"
    const val TITLE_OVERFLOW = "More good news"
    const val TITLE_SUMMARY = "Your daily summary"
    const val TITLE_TEST = "Test notification"

    fun milestone(tracker: String, milestoneLabel: String): String =
        "You have reached $milestoneLabel without $tracker. Well done!"

    fun achievement(title: String, description: String): String = "$title: $description"

    fun summary(lines: List<String>): String =
        if (lines.isEmpty()) "No active timers yet. Start one whenever you are ready."
        else "Here is how your timers are doing:\n" + lines.joinToString("\n")

    fun overflow(achievementTitles: List<String>, milestoneLines: List<String>): String {
        val parts = buildList {
            if (achievementTitles.isNotEmpty()) add("Achievements: " + achievementTitles.joinToString(", "))
            if (milestoneLines.isNotEmpty()) add("Milestones: " + milestoneLines.joinToString(", "))
        }
        return "More progress to celebrate. " + parts.joinToString(". ") + "."
    }

    fun testMessage(): String = "This is a test. Your encouraging reminders will look like this."

    /**
     * Picks a recurring template from a stable key and never repeats the previous index (SRS §5.3).
     */
    fun selectIndex(key: String, lastIndex: Int?, count: Int = recurringTemplates.size): Int {
        val base = ((key.hashCode() % count) + count) % count
        return if (lastIndex != null && base == Math.floorMod(lastIndex, count)) (base + 1) % count else base
    }

    fun recurring(key: String, tracker: String, duration: String, lastIndex: Int?): Pair<String, Int> {
        val index = selectIndex(key, lastIndex)
        val text = recurringTemplates[index]
            .replace("{tracker}", tracker)
            .replace("{duration}", duration)
        return text to index
    }

    /** Every user-facing phrase the wording test inspects (SRS §5.3). */
    val allDisplayStrings: List<String>
        get() = recurringTemplates +
            listOf(
                TITLE_RECURRING, TITLE_MILESTONE, TITLE_ACHIEVEMENT, TITLE_OVERFLOW, TITLE_SUMMARY, TITLE_TEST,
                milestone("{tracker}", "{duration}"),
                achievement("{title}", "{description}"),
                summary(listOf("{tracker}: {duration}")),
                overflow(listOf("{title}"), listOf("{tracker} {duration}")),
                testMessage(),
            )

    /** Words that would make a reminder feel like guilt or loss (SRS §5.3). */
    val bannedWords: List<String> = listOf(
        "fail", "failed", "failure", "lose", "losing", "lost", "broke", "broken", "break",
        "relapse", "relapsed", "shame", "ashamed", "guilt", "guilty", "don't", "dont",
        "disappoint", "disappointed", "wasted", "waste", "throw away", "ruined", "slipped",
    )

    fun kindTitle(kind: NotificationKind): String = when (kind) {
        NotificationKind.RECURRING -> TITLE_RECURRING
        NotificationKind.MILESTONE -> TITLE_MILESTONE
        NotificationKind.ACHIEVEMENT -> TITLE_ACHIEVEMENT
        NotificationKind.OVERFLOW -> TITLE_OVERFLOW
        NotificationKind.SUMMARY -> TITLE_SUMMARY
        NotificationKind.TEST -> TITLE_TEST
    }
}
