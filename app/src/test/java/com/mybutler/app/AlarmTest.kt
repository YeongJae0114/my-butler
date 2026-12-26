package com.mybutler.app

import java.time.DayOfWeek
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTest {
    @Test
    fun `the wheel gives the number shown in the middle even when it rests a pixel off`() {
        assertEquals(7, middleRow(first = 6, offset = 0, rowHeight = 177))
        assertEquals(7, middleRow(first = 5, offset = 176, rowHeight = 177))
        assertEquals(7, middleRow(first = 6, offset = 1, rowHeight = 177))
    }

    // 2026-12-22 is a Tuesday.
    private fun at(day: Int, time: String) = ZonedDateTime.parse("2026-12-${day}T$time:00+09:00[Asia/Seoul]")
    private val weekdays = DayOfWeek.entries.filter { it < DayOfWeek.SATURDAY }.toSet()

    @Test
    fun `finds the next ring for one-time and repeating alarms`() {
        assertEquals(at(22, "07:00"), Alarm().nextAfter(at(22, "06:59")))
        assertEquals(at(23, "07:00"), Alarm().nextAfter(at(22, "07:00")))
        assertEquals(at(28, "07:00"), Alarm(days = weekdays).nextAfter(at(25, "07:01")))
        assertEquals(at(29, "07:00"), Alarm(days = setOf(DayOfWeek.TUESDAY)).nextAfter(at(22, "07:00")))
    }

    @Test
    fun `ringing books tomorrow at once and keeps the backup coming until stopped`() {
        val ringing = Alarm(days = weekdays).armed(at(21, "23:00")).fired(at(22, "07:00"))
        assertEquals(at(23, "07:00").millis, ringing.nextAt)
        assertEquals(at(22, "07:03").millis, ringing.wakeups(at(22, "07:00"), ringing = true).backup)
        assertEquals(ringing, ringing.fired(at(22, "07:03")))

        assertNull(ringing.fired(at(22, "07:31")).firedAt)

        val stopped = ringing.dismissed()
        assertEquals(Wakeups(at(23, "07:00").millis, at(23, "07:03").millis), stopped.wakeups(at(22, "07:05"), false))
    }

    @Test
    fun `a one-time alarm switches off only after it is stopped`() {
        val ringing = Alarm().armed(at(22, "06:00")).fired(at(22, "07:00"))
        assertTrue(ringing.enabled)
        assertNull(ringing.wakeups(at(22, "07:00"), true).main)
        assertFalse(ringing.dismissed().enabled)
    }

    @Test
    fun `a reboot during or just before the ring still rings`() {
        val now = at(22, "07:10")
        val missed = Alarm(days = weekdays).armed(at(21, "23:00"))
        assertEquals(now.millis + 3_000, missed.refreshed(now).wakeups(now, false).main)
        val interrupted = missed.fired(at(22, "07:00"))
        assertEquals(now.millis + 3_000, interrupted.refreshed(now).wakeups(now, false).backup)
    }

    @Test
    fun `long missed alarms move on instead of ringing at a random time`() {
        val repeating = Alarm(days = weekdays).armed(at(21, "23:00"))
        assertEquals(at(23, "07:00").millis, repeating.refreshed(at(22, "09:00")).nextAt)
        assertEquals(at(24, "07:00").millis, repeating.fired(at(22, "07:00")).refreshed(at(23, "09:00")).nextAt)
        assertFalse(Alarm().armed(at(21, "23:00")).refreshed(at(22, "09:00")).enabled)
    }

    @Test
    fun `a clock change recalculates future alarms but not missed ones`() {
        val alarm = Alarm(days = weekdays).armed(at(22, "08:00"))
        assertEquals(at(22, "07:00").millis, alarm.refreshed(at(22, "06:00"), clockChanged = true).nextAt)
        assertEquals(alarm, alarm.refreshed(at(23, "07:05"), clockChanged = true))
    }

    @Test
    fun `snoozing rings again in five minutes and then returns to normal`() {
        val snoozed = Alarm(days = weekdays).armed(at(21, "23:00")).fired(at(22, "07:00")).snoozed(at(22, "07:01"))
        assertEquals(Wakeups(at(22, "07:06").millis, at(22, "07:09").millis), snoozed.wakeups(at(22, "07:01"), false))
        assertEquals(snoozed, snoozed.refreshed(at(22, "07:02"), clockChanged = true))
        assertEquals(at(23, "07:00").millis, snoozed.fired(at(22, "07:06")).dismissed().nextAt)

        val once = Alarm().armed(at(22, "06:00")).fired(at(22, "07:00")).snoozed(at(22, "07:01")).fired(at(22, "07:06"))
        assertEquals(at(22, "07:06").millis, once.firedAt)
        assertFalse(once.dismissed().enabled)
    }

    @Test
    fun `survives saving`() {
        val alarm = Alarm(3, 6, 45, weekdays, 80, label = "출근", snoozeMinutes = 10, autoBriefing = false)
            .armed(at(22, "05:00")).fired(at(22, "06:45"))
        assertEquals(alarm, Alarm.fromJson(org.json.JSONObject(alarm.toJson().toString())))
        assertEquals(Alarm(id = 1), Alarm.fromJson(org.json.JSONObject(Alarm(id = 1).toJson().toString())))
        val snoozed10 = alarm.snoozed(at(22, "06:46"))
        assertEquals(at(22, "06:56").millis, snoozed10.nextAt)
    }
}
