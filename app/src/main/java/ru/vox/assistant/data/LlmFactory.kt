package ru.vox.assistant.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import ru.vox.core.llm.FallbackLlmRouter
import ru.vox.core.llm.LlmConfig
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmProviderKind
import ru.vox.core.llm.LocalLlmStubProvider
import ru.vox.core.llm.OpenAiCompatibleProvider

object LlmFactory {
    fun create(context: Context, config: LlmConfig): LlmProvider {
        val local = LocalLlmStubProvider()
        val cloud = when (config.kind) {
            LlmProviderKind.LOCAL -> local
            LlmProviderKind.DEEPSEEK -> OpenAiCompatibleProvider(
                config = config.copy(
                    baseUrl = config.baseUrl.ifBlank { LlmConfig.DEFAULT_DEEPSEEK_BASE_URL },
                    model = config.model.ifBlank { LlmConfig.DEFAULT_DEEPSEEK_MODEL },
                ),
                providerId = "deepseek",
            )
            LlmProviderKind.CUSTOM_OPENAI -> OpenAiCompatibleProvider(
                config = config,
                providerId = "custom-openai",
            )
        }

        if (config.kind == LlmProviderKind.LOCAL) {
            return local
        }

        return FallbackLlmRouter(
            primary = cloud,
            fallback = local,
            offlineFallbackEnabled = config.offlineFallbackEnabled,
            networkAvailable = { isNetworkAvailable(context) },
        )
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
