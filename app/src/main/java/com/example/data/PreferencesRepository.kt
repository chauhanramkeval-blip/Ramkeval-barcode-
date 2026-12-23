package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "palletlog_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val LOCKED_FIELDS = stringSetPreferencesKey("locked_fields")
        val BEEP_ENABLED = booleanPreferencesKey("beep_enabled")
        val VIBRATE_ENABLED = booleanPreferencesKey("vibrate_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FILE_PREFIX = stringPreferencesKey("file_name_prefix")
        val LAST_EXPORT_NAME = stringPreferencesKey("last_export_name")
        val LAST_EXPORT_URI = stringPreferencesKey("last_export_uri")
        val LAST_EXPORT_AT = longPreferencesKey("last_export_at")

        fun stickyValueKey(column: ExcelColumn) = stringPreferencesKey("sticky_val_${column.name}")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val lockedNames = prefs[Keys.LOCKED_FIELDS].orEmpty()
        val lockedCols = ExcelColumn.stickyColumns
            .filter { it.name in lockedNames }
            .toSet()

        val lockedValues = ExcelColumn.stickyColumns.associateWith { col ->
            prefs[Keys.stickyValueKey(col)].orEmpty()
        }

        val themeMode = runCatching {
            ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)

        AppSettings(
            sticky = StickyFieldState(
                lockedFields = lockedCols,
                lockedValues = lockedValues
            ),
            beepEnabled = prefs[Keys.BEEP_ENABLED] ?: true,
            vibrateEnabled = prefs[Keys.VIBRATE_ENABLED] ?: true,
            themeMode = themeMode,
            fileNamePrefix = prefs[Keys.FILE_PREFIX]
                ?.takeIf { it.isNotBlank() && it != "PalletLog" }
                ?: "Ramkeval_chauhan_Data",
            lastExportedFileName = prefs[Keys.LAST_EXPORT_NAME],
            lastExportedUri = prefs[Keys.LAST_EXPORT_URI],
            lastExportedAt = prefs[Keys.LAST_EXPORT_AT]
        )
    }

    suspend fun toggleStickyLock(column: ExcelColumn, locked: Boolean, currentValue: String? = null) {
        if (!column.isStickyCapable) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.LOCKED_FIELDS]?.toMutableSet() ?: mutableSetOf()
            if (locked) {
                current.add(column.name)
                if (currentValue != null) {
                    prefs[Keys.stickyValueKey(column)] = currentValue.trim()
                }
            } else {
                current.remove(column.name)
            }
            prefs[Keys.LOCKED_FIELDS] = current
        }
    }

    suspend fun updateStickyValue(column: ExcelColumn, value: String) {
        if (!column.isStickyCapable) return
        context.dataStore.edit { prefs ->
            prefs[Keys.stickyValueKey(column)] = value.trim()
        }
    }

    suspend fun persistLockedValuesFromDraft(draft: ScanDraft, lockedFields: Set<ExcelColumn>) {
        if (lockedFields.isEmpty()) return
        context.dataStore.edit { prefs ->
            lockedFields.forEach { col ->
                if (col.isStickyCapable) {
                    prefs[Keys.stickyValueKey(col)] = draft.valueFor(col).trim()
                }
            }
        }
    }

    suspend fun clearAllSticky() {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOCKED_FIELDS] = emptySet()
            ExcelColumn.stickyColumns.forEach { col ->
                prefs.remove(Keys.stickyValueKey(col))
            }
        }
    }

    suspend fun setBeepEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.BEEP_ENABLED] = enabled }
    }

    suspend fun setVibrateEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.VIBRATE_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setFileNamePrefix(prefix: String) {
        val sanitized = prefix.replace(Regex("[^A-Za-z0-9_\\- ]"), "").trim()
        context.dataStore.edit { prefs ->
            prefs[Keys.FILE_PREFIX] = sanitized.ifBlank { "Ramkeval_chauhan_Data" }
        }
    }

    suspend fun recordLastExport(fileName: String, uriString: String, timestamp: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_EXPORT_NAME] = fileName
            prefs[Keys.LAST_EXPORT_URI] = uriString
            prefs[Keys.LAST_EXPORT_AT] = timestamp
        }
    }
}
