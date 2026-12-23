package ru.vox.assistant.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale
import ru.vox.core.debug.VoxDebugLog

/**
 * Opens an http(s) URL via [Intent.ACTION_VIEW].
 * Prefer the Vox [preferredPackageName] (DefaultAppCategory.BROWSER) when resolvable.
 */
object UrlOpener {

    const val ACTION_VIEW = "android.intent.action.VIEW"
    const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"

    data class Result(
        val ok: Boolean,
        val message: String,
        /** Exposed for unit tests — the intent that would be / was started. */
        val intent: Intent? = null,
    )

    /**
     * Pure description of the VIEW request (unit-testable without Android I/O).
     */
    data class ViewUrlSpec(
        val url: String,
        val packageName: String? = null,
        val action: String = ACTION_VIEW,
        val browsable: Boolean = true,
        val newTask: Boolean = true,
    )

    fun draft(
        url: String,
        preferredPackageName: String? = null,
    ): ViewUrlSpec? {
        val normalized = normalizeUrl(url) ?: return null
        return ViewUrlSpec(
            url = normalized,
            packageName = preferredPackageName?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    fun open(
        context: Context,
        url: String,
        preferredPackageName: String? = null,
        startActivity: (Context, Intent) -> Unit = { ctx, intent -> ctx.startActivity(intent) },
    ): Result {
        val spec = draft(url, preferredPackageName)
            ?: return Result(false, "Нужен URL (http/https).")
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
                message = "Не удалось открыть URL: нет обработчика.",
                intent = base,
            )
        }
        return runCatching {
            startActivity(context, launch)
            val pkg = launch.`package` ?: "system"
            VoxDebugLog.i(TAG, "open_url → $pkg url=${spec.url}")
            Result(
                ok = true,
                message = "Открыл ${spec.url}" +
                    if (launch.`package` != null) " в ${launch.`package`}" else "",
                intent = launch,
            )
        }.getOrElse { t ->
            VoxDebugLog.e(TAG, "open_url failed: ${t.message}")
            Result(false, "Не удалось открыть URL: ${t.message}", intent = launch)
        }
    }

    fun buildIntent(spec: ViewUrlSpec): Intent =
        Intent(spec.action, Uri.parse(spec.url)).apply {
            if (spec.browsable) addCategory(CATEGORY_BROWSABLE)
            if (spec.newTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            spec.packageName?.let { setPackage(it) }
        }

    /**
     * Accepts full http(s) URLs or bare hosts like `example.com` / `www.example.com`.
     * Uses [java.net.URI] so unit tests do not need Android [Uri] stubs.
     */
    fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.contains("://") -> return null
            else -> "https://$trimmed"
        }
        val uri = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        if (!host.contains('.')) return null
        return withScheme
    }

    private const val TAG = "UrlOpener"
}
