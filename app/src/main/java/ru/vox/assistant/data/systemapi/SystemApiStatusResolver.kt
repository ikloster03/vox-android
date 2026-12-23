package ru.vox.assistant.data.systemapi

/**
 * Maps toggle / permission / availability facts to a [SystemApiStatus].
 *
 * For [SystemApiKind.MEDIA] (MODIFY_AUDIO_SETTINGS) and [SystemApiKind.CLOCKS] (SET_ALARM)
 * only normal install-time permissions are needed, so [permissionGranted] is ignored.
 * For [SystemApiKind.ACCESSIBILITY] callers pass whether the Vox accessibility service is
 * enabled as [permissionGranted].
 */
object SystemApiStatusResolver {

    fun resolve(
        kind: SystemApiKind,
        enabled: Boolean,
        permissionGranted: Boolean,
        unavailable: Boolean = false,
    ): SystemApiStatus = when {
        !enabled -> SystemApiStatus.DISABLED
        unavailable -> SystemApiStatus.UNAVAILABLE
        requiresGrant(kind) && !permissionGranted -> SystemApiStatus.NO_PERMISSION
        else -> SystemApiStatus.WORKING
    }

    private fun requiresGrant(kind: SystemApiKind): Boolean = when (kind) {
        SystemApiKind.MEDIA, SystemApiKind.CLOCKS -> false
        SystemApiKind.CONTACTS,
        SystemApiKind.CALLS,
        SystemApiKind.SMS,
        SystemApiKind.CALENDAR,
        SystemApiKind.ACCESSIBILITY,
        SystemApiKind.APP_FUNCTIONS,
        -> true
    }
}

/** Localized tool-error messages when an API is off or lacks permission. */
object SystemApiPermissionGate {

    fun disabledMessage(kind: SystemApiKind): String =
        "API «${kind.displayName}» отключён в Настройках → Системные API."

    fun noPermissionMessage(kind: SystemApiKind): String =
        "Нет разрешения для «${kind.displayName}». Выдайте его в Настройках → Системные API."

    fun unavailableMessage(kind: SystemApiKind): String =
        "API «${kind.displayName}» недоступен на этом устройстве."

    /** Returns an error message for a non-working [status], or null when the tool may run. */
    fun messageFor(kind: SystemApiKind, status: SystemApiStatus): String? = when (status) {
        SystemApiStatus.WORKING -> null
        SystemApiStatus.DISABLED -> disabledMessage(kind)
        SystemApiStatus.NO_PERMISSION -> noPermissionMessage(kind)
        SystemApiStatus.UNAVAILABLE -> unavailableMessage(kind)
    }
}
