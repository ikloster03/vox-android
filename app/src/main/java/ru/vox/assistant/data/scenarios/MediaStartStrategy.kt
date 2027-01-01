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
    /** Sub-tabs opened after the main tab, e.g. VLC Audio → Tracks. */
    val subTabs: List<String> = emptyList(),
) {
    val isVlc: Boolean get() = name.startsWith("vlc_")
    val isYandexMusic: Boolean get() = name == "yandex_music"

    fun playControl(nodes: List<DistilledNode>): DistilledNode? =
        nodes.firstOrNull { n ->
            safe(n) && V.mediaPauseControl(listOf(n)) == null &&
                playIds.any { V.viewId(n) == it || V.viewId(n).endsWith("_$it") }
        } ?: V.playControl(nodes)

    fun pauseControl(nodes: List<DistilledNode>): DistilledNode? =
        V.mediaPauseControl(nodes) ?: nodes.firstOrNull { n ->
            pauseIds.any { V.viewId(n) == it } && V.labels(n).none { l -> V.isPlayLabel(l) }
        } ?: if (isYandexMusic || isVlc) {
            nodes.firstOrNull { n ->
                V.labels(n).any { l -> PAUSE_HINTS.any { l.startsWith(it) || l.endsWith(" $it") } }
            }
        } else {
            null
        }

    /** Tab named by one of [words], whether or not it is selected. */
    fun findTab(nodes: List<DistilledNode>, words: Collection<String>): DistilledNode? {
        for (word in words) {
            val hits = nodes.filter { n ->
                safe(n) && !ToggleSetPolicy.isToggleLike(n) && !n.editable &&
                    V.labels(n).any { l -> V.tabHead(l) == word }
            }
            (hits.firstOrNull { it.clickable || ClickOcclusionPolicy.isNavigationTab(it) } ?: hits.firstOrNull())
                ?.let { return it }
        }
        return null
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
                V.labels(n).none { l -> V.tabHead(l) in tabs || V.tabHead(l) in subTabs || V.tabHead(l) in VLC_CHROME || EXCLUDED.any { l.contains(it) } } &&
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

    /** VLC shows an empty-library message instead of items. */
    fun isEmptyLibrary(nodes: List<DistilledNode>): Boolean = isVlc && nodes.any { n ->
        V.viewId(n) in EMPTY_IDS || V.labels(n).any { l -> EMPTY_LIBRARY.any { l.contains(it) } }
    }

    /** Onboarding or permission screen shown by VLC before its library. */
    fun isOnboarding(nodes: List<DistilledNode>): Boolean {
        if (!isVlc || findTab(nodes, tabs) != null) return false
        return nodes.any { n ->
            val id = V.viewId(n)
            id.contains("onboarding") || id.contains("permission") ||
                V.labels(n).any { l -> ONBOARDING.any { l.contains(it) } }
        }
    }

    /** Permission wall with no readable library list (distinct from a confirmed empty library). */
    fun isPermissionWall(nodes: List<DistilledNode>): Boolean {
        if (!isVlc) return false
        val permission = nodes.any { n ->
            V.viewId(n).contains("permission") || V.labels(n).any { l -> PERMISSION.any { l.contains(it) } }
        }
        if (!permission) return false
        // Grant/deny buttons must not count as a media library.
        return !isEmptyLibrary(nodes) && findTab(nodes, tabs) == null && playControl(nodes) == null
    }

    /** Control that skips onboarding without granting any permission. */
    fun skipOnboarding(nodes: List<DistilledNode>): DistilledNode? {
        val permission = nodes.any { n ->
            V.viewId(n).contains("permission") || V.labels(n).any { l -> PERMISSION.any { l.contains(it) } }
        }
        val words = if (permission) DECLINE else DECLINE + ADVANCE
        return nodes.firstOrNull { n ->
            safe(n) && n.checked == null && V.labels(n).any { V.tabHead(it) in words } &&
                V.labels(n).none { l -> GRANT.any { l.contains(it) } }
        }
    }

    /** «Моя волна» play control on the Yandex Music home screen. */
    fun vibeControl(nodes: List<DistilledNode>): DistilledNode? {
        if (!isYandexMusic) return null
        nodes.firstOrNull { n ->
            safe(n) && V.viewId(n).let { id -> (id.contains("vibe") || id.contains("wave")) && id.contains("play") }
        }?.let { return it }
        val title = nodes.firstOrNull { n -> safe(n) && V.labels(n).any { l -> VIBE.any { l.contains(it) } } }
            ?: return null
        val near = nodes.filter { n ->
            safe(n) && n.id != title.id && V.playControl(listOf(n)) != null &&
                kotlin.math.abs((n.top ?: 0) - (title.top ?: 0)) < 600
        }.minByOrNull { kotlin.math.abs((it.top ?: 0) - (title.top ?: 0)) }
        return near ?: title.takeIf { it.clickable }
    }

    /** Mini-player toggle at the bottom of the screen. */
    fun miniPlayerToggle(nodes: List<DistilledNode>): DistilledNode? {
        val height = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
        return nodes.firstOrNull { n ->
            val id = V.viewId(n)
            safe(n) && (id.contains("play_pause") || id.contains("playpause") || id.contains("mini_player")) &&
                (height <= 0 || (n.top ?: 0) > height / 2)
        }
    }

    /**
     * Real playback walls only — after a failed start attempt.
     * Matches whole-word / exact labels on actionable controls; never substrings
     * inside track or playlist titles, and never Plus/subscription banners alone.
     */
    fun playbackBlockerReason(nodes: List<DistilledNode>): String? {
        fun actionableWall(words: Collection<String>): Boolean =
            nodes.any { n ->
                // Login/subscribe walls are often on FORBIDDEN click targets — still count as walls.
                n.clickable && !V.isDeleteControl(n) && !isTrackOrPlaylistTitle(n) &&
                    V.labels(n).any { l -> wholeWordHit(V.tabHead(l), words) }
            }
        return when {
            actionableWall(LOGIN_EXACT) -> "media_login_required"
            actionableWall(PAYWALL_EXACT) -> "media_paywall"
            actionableWall(ONBOARDING_EXACT) -> "media_onboarding"
            actionableWall(NO_NETWORK_EXACT) -> "media_no_network"
            else -> null
        }
    }

    private fun isTrackOrPlaylistTitle(n: DistilledNode): Boolean {
        val id = V.viewId(n)
        if (itemIds.any { id.contains(it) }) return true
        if (id.contains("title") || id.contains("track") || id.contains("playlist") ||
            id.contains("album") || id.contains("song")
        ) {
            return true
        }
        return V.labels(n).any { l -> itemHints.any { h -> l.contains(h) } && !n.clickable }
    }

    private fun wholeWordHit(label: String, words: Collection<String>): Boolean {
        if (label.isEmpty()) return false
        return words.any { w ->
            label == w || label.startsWith("$w ") || label.endsWith(" $w") ||
                label.contains(" $w ")
        }
    }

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
        private val VLC_ITEMS = listOf("container", "media_cover", "ml_item", "audio_item", "video_item", "ml_item_title")
        private val VLC_CHROME = setOf(
            "исполнители", "artists", "альбомы", "albums", "жанры", "genres", "обзор", "browse",
            "плейлисты", "playlists", "еще", "more", "аудио", "audio", "видео", "video",
        )

        fun forApp(packageName: String, categoryId: String): MediaStartStrategy =
            when (packageName.lowercase()) {
                "org.videolan.vlc", "org.videolan.vlc.debug" -> {
                    val video = categoryId.contains("video")
                    MediaStartStrategy(
                        name = if (video) "vlc_video" else "vlc_audio",
                        tabs = if (video) listOf("видео", "video", "videos") else listOf("аудио", "audio"),
                        subTabs = if (video) emptyList() else listOf("треки", "tracks", "песни", "songs"),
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


        private val PAUSE_HINTS = listOf("пауза", "приостановить", "поставить на паузу", "pause")
        private val VIBE = listOf("моя волна", "my vibe", "my wave")
        private val EMPTY_IDS = setOf("empty_view", "empty_list_view", "no_media", "empty_text")
        private val EMPTY_LIBRARY = listOf(
            "нет медиа", "медиафайлы не найдены", "медиа не найдены", "нет файлов", "файлы не найдены",
            "ничего не найдено", "список пуст", "no media", "media not found", "no files", "nothing to play",
            "empty library", "нет видео", "нет аудио",
        )
        private val ONBOARDING = listOf(
            "добро пожаловать", "welcome", "разрешени", "permission", "доступ к файлам", "доступ к медиа",
            "storage access", "file access", "media access", "access to your files",
        )
        private val PERMISSION = listOf("разрешени", "permission", "доступ", "access")
        private val DECLINE = setOf("пропустить", "skip", "не сейчас", "not now", "позже", "later", "отмена", "cancel")
        private val ADVANCE = setOf("далее", "next", "готово", "done", "завершить", "finish")
        private val GRANT = listOf("разрешить", "предоставить", "allow", "grant")
        /** Exact / whole-word labels on actionable controls — never loose substrings. */
        private val LOGIN_EXACT = listOf(
            "войти", "войти в аккаунт", "авторизация", "логин", "login", "sign in", "log in",
            "sign up", "зарегистрироваться",
        )
        private val PAYWALL_EXACT = listOf(
            "оформить подписку", "купить подписку", "subscribe", "try premium",
            "попробовать premium", "попробовать премиум", "purchase", "купить plus",
        )
        private val ONBOARDING_EXACT = listOf(
            "добро пожаловать", "welcome", "выберите интересы", "choose your interests",
            "разрешить доступ", "allow access", "grant permission",
        )
        private val NO_NETWORK_EXACT = listOf(
            "нет сети", "нет интернета", "проверьте соединение", "no internet", "no network",
            "offline", "без сети", "connection error", "ошибка сети",
        )
    }
}
