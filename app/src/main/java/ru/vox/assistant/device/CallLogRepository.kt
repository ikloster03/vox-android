package ru.vox.assistant.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.vox.core.debug.VoxDebugLog

/**
 * Reads recent calls from [CallLog.Calls] without opening the dialer.
 */
object CallLogRepository {

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    enum class CallType(val id: String, val label: String) {
        INCOMING("incoming", "входящий"),
        OUTGOING("outgoing", "исходящий"),
        MISSED("missed", "пропущенный"),
        VOICEMAIL("voicemail", "голосовая почта"),
        REJECTED("rejected", "отклонённый"),
        BLOCKED("blocked", "заблокированный"),
        UNKNOWN("unknown", "неизвестный"),
        ;

        companion object {
            fun fromProvider(type: Int): CallType = when (type) {
                CallLog.Calls.INCOMING_TYPE -> INCOMING
                CallLog.Calls.OUTGOING_TYPE -> OUTGOING
                CallLog.Calls.MISSED_TYPE -> MISSED
                CallLog.Calls.VOICEMAIL_TYPE -> VOICEMAIL
                CallLog.Calls.REJECTED_TYPE -> REJECTED
                CallLog.Calls.BLOCKED_TYPE -> BLOCKED
                else -> UNKNOWN
            }
        }
    }

    data class CallEntry(
        val number: String,
        val name: String?,
        val type: CallType,
        val dateMillis: Long,
        val durationSec: Long,
    )

    data class CallLogResult(
        val ok: Boolean,
        val message: String,
        val calls: List<CallEntry> = emptyList(),
    )

    fun hasReadCallLogPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    fun getCallLog(context: Context, limit: Int = DEFAULT_LIMIT): CallLogResult {
        if (!hasReadCallLogPermission(context)) {
            return CallLogResult(false, "Нет доступа к журналу звонков (READ_CALL_LOG).")
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
        )
        return runCatching {
            val out = mutableListOf<CallEntry>()
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { cursor ->
                val numberIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durationIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
                while (out.size < safeLimit && cursor.moveToNext()) {
                    out += CallEntry(
                        number = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else "",
                        name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim()?.ifBlank { null } else null,
                        type = CallType.fromProvider(if (typeIdx >= 0) cursor.getInt(typeIdx) else -1),
                        dateMillis = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L,
                        durationSec = if (durationIdx >= 0) cursor.getLong(durationIdx) else 0L,
                    )
                }
            }
            if (out.isEmpty()) {
                CallLogResult(true, "Журнал звонков пуст.", emptyList())
            } else {
                CallLogResult(true, formatCalls(out), out)
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "getCallLog failed: ${it.message}")
            CallLogResult(false, "Не удалось прочитать журнал звонков: ${it.message}")
        }
    }

    private fun formatCalls(calls: List<CallEntry>): String {
        val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.systemDefault())
        return buildString {
            append("Последние звонки: ${calls.size}.")
            for (c in calls) {
                val who = c.name?.let { "$it (${c.number.ifBlank { "скрытый номер" }})" }
                    ?: c.number.ifBlank { "скрытый номер" }
                append("\n• ")
                    .append(formatter.format(Instant.ofEpochMilli(c.dateMillis)))
                    .append(" — ").append(c.type.label)
                    .append(" — ").append(who)
                if (c.durationSec > 0) append(" — ").append(c.durationSec).append(" с")
            }
        }
    }

    private const val DEFAULT_LIMIT = 10
    private const val MAX_LIMIT = 100
    private const val TAG = "CallLogRepository"
}
