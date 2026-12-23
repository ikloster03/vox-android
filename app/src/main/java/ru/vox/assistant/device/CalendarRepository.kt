package ru.vox.assistant.device

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import ru.vox.core.debug.VoxDebugLog

/**
 * Lists, creates and deletes events via [CalendarContract] without opening a calendar UI.
 * Times are exchanged as ISO-8601 strings; values without an offset use the device zone.
 */
object CalendarRepository {

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    data class Event(
        val id: Long,
        val title: String,
        val startIso: String,
        val endIso: String?,
        val allDay: Boolean,
        val location: String?,
        val description: String?,
    )

    data class ListResult(
        val ok: Boolean,
        val message: String,
        val events: List<Event> = emptyList(),
    )

    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Event instances (recurrences expanded) between [fromIso] (default: now) and
     * [toIso] (default: [fromIso] + 7 days).
     */
    fun listEvents(
        context: Context,
        fromIso: String? = null,
        toIso: String? = null,
        limit: Int? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ListResult {
        if (!hasReadPermission(context)) {
            return ListResult(false, "Нет доступа к календарю (READ_CALENDAR).")
        }
        val from = if (fromIso.isNullOrBlank()) {
            Instant.now()
        } else {
            parseIsoInstant(fromIso, zone)
                ?: return ListResult(false, "Не удалось разобрать начало периода: «$fromIso».")
        }
        val to = if (toIso.isNullOrBlank()) {
            from.plus(DEFAULT_RANGE)
        } else {
            parseIsoInstant(toIso, zone)
                ?: return ListResult(false, "Не удалось разобрать конец периода: «$toIso».")
        }
        if (!to.isAfter(from)) {
            return ListResult(false, "Конец периода должен быть позже начала.")
        }
        val safeLimit = (limit ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, from.toEpochMilli())
        ContentUris.appendId(uriBuilder, to.toEpochMilli())
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION,
        )
        return runCatching {
            val out = mutableListOf<Event>()
            context.contentResolver.query(
                uriBuilder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val locationIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                val descriptionIdx = cursor.getColumnIndex(CalendarContract.Instances.DESCRIPTION)
                while (out.size < safeLimit && cursor.moveToNext()) {
                    val allDay = allDayIdx >= 0 && cursor.getInt(allDayIdx) != 0
                    // All-day instances are stored at UTC midnight; render them as local dates.
                    val eventZone = if (allDay) ZoneId.of("UTC") else zone
                    val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else 0L
                    val end = if (endIdx >= 0 && !cursor.isNull(endIdx)) cursor.getLong(endIdx) else null
                    out += Event(
                        id = if (idIdx >= 0) cursor.getLong(idIdx) else -1L,
                        title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else "",
                        startIso = formatIso(begin, eventZone, allDay),
                        endIso = end?.let { formatIso(it, eventZone, allDay) },
                        allDay = allDay,
                        location = if (locationIdx >= 0) cursor.getString(locationIdx)?.ifBlank { null } else null,
                        description = if (descriptionIdx >= 0) {
                            cursor.getString(descriptionIdx)?.ifBlank { null }
                        } else {
                            null
                        },
                    )
                }
            }
            if (out.isEmpty()) {
                ListResult(true, "Событий в указанном периоде нет.", emptyList())
            } else {
                ListResult(true, formatEvents(out), out)
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "listEvents failed: ${it.message}")
            ListResult(false, "Не удалось прочитать календарь: ${it.message}")
        }
    }

    fun createEvent(
        context: Context,
        title: String,
        startIso: String,
        endIso: String? = null,
        description: String? = null,
        location: String? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Result {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return Result(false, "Укажите название события.")
        }
        val start = parseIsoInstant(startIso, zone)
            ?: return Result(false, "Не удалось разобрать время начала: «$startIso».")
        val end = if (endIso.isNullOrBlank()) {
            start.plus(DEFAULT_EVENT_DURATION)
        } else {
            parseIsoInstant(endIso, zone)
                ?: return Result(false, "Не удалось разобрать время окончания: «$endIso».")
        }
        if (!end.isAfter(start)) {
            return Result(false, "Время окончания должно быть позже начала.")
        }
        if (!hasWritePermission(context) || !hasReadPermission(context)) {
            return Result(false, "Нет доступа к записи календаря (WRITE_CALENDAR).")
        }

        return runCatching {
            val calendarId = findWritableCalendarId(context)
                ?: return Result(false, "Не найден календарь, доступный для записи.")
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, cleanTitle)
                put(CalendarContract.Events.DTSTART, start.toEpochMilli())
                put(CalendarContract.Events.DTEND, end.toEpochMilli())
                put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
                description?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put(CalendarContract.Events.DESCRIPTION, it)
                }
                location?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put(CalendarContract.Events.EVENT_LOCATION, it)
                }
            }
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            if (uri == null) {
                VoxDebugLog.e(TAG, "createEvent insert returned null")
                Result(false, "Не удалось создать событие «$cleanTitle».")
            } else {
                val id = ContentUris.parseId(uri)
                Result(
                    true,
                    "Событие создано (id=$id): «$cleanTitle», " +
                        "${formatIso(start.toEpochMilli(), zone, false)} — " +
                        "${formatIso(end.toEpochMilli(), zone, false)}.",
                )
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "createEvent failed: ${it.message}")
            Result(false, "Не удалось создать событие: ${it.message}")
        }
    }

    fun deleteEvent(context: Context, eventId: Long): Result {
        if (eventId <= 0) {
            return Result(false, "Некорректный id события: $eventId.")
        }
        if (!hasWritePermission(context)) {
            return Result(false, "Нет доступа к записи календаря (WRITE_CALENDAR).")
        }
        return runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            val deleted = context.contentResolver.delete(uri, null, null)
            if (deleted > 0) {
                Result(true, "Событие id=$eventId удалено.")
            } else {
                Result(false, "Событие id=$eventId не найдено.")
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "deleteEvent failed: ${it.message}")
            Result(false, "Не удалось удалить событие: ${it.message}")
        }
    }

    /**
     * Accepts an instant (`2026-12-23T10:00:00Z`), offset/zoned date-time
     * (`2026-12-23T10:00+03:00`, `2026-12-23T10:00+03:00[Europe/Moscow]`),
     * local date-time (`2026-12-23T10:00`, also with a space separator) or a date
     * (`2026-12-23`, start of day). Local values are interpreted in [zone].
     */
    fun parseIsoInstant(value: String, zone: ZoneId = ZoneId.systemDefault()): Instant? {
        val text = value.trim().let {
            if (it.length > DATE_LENGTH && it[DATE_LENGTH] == ' ') {
                it.substring(0, DATE_LENGTH) + "T" + it.substring(DATE_LENGTH + 1)
            } else {
                it
            }
        }
        if (text.isEmpty()) return null
        val parsers: List<(String) -> Instant> = listOf(
            { Instant.parse(it) },
            { OffsetDateTime.parse(it).toInstant() },
            { ZonedDateTime.parse(it).toInstant() },
            { LocalDateTime.parse(it).atZone(zone).toInstant() },
            { LocalDate.parse(it).atStartOfDay(zone).toInstant() },
        )
        for (parser in parsers) {
            try {
                return parser(text)
            } catch (e: DateTimeParseException) {
                continue
            }
        }
        return null
    }

    private fun findWritableCalendarId(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
        )
        val selection =
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND " +
                "${CalendarContract.Calendars.VISIBLE} = 1"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        var fallback: Long? = null
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            args,
            "${CalendarContract.Calendars._ID} ASC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
            val primaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
            while (cursor.moveToNext()) {
                if (idIdx < 0) break
                val id = cursor.getLong(idIdx)
                if (primaryIdx >= 0 && cursor.getInt(primaryIdx) != 0) return id
                if (fallback == null) fallback = id
            }
        }
        return fallback
    }

    private fun formatIso(epochMillis: Long, zone: ZoneId, allDay: Boolean): String {
        val zoned = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return if (allDay) {
            DateTimeFormatter.ISO_LOCAL_DATE.format(zoned)
        } else {
            DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(zoned.toOffsetDateTime())
        }
    }

    private fun formatEvents(events: List<Event>): String =
        buildString {
            append("Событий: ${events.size}.")
            for (e in events) {
                append("\n• [id=").append(e.id).append("] ")
                    .append(e.title.ifBlank { "Без названия" })
                    .append(" — ").append(e.startIso)
                if (e.allDay) {
                    append(" (весь день)")
                } else if (e.endIso != null) {
                    append(" … ").append(e.endIso)
                }
                e.location?.let { append(" — ").append(it) }
            }
        }

    private val DEFAULT_RANGE: Duration = Duration.ofDays(7)
    private val DEFAULT_EVENT_DURATION: Duration = Duration.ofHours(1)
    private const val DEFAULT_LIMIT = 20
    private const val MAX_LIMIT = 200
    private const val DATE_LENGTH = 10
    private const val TAG = "CalendarRepository"
}
