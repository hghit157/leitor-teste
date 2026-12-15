// Toggle liga/desliga do servidor OPDS embutido (função 9 da 1.4.0).
// DataStore Preferences próprio ("opds"), separado do "settings":
// a UI lê daqui para mostrar o interruptor e o endereço do servidor.
// Segue o mesmo padrão do SettingsStore (data/settings/SettingsStore.kt).
package com.multifontes.leitor.teste.data.opds

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.opdsDataStore: DataStore<Preferences> by preferencesDataStore(name = "opds")

private val KEY_ENABLED = booleanPreferencesKey("enabled")

class OpdsStore(context: Context) {

    private val dataStore = context.applicationContext.opdsDataStore

    /** true quando o servidor OPDS deve ficar ligado. Padrão: desligado. */
    fun enabledFlow(): Flow<Boolean> =
        dataStore.data.map { prefs -> prefs[KEY_ENABLED] ?: false }

    /** Liga ou desliga o servidor OPDS (a UI observa [enabledFlow]). */
    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_ENABLED] = enabled }
    }
}
