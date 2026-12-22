package ru.vox.assistant.data.actionmemory

import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeSlot
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.core.agent.ActionStepSpeechFormatter
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ScreenDistiller

/**
 * Buffers successful UI steps for the active user turn and persists a recipe on success.
 */
class ActionRecipeRecorder(
    private val store: ActionMemoryStore,
) {
    data class Buffer(
        val userQuery: String,
        val steps: MutableList<ActionRecipeStep> = mutableListOf(),
        val slots: MutableList<ActionRecipeSlot> = mutableListOf(),
        var packageName: String = "",
        var appLabel: String = "",
        var appVersionCode: Long = 0L,
        var interrupted: Boolean = false,
        var destructive: Boolean = false,
        var healRecipeId: String? = null,
    )

    private val active = AtomicReference<Buffer?>(null)

    fun begin(
        userQuery: String,
        healRecipeId: String? = null,
    ) {
        val q = userQuery.trim()
        if (q.isEmpty()) return
        active.set(
            Buffer(
                userQuery = q,
                destructive = ActionRecipeDestructivePolicy.isDestructiveQuery(q),
                healRecipeId = healRecipeId,
            ),
        )
        VoxDebugLog.i(LOG_TAG, "begin query=${q.take(80)} heal=$healRecipeId")
    }

    fun markInterrupted() {
        active.get()?.interrupted = true
        VoxDebugLog.i(LOG_TAG, "interrupted")
    }

    fun markDestructive() {
        active.get()?.destructive = true
    }

    fun clear() {
        active.set(null)
    }

    fun current(): Buffer? = active.get()

    fun onOpenApp(
        packageName: String,
        appLabel: String?,
        appVersionCode: Long,
        success: Boolean,
    ) {
        val buf = active.get() ?: return
        if (!success || buf.interrupted || buf.destructive) return
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        if (buf.packageName.isEmpty()) {
            buf.packageName = pkg
            buf.appLabel = appLabel?.trim().orEmpty().ifBlank { pkg }
            buf.appVersionCode = appVersionCode
        }
        val label = ActionStepSpeechFormatter.openApp(appLabel ?: pkg)
        buf.steps += ActionRecipeStep(
            ordinal = buf.steps.size,
            actionType = ACTION_OPEN_APP,
            humanLabel = label,
            selector = ru.vox.assistant.data.ActionNodeSelector(packageName = pkg),
            argValue = pkg,
        )
        VoxDebugLog.i(LOG_TAG, "step open_app pkg=$pkg")
    }

    fun onUiAction(
        action: String,
        node: ScreenDistiller.DistilledNode?,
        textArg: String?,
        success: Boolean,
    ) {
        val buf = active.get() ?: return
        if (!success || buf.interrupted || buf.destructive) return
        val act = action.trim().lowercase()
        if (act.isEmpty()) return
        if (ActionRecipeDestructivePolicy.isDestructiveStepLabel(act)) {
            buf.destructive = true
            return
        }

        val detection = ActionSlotParameterizer.detect(
            action = act,
            argText = textArg,
            userQuery = buf.userQuery,
            existingSlots = buf.slots,
        )
        buf.slots.clear()
        buf.slots.addAll(detection.slots)

        val selector = if (node != null && act != "navigate_back" && act != "back") {
            ActionNodeSelectorFactory.fromDistilled(node, act, typedText = textArg)
        } else {
            ru.vox.assistant.data.ActionNodeSelector(
                packageName = node?.packageName ?: buf.packageName.ifBlank { null },
            )
        }
        if (buf.packageName.isEmpty()) {
            selector.packageName?.let { buf.packageName = it }
        }

        val human = when (act) {
            "click" -> ActionStepSpeechFormatter.clickElement(
                selector.staticText ?: selector.desc,
            )
            "set_text" -> ActionStepSpeechFormatter.enterText(
                detection.slotName?.let { "{$it}" } ?: textArg,
            )
            "scroll" -> ActionStepSpeechFormatter.scroll()
            "navigate_back", "back" -> ActionStepSpeechFormatter.goBack()
            else -> ActionStepSpeechFormatter.forSpeech(act)
        }

        buf.steps += ActionRecipeStep(
            ordinal = buf.steps.size,
            actionType = act,
            humanLabel = human,
            selector = selector,
            slotName = detection.slotName,
            argValue = detection.literal,
        )
        VoxDebugLog.i(LOG_TAG, "step ui_action=$act slot=${detection.slotName}")
    }

    fun onToolUsed(toolName: String) {
        if (ActionRecipeDestructivePolicy.isDestructiveTool(toolName)) {
            markDestructive()
        }
    }

    /**
     * Persists or heals a recipe when the turn succeeded.
     * @return saved recipe or null when skipped
     */
    fun commitIfSuccessful(
        turnSuccess: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): ActionRecipe? {
        val buf = active.getAndSet(null) ?: return null
        if (!turnSuccess || buf.interrupted || buf.destructive) {
            VoxDebugLog.i(
                LOG_TAG,
                "skip persist success=$turnSuccess interrupted=${buf.interrupted} " +
                    "destructive=${buf.destructive}",
            )
            return null
        }
        if (buf.steps.isEmpty()) {
            VoxDebugLog.i(LOG_TAG, "skip persist — no UI steps")
            return null
        }
        val slotValues = buf.slots.mapNotNull { slot ->
            val example = slot.example ?: return@mapNotNull null
            slot.name to example
        }.toMap()
        val intentKey = ActionSlotParameterizer.buildIntentKey(buf.userQuery, slotValues)
            .ifBlank { normalizeTitleKey(buf.userQuery) }
        val title = humanTitle(buf.userQuery, buf.appLabel)
        val healId = buf.healRecipeId
        if (!healId.isNullOrBlank()) {
            val healed = store.heal(
                id = healId,
                steps = buf.steps.toList(),
                slots = buf.slots.toList(),
                intentKey = intentKey,
                packageName = buf.packageName,
                appLabel = buf.appLabel,
                appVersionCode = buf.appVersionCode,
                title = title,
                nowMs = nowMs,
            )
            VoxDebugLog.i(LOG_TAG, "heal id=$healId steps=${buf.steps.size}")
            return healed
        }

        val existing = store.list().firstOrNull {
            it.intentKey.equals(intentKey, ignoreCase = true) &&
                it.packageName.equals(buf.packageName, ignoreCase = true)
        }
        val recipe = ActionRecipe(
            id = existing?.id ?: UUID.randomUUID().toString(),
            title = existing?.title?.takeIf { it.isNotBlank() } ?: title,
            packageName = buf.packageName,
            appLabel = buf.appLabel.ifBlank { existing?.appLabel.orEmpty() },
            intentKey = intentKey,
            enabled = true,
            steps = buf.steps.toList(),
            slots = buf.slots.toList(),
            successCount = (existing?.successCount ?: 0) + 1,
            failCount = 0,
            appVersionCode = buf.appVersionCode,
            lastUsedAt = nowMs,
            createdAt = existing?.createdAt ?: nowMs,
            updatedAt = nowMs,
        )
        val saved = store.upsert(recipe, nowMs = nowMs)
        VoxDebugLog.i(LOG_TAG, "saved id=${saved.id} steps=${saved.steps.size}")
        return saved
    }

    private fun humanTitle(query: String, appLabel: String): String {
        val base = ActionStepSpeechFormatter.forSpeech(query, 48).ifBlank { "Сценарий" }
        return if (appLabel.isNotBlank() && !base.contains(appLabel, ignoreCase = true)) {
            "$base ($appLabel)"
        } else {
            base
        }
    }

    private fun normalizeTitleKey(query: String): String =
        query.trim().lowercase().replace(Regex("\\s+"), " ")

    companion object {
        const val LOG_TAG = "ActionMemory"
        const val ACTION_OPEN_APP = "open_app"
    }
}
