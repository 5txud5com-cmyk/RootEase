package io.rootease.core.data

import android.content.Context
import io.rootease.ui.theme.ThemeMode

/**
 * Хранит выбранный пользователем режим темы (Системная / Светлая / Тёмная) в SharedPreferences.
 */
class ThemePreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        return runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.SYSTEM)
    }

    fun loadHistoryEnabled(): Boolean {
        return prefs.getBoolean(KEY_HISTORY_ENABLED, true)
    }

    fun saveHistoryEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HISTORY_ENABLED, enabled).apply()
    }

    fun loadOnboardingDone(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)

    fun saveOnboardingDone() {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
    }

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    private companion object {
        const val PREFS_NAME = "rootease_prefs"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_HISTORY_ENABLED = "history_enabled"
    }
}
