package ru.vox.assistant.device

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import ru.vox.core.debug.VoxDebugLog

/**
 * Reads and creates Android contacts via [ContactsContract] without opening a contacts UI.
 */
object ContactsRepository {

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    data class Contact(
        val name: String,
        val phones: List<String>,
        val emails: List<String>,
    )

    data class SearchResult(
        val ok: Boolean,
        val message: String,
        val contacts: List<Contact> = emptyList(),
    )

    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Matches [query] against display name, phone number and e-mail address.
     * Blank [query] lists contacts up to [limit].
     */
    fun search(context: Context, query: String, limit: Int = DEFAULT_LIMIT): SearchResult {
        if (!hasReadPermission(context)) {
            return SearchResult(false, "Нет доступа к контактам (READ_CONTACTS).")
        }
        val q = query.trim()
        val safeLimit = limit.coerceIn(1, MAX_LIMIT)
        val byContact = linkedMapOf<Long, MutableContact>()

        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
        )
        val mimeSelection =
            "${ContactsContract.Data.MIMETYPE} IN (?, ?)"
        val mimeArgs = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
        )
        val (selection, args) = if (q.isEmpty()) {
            mimeSelection to mimeArgs
        } else {
            val like = "%${escapeLike(q)}%"
            val digits = q.filter { it.isDigit() }
            val clauses = mutableListOf(
                "${ContactsContract.Data.DISPLAY_NAME} LIKE ? ESCAPE '\\'",
                "${ContactsContract.Data.DATA1} LIKE ? ESCAPE '\\'",
            )
            val extraArgs = mutableListOf(like, like)
            if (digits.length >= MIN_PHONE_DIGITS) {
                clauses += "${ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER} LIKE ?"
                extraArgs += "%$digits%"
            }
            "$mimeSelection AND (${clauses.joinToString(" OR ")})" to
                (mimeArgs + extraArgs.toTypedArray())
        }

        return runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                args,
                "${ContactsContract.Data.DISPLAY_NAME} COLLATE NOCASE ASC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Data.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
                val dataIdx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
                while (cursor.moveToNext()) {
                    if (idIdx < 0) break
                    val id = cursor.getLong(idIdx)
                    if (id !in byContact && byContact.size >= safeLimit) continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val value = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty().trim() else ""
                    val entry = byContact.getOrPut(id) { MutableContact(name) }
                    if (value.isEmpty()) continue
                    when (mime) {
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                            val phone = ContactMatcher.normalizePhone(value)
                            if (phone.isNotBlank()) entry.phones += phone
                        }
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE ->
                            entry.emails += value
                    }
                }
            }
            val contacts = byContact.values.map {
                Contact(
                    name = it.name,
                    phones = it.phones.toList(),
                    emails = it.emails.toList(),
                )
            }
            if (contacts.isEmpty()) {
                val label = if (q.isEmpty()) "Контакты не найдены." else "Контакт «$q» не найден."
                SearchResult(true, label, emptyList())
            } else {
                SearchResult(true, formatContacts(contacts), contacts)
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "search failed: ${it.message}")
            SearchResult(false, "Не удалось прочитать контакты: ${it.message}")
        }
    }

    fun create(context: Context, name: String, phone: String, email: String? = null): Result {
        val displayName = name.trim()
        val number = ContactMatcher.normalizePhone(phone.trim())
        val mail = email?.trim().orEmpty()
        if (displayName.isEmpty()) {
            return Result(false, "Укажите имя контакта.")
        }
        if (number.isEmpty()) {
            return Result(false, "Укажите номер телефона.")
        }
        if (!hasWritePermission(context)) {
            return Result(false, "Нет доступа к записи контактов (WRITE_CONTACTS).")
        }

        val ops = arrayListOf(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                )
                .withValue(
                    ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                    displayName,
                )
                .build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                )
                .build(),
        )
        if (mail.isNotEmpty()) {
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                )
                .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, mail)
                .withValue(
                    ContactsContract.CommonDataKinds.Email.TYPE,
                    ContactsContract.CommonDataKinds.Email.TYPE_HOME,
                )
                .build()
        }

        return runCatching {
            val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            if (results.isEmpty() || results[0].uri == null) {
                VoxDebugLog.e(TAG, "create returned no raw contact uri")
                Result(false, "Не удалось создать контакт «$displayName».")
            } else {
                val suffix = if (mail.isNotEmpty()) ", $mail" else ""
                Result(true, "Контакт создан: $displayName ($number$suffix).")
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "create failed: ${it.message}")
            Result(false, "Не удалось создать контакт: ${it.message}")
        }
    }

    private fun formatContacts(contacts: List<Contact>): String =
        buildString {
            append("Найдено контактов: ${contacts.size}.")
            for (c in contacts) {
                append("\n• ").append(c.name.ifBlank { "Без имени" })
                if (c.phones.isNotEmpty()) append(" — тел.: ").append(c.phones.joinToString(", "))
                if (c.emails.isNotEmpty()) append(" — e-mail: ").append(c.emails.joinToString(", "))
            }
        }

    private fun escapeLike(value: String): String =
        value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private class MutableContact(val name: String) {
        val phones = linkedSetOf<String>()
        val emails = linkedSetOf<String>()
    }

    private const val DEFAULT_LIMIT = 20
    private const val MAX_LIMIT = 100
    private const val MIN_PHONE_DIGITS = 3
    private const val TAG = "ContactsRepository"
}
