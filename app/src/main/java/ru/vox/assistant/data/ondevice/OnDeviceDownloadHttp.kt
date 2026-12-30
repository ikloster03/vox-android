package ru.vox.assistant.data.ondevice

import java.net.URI
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/**
 * Pure HTTP helpers for on-device model downloads: Hugging Face auth scoping and
 * localized gated-error messages. Safe to unit-test without Android.
 */
object OnDeviceDownloadHttp {

    const val HUGGINGFACE_HOST = "huggingface.co"

    fun isHuggingFaceHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val normalized = host.trim().lowercase().trimEnd('.')
        return normalized == HUGGINGFACE_HOST || normalized.endsWith(".$HUGGINGFACE_HOST")
    }

    fun isHuggingFaceUrl(url: String): Boolean {
        val httpUrl = url.toHttpUrlOrNull()
        if (httpUrl != null) return isHuggingFaceHost(httpUrl.host)
        return runCatching { isHuggingFaceHost(URI(url).host) }.getOrDefault(false)
    }

    /**
     * Returns `Authorization: Bearer <token>` only for huggingface.co when [token] is non-blank.
     * Never attach this header for CDN / other hosts — OkHttp also strips Authorization on
     * cross-host redirects, which unit tests verify with MockWebServer.
     */
    fun authorizationHeader(url: String, token: String): Pair<String, String>? {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return null
        if (!isHuggingFaceUrl(url)) return null
        return "Authorization" to "Bearer $trimmed"
    }

    fun buildGetRequest(url: String, token: String): Request {
        val builder = Request.Builder().url(url).get()
        authorizationHeader(url, token)?.let { (name, value) ->
            builder.header(name, value)
        }
        return builder.build()
    }

    fun httpErrorMessage(code: Int, isRu: Boolean): String = when (code) {
        401, 403 -> gatedAuthRequiredMessage(code, isRu)
        else -> if (isRu) "Ошибка загрузки (HTTP $code)" else "Download failed (HTTP $code)"
    }

    fun gatedAuthRequiredMessage(code: Int, isRu: Boolean): String =
        if (isRu) {
            "Нужен токен Hugging Face и принятие лицензии модели (HTTP $code)"
        } else {
            "Requires a Hugging Face token and accepted model license (HTTP $code)"
        }
}
