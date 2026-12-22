package com.mybutler.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

private const val DAY_LETTERS = "월화수목금토일"

val DayOfWeek.letter: String get() = DAY_LETTERS[value - 1].toString()

fun dateText(date: LocalDate) = "${date.monthValue}월 ${date.dayOfMonth}일 ${date.dayOfWeek.letter}요일"

fun clockText(hour: Int, minute: Int) = "%02d:%02d".format(hour, minute)

fun daysText(days: Set<DayOfWeek>): String = when {
    days.isEmpty() -> "한 번만"
    days.size == 7 -> "매일"
    days == DayOfWeek.entries.take(5).toSet() -> "평일"
    days == DayOfWeek.entries.drop(5).toSet() -> "주말"
    else -> days.sorted().joinToString(" ") { it.letter }
}

/** "내일 07:00". Day names read faster than dates within the coming week. */
fun whenText(ring: ZonedDateTime, now: ZonedDateTime): String {
    val day = when (ChronoUnit.DAYS.between(now.toLocalDate(), ring.toLocalDate())) {
        0L -> "오늘"
        1L -> "내일"
        else -> "${ring.dayOfWeek.letter}요일"
    }
    return "$day ${clockText(ring.hour, ring.minute)}"
}

fun untilText(ring: ZonedDateTime, now: ZonedDateTime): String {
    // Rounded up, so an alarm 30 seconds away does not read "0분".
    val minutes = (ChronoUnit.SECONDS.between(now, ring) + 59) / 60
    val (days, hours, rest) = Triple(minutes / 1440, minutes / 60 % 24, minutes % 60)
    return listOf(days to "일", hours to "시간", rest to "분")
        .filter { it.first > 0 }
        .joinToString(" ") { "${it.first}${it.second}" }
        .ifEmpty { "1분" }
}

/** Dark from 23:00 until this morning's alarm rings. Without one, until 07:00, or 05:00 once today's alarm has rung. */
fun isNight(now: LocalDateTime, nextAlarm: LocalDateTime?): Boolean = when {
    now.hour >= 23 -> true
    now.hour >= 12 -> false
    nextAlarm != null && nextAlarm < now.toLocalDate().atTime(12, 0) -> true
    else -> now.hour < if (nextAlarm != null) 5 else 7
}

/** Moves everything a little each minute, so no pixel shows the same thing all day. In dp. */
fun pixelShift(minuteOfDay: Int): Pair<Int, Int> {
    val x = minuteOfDay % 24
    val y = minuteOfDay / 3 % 16
    return (if (x <= 12) x else 24 - x) * 2 - 12 to (if (y <= 8) y else 16 - y) * 2 - 8
}
