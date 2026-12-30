package ru.vox.feature.a11y.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionSecurityGuardTest {

    @Test
    fun disabledToggle_blocksBeforeAnythingElse() {
        val decision = VisionSecurityGuard.evaluate(
            enabled = false,
            callsThisTurn = 0,
            nodes = listOf(VisionSecurityGuard.NodeProbe(isPassword = true)),
            windowPackages = listOf("ru.sberbankmobile"),
        )
        assertBlock(decision, VisionSecurityGuard.CODE_VISION_DISABLED)
    }

    @Test
    fun passwordNode_blocksSensitiveUi() {
        val byFlag = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 0,
            nodes = listOf(VisionSecurityGuard.NodeProbe(isPassword = true)),
            windowPackages = listOf("org.telegram.messenger"),
        )
        assertBlock(byFlag, VisionSecurityGuard.CODE_BLOCKED_SENSITIVE_UI)

        val byInputType = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 0,
            nodes = listOf(
                VisionSecurityGuard.NodeProbe(
                    inputType = VisionSecurityGuard.TYPE_CLASS_TEXT or
                        VisionSecurityGuard.TYPE_TEXT_VARIATION_PASSWORD,
                ),
            ),
            windowPackages = emptyList(),
        )
        assertBlock(byInputType, VisionSecurityGuard.CODE_BLOCKED_SENSITIVE_UI)

        val byAutofill = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 0,
            nodes = listOf(
                VisionSecurityGuard.NodeProbe(autofillHints = listOf("creditCardNumber")),
            ),
            windowPackages = emptyList(),
        )
        assertBlock(byAutofill, VisionSecurityGuard.CODE_BLOCKED_SENSITIVE_UI)
    }

    @Test
    fun emailAutofillAlone_doesNotBlock() {
        assertFalse(VisionSecurityGuard.hasSensitiveAutofillHint(listOf("emailAddress")))
        assertFalse(VisionSecurityGuard.hasSensitiveAutofillHint(listOf("phoneNational")))
        val decision = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 0,
            nodes = listOf(
                VisionSecurityGuard.NodeProbe(autofillHints = listOf("emailAddress", "phoneNational")),
            ),
            windowPackages = listOf("org.telegram.messenger"),
        )
        assertEquals(VisionSecurityGuard.Decision.Allow, decision)
    }

    @Test
    fun sensitivePackage_blocksBankingApp() {
        assertTrue(VisionSecurityGuard.isSensitivePackage("ru.sberbankmobile"))
        assertTrue(VisionSecurityGuard.isSensitivePackage("com.idamob.tinkoff.android"))
        assertTrue(VisionSecurityGuard.isSensitivePackage("com.x8bit.bitwarden"))
        val decision = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 0,
            nodes = emptyList(),
            windowPackages = listOf("ru.vtb24.mobilebanking.android"),
        )
        assertBlock(decision, VisionSecurityGuard.CODE_BLOCKED_SENSITIVE_PACKAGE)
    }

    @Test
    fun systemUiWindow_blocksSystemWindow() {
        val decision = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 0,
            nodes = emptyList(),
            windowPackages = listOf("com.android.systemui"),
        )
        assertBlock(decision, VisionSecurityGuard.CODE_BLOCKED_SYSTEM_WINDOW)

        val keyguard = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 0,
            nodes = emptyList(),
            windowPackages = listOf("com.android.keyguard"),
        )
        assertBlock(keyguard, VisionSecurityGuard.CODE_BLOCKED_SYSTEM_WINDOW)
    }

    @Test
    fun capExceeded_blocksFourthCall() {
        val allowed = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 2,
            nodes = emptyList(),
            windowPackages = listOf("org.telegram.messenger"),
        )
        assertEquals(VisionSecurityGuard.Decision.Allow, allowed)

        val blocked = VisionSecurityGuard.evaluate(
            enabled = true,
            callsThisTurn = 3,
            nodes = emptyList(),
            windowPackages = listOf("org.telegram.messenger"),
        )
        assertBlock(blocked, VisionSecurityGuard.CODE_VISION_CAP_EXCEEDED)
    }

    @Test
    fun mapScreenshotError_secureWindow() {
        val block = VisionSecurityGuard.mapScreenshotError(
            VisionSecurityGuard.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW,
            localeIsRu = true,
        )
        assertEquals(VisionSecurityGuard.CODE_BLOCKED_SECURE_WINDOW, block.code)
        assertTrue(block.messageRu.isNotBlank())
        assertTrue(block.messageEn.isNotBlank())

        val other = VisionSecurityGuard.mapScreenshotError(
            VisionSecurityGuard.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR,
            localeIsRu = false,
        )
        assertEquals(VisionSecurityGuard.CODE_SCREENSHOT_FAILED, other.code)
    }

    @Test
    fun passwordInputType_numericConstants() {
        assertTrue(VisionSecurityGuard.looksLikePasswordInputType(0x80))
        assertTrue(VisionSecurityGuard.looksLikePasswordInputType(0x90))
        assertTrue(VisionSecurityGuard.looksLikePasswordInputType(0xe0))
        assertTrue(VisionSecurityGuard.looksLikePasswordInputType(0x10))
        assertTrue(
            VisionSecurityGuard.looksLikePasswordInputType(
                VisionSecurityGuard.TYPE_CLASS_NUMBER or
                    VisionSecurityGuard.TYPE_NUMBER_VARIATION_PASSWORD,
            ),
        )
        assertFalse(VisionSecurityGuard.looksLikePasswordInputType(0))
        assertFalse(
            VisionSecurityGuard.looksLikePasswordInputType(
                VisionSecurityGuard.TYPE_CLASS_TEXT or 0x00000010, // URI, not password
            ),
        )
    }

    @Test
    fun denylist_containsRequiredPackages() {
        val required = listOf(
            "ru.sberbankmobile",
            "com.idamob.tinkoff.android",
            "ru.vtb24.mobilebanking.android",
            "ru.alfabank.mobile.android",
            "ru.yoo.money",
            "com.android.systemui",
            "com.google.android.apps.authenticator2",
            "com.azure.authenticator",
            "com.onepassword.android",
            "com.x8bit.bitwarden",
            "com.kunzisoft.keepass.free",
            "org.keepassxc",
        )
        required.forEach { pkg ->
            assertTrue("missing $pkg", pkg in VisionSecurityGuard.SENSITIVE_PACKAGE_DENYLIST)
        }
    }

    private fun assertBlock(decision: VisionSecurityGuard.Decision, code: String) {
        assertTrue(decision is VisionSecurityGuard.Decision.Block)
        val block = decision as VisionSecurityGuard.Decision.Block
        assertEquals(code, block.code)
        assertTrue(block.messageRu.isNotBlank())
        assertTrue(block.messageEn.isNotBlank())
    }
}
