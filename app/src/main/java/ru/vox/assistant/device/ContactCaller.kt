package ru.vox.assistant.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import ru.vox.core.debug.VoxDebugLog

/**
 * Resolves a name or number against Android contacts and places a call
 * via [Intent.ACTION_CALL] when permitted, otherwise [Intent.ACTION_DIAL].
 */
object ContactCaller {

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    fun call(context: Context, nameOrNumber: String): Result {
        val query = nameOrNumber.trim()
        if (query.isBlank()) {
            return Result(false, "Укажите имя контакта или номер телефона.")
        }

        if (ContactMatcher.looksLikePhoneNumber(query)) {
            return dial(context, ContactMatcher.normalizePhone(query), displayName = null)
        }

        if (!hasContactsPermission(context)) {
            return Result(
                false,
                "Нет доступа к контактам. Разрешите «Контакты» в разделе Настройка Vox.",
            )
        }

        val contacts = loadContacts(context)
        val match = ContactMatcher.resolve(query, contacts)
            ?: return Result(false, "Контакт «$query» не найден.")

        return dial(context, match.phoneNumber, displayName = match.displayName)
    }

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCallPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    fun loadContacts(context: Context): List<ContactMatcher.Contact> {
        if (!hasContactsPermission(context)) return emptyList()
        val out = mutableListOf<ContactMatcher.Contact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val number = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else ""
                    if (name.isBlank() || number.isBlank()) continue
                    out += ContactMatcher.Contact(
                        displayName = name.trim(),
                        phoneNumber = ContactMatcher.normalizePhone(number),
                    )
                }
            }
        }.onFailure {
            VoxDebugLog.e(TAG, "loadContacts failed: ${it.message}")
        }
        return out
    }

    private fun dial(context: Context, phone: String, displayName: String?): Result {
        if (phone.isBlank()) {
            return Result(false, "Пустой номер телефона.")
        }
        val uri = Uri.parse("tel:${Uri.encode(phone)}")
        val label = displayName?.takeIf { it.isNotBlank() } ?: phone
        // NEW_TASK is required when starting from the overlay / application context so the
        // dialer can come to the foreground above the assistant sheet on Android 16 / HyperOS.
        val dialerFlags =
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return if (hasCallPermission(context)) {
            val intent = Intent(Intent.ACTION_CALL, uri).addFlags(dialerFlags)
            runCatching {
                context.startActivity(intent)
                Result(true, "Звоню: $label ($phone).")
            }.getOrElse {
                VoxDebugLog.e(TAG, "ACTION_CALL failed: ${it.message}")
                Result(false, "Не удалось начать звонок: ${it.message}")
            }
        } else {
            val intent = Intent(Intent.ACTION_DIAL, uri).addFlags(dialerFlags)
            runCatching {
                context.startActivity(intent)
                Result(
                    true,
                    "Открыл набор номера: $label ($phone). " +
                        "Разрешите «Телефон» в Настройке Vox для мгновенного звонка.",
                )
            }.getOrElse {
                VoxDebugLog.e(TAG, "ACTION_DIAL failed: ${it.message}")
                Result(false, "Не удалось открыть набор номера: ${it.message}")
            }
        }
    }

    private const val TAG = "ContactCaller"
}
