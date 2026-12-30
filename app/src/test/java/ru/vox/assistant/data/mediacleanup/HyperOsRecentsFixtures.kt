package ru.vox.assistant.data.mediacleanup

import ru.vox.feature.a11y.RecentsAction
import ru.vox.feature.a11y.RecentsNode
import ru.vox.feature.a11y.RecentsSnapshot

/**
 * HyperOS Recents (`com.miui.home`) two-column task grid. Every node belongs to
 * the launcher; apps are identified only by their visible label.
 */
object HyperOsRecentsFixtures {

    const val LAUNCHER = "com.miui.home"
    const val VLC = "org.videolan.vlc"
    const val YOUTUBE = "com.google.android.youtube"
    const val CLOCK = "com.android.deskclock"
    const val VOX = "ru.vox.assistant"
    const val W = 1220
    const val H = 2712
    const val DISMISS_ACTION = 0x7f0a0001

    enum class Dismiss { SWIPE_ONLY, ACTION, CLOSE_BUTTON }

    val LABELS = mapOf(VLC to "VLC", YOUTUBE to "YouTube", CLOCK to "Часы", VOX to "Vox")

    fun label(pkg: String): String = LABELS[pkg] ?: pkg.substringAfterLast('.')

    fun snapshot(packages: List<String>, dismiss: Dismiss = Dismiss.SWIPE_ONLY): RecentsSnapshot {
        val nodes = mutableListOf<RecentsNode>()
        fun add(node: (Int) -> RecentsNode): Int {
            val id = nodes.size + 1
            nodes += node(id)
            return id
        }
        val root = add { n(it, null, "recents_container", 0, 0, W, H) }
        val list = add { n(it, root, "recents_view", 0, 200, W, 2400).copy(scrollable = true) }
        if (packages.isEmpty()) {
            add { n(it, root, "empty_view", 300, 1200, 900, 1300).copy(text = "Нет недавних приложений") }
        }
        packages.forEachIndexed { i, pkg ->
            val left = if (i % 2 == 0) 60 else 640
            val top = 300 + (i / 2) * 1000
            val name = label(pkg)
            val actions = if (dismiss == Dismiss.ACTION) {
                listOf(RecentsAction(DISMISS_ACTION, "Закрыть"))
            } else {
                emptyList()
            }
            val card = add {
                n(it, list, "task_view_wrapper", left, top, left + 520, top + 950).copy(
                    desc = "$name, не заблокировано",
                    clickable = true,
                    actions = actions,
                )
            }
            val header = add { n(it, card, "task_view_header", left, top, left + 520, top + 120) }
            add { n(it, header, "title", left + 120, top + 20, left + 400, top + 100).copy(text = name) }
            add { n(it, card, "task_view_thumbnail", left, top + 120, left + 520, top + 950) }
            if (dismiss == Dismiss.CLOSE_BUTTON) {
                add {
                    n(it, header, "task_close", left + 420, top + 20, left + 500, top + 100)
                        .copy(desc = "Закрыть", clickable = true)
                }
            }
        }
        add {
            n(it, root, "clearAnimView", 510, 2450, 710, 2650)
                .copy(desc = "Очистить всё", clickable = true)
        }
        return RecentsSnapshot(LAUNCHER, nodes, W, H)
    }

    fun homeScreen(): RecentsSnapshot = RecentsSnapshot(
        LAUNCHER,
        listOf(
            n(1, null, "workspace", 0, 0, W, H),
            n(2, 1, "icon_title", 100, 400, 300, 600).copy(text = "VLC", clickable = true),
        ),
        W,
        H,
    )

    private fun n(id: Int, parent: Int?, viewId: String, l: Int, t: Int, r: Int, b: Int) = RecentsNode(
        id = id,
        parentId = parent,
        viewId = viewId,
        cls = "FrameLayout",
        hostPackage = LAUNCHER,
        left = l,
        top = t,
        right = r,
        bottom = b,
    )
}
