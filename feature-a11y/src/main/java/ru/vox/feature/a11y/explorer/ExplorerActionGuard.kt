package ru.vox.feature.a11y.explorer

import ru.vox.feature.a11y.vision.VisionSecurityGuard

/**
 * Pure policy: which accessibility elements may be tapped during read-only
 * App Explorer Mode. Never allows typing, toggles, passwords, sensitive
 * packages, mutating/destructive RU+EN keywords, foreign packages, or
 * system-bar / IME / launcher chrome.
 */
object ExplorerActionGuard {

    const val CODE_SENSITIVE_PACKAGE = "explorer_sensitive_package"
    const val CODE_PASSWORD = "explorer_password"
    const val CODE_EDITABLE = "explorer_editable"
    const val CODE_CHECKABLE = "explorer_checkable"
    const val CODE_MUTATING_KEYWORD = "explorer_mutating_keyword"
    const val CODE_NOT_INTERACTIVE = "explorer_not_interactive"
    const val CODE_WRONG_PACKAGE = "explorer_wrong_package"
    const val CODE_SYSTEM_BAR = "explorer_system_bar"
    const val CODE_FOREGROUND_MISMATCH = "explorer_foreground_mismatch"
    const val CODE_FOREIGN_WINDOW = "explorer_foreign_window"

    data class ElementProbe(
        val text: String? = null,
        val contentDescription: String? = null,
        val viewIdResourceName: String? = null,
        val className: String? = null,
        val packageName: String? = null,
        val isClickable: Boolean = false,
        val isEditable: Boolean = false,
        val isCheckable: Boolean = false,
        val isPassword: Boolean = false,
        val isScrollable: Boolean = false,
        val left: Int? = null,
        val top: Int? = null,
        val right: Int? = null,
        val bottom: Int? = null,
    )

    sealed class Decision {
        data object Allow : Decision()
        data class Block(val code: String, val reason: String) : Decision()
    }

    /**
     * Mutating / destructive keywords (RU + EN), matched as whole words or
     * substrings against lowercased text / contentDescription / viewId.
     */
    val MUTATING_KEYWORDS: Set<String> = setOf(
        // Send / submit / post
        "отправить", "send", "submit", "post", "publish", "опубликовать",
        "ответить", "reply", "переслать", "forward",
        // Pay / buy / order / transfer
        "оплатить", "купить", "заказать", "оформить", "перевести",
        "pay", "buy", "purchase", "order", "checkout", "transfer",
        "subscribe", "подписаться",
        // Delete / reset / logout / block
        "удалить", "очистить", "сбросить", "выйти", "заблокировать", "пожаловаться",
        "delete", "remove", "clear", "reset", "logout", "sign out", "log out",
        "uninstall", "block", "report", "archive", "архивировать",
        // Call / confirm / save / create
        "позвонить", "вызов", "call", "dial",
        "сохранить", "save", "применить", "apply",
        "подтвердить", "confirm",
        "создать", "create", "добавить", "add",
        "ok", "готово", "done",
    )

    /** Safe navigation labels that must remain allowed even if short. */
    private val SAFE_NAV_ALLOWLIST: Set<String> = setOf(
        "назад", "back", "вверх", "up",
        "меню", "menu", "ещё", "more", "еще",
        "вкладки", "tabs", "tab",
        "настройки", "settings", "параметры",
        "профиль", "profile", "аккаунт", "account",
        "поиск", "search", "главная", "home", "лента", "feed",
        "чаты", "chats", "сообщения", "messages",
        "избранное", "favorites", "bookmarks",
        "навигация", "navigation", "drawer",
    )

    private val LAUNCHER_PACKAGE_HINTS: Set<String> = setOf(
        "com.miui.home",
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.huawei.android.launcher",
        "com.sec.android.app.launcher",
        "com.oppo.launcher",
        "com.bbk.launcher2",
    )

    fun isSensitivePackage(packageName: String?): Boolean =
        VisionSecurityGuard.isSensitivePackage(packageName) ||
            VisionSecurityGuard.isSystemWindowPackage(packageName)

    fun isSystemUiOrImePackage(packageName: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty()) return false
        if (VisionSecurityGuard.isSystemWindowPackage(pkg)) return true
        if (pkg.startsWith("com.google.android.inputmethod")) return true
        if (pkg.startsWith("com.android.inputmethod")) return true
        if (pkg.contains("inputmethod") || pkg.contains(".ime") || pkg.endsWith(".keyboard")) {
            return true
        }
        return false
    }

    fun isLauncherPackage(packageName: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty()) return false
        if (pkg in LAUNCHER_PACKAGE_HINTS) return true
        return pkg.contains("launcher") || pkg.endsWith(".home")
    }

    fun isForeignPackage(packageName: String?, targetPackage: String): Boolean {
        if (packageName.isNullOrBlank()) return true
        return !packageName.equals(targetPackage, ignoreCase = true)
    }

    fun isInSystemBarBounds(
        top: Int?,
        bottom: Int?,
        statusBarBottomPx: Int = 0,
        navBarTopPx: Int = Int.MAX_VALUE,
    ): Boolean {
        if (top == null || bottom == null) return false
        if (bottom <= top) return true
        if (statusBarBottomPx > 0 && bottom <= statusBarBottomPx) return true
        if (navBarTopPx < Int.MAX_VALUE && top >= navBarTopPx) return true
        // Heuristic: ultra-thin strip at the very top of the screen (status bar icons).
        if (top <= 8 && bottom <= 120 && (bottom - top) <= 96) return true
        return false
    }

    fun canExplorePackage(packageName: String?): Decision {
        if (packageName.isNullOrBlank()) {
            return Decision.Block(CODE_SENSITIVE_PACKAGE, "empty package")
        }
        if (isSensitivePackage(packageName)) {
            return Decision.Block(
                CODE_SENSITIVE_PACKAGE,
                "sensitive or system package: $packageName",
            )
        }
        return Decision.Allow
    }

    /**
     * Full pre-click gate: foreground must be [targetPackage], node must belong to it,
     * and bounds must not sit in system chrome.
     */
    fun canClickInTarget(
        targetPackage: String,
        foregroundPackage: String?,
        element: ElementProbe,
        statusBarBottomPx: Int = 0,
        navBarTopPx: Int = Int.MAX_VALUE,
    ): Decision {
        if (isForeignPackage(foregroundPackage, targetPackage) ||
            isSystemUiOrImePackage(foregroundPackage) ||
            isLauncherPackage(foregroundPackage)
        ) {
            return Decision.Block(
                CODE_FOREGROUND_MISMATCH,
                "foreground=${foregroundPackage ?: "null"} target=$targetPackage",
            )
        }
        if (isForeignPackage(element.packageName, targetPackage) ||
            isSystemUiOrImePackage(element.packageName) ||
            isLauncherPackage(element.packageName)
        ) {
            return Decision.Block(
                CODE_WRONG_PACKAGE,
                "node=${element.packageName ?: "null"} target=$targetPackage",
            )
        }
        if (
            isInSystemBarBounds(
                top = element.top,
                bottom = element.bottom,
                statusBarBottomPx = statusBarBottomPx,
                navBarTopPx = navBarTopPx,
            )
        ) {
            return Decision.Block(CODE_SYSTEM_BAR, "bounds in system bar")
        }
        return evaluateTap(element, targetPackage)
    }

    fun evaluateTap(element: ElementProbe, targetPackage: String? = null): Decision {
        if (targetPackage != null) {
            if (isForeignPackage(element.packageName, targetPackage) ||
                isSystemUiOrImePackage(element.packageName) ||
                isLauncherPackage(element.packageName)
            ) {
                return Decision.Block(
                    CODE_WRONG_PACKAGE,
                    "node=${element.packageName ?: "null"} target=$targetPackage",
                )
            }
        } else if (isSensitivePackage(element.packageName) || isSystemUiOrImePackage(element.packageName)) {
            return Decision.Block(
                CODE_SENSITIVE_PACKAGE,
                "element package sensitive: ${element.packageName}",
            )
        }
        if (element.isPassword) {
            return Decision.Block(CODE_PASSWORD, "password field")
        }
        if (element.isEditable) {
            return Decision.Block(CODE_EDITABLE, "editable / set_text")
        }
        if (element.isCheckable) {
            return Decision.Block(CODE_CHECKABLE, "checkable toggle")
        }
        if (!element.isClickable && !looksLikeTabOrNav(element)) {
            return Decision.Block(CODE_NOT_INTERACTIVE, "not clickable")
        }
        if (isSensitivePackage(element.packageName)) {
            return Decision.Block(
                CODE_SENSITIVE_PACKAGE,
                "element package sensitive: ${element.packageName}",
            )
        }
        val haystack = buildHaystack(element)
        if (isSafeNavLabel(haystack)) {
            return Decision.Allow
        }
        val hit = firstMutatingKeyword(haystack)
        if (hit != null) {
            return Decision.Block(CODE_MUTATING_KEYWORD, "keyword=$hit")
        }
        return Decision.Allow
    }

    fun firstMutatingKeyword(haystack: String): String? {
        val lower = haystack.lowercase()
        if (lower.isBlank()) return null
        return MUTATING_KEYWORDS.firstOrNull { keyword ->
            when {
                keyword.contains(' ') -> lower.contains(keyword)
                keyword.length <= 2 -> Regex("""(^|[^a-zа-яё0-9])${Regex.escape(keyword)}([^a-zа-яё0-9]|$)""")
                    .containsMatchIn(lower)
                else -> lower.contains(keyword)
            }
        }
    }

    private fun buildHaystack(element: ElementProbe): String = listOfNotNull(
        element.text,
        element.contentDescription,
        element.viewIdResourceName?.substringAfterLast('/'),
        element.className?.substringAfterLast('.'),
    ).joinToString(" ")

    private fun isSafeNavLabel(haystack: String): Boolean {
        val tokens = haystack.lowercase()
            .split(Regex("""[\s|/_\-.,;:]+"""))
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false
        return tokens.all { it in SAFE_NAV_ALLOWLIST } ||
            tokens.any { it in SAFE_NAV_ALLOWLIST && tokens.size <= 3 }
    }

    private fun looksLikeTabOrNav(element: ElementProbe): Boolean {
        val cls = element.className?.substringAfterLast('.').orEmpty().lowercase()
        if (cls.contains("tab") || cls.contains("bottomnavigation") || cls.contains("navigationbar")) {
            return true
        }
        val id = element.viewIdResourceName?.substringAfterLast('/').orEmpty().lowercase()
        return id.contains("tab") || id.contains("nav") || id.contains("menu")
    }
}
