package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerActionGuardTest {

    @Test
    fun blocksMutatingKeywordsRuAndEn() {
        val samples = listOf(
            "Отправить", "Send message", "Submit", "Post", "Publish", "Опубликовать",
            "Ответить", "Reply", "Переслать", "Forward",
            "Оплатить", "Купить", "Заказать", "Оформить", "Перевести",
            "Pay now", "Buy", "Purchase", "Order", "Checkout", "Transfer",
            "Subscribe", "Подписаться",
            "Удалить", "Очистить", "Сбросить", "Выйти", "Заблокировать", "Пожаловаться",
            "Delete", "Remove", "Clear", "Reset", "Logout", "Sign out", "Log out",
            "Uninstall", "Block", "Report", "Archive", "Архивировать",
            "Позвонить", "Вызов", "Call", "Dial",
            "Сохранить", "Save", "Применить", "Apply",
            "Подтвердить", "Confirm",
            "Создать", "Create", "Добавить", "Add item",
            "OK", "Готово", "Done",
        )
        samples.forEach { label ->
            val decision = ExplorerActionGuard.evaluateTap(
                ExplorerActionGuard.ElementProbe(text = label, isClickable = true),
            )
            assertTrue(
                "expected block for '$label', got $decision",
                decision is ExplorerActionGuard.Decision.Block,
            )
        }
    }

    @Test
    fun blocksCheckableEditablePassword() {
        assertTrue(
            ExplorerActionGuard.evaluateTap(
                ExplorerActionGuard.ElementProbe(text = "Wi‑Fi", isClickable = true, isCheckable = true),
            ) is ExplorerActionGuard.Decision.Block,
        )
        assertTrue(
            ExplorerActionGuard.evaluateTap(
                ExplorerActionGuard.ElementProbe(text = "Name", isClickable = true, isEditable = true),
            ) is ExplorerActionGuard.Decision.Block,
        )
        assertTrue(
            ExplorerActionGuard.evaluateTap(
                ExplorerActionGuard.ElementProbe(text = "Password", isClickable = true, isPassword = true),
            ) is ExplorerActionGuard.Decision.Block,
        )
    }

    @Test
    fun blocksSensitivePackages() {
        assertTrue(
            ExplorerActionGuard.canExplorePackage("ru.sberbankmobile")
                is ExplorerActionGuard.Decision.Block,
        )
        assertTrue(
            ExplorerActionGuard.canExplorePackage("com.android.systemui")
                is ExplorerActionGuard.Decision.Block,
        )
        assertTrue(
            ExplorerActionGuard.isSensitivePackage("com.x8bit.bitwarden"),
        )
        assertFalse(
            ExplorerActionGuard.isSensitivePackage("org.telegram.messenger"),
        )
        assertTrue(
            ExplorerActionGuard.canExplorePackage("org.telegram.messenger")
                is ExplorerActionGuard.Decision.Allow,
        )
    }

    @Test
    fun allowsSafeNavigation() {
        val safe = listOf("Чаты", "Settings", "Menu", "Назад", "Search", "Profile", "Home")
        safe.forEach { label ->
            val decision = ExplorerActionGuard.evaluateTap(
                ExplorerActionGuard.ElementProbe(text = label, isClickable = true),
            )
            assertTrue(
                "expected allow for '$label', got $decision",
                decision is ExplorerActionGuard.Decision.Allow,
            )
        }
    }

    @Test
    fun blocksMutatingViewId() {
        val decision = ExplorerActionGuard.evaluateTap(
            ExplorerActionGuard.ElementProbe(
                viewIdResourceName = "com.example:id/btn_send",
                isClickable = true,
            ),
        )
        assertTrue(decision is ExplorerActionGuard.Decision.Block)
    }

    @Test
    fun refusesForeignSystemUiImeAndLauncherNodes() {
        val target = "com.android.deskclock"
        val blockedPkgs = listOf(
            "com.android.systemui",
            "com.miui.home",
            "com.google.android.inputmethod.latin",
            "com.android.chrome",
        )
        blockedPkgs.forEach { pkg ->
            val decision = ExplorerActionGuard.canClickInTarget(
                targetPackage = target,
                foregroundPackage = target,
                element = ExplorerActionGuard.ElementProbe(
                    text = "Icon",
                    packageName = pkg,
                    isClickable = true,
                    left = 10,
                    top = 200,
                    right = 100,
                    bottom = 280,
                ),
            )
            assertTrue(
                "expected block for node pkg=$pkg, got $decision",
                decision is ExplorerActionGuard.Decision.Block,
            )
        }
    }

    @Test
    fun refusesClickWhenForegroundNotTarget() {
        val decision = ExplorerActionGuard.canClickInTarget(
            targetPackage = "com.android.deskclock",
            foregroundPackage = "com.android.systemui",
            element = ExplorerActionGuard.ElementProbe(
                text = "Alarm",
                packageName = "com.android.deskclock",
                isClickable = true,
                left = 10,
                top = 300,
                right = 200,
                bottom = 400,
            ),
        )
        assertTrue(decision is ExplorerActionGuard.Decision.Block)
        assertTrue(
            (decision as ExplorerActionGuard.Decision.Block).code ==
                ExplorerActionGuard.CODE_FOREGROUND_MISMATCH,
        )
    }

    @Test
    fun refusesStatusBarBounds() {
        val decision = ExplorerActionGuard.canClickInTarget(
            targetPackage = "com.android.deskclock",
            foregroundPackage = "com.android.deskclock",
            element = ExplorerActionGuard.ElementProbe(
                text = "Clock",
                packageName = "com.android.deskclock",
                isClickable = true,
                left = 300,
                top = 0,
                right = 380,
                bottom = 79,
            ),
            statusBarBottomPx = 100,
        )
        assertTrue(decision is ExplorerActionGuard.Decision.Block)
        assertTrue(
            (decision as ExplorerActionGuard.Decision.Block).code ==
                ExplorerActionGuard.CODE_SYSTEM_BAR,
        )
    }

    @Test
    fun allowsInAppNodeWhenForegroundMatches() {
        val decision = ExplorerActionGuard.canClickInTarget(
            targetPackage = "com.android.deskclock",
            foregroundPackage = "com.android.deskclock",
            element = ExplorerActionGuard.ElementProbe(
                text = "Alarm",
                packageName = "com.android.deskclock",
                isClickable = true,
                left = 40,
                top = 400,
                right = 200,
                bottom = 480,
            ),
            statusBarBottomPx = 100,
        )
        assertTrue(decision is ExplorerActionGuard.Decision.Allow)
    }
}
