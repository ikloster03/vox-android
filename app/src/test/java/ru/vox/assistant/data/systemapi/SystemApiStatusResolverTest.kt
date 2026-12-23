package ru.vox.assistant.data.systemapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemApiStatusResolverTest {

    @Test
    fun disabled_winsOverGrantedPermission() {
        assertEquals(
            SystemApiStatus.DISABLED,
            SystemApiStatusResolver.resolve(
                SystemApiKind.CONTACTS,
                enabled = false,
                permissionGranted = true,
            ),
        )
    }

    @Test
    fun disabled_winsOverUnavailable() {
        assertEquals(
            SystemApiStatus.DISABLED,
            SystemApiStatusResolver.resolve(
                SystemApiKind.SMS,
                enabled = false,
                permissionGranted = false,
                unavailable = true,
            ),
        )
    }

    @Test
    fun unavailable_winsOverMissingPermission() {
        assertEquals(
            SystemApiStatus.UNAVAILABLE,
            SystemApiStatusResolver.resolve(
                SystemApiKind.SMS,
                enabled = true,
                permissionGranted = false,
                unavailable = true,
            ),
        )
    }

    @Test
    fun missingPermission_reportsNoPermission_forRuntimeKinds() {
        val kinds = listOf(
            SystemApiKind.CONTACTS,
            SystemApiKind.CALLS,
            SystemApiKind.SMS,
            SystemApiKind.CALENDAR,
            SystemApiKind.ACCESSIBILITY,
            SystemApiKind.APP_FUNCTIONS,
        )
        for (kind in kinds) {
            assertEquals(
                kind.name,
                SystemApiStatus.NO_PERMISSION,
                SystemApiStatusResolver.resolve(kind, enabled = true, permissionGranted = false),
            )
        }
    }

    @Test
    fun mediaAndClocks_workWithoutRuntimePermission() {
        for (kind in listOf(SystemApiKind.MEDIA, SystemApiKind.CLOCKS)) {
            assertEquals(
                kind.name,
                SystemApiStatus.WORKING,
                SystemApiStatusResolver.resolve(kind, enabled = true, permissionGranted = false),
            )
        }
    }

    @Test
    fun grantedAndEnabled_reportsWorking() {
        for (kind in SystemApiKind.entries) {
            assertEquals(
                kind.name,
                SystemApiStatus.WORKING,
                SystemApiStatusResolver.resolve(kind, enabled = true, permissionGranted = true),
            )
        }
    }

    @Test
    fun gateMessages_matchSettingsWording() {
        assertEquals(
            "API «Контакты» отключён в Настройках → Системные API.",
            SystemApiPermissionGate.disabledMessage(SystemApiKind.CONTACTS),
        )
        assertEquals(
            "Нет разрешения для «Контакты». Выдайте его в Настройках → Системные API.",
            SystemApiPermissionGate.noPermissionMessage(SystemApiKind.CONTACTS),
        )
        assertNull(SystemApiPermissionGate.messageFor(SystemApiKind.SMS, SystemApiStatus.WORKING))
        assertEquals(
            SystemApiPermissionGate.disabledMessage(SystemApiKind.SMS),
            SystemApiPermissionGate.messageFor(SystemApiKind.SMS, SystemApiStatus.DISABLED),
        )
        assertEquals(
            SystemApiPermissionGate.noPermissionMessage(SystemApiKind.CALENDAR),
            SystemApiPermissionGate.messageFor(SystemApiKind.CALENDAR, SystemApiStatus.NO_PERMISSION),
        )
    }
}
