package ru.vox.assistant.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import ru.vox.assistant.R
import ru.vox.assistant.data.ondevice.MediaPipeOnDeviceLlmEngine
import ru.vox.assistant.data.ondevice.OnDeviceModelStore
import ru.vox.assistant.i18n.VoxLocale
import ru.vox.core.llm.ExecutionModeLlmRouter
import ru.vox.core.llm.LlmConfig
import ru.vox.core.llm.LlmExecutionMode
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmProviderKind
import ru.vox.core.llm.OnDeviceGenerateOptions
import ru.vox.core.llm.OnDeviceLlmEngine
import ru.vox.core.llm.OnDeviceLlmProvider
import ru.vox.core.llm.OpenAiCompatibleProvider

object LlmFactory {
    @Volatile
    private var sharedEngine: OnDeviceLlmEngine? = null

    fun create(
        context: Context,
        config: LlmConfig,
        modelStore: OnDeviceModelStore? = null,
        engineOverride: OnDeviceLlmEngine? = null,
    ): LlmProvider {
        val appContext = context.applicationContext
        val store = modelStore
            ?: (appContext as? ru.vox.assistant.VoxApp)?.onDeviceModelStore
        val engine = engineOverride
            ?: sharedEngine
            ?: MediaPipeOnDeviceLlmEngine(appContext).also { sharedEngine = it }

        val localeTag = when (VoxLocale.agentLocale(appContext)) {
            ru.vox.core.agent.AgentLocale.RU -> "ru"
            ru.vox.core.agent.AgentLocale.EN -> "en"
        }
        val missingMessage = appContext.getString(R.string.on_device_llm_missing_model)
        val local = OnDeviceLlmProvider(
            engine = engine,
            modelPathProvider = { store?.activeModelPath() },
            optionsProvider = {
                OnDeviceGenerateOptions.sanitized(
                    maxTokens = config.localMaxTokens,
                    temperature = config.localTemperature.toFloat(),
                    contextLimit = store?.activeModelContextLimit(),
                )
            },
            localeTagProvider = { localeTag },
            missingModelMessage = { missingMessage },
        )

        val mode = LlmConfig.resolveExecutionMode(config)
        if (mode == LlmExecutionMode.LOCAL_ONLY || config.kind == LlmProviderKind.LOCAL) {
            return ExecutionModeLlmRouter(
                mode = LlmExecutionMode.LOCAL_ONLY,
                cloud = local,
                local = local,
                networkAvailable = { isNetworkAvailable(appContext) },
            )
        }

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

        return ExecutionModeLlmRouter(
            mode = mode,
            cloud = cloud,
            local = local,
            networkAvailable = { isNetworkAvailable(appContext) },
        )
    }

    fun sharedEngineOrNull(): OnDeviceLlmEngine? = sharedEngine

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
