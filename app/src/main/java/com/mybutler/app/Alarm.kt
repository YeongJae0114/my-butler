package com.mybutler.app

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject

/** Until someone stops the alarm, a second system alarm keeps coming back at this interval. */
const val BACKUP_MS = 3 * 60_000L

/** Nobody is there: stop ringing. Also the longest delay at which a missed alarm still rings. */
const val GIVE_UP_MS = 30 * 60_000L

const val SNOOZE_MS = 5 * 60_000L

private const val SOON_MS = 3_000L

/**
 * @property nextAt when it should ring next (epoch millis); null when off or when a one-time alarm has rung.
 * @property firedAt when it started ringing; stays set until the user stops it, so a crash or reboot cannot swallow it.
 */
data class Alarm(
    val id: Int = 0,
    val hour: Int = 7,
    val minute: Int = 0,
    val days: Set<DayOfWeek> = emptySet(),
    val volume: Int = 70,
    val enabled: Boolean = true,
    val nextAt: Long? = null,
    val firedAt: Long? = null,
    val label: String = "",
    val snoozeMinutes: Int = 5,
    val autoBriefing: Boolean = true,
) {
    private val snoozeMs: Long get() = snoozeMinutes.coerceIn(1, 30) * 60_000L
    fun nextAfter(now: ZonedDateTime): ZonedDateTime =
        (0L..7L)
            .map { now.toLocalDate().plusDays(it).atTime(LocalTime.of(hour, minute)).atZone(now.zone) }
            .first { it.isAfter(now) && (days.isEmpty() || it.dayOfWeek in days) }

    fun armed(now: ZonedDateTime) = copy(enabled = true, firedAt = null, nextAt = nextAfter(now).millis)

    fun off() = copy(enabled = false, firedAt = null, nextAt = null)

    /** Books the following day right away, so tomorrow does not depend on today being stopped properly. */
    fun fired(now: ZonedDateTime): Alarm {
        val current = refreshed(now)
        val due = current.nextAt ?: return current
        return when {
            // Already ringing, given up, or a leftover system alarm that came at the wrong time.
            current.firedAt != null || due > now.millis + 1_000 -> current
            days.isEmpty() -> current.copy(firedAt = now.millis, nextAt = null)
            else -> current.copy(firedAt = now.millis, nextAt = nextAfter(maxOf(now, due.at(now))).millis)
        }
    }

    fun dismissed(): Alarm = when {
        firedAt == null -> this
        days.isEmpty() -> off()
        else -> copy(firedAt = null)
    }

    /** Rings again after [snoozeMinutes] minutes. Tomorrow's ring is booked once that one goes off. */
    fun snoozed(now: ZonedDateTime): Alarm = if (firedAt == null) this else copy(firedAt = null, nextAt = now.millis + snoozeMs)

    /** Repairs the state after a reboot, a clock change, or an app start. */
    fun refreshed(now: ZonedDateTime, clockChanged: Boolean = false): Alarm {
        if (!enabled) return this
        if (firedAt != null && now.millis - firedAt in 0 until GIVE_UP_MS) return this
        val current = dismissed()
        val next = current.nextAt
        return when {
            !current.enabled -> current
            next == null -> current.armed(now)
            // Within the snooze time it may be a snoozed alarm, which must not move to tomorrow when the phone syncs its clock.
            next > now.millis -> if (clockChanged && next - now.millis > snoozeMs) current.armed(now) else current
            now.millis - next < GIVE_UP_MS -> current
            days.isEmpty() -> current.off()
            else -> current.armed(now)
        }
    }

    /** The two system alarms to set: the ring itself, and the backup that covers a failed or interrupted ring. */
    fun wakeups(now: ZonedDateTime, ringing: Boolean): Wakeups {
        if (!enabled) return Wakeups(null, null)
        val soon = now.millis + SOON_MS
        if (firedAt != null) return Wakeups(nextAt, if (ringing) now.millis + BACKUP_MS else soon)
        val main = nextAt?.coerceAtLeast(soon)
        return Wakeups(main, main?.plus(BACKUP_MS))
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("hour", hour).put("minute", minute)
        .put("days", JSONArray(days.map { it.value }))
        .put("volume", volume).put("enabled", enabled)
        .putOpt("nextAt", nextAt).putOpt("firedAt", firedAt)
        .put("label", label)
        .put("snoozeMinutes", snoozeMinutes)
        .put("autoBriefing", autoBriefing)

    companion object {
        fun fromJson(json: JSONObject) = Alarm(
            id = json.getInt("id"),
            hour = json.getInt("hour"),
            minute = json.getInt("minute"),
            days = json.getJSONArray("days").let { array ->
                (0 until array.length()).map { DayOfWeek.of(array.getInt(it)) }.toSet()
            },
            volume = json.getInt("volume"),
            enabled = json.getBoolean("enabled"),
            nextAt = if (json.has("nextAt")) json.getLong("nextAt") else null,
            firedAt = if (json.has("firedAt")) json.getLong("firedAt") else null,
            label = json.optString("label", ""),
            snoozeMinutes = json.optInt("snoozeMinutes", 5).coerceIn(1, 30),
            autoBriefing = json.optBoolean("autoBriefing", true),
        )
    }
}

data class Wakeups(val main: Long?, val backup: Long?)

val ZonedDateTime.millis: Long get() = toInstant().toEpochMilli()

private fun Long.at(like: ZonedDateTime): ZonedDateTime = Instant.ofEpochMilli(this).atZone(like.zone)
