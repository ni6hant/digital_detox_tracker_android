package org.digitaldetox.data

import org.digitaldetox.domain.model.Milestone
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.RuleMode
import org.digitaldetox.domain.model.Schedule
import org.digitaldetox.domain.model.ScopeType
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * Versioned rule payload (ARCHITECTURE §10). Unknown schedule types decode to null so the rule behaves
 * as Inherit while its stored payload stays untouched.
 */
object RulePayloadCodec {
    const val VERSION = 1

    fun encode(rule: ReminderRule): String = buildString {
        append("v=").append(VERSION).append(';')
        append("s=").append(encodeSchedule(rule.schedule)).append(';')
        append("m=").append(rule.milestones.joinToString(",") { it.key })
    }

    fun encodeSchedule(schedule: Schedule): String = when (schedule) {
        is Schedule.None -> "none"
        is Schedule.EveryHours -> "hours:${schedule.hours}"
        is Schedule.EveryDays -> "days:${schedule.days}"
        is Schedule.DailyAt -> "daily:${time(schedule.time)}"
        is Schedule.Weekly -> "weekly:${schedule.days.joinToString(",") { it.name }}@${time(schedule.time)}"
        is Schedule.Monthly -> "monthly:${schedule.day}@${time(schedule.time)}"
    }

    fun decodeSchedule(raw: String): Schedule? {
        val parts = raw.split(":", limit = 2)
        val type = parts[0]
        val rest = parts.getOrNull(1) ?: return null
        return try {
            when (type) {
                "none" -> Schedule.None
                "hours" -> rest.toIntOrNull()?.takeIf { it in 1..72 }?.let { Schedule.EveryHours(it) }
                "days" -> rest.toIntOrNull()?.takeIf { it in 1..365 }?.let { Schedule.EveryDays(it) }
                "daily" -> parseTime(rest)?.let { Schedule.DailyAt(it) }
                "weekly" -> {
                    val (daysPart, timePart) = rest.split("@", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                    val days = daysPart.split(",").filter { it.isNotBlank() }.mapNotNull { runCatching { DayOfWeek.valueOf(it) }.getOrNull() }.toSet()
                    val t = parseTime(timePart)
                    if (days.isEmpty() || t == null) null else Schedule.Weekly(days, t)
                }
                "monthly" -> {
                    val (dayPart, timePart) = rest.split("@", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                    val day = dayPart.toIntOrNull()?.takeIf { it in 1..31 }
                    val t = parseTime(timePart)
                    if (day == null || t == null) null else Schedule.Monthly(day, t)
                }
                else -> null // unknown type: tolerant decoding
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Returns null when the payload cannot be decoded (rule is then treated as Inherit, row preserved). */
    fun decode(entity: ReminderRuleEntity): ReminderRule? {
        val scopeType = runCatching { ScopeType.valueOf(entity.scopeType) }.getOrNull() ?: return null
        val mode = runCatching { RuleMode.valueOf(entity.mode) }.getOrNull() ?: return null
        if (mode == RuleMode.INHERIT) {
            return ReminderRule(scopeType, entity.scopeId, RuleMode.INHERIT, Schedule.None, emptySet(), entity.pausedUntil?.let { java.time.Instant.ofEpochMilli(it) }, entity.payloadVersion)
        }
        val fields = entity.payload.split(";").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null else part.substring(0, idx) to part.substring(idx + 1)
        }.toMap()
        val scheduleRaw = fields["s"] ?: return null
        val milestones = fields["m"].orEmpty().split(",").filter { it.isNotBlank() }
            .map { key -> Milestone.entries.firstOrNull { it.key == key } ?: return null }
        if (scheduleRaw != "none") {
            val schedule = decodeSchedule(scheduleRaw) ?: return null
            return ReminderRule(scopeType, entity.scopeId, mode, schedule, milestones.toSet(), entity.pausedUntil?.let { java.time.Instant.ofEpochMilli(it) }, entity.payloadVersion)
        }
        // "none" may also be a genuinely unknown payload on a future version: only accept when version matches.
        if (entity.payloadVersion != VERSION) return null
        return ReminderRule(scopeType, entity.scopeId, mode, Schedule.None, milestones.toSet(), entity.pausedUntil?.let { java.time.Instant.ofEpochMilli(it) }, entity.payloadVersion)
    }

    private fun time(t: LocalTime): String = String.format(java.util.Locale.US, "%02d:%02d", t.hour, t.minute)

    private fun parseTime(raw: String): LocalTime? = runCatching {
        val (h, m) = raw.split(":", limit = 2)
        LocalTime.of(h.toInt(), m.toInt())
    }.getOrNull()
}
