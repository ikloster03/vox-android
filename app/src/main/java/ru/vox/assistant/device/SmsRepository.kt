package ru.vox.assistant.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.vox.core.debug.VoxDebugLog

/**
 * Reads SMS from [Telephony.Sms] and sends SMS via [SmsManager] without opening a messaging UI.
 */
object SmsRepository {

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    data class SmsMessage(
        val address: String,
        val body: String,
        val dateMillis: Long,
        val incoming: Boolean,
        val read: Boolean,
    )

    data class ReadResult(
        val ok: Boolean,
        val message: String,
        val messages: List<SmsMessage> = emptyList(),
    )

    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasSendPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED

    /** Latest inbox + sent messages, newest first; [sender] filters by address substring. */
    fun readSms(context: Context, limit: Int = DEFAULT_LIMIT, sender: String? = null): ReadResult {
        if (!hasReadPermission(context)) {
            return ReadResult(false, "Нет доступа к SMS (READ_SMS).")
        }
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val filter = sender?.trim().orEmpty()
        val filterDigits = ContactMatcher.normalizePhone(filter).trimStart('+')
        val typeClause =
            "${Telephony.Sms.TYPE} IN (${Telephony.Sms.MESSAGE_TYPE_INBOX}, ${Telephony.Sms.MESSAGE_TYPE_SENT})"
        val (selection, args) = when {
            filter.isEmpty() -> typeClause to null
            ContactMatcher.looksLikePhoneNumber(filter) && filterDigits.length >= MIN_PHONE_DIGITS ->
                "$typeClause AND REPLACE(REPLACE(REPLACE(${Telephony.Sms.ADDRESS}, ' ', ''), '-', ''), '+', '') LIKE ?" to
                    arrayOf("%$filterDigits%")
            else -> "$typeClause AND ${Telephony.Sms.ADDRESS} LIKE ?" to arrayOf("%$filter%")
        }
        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.READ,
        )
        return runCatching {
            val out = mutableListOf<SmsMessage>()
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                selection,
                args,
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val addressIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                val typeIdx = cursor.getColumnIndex(Telephony.Sms.TYPE)
                val readIdx = cursor.getColumnIndex(Telephony.Sms.READ)
                while (out.size < safeLimit && cursor.moveToNext()) {
                    out += SmsMessage(
                        address = if (addressIdx >= 0) cursor.getString(addressIdx).orEmpty() else "",
                        body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else "",
                        dateMillis = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L,
                        incoming = typeIdx >= 0 &&
                            cursor.getInt(typeIdx) == Telephony.Sms.MESSAGE_TYPE_INBOX,
                        read = readIdx < 0 || cursor.getInt(readIdx) != 0,
                    )
                }
            }
            if (out.isEmpty()) {
                val label = if (filter.isEmpty()) "SMS не найдены." else "SMS от «$filter» не найдены."
                ReadResult(true, label, emptyList())
            } else {
                ReadResult(true, formatMessages(out), out)
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "readSms failed: ${it.message}")
            ReadResult(false, "Не удалось прочитать SMS: ${it.message}")
        }
    }

    fun sendSms(context: Context, phone: String, text: String): Result {
        val number = ContactMatcher.normalizePhone(phone)
        val body = text.trim()
        if (number.isBlank()) {
            return Result(false, "Укажите номер телефона получателя.")
        }
        if (body.isEmpty()) {
            return Result(false, "Пустой текст SMS.")
        }
        if (!hasSendPermission(context)) {
            return Result(false, "Нет разрешения на отправку SMS (SEND_SMS).")
        }
        val smsManager = context.getSystemService(SmsManager::class.java)
            ?: return Result(false, "Отправка SMS недоступна на этом устройстве.")
        return runCatching {
            val parts = smsManager.divideMessage(body)
            if (parts.size <= 1) {
                smsManager.sendTextMessage(number, null, body, null, null)
            } else {
                smsManager.sendMultipartTextMessage(number, null, parts, null, null)
            }
            Result(true, "SMS передано на отправку: $number.")
        }.getOrElse {
            VoxDebugLog.e(TAG, "sendSms failed: ${it.message}")
            Result(false, "Не удалось отправить SMS: ${it.message}")
        }
    }

    private fun formatMessages(messages: List<SmsMessage>): String {
        val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.systemDefault())
        return buildString {
            append("SMS: ${messages.size}.")
            for (m in messages) {
                append("\n• ")
                    .append(formatter.format(Instant.ofEpochMilli(m.dateMillis)))
                    .append(if (m.incoming) " — от " else " — кому ")
                    .append(m.address.ifBlank { "неизвестно" })
                if (m.incoming && !m.read) append(" (непрочитано)")
                append(": ").append(m.body)
            }
        }
    }

    private const val DEFAULT_LIMIT = 10
    private const val MAX_LIMIT = 100
    private const val MIN_PHONE_DIGITS = 3
    private const val TAG = "SmsRepository"
}
