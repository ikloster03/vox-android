package ru.vox.assistant.appfunctions

import ru.vox.assistant.data.systemapi.SystemApiStatus

/**
 * Pure status rules for AppFunctions so unit tests do not need API 36 classes.
 *
 * - UNAVAILABLE below Android 16 or when the system `app_function` service is missing
 * - NO_PERMISSION when EXECUTE_APP_FUNCTIONS / role is not granted (apps are still listed)
 * - WORKING when AppFunctionManager is reachable
 */
object AppFunctionsStatus {
    const val MIN_SDK = 36

    fun isUnavailable(sdkInt: Int, managerAvailable: Boolean): Boolean =
        sdkInt < MIN_SDK || !managerAvailable

    fun resolve(
        enabled: Boolean,
        sdkInt: Int,
        managerAvailable: Boolean,
        permissionGranted: Boolean,
    ): SystemApiStatus = when {
        !enabled -> SystemApiStatus.DISABLED
        isUnavailable(sdkInt, managerAvailable) -> SystemApiStatus.UNAVAILABLE
        !permissionGranted -> SystemApiStatus.NO_PERMISSION
        else -> SystemApiStatus.WORKING
    }
}
