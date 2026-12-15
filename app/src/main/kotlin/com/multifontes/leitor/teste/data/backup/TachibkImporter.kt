// Formato JSON do backup do app teste, na estrutura do .tachibk do
// Mihon/Komikku (obra + capítulos lidos), mas em JSON em vez de
// gzip+protobuf — é o que o [BackupManager] exporta e importa.
//
// Cada obra carrega o id de fonte do .tachibk (campo 1 da obra no
// protobuf) para o backup continuar reconhecível fora do app, e o nome
// da fonte do app ("MANGAFLIX", "MANHASTRO", "ANIMEFIRE") para a
// importação não depender só do id numérico. O campo `adult` marca
// obras +18: a importação bloqueia-as sempre (ver BackupManager).
//
// Números de campo/ids tirados de
// ~/workspace/leitor-manga/.../data/backup/TachibkImporter.kt
// (confirmados no backup real do usuário).
package com.multifontes.leitor.teste.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Ids de fonte do backup .tachibk que o app sabe importar. */
const val MANGAFLIX_SOURCE_ID: Long = 6813136769153267900L
const val MANHASTRO_SOURCE_ID: Long = 5123733616022476906L

/** Id de fonte do .tachibk para o nome de fonte do app; 0 quando não há (AnimeFire). */
fun sourceIdFor(sourceName: String): Long = when (sourceName) {
    "MANGAFLIX" -> MANGAFLIX_SOURCE_ID
    "MANHASTRO" -> MANHASTRO_SOURCE_ID
    else -> 0L
}

/** Backup JSON completo (version = 1). */
@Serializable
data class TachibkBackupJson(
    val version: Int = 1,
    /** Quando o backup foi exportado, em milissegundos desde a época Unix. */
    val exportedAt: Long,
    val works: List<TachibkWorkJson> = emptyList()
)

/** Uma obra do backup: favoritos + último capítulo lido. */
@Serializable
data class TachibkWorkJson(
    /** Id de fonte do .tachibk (0 quando a fonte não existe no Komikku). */
    val sourceId: Long = 0L,
    /** Nome da fonte do app: "MANGAFLIX", "MANHASTRO" ou "ANIMEFIRE". */
    val source: String,
    /**
     * Caminho/URL da obra no site (ex.: "/br/manga/<hex>") ou, nos
     * backups exportados por este app, o id da API. A importação
     * normaliza-o para o id da API (ver WorkIdNormalizer).
     */
    val url: String,
    val title: String,
    val coverUrl: String? = null,
    val totalChapters: Int = 0,
    /** Número do último capítulo lido, ou null se a obra nunca foi lida. */
    val lastReadChapterNumber: Float? = null,
    val lastReadChapterName: String? = null,
    /** Obra adulta (+18): a importação bloqueia-a sempre, nunca a guarda. */
    val adult: Boolean = false
)

/** Resultado do parse de um backup JSON. */
data class TachibkParseResult(
    val backup: TachibkBackupJson?,
    /** Mensagem de erro quando o texto não pôde ser lido (backup fica null). */
    val error: String?
)

object TachibkImporter {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    /** Serializa um backup para o JSON de exportação. */
    fun encode(backup: TachibkBackupJson): String = json.encodeToString(backup)

    /**
     * Parseia o JSON de um backup. Nunca lança exceção: em caso de erro
     * devolve [TachibkParseResult] com [TachibkParseResult.error].
     */
    fun parse(text: String): TachibkParseResult = try {
        TachibkParseResult(json.decodeFromString<TachibkBackupJson>(text), null)
    } catch (e: Exception) {
        TachibkParseResult(null, "Falha ao ler o backup: ${e.message}")
    }
}
