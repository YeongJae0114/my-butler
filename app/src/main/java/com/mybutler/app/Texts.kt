package com.mybutler.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val DAY_LETTERS = "월화수목금토일"

val DayOfWeek.letter: String get() = DAY_LETTERS[value - 1].toString()

fun dateText(date: LocalDate) = "${date.monthValue}월 ${date.dayOfMonth}일 ${date.dayOfWeek.letter}요일"

/** "2026.12.22 Tue", the clock's own date line. */
fun stampText(date: LocalDate) = "%d.%02d.%02d %s".format(Locale.ROOT, date.year, date.monthValue, date.dayOfMonth, date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH))

fun clockText(hour: Int, minute: Int) = "%02d:%02d".format(hour, minute)

fun daysText(days: Set<DayOfWeek>): String = when {
    days.isEmpty() -> "한 번"
    days.size == 7 -> "매일"
    days == DayOfWeek.entries.take(5).toSet() -> "평일"
    days == DayOfWeek.entries.drop(5).toSet() -> "주말"
    else -> days.sorted().joinToString(" ") { it.letter }
}

/** "내일 07:00", or "내일 수요일 07:00" when [weekday] is asked for. */
fun whenText(ring: ZonedDateTime, now: ZonedDateTime, weekday: Boolean = false): String {
    val name = "${ring.dayOfWeek.letter}요일"
    val day = when (ChronoUnit.DAYS.between(now.toLocalDate(), ring.toLocalDate())) {
        0L -> if (weekday) "오늘 $name" else "오늘"
        1L -> if (weekday) "내일 $name" else "내일"
        7L -> "다음 주 $name"
        else -> name
    }
    return "$day ${clockText(ring.hour, ring.minute)}"
}

/** Just the time while it is the next one round the clock; further away it needs its day. */
fun badgeText(next: ZonedDateTime?, now: ZonedDateTime): String = when {
    next == null -> "알람 없음"
    next < now.plusDays(1) -> clockText(next.hour, next.minute)
    else -> "${next.dayOfWeek.letter} ${clockText(next.hour, next.minute)}"
}

/** "세 가지": Korean counts things with its own number words. */
fun countText(count: Int) = "${listOf("", "한", "두", "세", "네", "다섯").getOrNull(count) ?: count} 가지"

fun untilText(ring: ZonedDateTime, now: ZonedDateTime): String {
    // Rounded up, so an alarm 30 seconds away does not read "0분".
    val minutes = (ChronoUnit.SECONDS.between(now, ring) + 59) / 60
    val (days, hours, rest) = Triple(minutes / 1440, minutes / 60 % 24, minutes % 60)
    return listOf(days to "일", hours to "시간", rest to "분")
        .filter { it.first > 0 }
        .joinToString(" ") { "${it.first}${it.second}" }
        .ifEmpty { "1분" }
}

/** Dark from [startHour] until this morning's alarm rings (or -1 to disable night mode). */
fun isNight(now: LocalDateTime, nextAlarm: LocalDateTime?, startHour: Int = 23): Boolean {
    if (startHour < 0) return false
    if (startHour >= 12 && now.hour >= startHour) return true
    if (now.hour >= 12) return false
    if (startHour in 0..11 && now.hour < startHour) return false
    return when {
        nextAlarm != null && nextAlarm < now.toLocalDate().atTime(12, 0) -> true
        else -> now.hour < if (nextAlarm != null) 5 else 7
    }
}

/** Moves everything a little each minute, so no pixel shows the same thing all day. In dp. */
fun pixelShift(minuteOfDay: Int): Pair<Int, Int> {
    val x = minuteOfDay % 24
    val y = minuteOfDay / 3 % 16
    return (if (x <= 12) x else 24 - x) * 2 - 12 to (if (y <= 8) y else 16 - y) * 2 - 8
}
