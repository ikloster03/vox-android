package ru.vox.assistant.data.scenarios

import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers as V
import ru.vox.feature.a11y.ClickOcclusionPolicy
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode
import ru.vox.feature.a11y.ToggleSetPolicy

/** Per-app knowledge for starting playback in a media scenario. */
data class MediaStartStrategy(
    val name: String,
    /** Library / home / feed tabs in order of preference. */
    val tabs: List<String>,
    val playIds: List<String> = emptyList(),
    val itemIds: List<String> = emptyList(),
    val itemHints: List<String> = emptyList(),
    val pauseIds: List<String> = emptyList(),
) {
    fun playControl(nodes: List<DistilledNode>): DistilledNode? =
        nodes.firstOrNull { n ->
            safe(n) && V.mediaPauseControl(listOf(n)) == null &&
                playIds.any { V.viewId(n) == it || V.viewId(n).endsWith("_$it") }
        } ?: V.playControl(nodes)

    fun pauseControl(nodes: List<DistilledNode>): DistilledNode? =
        V.mediaPauseControl(nodes) ?: nodes.firstOrNull { n ->
            pauseIds.any { V.viewId(n) == it } && V.labels(n).none { l -> V.isPlayLabel(l) }
        }

    fun tab(nodes: List<DistilledNode>, skip: Set<String> = emptySet()): DistilledNode? {
        for (word in tabs) {
            if (word in skip) continue
            val hits = nodes.filter { n ->
                safe(n) && !ToggleSetPolicy.isToggleLike(n) && !n.editable &&
                    V.labels(n).any { l -> V.tabHead(l) == word }
            }
            val hit = hits.firstOrNull { it.clickable || ClickOcclusionPolicy.isNavigationTab(it) }
                ?: hits.firstOrNull()
            if (hit != null && !V.isTabSelected(hit)) return hit
        }
        return null
    }

    fun tabKey(node: DistilledNode): String = V.labels(node).map(V::tabHead).firstOrNull { it in tabs }.orEmpty()

    /** First track, video, Shorts or audiobook entry on screen. */
    fun playableItem(nodes: List<DistilledNode>): DistilledNode? {
        val height = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
        val width = nodes.maxOfOrNull { it.right ?: 0 } ?: 0
        val candidates = nodes.filter { n ->
            safe(n) && !n.editable && !n.scrollable && !ToggleSetPolicy.isToggleLike(n) &&
                !ClickOcclusionPolicy.isNavigationTab(n) && !ClickOcclusionPolicy.looksLikeFab(n) &&
                V.labels(n).none { l -> V.tabHead(l) in tabs || EXCLUDED.any { l.contains(it) } } &&
                EXCLUDED_IDS.none { V.viewId(n).contains(it) }
        }
        val byId = candidates.filter { n ->
            val id = V.viewId(n)
            val w = (n.right ?: 0) - (n.left ?: 0)
            val h = (n.bottom ?: 0) - (n.top ?: 0)
            itemIds.any { id == it || (it != "container" && id.contains(it)) } &&
                (n.clickable || V.labels(n).isNotEmpty()) && h >= 80 && w * 4 >= width
        }
        byId.minByOrNull { it.top ?: 0 }?.let { return it }

        val clickable = candidates.filter { it.clickable && V.labels(it).isNotEmpty() }
        val hints = itemHints + GENERIC_HINTS
        clickable.filter { n ->
            val h = V.hay(n)
            DURATION.containsMatchIn(h) || hints.any { h.contains(it) } ||
                GENERIC_ITEM_IDS.any { V.viewId(n).contains(it) }
        }.minByOrNull { it.top ?: 0 }?.let { return it }

        // A wide content row or card in the body of the screen.
        if (height <= 0 || width <= 0) return null
        return clickable.filter { n ->
            val top = n.top ?: return@filter false
            val w = (n.right ?: 0) - (n.left ?: 0)
            val h = (n.bottom ?: 0) - top
            top > height / 8 && top < height * 4 / 5 && w * 10 >= width * 4 && h >= 120 &&
                V.label(n).length >= 3
        }.minByOrNull { it.top ?: 0 }
    }

    private fun safe(n: DistilledNode) = !V.isForbidden(n) && !V.isDeleteControl(n)

    companion object {
        val GENERIC = MediaStartStrategy(
            name = "generic",
            tabs = listOf(
                "библиотека", "library", "коллекция", "collection", "главная", "home", "лента", "feed",
                "музыка", "music", "видео", "video", "аудио", "audio", "треки", "tracks", "песни", "songs",
                "аудиокниги", "audiobooks", "shorts", "моя медиатека", "медиатека",
            ),
        )

        private val VLC_COMMON_PLAY = listOf("fab", "play_pause", "header_play_pause", "fab_play", "play_all")
        private val VLC_ITEMS = listOf("container", "media_cover", "ml_item", "audio_item", "video_item")

        fun forApp(packageName: String, categoryId: String): MediaStartStrategy =
            when (packageName.lowercase()) {
                "org.videolan.vlc", "org.videolan.vlc.debug" -> {
                    val video = categoryId.contains("video")
                    MediaStartStrategy(
                        name = if (video) "vlc_video" else "vlc_audio",
                        tabs = if (video) listOf("видео", "video") else listOf("аудио", "audio", "треки", "tracks", "песни", "songs"),
                        playIds = VLC_COMMON_PLAY,
                        itemIds = VLC_ITEMS,
                        itemHints = listOf(".mp3", ".flac", ".m4a", ".mp4", ".mkv", ".avi", ".webm"),
                    )
                }
                "ru.yandex.music" -> MediaStartStrategy(
                    name = "yandex_music",
                    tabs = listOf("главная", "home", "коллекция", "collection", "мне нравится", "favorites"),
                    playIds = listOf("play_pause", "play_button", "vibe_play", "play_pause_button", "control_play_pause"),
                    itemIds = listOf("track_item", "track_container", "item_track", "track_title", "playlist_item"),
                    itemHints = listOf("моя волна", "my vibe", "трек", "альбом", "плейлист"),
                )
                "com.google.android.youtube" -> MediaStartStrategy(
                    name = "youtube",
                    tabs = listOf("главная", "home", "shorts", "подписки", "subscriptions"),
                    playIds = listOf("player_control_play_pause_replay_button", "floaty_play_pause_button"),
                    itemIds = listOf("thumbnail", "reel_item", "video_item"),
                    itemHints = listOf("просмотр", "views", "shorts", "воспроизвести видео", "play video"),
                )
                else -> when {
                    categoryId == "audiobooks" -> GENERIC.copy(
                        name = "audiobook",
                        tabs = listOf("библиотека", "library", "мои книги", "my books", "аудиокниги", "audiobooks") +
                            GENERIC.tabs,
                        itemHints = listOf("глава", "chapter", "аудиокнига", "audiobook", "книга", "book"),
                    )
                    else -> GENERIC
                }
            }

        private val DURATION = Regex("""\b\d{1,2}:\d{2}\b|\d+\s*(мин|min|час|hour|сек|sec)""")
        private val GENERIC_HINTS = listOf("трек", "track", "песня", "song", "эпизод", "episode", "глава", "chapter")
        private val GENERIC_ITEM_IDS = listOf("track", "song", "video", "media_item", "episode", "book_item")
        private val EXCLUDED = listOf(
            "поиск", "search", "настройк", "settings", "меню", "menu", "ещё", "еще", "more", "реклама",
            "advert", "sponsored", "профиль", "profile", "аккаунт", "account", "уведомлен", "notification",
            "создать", "create", "скачать", "download", "премиум", "premium", "плюс", "нравится", "like",
            "комментар", "comment", "закрыть", "close", "назад", "back", "фильтр", "filter", "сортир", "sort",
        )
        private val EXCLUDED_IDS = listOf(
            "search", "menu", "settings", "overflow", "more", "toolbar", "avatar", "profile", "close",
            "back", "like", "ad_", "banner", "notification",
        )
    }
}
