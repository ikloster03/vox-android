package ru.vox.assistant.data.mediacleanup

import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** HyperOS Control Center media player hosted by `miui.systemui.plugin`. */
object ControlCenterFixtures {
    private const val HOST = "miui.systemui.plugin"

    fun hyperOsMedia(playing: Boolean, title: String): List<DistilledNode> = listOf(
        MediaShadeFixtures.node(1, HOST, desc = "Wi-Fi"),
        MediaShadeFixtures.node(2, HOST, text = title, viewId = "media_title", clickable = false),
        MediaShadeFixtures.node(3, HOST, desc = "Предыдущий", viewId = "action_prev"),
        MediaShadeFixtures.node(4, HOST, desc = if (playing) "Пауза" else "Воспроизвести", viewId = "action2"),
        MediaShadeFixtures.node(5, HOST, desc = "Следующий", viewId = "action_next"),
    )
}
