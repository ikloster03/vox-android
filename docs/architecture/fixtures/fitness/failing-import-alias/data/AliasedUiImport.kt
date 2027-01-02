package ru.vox.assistant.data.fixtures

import ru.vox.assistant.ui.assistant.ActionTransparencyCoordinator as Transparency

/**
 * Failing fixture: import alias must still resolve to the presentation FQN.
 */
class AliasedUiImport {
    fun touch(t: Transparency) = t
}
