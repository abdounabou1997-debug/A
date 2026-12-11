package com.example.ai.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class EventTimeParserTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        Calendar.getInstance(utc).apply { clear(); set(y, mo - 1, d, h, mi, 0) }.timeInMillis

    /** Wednesday 9 December 2026, 10:00 UTC. */
    private val now = at(2026, 12, 9, 10, 0)

    private fun parse(text: String?) = EventTimeParser.parseStartMillis(text, now, utc)

    @Test fun today_withTime() = assertEquals(at(2026, 12, 9, 16, 0), parse("today 4pm"))

    @Test fun tomorrow_withMinutesAndMeridiem() = assertEquals(at(2026, 12, 10, 9, 30), parse("Tomorrow 9:30 AM"))

    @Test fun tomorrow_withoutTime_defaultsToMorning() = assertEquals(at(2026, 12, 10, 9, 0), parse("tomorrow"))

    @Test fun tonight_defaultsToEvening() = assertEquals(at(2026, 12, 9, 20, 0), parse("tonight"))

    @Test fun dayAfterTomorrow() = assertEquals(at(2026, 12, 11, 8, 0), parse("day after tomorrow 8am"))

    @Test fun noonTomorrow() = assertEquals(at(2026, 12, 10, 12, 0), parse("noon tomorrow"))

    @Test fun bareTime_laterToday_staysToday() = assertEquals(at(2026, 12, 9, 16, 0), parse("4pm"))

    @Test fun bareTime_alreadyPassed_rollsToTomorrow() = assertEquals(at(2026, 12, 10, 9, 0), parse("9am"))

    @Test fun bareTime_24hour() = assertEquals(at(2026, 12, 9, 18, 30), parse("18:30"))

    @Test fun weekday_thisWeek() = assertEquals(at(2026, 12, 11, 14, 0), parse("friday 2pm"))

    @Test fun weekday_sameDayLater_staysToday() = assertEquals(at(2026, 12, 9, 17, 0), parse("wednesday 5pm"))

    @Test fun weekday_sameDayAlreadyPassed_rollsToNextWeek() = assertEquals(at(2026, 12, 16, 9, 0), parse("wednesday 9am"))

    @Test fun nextWeekday_onSameWeekday_isNextWeek() = assertEquals(at(2026, 12, 16, 17, 0), parse("next wednesday 5pm"))

    @Test fun weekday_withoutTime_defaultsToMorning() = assertEquals(at(2026, 12, 14, 9, 0), parse("monday"))

    @Test fun relative_hours() = assertEquals(at(2026, 12, 9, 12, 0), parse("in 2 hours"))

    @Test fun relative_minutes() = assertEquals(at(2026, 12, 9, 10, 45), parse("in 45 minutes"))

    @Test fun relative_days() = assertEquals(at(2026, 12, 12, 10, 0), parse("in 3 days"))

    @Test fun iso_dateAndTime() = assertEquals(at(2026, 12, 20, 14, 0), parse("2026-12-20 14:00"))

    @Test fun iso_withT() = assertEquals(at(2026, 12, 20, 18, 30), parse("2026-12-20T18:30"))

    @Test fun iso_dateOnly_defaultsToMorning() = assertEquals(at(2026, 12, 20, 9, 0), parse("2026-12-20"))

    @Test
    fun unparsedDates_returnNull_insteadOfGuessingTodayOrTomorrow() {
        assertNull(parse("december 20 at 3pm"))
        assertNull(parse("12/20 3pm"))
    }

    @Test
    fun unreadableOrBlank_returnNull() {
        assertNull(parse(""))
        assertNull(parse(null))
        assertNull(parse("sometime soon"))
        assertNull(parse("13pm"))
    }

    @Test
    fun durations() {
        assertEquals(60, EventTimeParser.parseDurationMinutes("1 hour"))
        assertEquals(90, EventTimeParser.parseDurationMinutes("1h30"))
        assertEquals(90, EventTimeParser.parseDurationMinutes("1.5 hours"))
        assertEquals(120, EventTimeParser.parseDurationMinutes("2 hrs"))
        assertEquals(45, EventTimeParser.parseDurationMinutes("45m"))
        assertEquals(30, EventTimeParser.parseDurationMinutes("30"))
        assertEquals(5, EventTimeParser.parseDurationMinutes("1 minute"))
        assertNull(EventTimeParser.parseDurationMinutes("a while"))
        assertNull(EventTimeParser.parseDurationMinutes(null))
    }
}
