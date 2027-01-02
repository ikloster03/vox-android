package ru.vox.assistant.data.fixtures

import ru.vox.assistant.ui.navigation.VoxNavigation

/**
 * Failing fixture: a new data→ui import that is not in the reviewed baseline.
 * Must fail even while other legacy data→ui pairs remain baselined.
 */
class NewBadImport {
    fun touch(nav: VoxNavigation) = nav
}
