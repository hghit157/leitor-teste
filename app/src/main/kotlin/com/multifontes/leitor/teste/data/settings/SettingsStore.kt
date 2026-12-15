// Configurações do app persistidas em DataStore (preferences "settings").
// Os valores são Strings simples (ex.: themeMode "SYSTEM"/"DARK"/"LIGHT",
// accent "TEAL", language "pt"/"en") para a UI e o tema os lerem sem
// conversão — os enums ficam para a UI, se ela os quiser.
package com.multifontes.leitor.teste.data.settings

import android.content.Context
import android.content.res.Configuration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

/** Estado completo das configurações, observável pela UI. */
data class Settings(
    val themeMode: String = "SYSTEM",
    val accent: String = "TEAL",
    val pureBlack: Boolean = false,
    val language: String = "pt",
    val readerLayout: String = "VERTICAL",
    val readingDirection: String = "LTR",
    val keepScreenOn: Boolean = false
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
private val KEY_ACCENT = stringPreferencesKey("accent")
private val KEY_PURE_BLACK = booleanPreferencesKey("pure_black")
private val KEY_LANGUAGE = stringPreferencesKey("language")
private val KEY_READER_LAYOUT = stringPreferencesKey("reader_layout")
private val KEY_READING_DIRECTION = stringPreferencesKey("reading_direction")
private val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")

class SettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.settingsDataStore

    /**
     * Último valor lido do DataStore, guardado em memória para o
     * [localeContext] (que é síncrono e não pode suspender para ler).
     */
    private val current = MutableStateFlow(Settings())
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Configurações atuais, como Flow observável pela UI. */
    val settings: Flow<Settings> = dataStore.data.map { it.toSettings() }

    init {
        scope.launch { settings.collect { value -> current.value = value } }
    }

    suspend fun updateThemeMode(mode: String) {
        dataStore.edit { prefs -> prefs[KEY_THEME_MODE] = mode }
    }

    suspend fun updateAccent(accent: String) {
        dataStore.edit { prefs -> prefs[KEY_ACCENT] = accent }
    }

    suspend fun updatePureBlack(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_PURE_BLACK] = enabled }
    }

    suspend fun updateLanguage(language: String) {
        dataStore.edit { prefs -> prefs[KEY_LANGUAGE] = language }
    }

    suspend fun updateReaderLayout(layout: String) {
        dataStore.edit { prefs -> prefs[KEY_READER_LAYOUT] = layout }
    }

    suspend fun updateReadingDirection(direction: String) {
        dataStore.edit { prefs -> prefs[KEY_READING_DIRECTION] = direction }
    }

    suspend fun updateKeepScreenOn(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_KEEP_SCREEN_ON] = enabled }
    }

    /**
     * Contexto com o locale do idioma escolhido ("pt" ou "en"; qualquer
     * outro valor cai para "pt"). Usado no attachBaseContext da
     * MainActivity: o idioma passa a valer após reiniciar o app.
     */
    fun localeContext(context: Context): Context {
        val locale = when (current.value.language.lowercase(Locale.ENGLISH)) {
            "en" -> Locale.ENGLISH
            else -> Locale("pt")
        }
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    private fun Preferences.toSettings(): Settings = Settings(
        themeMode = this[KEY_THEME_MODE] ?: "SYSTEM",
        accent = this[KEY_ACCENT] ?: "TEAL",
        pureBlack = this[KEY_PURE_BLACK] ?: false,
        language = this[KEY_LANGUAGE] ?: "pt",
        readerLayout = this[KEY_READER_LAYOUT] ?: "VERTICAL",
        readingDirection = this[KEY_READING_DIRECTION] ?: "LTR",
        keepScreenOn = this[KEY_KEEP_SCREEN_ON] ?: false
    )
}
