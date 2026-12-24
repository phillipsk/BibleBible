package data.appPrefs

import data.shorts.ShortsPrefsBacking
import data.shorts.platformShortsPrefsBacking

internal enum class AppThemeMode(
    val storageKey: String,
    val label: String,
) {
    SYSTEM(storageKey = "system", label = "System"),
    DARK(storageKey = "dark", label = "Dark Navy"),
    LIGHT(storageKey = "light", label = "Warm Light"),
    ;

    companion object {
        fun fromStorageKey(raw: String?): AppThemeMode {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.storageKey == normalized } ?: SYSTEM
        }
    }
}

internal object ThemePrefs {
    private const val KEY_THEME_MODE = "app_theme_mode_v1"

    fun load(
        backing: ShortsPrefsBacking = platformShortsPrefsBacking(),
    ): AppThemeMode = runCatching {
        AppThemeMode.fromStorageKey(backing.getString(KEY_THEME_MODE))
    }.getOrDefault(AppThemeMode.SYSTEM)

    fun save(
        mode: AppThemeMode,
        backing: ShortsPrefsBacking = platformShortsPrefsBacking(),
    ) {
        runCatching {
            backing.putString(KEY_THEME_MODE, mode.storageKey)
        }
    }
}
