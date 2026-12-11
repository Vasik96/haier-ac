package com.vasik96.compose.haierac.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * How often a schedule repeats. The values are the ones the hOn app sends to `cron/v1/air-conditioner`
 * (`EnumFrequency`).
 */
enum class ScheduleFrequency(val value: String) {
    ONCE("once"),
    EVERYDAY("everyday"),
    WEEKLY("weekly");

    companion object {
        fun fromValue(value: String?): ScheduleFrequency? = when (value?.lowercase()) {
            "once", "only today" -> ONCE
            "everyday", "daily", "every_day" -> EVERYDAY
            "weekly", "every" -> WEEKLY
            else -> null
        }
    }
}

/** A scheduled program of an air conditioner, as stored by the hOn cloud. */
data class AcSchedule(
    val id: String,
    /** Program started at [start], e.g. `PROGRAMS.AC.IOT_COOL`. */
    val program: String?,
    val start: LocalTime?,
    val end: LocalTime?,
    val frequency: ScheduleFrequency?,
    val days: Set<DayOfWeek>,
    val active: Boolean,
    /** Maintenance reminders live in the same service; they are not shown. */
    val maintenance: Boolean,
    val temperature: Double?,
    /** From `scheduleRunningProgramEnd`: only ends the running program; deleted with `scheduleEnd`. */
    val endsRunningProgram: Boolean = false,
) {
    val mode: AcMode? get() = program?.let { p -> AcMode.entries.firstOrNull { p.endsWith(it.program, ignoreCase = true) } }

    companion object {
        /**
         * Reads the `payload` of `GET cron/v1/air-conditioner/{mac}`: an object with `scheduledPrograms`,
         * `scheduleRunningProgramEnd` and `scheduledProgramsMaintenance` (or just a list).
         */
        fun parseList(payload: Any?, zone: ZoneId = ZoneId.systemDefault()): List<AcSchedule> {
            fun list(element: Any?, runningEnd: Boolean) = (element as? JsonArray).orEmpty().mapNotNull {
                (it as? JsonObject)?.let { obj -> parse(obj, zone)?.copy(endsRunningProgram = runningEnd) }
            }
            return when (payload) {
                is JsonArray -> list(payload, false)
                is JsonObject -> list(payload["scheduledPrograms"], false) +
                    list(payload["scheduleRunningProgramEnd"], true)
                else -> emptyList()
            }
        }

        fun parse(obj: JsonObject, zone: ZoneId = ZoneId.systemDefault()): AcSchedule? {
            val id = (obj["id"] ?: obj["scheduleId"] ?: obj["_id"]).primitiveContent() ?: return null
            val setupStart = obj["setupStart"] as? JsonObject
            val startParameters = setupStart?.get("parameters") as? JsonObject
            return AcSchedule(
                id = id,
                program = obj["scheduledProgram"].primitiveContent() ?: setupStart?.get("programName").primitiveContent(),
                start = time(obj["start"], obj["dateISOstart"], zone).takeIf { setupStart != null || obj["setupEnd"] == null },
                end = time(obj["end"], obj["dateISOend"], zone),
                frequency = ScheduleFrequency.fromValue(obj["frequency"].primitiveContent()),
                days = (obj["days"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull?.takeIf { d -> d in 0..6 } }
                    ?.map { DayOfWeek.of(it + 1) }
                    ?.toSet()
                    .orEmpty(),
                active = (obj["isActive"] as? JsonPrimitive)?.booleanOrNull ?: true,
                maintenance = (obj["maintenance"] as? JsonPrimitive)?.booleanOrNull ?: false,
                temperature = startParameters?.get("tempSel").primitiveContent()?.let(RangeParameter::parseNumber),
            )
        }

        /** A local time from `HH:mm`, or from an ISO instant. */
        private fun time(hhmm: Any?, iso: Any?, zone: ZoneId): LocalTime? {
            (hhmm as? JsonPrimitive)?.content?.let { text ->
                runCatching { return LocalTime.parse(text.take(5)) }
            }
            val instant = (iso as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: return null
            return runCatching { Instant.parse(instant).atZone(zone).toLocalTime() }.getOrNull()
        }
    }
}

/** A new schedule, as chosen in the app. At least one of [start] and [end] is set. */
data class ScheduleDraft(
    val mode: AcMode,
    val temperature: Double?,
    val start: LocalTime?,
    val end: LocalTime?,
    val frequency: ScheduleFrequency,
    val days: Set<DayOfWeek>,
) {
    init {
        require(start != null || end != null) { "A schedule needs a start or an end time" }
    }
}

/**
 * Dates the hOn app sends with a schedule: the first time it starts and, if it has one, the first
 * time it ends after that. Weekly schedules start on the next chosen day.
 */
internal object ScheduleDates {
    private val ISO: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
        .withZone(java.time.ZoneOffset.UTC)

    fun format(time: ZonedDateTime): String = ISO.format(time.toInstant())

    /** The next time-of-day [time] after [now], on one of [days] if any are given. */
    fun next(time: LocalTime, now: ZonedDateTime, days: Set<DayOfWeek> = emptySet()): ZonedDateTime {
        var date: LocalDate = now.toLocalDate()
        repeat(8) {
            val candidate = ZonedDateTime.of(LocalDateTime.of(date, time), now.zone)
            if (candidate.isAfter(now) && (days.isEmpty() || candidate.dayOfWeek in days)) return candidate
            date = date.plusDays(1)
        }
        return ZonedDateTime.of(LocalDateTime.of(now.toLocalDate().plusDays(1), time), now.zone)
    }

    /** The end after [start]: the same day if later, else the next day. */
    fun endAfter(start: ZonedDateTime, end: LocalTime): ZonedDateTime {
        val sameDay = ZonedDateTime.of(LocalDateTime.of(start.toLocalDate(), end), start.zone)
        return if (sameDay.isAfter(start)) sameDay else sameDay.plus(1, ChronoUnit.DAYS)
    }
}
