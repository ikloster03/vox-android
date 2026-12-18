package ru.vox.assistant.device

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.TelegramAdapter

/**
 * Places a Telegram voice call via ContactsContract VoIP MIME rows when available,
 * otherwise opens Telegram and returns an honest ReAct follow-up message (never "Готово").
 */
object TelegramCaller {

    data class Result(
        val ok: Boolean,
        val message: String,
        /** True when Telegram was opened but the call still needs UI / ReAct steps. */
        val needsUiFollowup: Boolean = false,
    )

    data class VoipDataRow(
        val dataId: Long,
        val mimeType: String,
        val contactId: Long,
        val displayName: String,
    )

    fun call(
        context: Context,
        nameOrNumber: String,
        memoryFacts: List<String> = emptyList(),
    ): Result {
        val query = nameOrNumber.trim()
        if (query.isBlank()) {
            return Result(false, "Укажите имя контакта для звонка в Telegram.")
        }

        if (!hasContactsPermission(context)) {
            return openTelegramFallback(
                context,
                query,
                reason = "Нет доступа к контактам. Разрешите «Контакты» в разделе Настройка Vox.",
            )
        }

        val candidates = MemoryContactResolver.expandQueryCandidates(query, memoryFacts)
        val contacts = loadContactsWithIds(context)
        val match = candidates.firstNotNullOfOrNull { candidate ->
            ContactMatcher.resolve(
                candidate,
                contacts.map { ContactMatcher.Contact(it.displayName, it.phoneNumber) },
            )?.let { resolved ->
                contacts.firstOrNull {
                    it.displayName.equals(resolved.displayName, ignoreCase = true) &&
                        it.phoneNumber == resolved.phoneNumber
                }
            }
        }

        if (match == null) {
            return openTelegramFallback(
                context,
                query,
                reason = "Контакт «$query» не найден в телефонной книге.",
            )
        }

        val voipRows = loadTelegramVoipRows(context, match.contactId)
            .ifEmpty {
                // Some OEMs only attach Telegram MIME rows by phone lookup, not contact id.
                loadTelegramVoipRowsByPhone(context, match.phoneNumber)
            }
        val preferred = TelegramVoipMime.selectPreferred(voipRows.map { it.mimeType })
            ?.let { mime -> voipRows.firstOrNull { it.mimeType == mime } }

        if (preferred != null) {
            return startVoipIntent(context, preferred, match.displayName)
        }

        return openTelegramFallback(
            context,
            match.displayName.ifBlank { query },
            reason = "Прямой Telegram-звонок через контакты не найден.",
        )
    }

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    internal fun uiFollowupMessage(query: String, reason: String): String =
        "$reason Telegram открыт, но звонок ещё не начат. " +
            "Продолжи шаги: вызови read_screen, найди поиск или чат контакта «$query», " +
            "открой чат и нажми кнопку звонка. " +
            "Если контакт не найден — честно скажи об этом пользователю. " +
            "Не говори «Готово», «Звоню» или «Отправлено», пока звонок реально не начат."

    private fun startVoipIntent(context: Context, row: VoipDataRow, label: String): Result {
        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, row.dataId)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, row.mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            Result(true, "Звоню в Telegram: $label.")
        }.getOrElse {
            VoxDebugLog.e(TAG, "Telegram VoIP intent failed: ${it.message}")
            Result(false, "Не удалось начать Telegram-звонок: ${it.message}")
        }
    }

    private fun openTelegramFallback(context: Context, query: String, reason: String): Result {
        val opened = openTelegram(context)
        return if (opened) {
            Result(
                ok = true,
                message = uiFollowupMessage(query, reason),
                needsUiFollowup = true,
            )
        } else {
            Result(
                false,
                "$reason Telegram не установлен или не удалось открыть.",
            )
        }
    }

    private fun openTelegram(context: Context): Boolean {
        val packages = listOf(
            TelegramAdapter.TELEGRAM_PACKAGE,
            TelegramAdapter.TELEGRAM_WEB_PACKAGE,
            TelegramAdapter.TELEGRAM_X_PACKAGE,
        )
        for (pkg in packages) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(launch)
                true
            }.getOrDefault(false)
        }
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse("tg://")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
            true
        }.getOrDefault(false)
    }

    data class ContactRow(
        val contactId: Long,
        val displayName: String,
        val phoneNumber: String,
    )

    fun loadContactsWithIds(context: Context): List<ContactRow> {
        if (!hasContactsPermission(context)) return emptyList()
        val out = mutableListOf<ContactRow>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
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
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else -1L
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val number = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else ""
                    if (id < 0L || name.isBlank()) continue
                    out += ContactRow(
                        contactId = id,
                        displayName = name.trim(),
                        phoneNumber = ContactMatcher.normalizePhone(number),
                    )
                }
            }
        }.onFailure {
            VoxDebugLog.e(TAG, "loadContactsWithIds failed: ${it.message}")
        }
        return out
    }

    fun loadTelegramVoipRows(context: Context, contactId: Long): List<VoipDataRow> {
        if (!hasContactsPermission(context) || contactId < 0L) return emptyList()
        val out = mutableListOf<VoipDataRow>()
        val projection = arrayOf(
            ContactsContract.Data._ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.DISPLAY_NAME,
        )
        val selection = "${ContactsContract.Data.CONTACT_ID}=?"
        runCatching {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                arrayOf(contactId.toString()),
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data._ID)
                val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
                val contactIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Data.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    if (!TelegramVoipMime.isTelegramCallMime(mime)) continue
                    val dataId = if (idIdx >= 0) cursor.getLong(idIdx) else -1L
                    if (dataId < 0L) continue
                    out += VoipDataRow(
                        dataId = dataId,
                        mimeType = mime,
                        contactId = if (contactIdx >= 0) cursor.getLong(contactIdx) else contactId,
                        displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else "",
                    )
                }
            }
        }.onFailure {
            VoxDebugLog.e(TAG, "loadTelegramVoipRows failed: ${it.message}")
        }
        return out
    }

    private fun loadTelegramVoipRowsByPhone(context: Context, phone: String): List<VoipDataRow> {
        if (phone.isBlank()) return emptyList()
        // Resolve CONTACT_ID via phone lookup, then reuse contact-id query.
        val contactIds = mutableSetOf<Long>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID),
                "${ContactsContract.CommonDataKinds.Phone.NUMBER}=?",
                arrayOf(phone),
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                while (cursor.moveToNext()) {
                    if (idIdx >= 0) contactIds += cursor.getLong(idIdx)
                }
            }
        }
        return contactIds.flatMap { loadTelegramVoipRows(context, it) }
    }

    private const val TAG = "TelegramCaller"
}

/**
 * Pure helpers for Telegram VoIP MIME selection (unit-testable without Android).
 */
object TelegramVoipMime {
    private val CALL_MIME_REGEX =
        Regex("""^vnd\.android\.cursor\.item/vnd\.org\.telegram\..*call.*$""", RegexOption.IGNORE_CASE)

    fun isTelegramCallMime(mimeType: String): Boolean {
        val mime = mimeType.trim()
        if (mime.isEmpty()) return false
        return CALL_MIME_REGEX.matches(mime)
    }

    /** Prefer audio call over video; prefer Play package, then web, then anything else. */
    fun selectPreferred(mimeTypes: List<String>): String? {
        val calls = mimeTypes.map { it.trim() }.filter { isTelegramCallMime(it) }
        if (calls.isEmpty()) return null
        val audio = calls.filterNot { it.contains("video", ignoreCase = true) }
        val pool = audio.ifEmpty { calls }
        return pool.firstOrNull { it.contains("messenger.web", ignoreCase = true) }
            ?: pool.firstOrNull {
                it.contains("messenger.android.call", ignoreCase = true) &&
                    !it.contains("messenger.web", ignoreCase = true)
            }
            ?: pool.first()
    }
}

/**
 * Expands contact queries using memory facts like «моя жена — Надя».
 */
object MemoryContactResolver {
    private val relationAliases = mapOf(
        "жен" to listOf("жена", "жене", "жену", "женой", "wife"),
        "муж" to listOf("муж", "мужу", "мужа", "мужем", "husband"),
        "мам" to listOf("мама", "маме", "маму", "мамой", "mother", "mom"),
        "пап" to listOf("папа", "папе", "папу", "папой", "father", "dad"),
        "друг" to listOf("друг", "друга", "другу", "friend"),
        "подруг" to listOf("подруга", "подруге", "подругу"),
    )

    fun expandQueryCandidates(query: String, facts: List<String>): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val out = linkedSetOf(trimmed)
        val qStem = ContactMatcher.stemRussian(trimmed)
        for (fact in facts) {
            val names = extractNamesForRelation(fact, qStem) + extractNamesForRelation(fact, trimmed)
            out += names
        }
        return out.toList()
    }

    private fun extractNamesForRelation(fact: String, queryOrStem: String): List<String> {
        val lower = fact.lowercase().replace('ё', 'е')
        val q = queryOrStem.lowercase().replace('ё', 'е').trim()
        if (q.length < 2) return emptyList()
        val matchedRelation = relationAliases.entries.firstOrNull { (stem, aliases) ->
            q.startsWith(stem) || aliases.any { alias ->
                q == alias || ContactMatcher.stemRussian(alias) == ContactMatcher.stemRussian(q)
            }
        } ?: return emptyList()

        val relationHit = matchedRelation.value.any { alias ->
            lower.contains(alias) || lower.contains(matchedRelation.key)
        }
        if (!relationHit) return emptyList()

        // «моя жена — Надя», «жена: Надя», «wife is Nadya»
        val patterns = listOf(
            Regex("""(?i)(?:жена|муж|мама|папа|друг|подруга|wife|husband|mother|father|mom|dad)\s*[-—–:=]\s*([A-Za-zА-Яа-яЁё]+)"""),
            Regex("""(?i)(?:жена|муж|мама|папа|друг|подруга|wife|husband|mother|father|mom|dad)\s+(?:это|is)\s+([A-Za-zА-Яа-яЁё]+)"""),
            Regex("""(?i)моя\s+(?:жена|муж|мама|папа|подруга)\s+([A-Za-zА-Яа-яЁё]+)"""),
        )
        return patterns.mapNotNull { it.find(fact)?.groupValues?.getOrNull(1)?.trim() }
            .filter { it.length >= 2 }
    }
}
