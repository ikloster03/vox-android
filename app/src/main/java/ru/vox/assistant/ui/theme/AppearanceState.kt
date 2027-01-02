package ru.vox.assistant.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

internal val LocalAppearance = staticCompositionLocalOf<AppearanceState> {
    error("Appearance settings require the main activity")
}

internal class AppearanceState(context: Context) {
    private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    var current by mutableStateOf(Appearance.restore(preferences.getString("mode", null)))
        private set

    fun select(mode: Appearance) {
        current = mode
        preferences.edit().putString("mode", mode.name).apply()
    }
}
