package ru.vox.assistant

import android.content.Context
import android.content.Intent
import android.util.Log
import ru.vox.assistant.data.DeviceDestinations
import ru.vox.assistant.ui.navigation.VoxNavigation

internal class DeviceNavigation(
    private val launch: (route: String, flags: Int, banner: String?) -> Boolean,
) : DeviceDestinations {
    override fun selfCheck() = launch(
        VoxNavigation.SELF_CHECK,
        COMMON or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
        null,
    )

    override fun explorer(banner: String) = launch(
        VoxNavigation.APP_EXPLORER,
        COMMON or Intent.FLAG_ACTIVITY_CLEAR_TOP,
        banner,
    )

    private companion object {
        const val COMMON = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
}

internal fun deviceNavigation(app: Context) = DeviceNavigation { route, flags, banner ->
    val intent = Intent(app, MainActivity::class.java).apply {
        addFlags(flags)
        putExtra(MainActivity.EXTRA_OPEN_ROUTE, route)
        if (banner != null) putExtra(MainActivity.EXTRA_EXPLORER_COMPLETION_BANNER, banner)
    }
    try {
        app.startActivity(intent)
        true
    } catch (error: RuntimeException) {
        Log.e("DeviceNavigation", "Cannot open $route", error)
        false
    }
}
