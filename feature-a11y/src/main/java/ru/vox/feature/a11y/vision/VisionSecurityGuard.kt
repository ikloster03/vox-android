package ru.vox.feature.a11y.vision

import android.accessibilityservice.AccessibilityService

/**
 * Pure policy for Secure Vision: opt-in, per-turn cap, password/autofill UI,
 * banking/password-manager packages, and system/lock windows.
 *
 * Evaluate API uses [NodeProbe] so unit tests do not need AccessibilityNodeInfo.
 */
object VisionSecurityGuard {
    const val MAX_CALLS_PER_TURN = 3

    const val CODE_VISION_DISABLED = "vision_disabled"
    const val CODE_BLOCKED_SENSITIVE_UI = "blocked_sensitive_ui"
    const val CODE_BLOCKED_SENSITIVE_PACKAGE = "blocked_sensitive_package"
    const val CODE_BLOCKED_SYSTEM_WINDOW = "blocked_system_window"
    const val CODE_BLOCKED_SECURE_WINDOW = "blocked_secure_window"
    const val CODE_VISION_CAP_EXCEEDED = "vision_cap_exceeded"
    const val CODE_SCREENSHOT_FAILED = "screenshot_failed"

    /**
     * android.text.InputType bits mirrored numerically so tests stay JVM-pure
     * if framework constants are unavailable.
     */
    const val TYPE_MASK_CLASS = 0x0000000f
    const val TYPE_MASK_VARIATION = 0x00000ff0
    const val TYPE_CLASS_TEXT = 0x00000001
    const val TYPE_CLASS_NUMBER = 0x00000002
    const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0
    const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010

    data class NodeProbe(
        val isPassword: Boolean = false,
        val inputType: Int = 0,
        val autofillHints: List<String> = emptyList(),
        val packageName: String? = null,
    )

    sealed class Decision {
        data object Allow : Decision()
        data class Block(
            val code: String,
            val messageRu: String,
            val messageEn: String,
        ) : Decision() {
            fun message(localeIsRu: Boolean): String = if (localeIsRu) messageRu else messageEn
        }
    }

    /**
     * Built-in denylist of banking/payment/password-manager/2FA packages (lowercase).
     * SystemUI / keyguard live in [SYSTEM_WINDOW_PACKAGES] and map to
     * [CODE_BLOCKED_SYSTEM_WINDOW] rather than sensitive-package.
     */
    val SENSITIVE_PACKAGE_DENYLIST: Set<String> = setOf(
        // RU banking / payments
        "ru.sberbankmobile",
        "ru.sberbank.sberbankid",
        "com.idamob.tinkoff.android",
        "ru.tinkoff.mvno",
        "ru.vtb24.mobilebanking.android",
        "ru.alfabank.mobile.android",
        "ru.alfabank.oavdo.amc",
        "ru.yoo.money",
        "ru.yoomoney.app",
        "ru.gazprombank.android.mobilebank.app",
        "ru.raiffeisennews",
        "com.bank.raiffeisen",
        "ru.rosbank.android",
        "ru.otpbank.mobile",
        "ru.letobank.prometheus",
        "ru.sovcomcard.halva.v1",
        "ru.homecredit.mycredit",
        "com.bssys.vtb.mobileclient",
        // Global payments / wallets
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.nbu.paisa.user",
        "com.samsung.android.spay",
        "com.paypal.android.p2pmobile",
        "com.squareup.cash",
        "com.venmo",
        // Password managers
        "com.onepassword.android",
        "com.agilebits.onepassword",
        "com.x8bit.bitwarden",
        "com.kunzisoft.keepass.free",
        "com.kunzisoft.keepass.libre",
        "com.kunzisoft.keepass.pro",
        "org.keepassxc",
        "keepass2android.keepass2android",
        "keepass2android.keepass2android_nonet",
        "com.lastpass.lpandroid",
        "com.dashlane",
        "com.dashlane.frozenaccount",
        "com.enpass.app",
        "com.callpod.android_apps.keeper",
        "com.siber.roboform",
        // 2FA / authenticators
        "com.google.android.apps.authenticator2",
        "com.azure.authenticator",
        "com.authy.authy",
        "org.fedorahosted.freeotp",
        "com.beemdevelopment.aegis",
        // Listed by product request; window policy still prefers blocked_system_window
        "com.android.systemui",
    )

    val SYSTEM_WINDOW_PACKAGES: Set<String> = setOf(
        "com.android.systemui",
        "com.android.keyguard",
        "com.android.systemui.plugin",
        "com.miui.systemui",
        "miui.systemui.plugin",
        "com.samsung.android.app.aodservice",
        "com.android.internal.app",
    )

    /**
     * [callsThisTurn] is the number of vision captures already taken in this turn
     * (before the current attempt). Blocks when the count is already ≥ [MAX_CALLS_PER_TURN].
     */
    fun evaluate(
        enabled: Boolean,
        callsThisTurn: Int,
        nodes: List<NodeProbe>,
        windowPackages: List<String>,
        @Suppress("UNUSED_PARAMETER") localeIsRu: Boolean = true,
    ): Decision {
        if (!enabled) {
            return block(
                CODE_VISION_DISABLED,
                "Визуальный анализ экрана выключен. Включите его в Настройках.",
                "Screen vision is disabled. Enable it in Settings.",
            )
        }
        if (callsThisTurn >= MAX_CALLS_PER_TURN) {
            return block(
                CODE_VISION_CAP_EXCEEDED,
                "Превышен лимит визуального анализа: не больше 3 вызовов за ход.",
                "Vision call cap exceeded: at most 3 calls per turn.",
            )
        }
        if (nodes.any { isSensitiveNode(it) }) {
            return block(
                CODE_BLOCKED_SENSITIVE_UI,
                "Скриншот запрещён: на экране есть поле пароля или платёжные данные.",
                "Screenshot blocked: a password or payment field is visible.",
            )
        }
        if (windowPackages.any { isSystemWindowPackage(it) } ||
            nodes.any { isSystemWindowPackage(it.packageName) }
        ) {
            return block(
                CODE_BLOCKED_SYSTEM_WINDOW,
                "Скриншот запрещён: системный экран, блокировка или SystemUI.",
                "Screenshot blocked: system, lock, or SystemUI window.",
            )
        }
        if (windowPackages.any { isSensitivePackage(it) } ||
            nodes.any { isSensitivePackage(it.packageName) }
        ) {
            return block(
                CODE_BLOCKED_SENSITIVE_PACKAGE,
                "Скриншот запрещён: открыто банковское, платёжное или защищённое приложение.",
                "Screenshot blocked: a banking, payment, or protected app is in the foreground.",
            )
        }
        return Decision.Allow
    }

    fun mapScreenshotError(
        errorCode: Int,
        @Suppress("UNUSED_PARAMETER") localeIsRu: Boolean = true,
    ): Decision.Block {
        val secure = errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW ||
            errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW
        if (secure) {
            return block(
                CODE_BLOCKED_SECURE_WINDOW,
                "Скриншот запрещён: защищённое окно (FLAG_SECURE).",
                "Screenshot blocked: secure window (FLAG_SECURE).",
            )
        }
        val detailRu = screenshotErrorDetailRu(errorCode)
        val detailEn = screenshotErrorDetailEn(errorCode)
        return block(
            CODE_SCREENSHOT_FAILED,
            "Не удалось сделать скриншот экрана ($detailRu, код $errorCode).",
            "Failed to capture a screenshot ($detailEn, code $errorCode).",
        )
    }

    fun isSensitivePackage(packageName: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty()) return false
        if (pkg in SENSITIVE_PACKAGE_DENYLIST) return true
        // Distinctive tokens only — avoid a bare "bank" substring.
        return SENSITIVE_PACKAGE_TOKENS.any { token -> pkg.contains(token) }
    }

    fun isSystemWindowPackage(packageName: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty()) return false
        if (pkg in SYSTEM_WINDOW_PACKAGES) return true
        return pkg.contains("systemui") || pkg.contains("keyguard") || pkg.contains("lockscreen")
    }

    fun looksLikePasswordInputType(inputType: Int): Boolean {
        if (inputType == 0) return false
        val klass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        val textPassword = variation == TYPE_TEXT_VARIATION_PASSWORD ||
            variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
        if (textPassword && (klass == TYPE_CLASS_TEXT || klass == 0)) return true
        if (variation == TYPE_NUMBER_VARIATION_PASSWORD &&
            (klass == TYPE_CLASS_NUMBER || klass == 0)
        ) {
            return true
        }
        // Bare variation constants used by tests / incomplete probes.
        return inputType == TYPE_TEXT_VARIATION_PASSWORD ||
            inputType == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            inputType == TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            inputType == TYPE_NUMBER_VARIATION_PASSWORD
    }

    fun hasSensitiveAutofillHint(hints: List<String>): Boolean {
        return hints.any { hint ->
            val h = hint.trim().lowercase().replace("_", "")
            if (h.isEmpty()) return@any false
            h.contains("password") ||
                h.contains("creditcard") ||
                h.contains("cardnumber") ||
                h.contains("cvv") ||
                h.contains("cvc") ||
                h.contains("securitycode")
        }
    }

    // Platform values (API 30 / 34). SECURE_WINDOW is API 34+; compileSdk 35 has the constant.
    const val ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR = 1
    const val ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS = 2
    const val ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT = 3
    const val ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY = 4
    const val ERROR_TAKE_SCREENSHOT_INVALID_WINDOW = 5
    const val ERROR_TAKE_SCREENSHOT_SECURE_WINDOW = 6

    private val SENSITIVE_PACKAGE_TOKENS = listOf(
        "sberbank",
        "tinkoff",
        "alfabank",
        "vtb24",
        "yoomoney",
        "yoo.money",
        "bitwarden",
        "keepass",
        "1password",
        "onepassword",
        "authenticator",
        "lastpass",
        "dashlane",
    )

    private fun isSensitiveNode(node: NodeProbe): Boolean =
        node.isPassword ||
            looksLikePasswordInputType(node.inputType) ||
            hasSensitiveAutofillHint(node.autofillHints)

    private fun block(code: String, messageRu: String, messageEn: String): Decision.Block =
        Decision.Block(code = code, messageRu = messageRu, messageEn = messageEn)

    private fun screenshotErrorDetailRu(errorCode: Int): String = when (errorCode) {
        ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR,
        -> "внутренняя ошибка"
        ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS,
        -> "нет доступа службы спецвозможностей"
        ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT,
        -> "слишком короткий интервал между снимками"
        ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY,
        -> "некорректный дисплей"
        ERROR_TAKE_SCREENSHOT_INVALID_WINDOW,
        -> "некорректное окно"
        else -> "ошибка захвата"
    }

    private fun screenshotErrorDetailEn(errorCode: Int): String = when (errorCode) {
        ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR,
        -> "internal error"
        ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS,
        -> "no accessibility access"
        ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT,
        -> "screenshot interval too short"
        ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY,
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY,
        -> "invalid display"
        ERROR_TAKE_SCREENSHOT_INVALID_WINDOW,
        -> "invalid window"
        else -> "capture error"
    }
}
