package ru.vox.feature.a11y.explorer

import ru.vox.feature.a11y.vision.VisionSecurityGuard

/**
 * Pure policy: which accessibility elements may be tapped during read-only
 * App Explorer Mode. Never allows typing, toggles, passwords, sensitive
 * packages, or mutating/destructive RU+EN keywords.
 */
object ExplorerActionGuard {

    const val CODE_SENSITIVE_PACKAGE = "explorer_sensitive_package"
    const val CODE_PASSWORD = "explorer_password"
    const val CODE_EDITABLE = "explorer_editable"
    const val CODE_CHECKABLE = "explorer_checkable"
    const val CODE_MUTATING_KEYWORD = "explorer_mutating_keyword"
    const val CODE_NOT_INTERACTIVE = "explorer_not_interactive"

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

    fun isSensitivePackage(packageName: String?): Boolean =
        VisionSecurityGuard.isSensitivePackage(packageName) ||
            VisionSecurityGuard.isSystemWindowPackage(packageName)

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

    fun evaluateTap(element: ElementProbe): Decision {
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
