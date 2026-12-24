package com.localmind.departmentai.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.localmind.departmentai.domain.model.AppColorTheme
import com.localmind.departmentai.domain.model.AppSettings
import com.localmind.departmentai.domain.model.DarkModePreference

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        val darkModeName = prefs.getString(KEY_DARK_MODE, DarkModePreference.DARK.name)
        val darkMode = runCatching {
            DarkModePreference.valueOf(darkModeName ?: DarkModePreference.DARK.name)
        }.getOrDefault(DarkModePreference.DARK)

        val colorThemeName = prefs.getString(KEY_COLOR_THEME, AppColorTheme.OBSIDIAN.name)
        val colorTheme = runCatching {
            AppColorTheme.valueOf(colorThemeName ?: AppColorTheme.OBSIDIAN.name)
        }.getOrDefault(AppColorTheme.OBSIDIAN)

        return AppSettings(
            departmentName = prefs.getString(KEY_DEPT_NAME, "Department Knowledge Base")
                ?.takeIf { it.isNotBlank() } ?: "Department Knowledge Base",
            contextSize = prefs.getInt(KEY_CONTEXT_SIZE, 2048).coerceIn(1024, 4096),
            maxTokens = prefs.getInt(KEY_MAX_TOKENS, 320).coerceIn(64, 1024),
            temperature = prefs.getFloat(KEY_TEMPERATURE, 0.1f).coerceIn(0f, 1f),
            topKChunks = prefs.getInt(KEY_TOP_K, 4).coerceIn(2, 8),
            threadCount = prefs.getInt(KEY_THREADS, AppSettings.defaultThreadCount()).coerceIn(1, 8),
            darkModePreference = darkMode,
            colorTheme = colorTheme,
            activeModelPath = prefs.getString(KEY_ACTIVE_MODEL_PATH, null)?.takeIf { it.isNotBlank() }
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_DEPT_NAME, settings.departmentName.trim().ifBlank { "Department Knowledge Base" })
            .putInt(KEY_CONTEXT_SIZE, settings.contextSize.coerceIn(1024, 4096))
            .putInt(KEY_MAX_TOKENS, settings.maxTokens.coerceIn(64, 1024))
            .putFloat(KEY_TEMPERATURE, settings.temperature.coerceIn(0f, 1f))
            .putInt(KEY_TOP_K, settings.topKChunks.coerceIn(2, 8))
            .putInt(KEY_THREADS, settings.threadCount.coerceIn(1, 8))
            .putString(KEY_DARK_MODE, settings.darkModePreference.name)
            .putString(KEY_COLOR_THEME, settings.colorTheme.name)
            .putString(KEY_ACTIVE_MODEL_PATH, settings.activeModelPath)
            .apply()
    }

    fun setActiveModelPath(path: String?) {
        prefs.edit().putString(KEY_ACTIVE_MODEL_PATH, path).apply()
    }

    companion object {
        private const val PREFS_NAME = "localmind_settings"
        private const val KEY_DEPT_NAME = "department_name"
        private const val KEY_CONTEXT_SIZE = "context_size"
        private const val KEY_MAX_TOKENS = "max_tokens"
        private const val KEY_TEMPERATURE = "temperature"
        private const val KEY_TOP_K = "top_k"
        private const val KEY_THREADS = "threads"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_COLOR_THEME = "color_theme"
        private const val KEY_ACTIVE_MODEL_PATH = "active_model_path"
    }
}
