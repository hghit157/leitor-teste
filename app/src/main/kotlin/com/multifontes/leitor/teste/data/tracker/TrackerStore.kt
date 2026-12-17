// Tracker simples SEM login (v1.5.0, tarefa 2c) — só guarda os ids
// externos de cada obra para a UI abrir a página do tracker no
// navegador. Sem token, sem sessão, sem nenhuma chamada de rede.
//
// Guardado no DataStore próprio "tracker": por workKey
// ("FONTE:id"), um malId e um anilistId (String?, null = sem id).
// As chaves são dinâmicas ("mal:<workKey>", "anilist:<workKey>") —
// as Keys do DataStore Preferences são identificadas pelo nome,
// por isso criar uma por obra funciona.
package com.multifontes.leitor.teste.data.tracker

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Ids externos guardados de uma obra (null = sem id nesse tracker). */
data class TrackerIds(
    val malId: String? = null,
    val anilistId: String? = null,
)

/** URL da página de um mangá no MyAnimeList. */
fun malUrl(id: String): String = "https://myanimelist.net/manga/$id"

/** URL da página de um mangá no AniList. */
fun anilistUrl(id: String): String = "https://anilist.co/manga/$id"

private val Context.trackerDataStore: DataStore<Preferences> by preferencesDataStore(name = "tracker")

class TrackerStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.trackerDataStore

    /** Os dois ids de uma obra, como Flow observável pela UI. */
    fun trackerFlow(workKey: String): Flow<TrackerIds> =
        dataStore.data.map { prefs ->
            TrackerIds(
                malId = prefs[malKey(workKey)],
                anilistId = prefs[anilistKey(workKey)],
            )
        }

    /** Flow do MAL id de uma obra (null = sem id). */
    fun malId(workKey: String): Flow<String?> =
        dataStore.data.map { prefs -> prefs[malKey(workKey)] }

    /** Flow do AniList id de uma obra (null = sem id). */
    fun anilistId(workKey: String): Flow<String?> =
        dataStore.data.map { prefs -> prefs[anilistKey(workKey)] }

    /** Leitura única dos dois ids de uma obra. */
    suspend fun getTrackerIds(workKey: String): TrackerIds =
        trackerFlow(workKey).first()

    /** Guarda (ou limpa, com null) o MAL id de uma obra. */
    suspend fun setMalId(workKey: String, id: String?) {
        val key = malKey(workKey)
        dataStore.edit { prefs ->
            if (id.isNullOrBlank()) prefs.remove(key) else prefs[key] = id.trim()
        }
    }

    /** Guarda (ou limpa, com null) o AniList id de uma obra. */
    suspend fun setAnilistId(workKey: String, id: String?) {
        val key = anilistKey(workKey)
        dataStore.edit { prefs ->
            if (id.isNullOrBlank()) prefs.remove(key) else prefs[key] = id.trim()
        }
    }

    /** Apaga os dois ids de uma obra. */
    suspend fun clear(workKey: String) {
        dataStore.edit { prefs ->
            prefs.remove(malKey(workKey))
            prefs.remove(anilistKey(workKey))
        }
    }

    private fun malKey(workKey: String): Preferences.Key<String> =
        stringPreferencesKey("mal:$workKey")

    private fun anilistKey(workKey: String): Preferences.Key<String> =
        stringPreferencesKey("anilist:$workKey")
}
