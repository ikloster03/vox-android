package ru.vox.assistant.data.explorer

import android.content.Context
import android.content.SharedPreferences
import ru.vox.feature.a11y.explorer.ExplorerConfig

/**
 * Persists the App Explorer per-app step budget (30 / 60 / 100).
 */
class ExplorerStepBudgetStore(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    fun getMaxSteps(): Int =
        ExplorerConfig.sanitizeMaxSteps(prefs.getInt(KEY_MAX_STEPS, ExplorerConfig().maxSteps))

    fun setMaxSteps(value: Int) {
        prefs.edit().putInt(KEY_MAX_STEPS, ExplorerConfig.sanitizeMaxSteps(value)).apply()
    }

    companion object {
        const val PREFS_NAME = "vox_explorer_prefs"
        const val KEY_MAX_STEPS = "explorer_max_steps"
    }
}
