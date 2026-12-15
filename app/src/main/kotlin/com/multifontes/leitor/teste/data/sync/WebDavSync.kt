// Sincronização entre aparelhos via WebDAV (função 4 da 1.4.0).
// Modelo inspirado no MihonSY (progresso, histórico e bookmarks por
// página via WebDAV) e no SyncYomi (GPL-2.0) — ver secção 3.4 do
// relatório de pesquisa. Só a ideia foi copiada.
//
// O servidor SyncYomi (servidor próprio) fica FORA desta versão:
// aqui só há WebDAV, que não precisa de servidor próprio.
//
// Fluxo do syncNow: lê a config -> monta o snapshot local a partir do
// Room (via LibraryRepository) -> baixa o remoto (GET; 404 = ainda não
// há sync) -> mescla com last-write-wins (ver SyncPayload.kt) -> aplica
// no Room as entradas que o remoto venceu -> sobe o mesclado (PUT).
//
// Nada de +18 aqui: esta classe só move progresso/histórico entre o
// Room e o servidor; nunca toca em Work.isAdult nem no bloqueio do
// repositório — o filtro continua todo no LibraryRepository.
package com.multifontes.leitor.teste.data.sync

import android.content.Context
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Resultado de um sync: o que subiu, o que desceu, o que foi mesclado. */
data class SyncResult(
    val uploaded: Boolean,
    val downloaded: Boolean,
    val merged: Int,
    val error: String?
)

class WebDavSync(
    context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true; prettyPrint = true }
) {
    private val store = WebDavStore(context.applicationContext)

    /** Configuração atual (null quando nunca foi guardada). */
    fun configFlow(): Flow<WebDavConfig?> = store.configFlow()

    /** true quando há URL de WebDAV guardada. */
    fun isConfigured(): Flow<Boolean> = store.configFlow().map { config ->
        config != null && config.url.isNotBlank()
    }

    /** Guarda URL, usuário e senha do servidor WebDAV. */
    suspend fun saveConfig(url: String, user: String, pass: String) {
        store.saveConfig(url, user, pass)
    }

    /** Liga/desliga o upload automático ao marcar um capítulo como lido. */
    suspend fun setAutoSync(enabled: Boolean) {
        store.setAutoSync(enabled)
    }

    /**
     * Sincronização completa: sobe o estado local, baixa o remoto,
     * mescla com last-write-wins e aplica no Room o que o remoto
     * venceu. Nunca lança: em falha devolve SyncResult com [SyncResult.error].
     */
    suspend fun syncNow(repository: LibraryRepository): SyncResult {
        val config = currentConfig()
            ?: return SyncResult(false, false, 0, "WebDAV não configurado")
        return try {
            val client = webDavClient(config)
            val local = buildLocalPayload(repository)
            val remoteJson = client.getSyncFile()
            val downloaded = remoteJson != null
            val remote = parseRemote(remoteJson)
            val mergedPayload = mergePayloads(local, remote)
            val applied = applyRemoteWins(repository, local, mergedPayload)
            client.putSyncFile(json.encodeToString(mergedPayload))
            SyncResult(uploaded = true, downloaded = downloaded, merged = applied, error = null)
        } catch (e: Exception) {
            SyncResult(uploaded = false, downloaded = false, merged = 0, error = e.message)
        }
    }

    /**
     * Upload do estado local quando um capítulo é marcado como lido.
     * Só faz upload quando o auto-sync está ligado e há config; fora
     * disso sai em silêncio, sem erro. É só upload — não baixa nem
     * mescla: um upload pode sobrescrever no servidor um progresso
     * remoto mais recente, por isso o sync completo ([syncNow], com
     * last-write-wins) deve correr ao abrir o app.
     */
    suspend fun pushOnRead(repository: LibraryRepository) {
        val config = currentConfig() ?: return
        if (!config.autoSync) return
        try {
            val client = webDavClient(config)
            val local = buildLocalPayload(repository)
            client.putSyncFile(json.encodeToString(local))
        } catch (_: Exception) {
            // Upload de fundo: falha silenciosa, o próximo syncNow resolve.
        }
    }

    private suspend fun currentConfig(): WebDavConfig? = store.configFlow().first()

    private fun webDavClient(config: WebDavConfig): WebDavClient =
        WebDavClient(config.url, config.username, config.password)

    private fun parseRemote(remoteJson: String?): SyncPayload {
        if (remoteJson.isNullOrBlank()) return SyncPayload()
        return try {
            json.decodeFromString<SyncPayload>(remoteJson)
        } catch (_: Exception) {
            // Ficheiro remoto ilegível (ex.: editado à mão): trata como
            // vazio em vez de apagar o estado local com um erro.
            SyncPayload()
        }
    }

    /**
     * Monta o snapshot local a partir do Room. As chaves de obra vêm da
     * união de favoritos + histórico: na prática toda a obra lida está
     * num dos dois (o histórico regista cada capítulo aberto). Um
     * progresso órfão — fora de favoritos e de histórico — não entra
     * no snapshot; não há hoje forma de listar a tabela progress
     * inteira pelo repositório.
     */
    private suspend fun buildLocalPayload(repository: LibraryRepository): SyncPayload {
        val favorites = repository.favoritesFlow().first()
        val history = repository.historyFlow().first()
        val workKeys = LinkedHashSet<String>()
        for (favorite in favorites) workKeys.add(favorite.workKey)
        for (entry in history) workKeys.add(entry.workKey)

        val progressMap = LinkedHashMap<String, SyncProgressEntry>()
        for (workKey in workKeys) {
            val progress = repository.getProgress(workKey)
            if (progress != null) {
                progressMap[workKey] = SyncProgressEntry(progress.lastRead, progress.updatedAt)
            }
        }
        val historyMap = LinkedHashMap<String, SyncHistoryEntry>()
        for (entry in history) {
            historyMap[entry.workKey] = SyncHistoryEntry(
                chapterNumber = entry.chapterNumber,
                chapterTitle = entry.chapterTitle,
                openedAt = entry.openedAt
            )
        }
        // Bookmarks: sem origem local nesta versão (ver SyncPayload.kt).
        return SyncPayload(
            updatedAt = System.currentTimeMillis(),
            progress = progressMap,
            history = historyMap,
            bookmarks = emptyMap()
        )
    }

    /**
     * Aplica no Room as entradas em que o mesclado difere do local
     * (ou seja, as que o remoto venceu). Devolve quantas foram aplicadas.
     * Nota: updateProgress/recordHistory carimbam updatedAt/openedAt com
     * a hora atual — a entrada aplicada fica localmente "mais recente",
     * mas com o mesmo valor, por isso o próximo sync não a reverte.
     */
    private suspend fun applyRemoteWins(
        repository: LibraryRepository,
        local: SyncPayload,
        merged: SyncPayload
    ): Int {
        var applied = 0
        for ((workKey, entry) in merged.progress) {
            val localEntry = local.progress[workKey]
            if (localEntry != entry) {
                repository.updateProgress(workKey, entry.lastRead)
                applied++
            }
        }
        for ((workKey, entry) in merged.history) {
            val localEntry = local.history[workKey]
            if (localEntry != entry) {
                repository.recordHistory(workKey, entry.chapterNumber, entry.chapterTitle)
                applied++
            }
        }
        return applied
    }
}
