package ru.vox.feature.a11y

/** Returns a release callback tied to this connection. */
interface AssistantServiceLifecycle {
    fun bindAssistant(): () -> Unit
}
