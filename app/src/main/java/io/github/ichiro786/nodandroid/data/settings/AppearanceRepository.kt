package io.github.ichiro786.nodandroid.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

internal val Context.appearanceDataStore by preferencesDataStore(name = "appearance")

internal enum class ThemeMode { System, Light, Dark }

internal data class Appearance(
    val themeMode: ThemeMode = ThemeMode.System,
    val amoled: Boolean = false,
    val dynamicColor: Boolean = false,
    val showMessageInfo: Boolean = false,
)

internal class AppearanceRepository(private val store: DataStore<Preferences>) {
    val appearance: Flow<Appearance> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { preferences ->
            Appearance(
                themeMode = ThemeMode.entries.find { it.name == preferences[themeModeKey] }
                    ?: ThemeMode.System,
                amoled = preferences[amoledKey] ?: false,
                dynamicColor = preferences[dynamicColorKey] ?: false,
                showMessageInfo = preferences[showMessageInfoKey] ?: false,
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[themeModeKey] = mode.name }
    }

    suspend fun setAmoled(enabled: Boolean) {
        store.edit { it[amoledKey] = enabled }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        store.edit { it[dynamicColorKey] = enabled }
    }

    suspend fun setShowMessageInfo(enabled: Boolean) {
        store.edit { it[showMessageInfoKey] = enabled }
    }

    private companion object {
        val themeModeKey = stringPreferencesKey("theme_mode")
        val amoledKey = booleanPreferencesKey("amoled")
        val dynamicColorKey = booleanPreferencesKey("dynamic_color")
        val showMessageInfoKey = booleanPreferencesKey("show_message_info")
    }
}
