// Payload JSON do ficheiro de sync (otaku-life-teste-sync.json).
// Formato próprio, inspirado no modelo do MihonSY: canais separados
// para progresso, histórico e bookmarks por página — aqui num único
// ficheiro JSON, porque o WebDAV não precisa de servidor próprio.
//
// Resolução de conflito: last-write-wins por entrada. Cada entrada
// carrega o seu próprio timestamp (updatedAt/openedAt); na mescla
// vence o maior. Em empate vence o local (determinístico, sem depender
// da ordem). Não há "tombstones" nesta versão: apagar um favorito ou
// limpar o histórico local não apaga o dado remoto — o remoto volta
// no próximo sync. Deleções propagadas ficam para uma versão futura.
//
// Bookmarks: a chave do capítulo é o número como String ("1", "0.5"),
// porque chaves de mapa em JSON são sempre Strings. Não há origem
// local para bookmarks nesta versão — o Room v1 não tem tabela de
// bookmarks e o schema não pode mudar — por isso o mapa local sai
// sempre vazio e os bookmarks remotos são preservados na mescla, mas
// não são aplicados no banco. Quando houver tabela local, é só ligar
// a leitura/escrita aqui e em WebDavSync.
package com.multifontes.leitor.teste.data.sync

import kotlinx.serialization.Serializable

/** Último capítulo lido de uma obra. */
@Serializable
data class SyncProgressEntry(
    val lastRead: Float,
    val updatedAt: Long
)

/** Último capítulo aberto de uma obra. */
@Serializable
data class SyncHistoryEntry(
    val chapterNumber: Float,
    val chapterTitle: String,
    val openedAt: Long
)

/** Página marcada numa obra: página dentro do capítulo + quando foi marcada. */
@Serializable
data class SyncBookmarkEntry(
    val page: Int,
    val updatedAt: Long
)

/**
 * Conteúdo completo do ficheiro de sync.
 * As chaves dos mapas são workKeys ("${source.name}:${work.id}",
 * ver LibraryRepository.workKey). Bookmarks: workKey -> nº do capítulo
 * como String -> marcador.
 */
@Serializable
data class SyncPayload(
    val version: Int = SYNC_PAYLOAD_VERSION,
    val updatedAt: Long = 0L,
    val progress: Map<String, SyncProgressEntry> = emptyMap(),
    val history: Map<String, SyncHistoryEntry> = emptyMap(),
    val bookmarks: Map<String, Map<String, SyncBookmarkEntry>> = emptyMap()
)

/**
 * Mescla local + remoto com last-write-wins por entrada.
 * Devolve o payload mesclado. O chamador decide o que aplicar no
 * banco comparando o mesclado com o local (entradas diferentes do
 * local são as que o remoto venceu).
 */
fun mergePayloads(local: SyncPayload, remote: SyncPayload): SyncPayload {
    val mergedProgress = mergeMaps(local.progress, remote.progress) { a, b ->
        pickNewer(a.updatedAt, b.updatedAt, a, b)
    }
    val mergedHistory = mergeMaps(local.history, remote.history) { a, b ->
        pickNewer(a.openedAt, b.openedAt, a, b)
    }
    val mergedBookmarks = mergeMaps(local.bookmarks, remote.bookmarks) { a, b ->
        mergeMaps(a, b) { x, y -> pickNewer(x.updatedAt, y.updatedAt, x, y) }
    }

    return SyncPayload(
        version = SYNC_PAYLOAD_VERSION,
        updatedAt = maxOf(local.updatedAt, remote.updatedAt, System.currentTimeMillis()),
        progress = mergedProgress,
        history = mergedHistory,
        bookmarks = mergedBookmarks
    )
}

/**
 * Mescla dois mapas chave a chave. Chaves só de um lado passam diretas;
 * chaves nos dois lados são resolvidas por [resolve].
 */
private fun <K, V> mergeMaps(
    local: Map<K, V>,
    remote: Map<K, V>,
    resolve: (V, V) -> V
): Map<K, V> {
    val result = LinkedHashMap<K, V>(local.size + remote.size)
    result.putAll(local)
    for ((key, remoteValue) in remote) {
        val localValue = result[key]
        result[key] = if (localValue == null) remoteValue else resolve(localValue, remoteValue)
    }
    return result
}

/**
 * Last-write-wins entre dois valores com timestamp. Em empate vence o
 * local (determinístico, sem depender da ordem).
 */
private fun <T> pickNewer(
    localTime: Long,
    remoteTime: Long,
    localValue: T,
    remoteValue: T
): T {
    return if (remoteTime > localTime) remoteValue else localValue
}
