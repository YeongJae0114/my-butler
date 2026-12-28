package com.mybutler.app

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextsTest {
    private fun at(text: String) = LocalDateTime.parse(text)

    @Test
    fun `night lasts from 23 until the morning alarm has rung`() {
        val alarm = at("2026-12-23T07:30")
        assertFalse(isNight(at("2026-12-22T22:59"), alarm))
        assertTrue(isNight(at("2026-12-22T23:00"), alarm))
        assertTrue(isNight(at("2026-12-23T07:29"), alarm))
        assertFalse(isNight(at("2026-12-23T07:30"), at("2026-12-24T07:30")))
        assertFalse(isNight(at("2026-12-23T07:00"), null))
        assertFalse(isNight(at("2026-12-23T08:00"), at("2026-12-23T13:00")))

        // Custom start hours and night mode off
        assertFalse(isNight(at("2026-12-22T23:30"), alarm, startHour = 0))
        assertTrue(isNight(at("2026-12-23T00:05"), alarm, startHour = 0))
        assertFalse(isNight(at("2026-12-23T00:30"), alarm, startHour = 1))
        assertTrue(isNight(at("2026-12-23T01:05"), alarm, startHour = 1))
        assertFalse(isNight(at("2026-12-23T02:00"), alarm, startHour = -1))
    }

    @Test
    fun `writes days and waiting time in Korean`() {
        assertEquals("평일", daysText(DayOfWeek.entries.take(5).toSet()))
        assertEquals("월 수", daysText(setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY)))
        val now = ZonedDateTime.parse("2026-12-22T23:30:00+09:00[Asia/Seoul]")
        assertEquals("내일 07:00", whenText(now.plusMinutes(450), now))
        assertEquals("내일 수요일 07:00", whenText(now.plusMinutes(450), now, weekday = true))
        assertEquals("다음 주 화요일 23:00", whenText(now.plusDays(7).minusMinutes(30), now))
        assertEquals("07:00", badgeText(now.plusMinutes(450), now))
        assertEquals("목 07:00", badgeText(now.plusMinutes(450 + 1440), now))
        assertEquals("2026.12.22 Tue", stampText(now.toLocalDate()))
        assertEquals("7시간 30분", untilText(now.plusMinutes(450), now))
        assertEquals("1분", untilText(now.plusSeconds(20), now))
    }

    @Test
    fun `pixel shift moves every minute and stays inside the margin`() {
        val shifts = (0 until 1440).map(::pixelShift)
        assertTrue(shifts.zipWithNext().all { (a, b) -> a != b })
        assertTrue(shifts.all { (x, y) -> x in -12..12 && y in -8..8 })
    }
}
