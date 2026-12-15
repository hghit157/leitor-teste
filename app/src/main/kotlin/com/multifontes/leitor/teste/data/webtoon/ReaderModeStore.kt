// Modo de leitura fixado por obra, persistido em DataStore (preferences
// "reader_modes"). Segue o mesmo padrão do SettingsStore/WebDavStore do
// projeto (preferencesDataStore delegado no Context, chaves tipadas, Flow
// observável). NÃO usa o Room: o modo por obra fica só aqui.
//
// A chave é o workKey "FONTE:id" (o mesmo de LibraryRepository.workKey).
// O valor é o nome do ReaderMode ("VERTICAL" | "PAGED" | "WEBTOON" |
// "AUTO"); obra sem valor guardado lê-se como AUTO.
package com.multifontes.leitor.teste.data.webtoon

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.readerModesDataStore: DataStore<Preferences> by preferencesDataStore(name = "reader_modes")

class ReaderModeStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.readerModesDataStore

    /** Modo guardado para a obra, ou AUTO quando nunca foi fixado. */
    fun modeFlow(workKey: String): Flow<ReaderMode> =
        dataStore.data.map { prefs ->
            ReaderMode.fromName(prefs[stringPreferencesKey(workKey)])
        }

    /** Fixa o modo de leitura desta obra ("gruda" o modo por obra). */
    suspend fun setMode(workKey: String, mode: ReaderMode) {
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey(workKey)] = mode.name
        }
    }

    /** Apaga o modo fixado; a obra volta a AUTO (detecção pela primeira página). */
    suspend fun clearMode(workKey: String) {
        dataStore.edit { prefs ->
            prefs.remove(stringPreferencesKey(workKey))
        }
    }
}
