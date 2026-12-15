// Buscas salvas (função 8 da 1.4.0) — chips de busca guardados
// localmente, sem conta nem servidor.
//
// Referência (research report §3.2): TachiyomiSY/Komikku têm chips
// de buscas salvas na navegação por fonte. Aqui ficam num DataStore
// Preferences próprio ("saved_searches"), no mesmo padrão do
// SettingsStore (preferencesDataStore + stringPreferencesKey + edit),
// com a lista serializada em JSON (kotlinx-serialization, já
// dependência do projeto — nenhuma dependência nova).
//
// Formato guardado: uma String JSON com a lista de SavedSearch, na
// chave "saved_searches_json". JSON inválido (ex.: escrita antiga
// corrompida) lê-se como lista vazia, sem rebentar o Flow.
package com.multifontes.leitor.teste.data.feed

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.util.Locale

/** Uma busca guardada: texto, aba (mangá ou anime) e quando foi guardada. */
@Serializable
data class SavedSearch(
    val query: String,
    val anime: Boolean,
    val savedAt: Long
)

private val Context.savedSearchesDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "saved_searches")

private val KEY_SAVED_SEARCHES = stringPreferencesKey("saved_searches_json")

/** Teto de buscas guardadas; acima disto, as mais antigas saem. */
const val MAX_SAVED_SEARCHES = 20

private val savedSearchesJson = Json { ignoreUnknownKeys = true }

class SavedSearchesStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.savedSearchesDataStore

    /** Buscas guardadas, da mais recente à mais antiga, como Flow observável. */
    fun savedSearchesFlow(): Flow<List<SavedSearch>> =
        dataStore.data
            .catch { emit(emptyPreferences()) }
            .map { prefs -> prefs.decodeSavedSearches() }

    /**
     * Guarda uma busca (no topo da lista). Busca vazia é ignorada.
     * Se já existir a mesma busca (mesmo texto, sem diferenciar
     * maiúsculas/minúsculas, e mesma aba), a antiga sai e a nova fica
     * no topo com a data atual. Acima de [MAX_SAVED_SEARCHES], as mais
     * antigas são descartadas.
     */
    suspend fun saveSearch(query: String, anime: Boolean) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return
        val newSearch = SavedSearch(
            query = trimmedQuery,
            anime = anime,
            savedAt = System.currentTimeMillis()
        )
        dataStore.edit { prefs ->
            val current = prefs.decodeSavedSearches()
            val withoutDuplicate = current.filter { saved ->
                !(saved.anime == anime &&
                    saved.query.trim().lowercase(Locale.ROOT) ==
                        trimmedQuery.lowercase(Locale.ROOT))
            }
            val updated = (listOf(newSearch) + withoutDuplicate)
                .take(MAX_SAVED_SEARCHES)
            prefs[KEY_SAVED_SEARCHES] = savedSearchesJson.encodeToString(updated)
        }
    }

    /** Remove uma busca guardada (mesmo texto e mesma aba); sem efeito se não existir. */
    suspend fun removeSearch(query: String, anime: Boolean) {
        val trimmedQuery = query.trim()
        dataStore.edit { prefs ->
            val current = prefs.decodeSavedSearches()
            val updated = current.filter { saved ->
                !(saved.anime == anime &&
                    saved.query.trim().lowercase(Locale.ROOT) ==
                        trimmedQuery.lowercase(Locale.ROOT))
            }
            prefs[KEY_SAVED_SEARCHES] = savedSearchesJson.encodeToString(updated)
        }
    }

    /** Apaga todas as buscas guardadas. */
    suspend fun clearAll() {
        dataStore.edit { prefs -> prefs.remove(KEY_SAVED_SEARCHES) }
    }

    private fun Preferences.decodeSavedSearches(): List<SavedSearch> {
        val raw = this[KEY_SAVED_SEARCHES] ?: return emptyList()
        val decoded = runCatching {
            savedSearchesJson.decodeFromString<List<SavedSearch>>(raw)
        }.getOrDefault(emptyList())
        return decoded.sortedByDescending { saved -> saved.savedAt }
    }
}
