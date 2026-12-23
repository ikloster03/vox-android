package ru.vox.assistant.appfunctions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.systemapi.SystemApiStatus

class AppFunctionsStatusTest {

    @Test
    fun belowApi36_isUnavailable() {
        assertTrue(AppFunctionsStatus.isUnavailable(sdkInt = 35, managerAvailable = true))
        assertEquals(
            SystemApiStatus.UNAVAILABLE,
            AppFunctionsStatus.resolve(
                enabled = true,
                sdkInt = 35,
                managerAvailable = true,
                permissionGranted = true,
            ),
        )
    }

    @Test
    fun missingManager_isUnavailable() {
        assertTrue(AppFunctionsStatus.isUnavailable(sdkInt = 36, managerAvailable = false))
        assertEquals(
            SystemApiStatus.UNAVAILABLE,
            AppFunctionsStatus.resolve(
                enabled = true,
                sdkInt = 36,
                managerAvailable = false,
                permissionGranted = true,
            ),
        )
    }

    @Test
    fun missingPermission_reportsNoPermission() {
        assertFalse(AppFunctionsStatus.isUnavailable(sdkInt = 36, managerAvailable = true))
        assertEquals(
            SystemApiStatus.NO_PERMISSION,
            AppFunctionsStatus.resolve(
                enabled = true,
                sdkInt = 36,
                managerAvailable = true,
                permissionGranted = false,
            ),
        )
    }

    @Test
    fun managerAndPermission_reportsWorking() {
        assertEquals(
            SystemApiStatus.WORKING,
            AppFunctionsStatus.resolve(
                enabled = true,
                sdkInt = 36,
                managerAvailable = true,
                permissionGranted = true,
            ),
        )
    }

    @Test
    fun disabled_winsOverUnavailable() {
        assertEquals(
            SystemApiStatus.DISABLED,
            AppFunctionsStatus.resolve(
                enabled = false,
                sdkInt = 31,
                managerAvailable = false,
                permissionGranted = false,
            ),
        )
    }
}
