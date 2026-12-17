// Persistência do sistema de extensões v1 (DataStore "extensions").
// Segue o padrão do SettingsStore (preferencesDataStore, keys,
// StateFlow/Flow, funções suspend de escrita).
//
// Guardado:
// - lista de repositórios de extensões (JSON, [ExtensionRepo]);
// - pacotes de extensão ativados (JSON, lista de packageNames).
// Usa-se JSON (e não stringSetPreferencesKey) para as duas listas,
// para haver um só caminho de serialização.
//
// Os repositórios são só uma lista de URLs para a UI mostrar/gerir
// numa versão futura — nesta v1 NÃO há download nem instalação
// automática a partir de repositório: instalar é abrir o APK no
// instalador do sistema (ver ExtensionIntents).
package com.multifontes.leitor.teste.data.extensions

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Um repositório de extensões (URL + nome a mostrar). */
@Serializable
data class ExtensionRepo(
    val url: String,
    val name: String,
)

private val Context.extensionsDataStore: DataStore<Preferences> by preferencesDataStore(name = "extensions")

private val KEY_REPOS = stringPreferencesKey("repos_json")
private val KEY_ENABLED_PACKAGES = stringPreferencesKey("enabled_packages_json")

class ExtensionStore(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.extensionsDataStore

    private val json = Json { ignoreUnknownKeys = true }

    /** Repositórios guardados, como Flow observável pela UI. */
    val reposFlow: Flow<List<ExtensionRepo>> = dataStore.data.map { prefs ->
        decodeRepos(prefs[KEY_REPOS])
    }

    /** Pacotes de extensão ativados, como Flow observável pela UI. */
    val enabledPackagesFlow: Flow<Set<String>> = dataStore.data.map { prefs ->
        decodeEnabled(prefs[KEY_ENABLED_PACKAGES])
    }

    /** Adiciona um repositório (substitui outro com a mesma URL). */
    suspend fun addRepo(repo: ExtensionRepo) {
        val current = reposFlow.first()
        val updated = (current.filter { it.url != repo.url } + repo)
        dataStore.edit { prefs -> prefs[KEY_REPOS] = json.encodeToString(updated) }
    }

    /** Remove um repositório pela URL; nada acontece se não existir. */
    suspend fun removeRepo(url: String) {
        val current = reposFlow.first()
        val updated = current.filter { it.url != url }
        if (updated.size == current.size) return
        dataStore.edit { prefs -> prefs[KEY_REPOS] = json.encodeToString(updated) }
    }

    /** Ativa ou desativa uma extensão instalada (pelo packageName). */
    suspend fun setEnabled(packageName: String, enabled: Boolean) {
        val current = enabledPackagesFlow.first()
        val updated = if (enabled) current + packageName else current - packageName
        if (updated == current) return
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED_PACKAGES] = json.encodeToString(updated.toList())
        }
    }

    /** Flow: true quando o pacote está ativado. */
    fun isEnabled(packageName: String): Flow<Boolean> =
        enabledPackagesFlow.map { packages -> packageName in packages }

    /** Leitura única: true quando o pacote está ativado. */
    suspend fun isEnabledNow(packageName: String): Boolean =
        enabledPackagesFlow.first().contains(packageName)

    /** Leitura única do conjunto de pacotes ativados. */
    suspend fun enabledPackagesNow(): Set<String> = enabledPackagesFlow.first()

    private fun decodeRepos(raw: String?): List<ExtensionRepo> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ExtensionRepo>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun decodeEnabled(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching { json.decodeFromString<List<String>>(raw) }
            .getOrDefault(emptyList())
            .toSet()
    }
}
