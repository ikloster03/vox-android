package ru.vox.assistant.data.mediacleanup

import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** HyperOS Recents (`com.miui.home`) task-card fixtures for unit tests. */
object HyperOsRecentsFixtures {

    const val LAUNCHER = "com.miui.home"
    const val VLC = "org.videolan.vlc"
    const val YOUTUBE = "com.google.android.youtube"
    const val VOX = "ru.vox.assistant"

    fun twoAppRecents(
        firstPkg: String = VLC,
        firstLabel: String = "VLC",
        secondPkg: String = YOUTUBE,
        secondLabel: String = "YouTube",
    ): List<DistilledNode> = listOf(
        card(1, firstPkg, firstLabel, top = 400),
        dismiss(2, top = 420),
        card(3, secondPkg, secondLabel, top = 900),
        dismiss(4, top = 920),
        clearAll(5),
    )

    fun card(
        id: Int,
        pkg: String,
        label: String,
        top: Int = 400,
    ): DistilledNode = DistilledNode(
        id = id,
        text = label,
        desc = label,
        clickable = true,
        packageName = pkg,
        left = 80,
        top = top,
        right = 1000,
        bottom = top + 320,
    )

    fun dismiss(id: Int, top: Int = 420): DistilledNode = DistilledNode(
        id = id,
        desc = "Закрыть",
        viewId = "task_close",
        clickable = true,
        packageName = LAUNCHER,
        left = 920,
        top = top,
        right = 1040,
        bottom = top + 80,
    )

    fun clearAll(id: Int = 99): DistilledNode = DistilledNode(
        id = id,
        text = "Очистить всё",
        desc = "Clear all",
        viewId = "clear_all",
        clickable = true,
        packageName = LAUNCHER,
        left = 400,
        top = 2400,
        right = 800,
        bottom = 2520,
    )
}
