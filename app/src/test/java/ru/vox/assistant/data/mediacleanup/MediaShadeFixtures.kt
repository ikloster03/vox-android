package ru.vox.assistant.data.mediacleanup

import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** Shade / mini-player node fixtures for YouTube, VLC, Ya.Music, audiobook, unknown-app. */
object MediaShadeFixtures {

    const val YOUTUBE = "com.google.android.youtube"
    const val VLC = "org.videolan.vlc"
    const val YA_MUSIC = "ru.yandex.music"
    const val AUDIOBOOK = "com.audible.application"
    const val UNKNOWN_VIDEO = "com.example.unknown.video"

    fun youtubeShade(playing: Boolean = true): List<DistilledNode> = listOf(
        node(1, YOUTUBE, text = "Never Gonna Give You Up", desc = null),
        if (playing) {
            node(2, YOUTUBE, desc = "Pause", viewId = "com.android.systemui:id/action0")
        } else {
            node(2, YOUTUBE, desc = "Play", viewId = "com.android.systemui:id/action0")
        },
        node(3, YOUTUBE, desc = "Next", viewId = "com.android.systemui:id/action1"),
    )

    fun youtubeMiniplayer(): List<DistilledNode> = listOf(
        node(1, YOUTUBE, text = "Video title"),
        node(
            2,
            YOUTUBE,
            desc = "Close miniplayer",
            viewId = "com.google.android.youtube:id/modern_miniplayer_close",
            clickable = true,
        ),
        node(3, YOUTUBE, desc = "Pause", clickable = true),
    )

    fun vlcShade(playing: Boolean = true): List<DistilledNode> = listOf(
        node(1, VLC, text = "movie.mkv"),
        if (playing) {
            node(2, VLC, desc = "Pause", viewId = "org.videolan.vlc:id/media_pause")
        } else {
            node(2, VLC, desc = "Play", viewId = "org.videolan.vlc:id/media_play")
        },
        node(3, VLC, desc = "Next", viewId = "org.videolan.vlc:id/media_next"),
    )

    fun vlcPipPlayer(): List<DistilledNode> = listOf(
        node(1, VLC, text = "movie.mkv"),
        node(2, VLC, desc = "Close", viewId = "org.videolan.vlc:id/close", clickable = true),
        node(3, VLC, desc = "Pause", clickable = true),
    )

    fun yaMusicShade(playing: Boolean = true): List<DistilledNode> = listOf(
        node(1, YA_MUSIC, text = "Track", desc = "Artist"),
        if (playing) {
            node(2, YA_MUSIC, desc = "Пауза", viewId = "ru.yandex.music:id/pause")
        } else {
            node(2, YA_MUSIC, desc = "Воспроизвести", viewId = "ru.yandex.music:id/play")
        },
        node(3, YA_MUSIC, desc = "Следующий", viewId = "ru.yandex.music:id/next"),
    )

    fun audiobookShade(playing: Boolean = true): List<DistilledNode> = listOf(
        node(1, AUDIOBOOK, text = "Chapter 3"),
        if (playing) {
            node(2, AUDIOBOOK, desc = "Pause", viewId = "com.audible.application:id/pause")
        } else {
            node(2, AUDIOBOOK, desc = "Play", viewId = "com.audible.application:id/play")
        },
        node(3, AUDIOBOOK, desc = "Next", viewId = "com.audible.application:id/skip_next"),
    )

    fun unknownAppVideoShade(playing: Boolean = true): List<DistilledNode> = listOf(
        node(1, UNKNOWN_VIDEO, text = "clip.mp4"),
        if (playing) {
            node(2, UNKNOWN_VIDEO, desc = "Pause", viewId = "$UNKNOWN_VIDEO:id/btn_pause")
        } else {
            node(2, UNKNOWN_VIDEO, desc = "Play", viewId = "$UNKNOWN_VIDEO:id/btn_play")
        },
    )

    fun node(
        id: Int,
        pkg: String,
        text: String? = null,
        desc: String? = null,
        viewId: String? = null,
        clickable: Boolean = true,
    ): DistilledNode = DistilledNode(
        id = id,
        text = text,
        desc = desc,
        viewId = viewId,
        clickable = clickable,
        packageName = pkg,
        left = 40,
        top = 100 + id * 80,
        right = 900,
        bottom = 160 + id * 80,
    )
}
