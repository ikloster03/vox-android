package ru.vox.assistant.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import ru.vox.core.debug.VoxDebugLog

/**
 * Opens a mail compose draft via [Intent.ACTION_SENDTO] `mailto:`.
 * Prefer the Vox [preferredPackageName] (DefaultAppCategory.MAIL) when resolvable.
 */
object EmailComposer {

    data class Result(
        val ok: Boolean,
        val message: String,
        /** Exposed for unit tests — the intent that would be / was started. */
        val intent: Intent? = null,
    )

    /**
     * Pure description of the mailto compose request (unit-testable without Android I/O).
     */
    data class MailtoDraft(
        val to: String,
        val subject: String? = null,
        val body: String? = null,
        val packageName: String? = null,
        val action: String = ACTION_SENDTO,
        val dataUri: String = "mailto:",
        val newTask: Boolean = true,
    )

    fun draft(
        to: String,
        subject: String? = null,
        body: String? = null,
        preferredPackageName: String? = null,
    ): MailtoDraft? {
        val recipient = to.trim()
        if (recipient.isEmpty()) return null
        return MailtoDraft(
            to = recipient,
            subject = subject?.trim()?.takeIf { it.isNotEmpty() },
            body = body?.trim()?.takeIf { it.isNotEmpty() },
            packageName = preferredPackageName?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    fun compose(
        context: Context,
        to: String,
        subject: String? = null,
        body: String? = null,
        preferredPackageName: String? = null,
        startActivity: (Context, Intent) -> Unit = { ctx, intent -> ctx.startActivity(intent) },
    ): Result {
        val spec = draft(to, subject, body, preferredPackageName)
            ?: return Result(false, "Нужен адрес получателя (to).")
        val base = buildIntent(spec)
        val targeted = spec.packageName?.let { pkg ->
            Intent(base).setPackage(pkg).takeIf {
                it.resolveActivity(context.packageManager) != null
            }
        }
        val launch = targeted ?: Intent(base).apply { `package` = null }.takeIf {
            it.resolveActivity(context.packageManager) != null
        }
        if (launch == null) {
            return Result(
                ok = false,
                message = "Не удалось открыть почтовое приложение для mailto.",
                intent = base,
            )
        }
        return runCatching {
            startActivity(context, launch)
            val pkg = launch.`package` ?: "system"
            VoxDebugLog.i(TAG, "compose_email → $pkg to=${spec.to}")
            Result(
                ok = true,
                message = "Черновик письма открыт (кому: ${spec.to}" +
                    (spec.subject?.let { ", тема «$it»" } ?: "") +
                    ", приложение: $pkg). " +
                    "Вызови read_screen и нажми «Отправить»/Send, если пользователь просил отправить, " +
                    "затем проверь, что письмо ушло (Sent / Отправленные / compose закрыт). " +
                    "Не говори «отправлено», пока отправка не подтверждена на экране.",
                intent = launch,
            )
        }.getOrElse { t ->
            VoxDebugLog.e(TAG, "compose_email failed: ${t.message}")
            Result(false, "Не удалось открыть письмо: ${t.message}", intent = launch)
        }
    }

    fun buildIntent(spec: MailtoDraft): Intent =
        Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse(spec.dataUri)
            putExtra(Intent.EXTRA_EMAIL, arrayOf(spec.to))
            spec.subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
            spec.body?.let { putExtra(Intent.EXTRA_TEXT, it) }
            if (spec.newTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            spec.packageName?.let { setPackage(it) }
        }

    /** Convenience for tests / callers that still pass flat args. */
    fun buildIntent(
        to: String,
        subject: String? = null,
        body: String? = null,
        preferredPackageName: String? = null,
    ): Intent {
        val spec = draft(to, subject, body, preferredPackageName)
            ?: draft("invalid@invalid")!!
        return buildIntent(spec)
    }

    private const val TAG = "EmailComposer"
    const val ACTION_SENDTO = "android.intent.action.SENDTO"
}
