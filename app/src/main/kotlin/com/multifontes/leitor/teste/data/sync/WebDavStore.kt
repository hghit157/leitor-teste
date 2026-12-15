// Preferências do WebDAV persistidas em DataStore (preferences "webdav").
// Segue o mesmo padrão do SettingsStore do projeto (preferencesDataStore
// delegado no Context, chaves tipadas, Flow observável).
//
// A senha é guardada como texto simples — ver a limitação documentada
// em WebDavConfig.kt. Não inventar cifra caseira aqui: quando o projeto
// tiver um armazenamento cifrado, é só trocar a leitura/escrita da
// KEY_PASSWORD por ele, sem mudar a API pública desta classe.
package com.multifontes.leitor.teste.data.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.webDavDataStore: DataStore<Preferences> by preferencesDataStore(name = "webdav")

private val KEY_URL = stringPreferencesKey("url")
private val KEY_USERNAME = stringPreferencesKey("username")
private val KEY_PASSWORD = stringPreferencesKey("password")
private val KEY_AUTO_SYNC = booleanPreferencesKey("auto_sync")

class WebDavStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.webDavDataStore

    /** Configuração atual, ou null quando nunca foi guardada. */
    fun configFlow(): Flow<WebDavConfig?> = dataStore.data.map { prefs ->
        val url = prefs[KEY_URL]
        if (url.isNullOrBlank()) {
            null
        } else {
            WebDavConfig(
                url = url,
                username = prefs[KEY_USERNAME].orEmpty(),
                password = prefs[KEY_PASSWORD].orEmpty(),
                autoSync = prefs[KEY_AUTO_SYNC] ?: false
            )
        }
    }

    /** Guarda (ou substitui) URL, usuário e senha do servidor WebDAV. */
    suspend fun saveConfig(url: String, user: String, pass: String) {
        val cleanUrl = url.trim().trimEnd('/')
        dataStore.edit { prefs ->
            prefs[KEY_URL] = cleanUrl
            prefs[KEY_USERNAME] = user
            prefs[KEY_PASSWORD] = pass
        }
    }

    /** Liga/desliga o upload automático ao marcar um capítulo como lido. */
    suspend fun setAutoSync(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_AUTO_SYNC] = enabled }
    }
}
