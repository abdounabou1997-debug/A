package com.example.ai.v2

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Turns the free-text `when` and `duration` arguments of the create_event tool into real times.
 * Pure Kotlin (no Android calls) so it is unit-tested. When a phrase can't be read with confidence
 * it returns null rather than guessing a wrong date; the caller then says so to the user.
 */
object EventTimeParser {

    private val WEEKDAY_PATTERN = Regex(
        """\b(sunday|sun|monday|mon|tuesday|tues|tue|wednesday|wed|thursday|thurs|thur|thu|friday|fri|saturday|sat)\b"""
    )
    private val RELATIVE = Regex("""\bin\s+(\d+)\s*(minutes?|mins?|m|hours?|hrs?|h|days?|d|weeks?|w)\b""")
    private val ISO_DATE = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})(?:[t\s]+(\d{1,2}):(\d{2}))?""")
    private val TIME_12H = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""")
    private val TIME_24H = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
    private val MONTH_NAME = Regex(
        """\b(jan(uary)?|feb(ruary)?|mar(ch)?|apr(il)?|may|june?|july?|aug(ust)?|sep(t(ember)?)?|oct(ober)?|nov(ember)?|dec(ember)?)\b"""
    )
    private val SLASH_DATE = Regex("""\b\d{1,2}/\d{1,2}\b""")

    private fun dayOfWeek(token: String): Int = when (token.take(3)) {
        "sun" -> Calendar.SUNDAY
        "mon" -> Calendar.MONDAY
        "tue" -> Calendar.TUESDAY
        "wed" -> Calendar.WEDNESDAY
        "thu" -> Calendar.THURSDAY
        "fri" -> Calendar.FRIDAY
        else -> Calendar.SATURDAY
    }

    fun parseStartMillis(raw: String?, nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): Long? {
        val text = raw?.trim()?.lowercase(Locale.US).orEmpty()
        if (text.isEmpty()) return null

        val startOfToday = Calendar.getInstance(zone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        fun atTime(dayOffset: Int, hour: Int, minute: Int): Long =
            (startOfToday.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, dayOffset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
            }.timeInMillis

        // 1. "in 2 hours", "in 45 minutes", "in 3 days"
        RELATIVE.find(text)?.let { m ->
            val amount = m.groupValues[1].toIntOrNull() ?: return null
            val unit = m.groupValues[2]
            val cal = Calendar.getInstance(zone).apply { timeInMillis = nowMillis }
            when {
                unit.startsWith("m") -> cal.add(Calendar.MINUTE, amount)
                unit.startsWith("h") -> cal.add(Calendar.HOUR_OF_DAY, amount)
                unit.startsWith("d") -> cal.add(Calendar.DAY_OF_YEAR, amount)
                else -> cal.add(Calendar.WEEK_OF_YEAR, amount)
            }
            return cal.timeInMillis
        }

        // 2. ISO date, optionally with a time: "2026-12-20 14:00"
        ISO_DATE.find(text)?.let { m ->
            val year = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            val day = m.groupValues[3].toInt()
            if (month !in 1..12 || day !in 1..31) return null
            val hour = m.groupValues[4].takeIf { it.isNotEmpty() }?.toInt() ?: 9
            val minute = m.groupValues[5].takeIf { it.isNotEmpty() }?.toInt() ?: 0
            if (hour !in 0..23 || minute !in 0..59) return null
            return Calendar.getInstance(zone).apply {
                clear()
                set(year, month - 1, day, hour, minute, 0)
            }.timeInMillis
        }

        // Dates we don't parse ("dec 20", "12/20") must not silently fall back to today/tomorrow.
        if (MONTH_NAME.containsMatchIn(text) || SLASH_DATE.containsMatchIn(text)) return null

        // 3. Time of day
        val time: Pair<Int, Int>? = run {
            TIME_12H.find(text)?.let { m ->
                val hour = m.groupValues[1].toInt()
                val minute = m.groupValues[2].takeIf { it.isNotEmpty() }?.toInt() ?: 0
                if (hour !in 1..12 || minute !in 0..59) return null
                val pm = m.groupValues[3] == "pm"
                return@run (hour % 12 + if (pm) 12 else 0) to minute
            }
            TIME_24H.find(text)?.let { m -> return@run m.groupValues[1].toInt() to m.groupValues[2].toInt() }
            if (Regex("""\bnoon\b""").containsMatchIn(text)) 12 to 0 else null
        }

        // 4. Day
        val weekday = WEEKDAY_PATTERN.find(text)?.let { dayOfWeek(it.groupValues[1]) }
        val dayOffset: Int? = when {
            text.contains("day after tomorrow") -> 2
            text.contains("tomorrow") -> 1
            text.contains("today") || text.contains("tonight") -> 0
            else -> null
        }
        val defaultTime = if (text.contains("tonight")) 20 to 0 else 9 to 0

        return when {
            dayOffset != null -> {
                val (h, m) = time ?: defaultTime
                atTime(dayOffset, h, m)
            }
            weekday != null -> {
                val (h, m) = time ?: defaultTime
                var delta = (weekday - startOfToday.get(Calendar.DAY_OF_WEEK) + 7) % 7
                if (delta == 0 && (text.contains("next ") || atTime(0, h, m) <= nowMillis)) delta = 7
                atTime(delta, h, m)
            }
            time != null -> {
                val candidate = atTime(0, time.first, time.second)
                if (candidate > nowMillis) candidate else atTime(1, time.first, time.second)
            }
            else -> null
        }
    }

    /** "1h30", "1.5 hours", "90 minutes", "45m", "30" -> minutes, clamped to 5..1440; null if unreadable. */
    fun parseDurationMinutes(raw: String?): Int? {
        val text = raw?.trim()?.lowercase(Locale.US).orEmpty()
        if (text.isEmpty()) return null

        Regex("""(\d+(?:\.\d+)?)\s*(?:h|hr|hrs|hour|hours)(?![a-z])\s*(?:(\d+)\s*(?:m|min|mins|minute|minutes)?)?""")
            .find(text)?.let { m ->
                val hours = m.groupValues[1].toDoubleOrNull() ?: return null
                val extra = m.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
                return (hours * 60).toInt().plus(extra).coerceIn(5, 1440)
            }
        Regex("""(\d+)\s*(?:m|min|mins|minute|minutes)(?![a-z])""").find(text)?.let { m ->
            return m.groupValues[1].toInt().coerceIn(5, 1440)
        }
        Regex("""^\d+$""").find(text)?.let { return text.toInt().coerceIn(5, 1440) }
        return null
    }
}
