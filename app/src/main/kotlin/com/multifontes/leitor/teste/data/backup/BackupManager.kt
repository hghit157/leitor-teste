// Backup do app: exporta em JSON próprio (ver TachibkImporter) e importa
// dois formatos — o JSON próprio e o .tachibk REAL do Komikku (gzip +
// protobuf, formato Mihon; ver RealTachibkImporter).
//
// A exportação guarda favoritos + progresso (último capítulo lido de
// cada obra). A importação faz merge: o que já é favorito não é
// duplicado, e o progresso importado só é gravado quando a obra entrou
// (ou já estava) na biblioteca. Obras adultas são BLOQUEADAS na
// importação e contadas em [ImportResult.blockedAdult] — nunca guardadas
// (só o JSON tem flag de adulto; o proto do Mihon não tem).
package com.multifontes.leitor.teste.data.backup

import com.multifontes.leitor.teste.data.api.WorkIdNormalizer
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.flow.first

/** Resumo de uma importação de backup. */
data class ImportResult(
    /** Obras que entraram nos favoritos. */
    val imported: Int,
    /** Obras ignoradas (já favoritas, ou de fonte desconhecida). */
    val skipped: Int,
    /** Obras adultas bloqueadas — nunca guardadas. */
    val blockedAdult: Int,
    /** Erros por obra (e erro de parse, quando o ficheiro não leu). */
    val errors: List<String>
)

class BackupManager(private val repository: LibraryRepository) {

    /**
     * Monta o JSON do backup com o estado atual da biblioteca:
     * favoritos + último capítulo lido (número e nome) de cada obra.
     * O `url` de cada obra é o id da API guardado (o favorito não guarda
     * o caminho do site); a importação normaliza-o de volta para o id
     * da API, por isso o backup faz round-trip.
     */
    suspend fun exportBackup(): String {
        val favorites = repository.favoritesFlow().first()
        val historyByWorkKey = repository.historyFlow().first().associateBy { it.workKey }
        val works = favorites.map { fav ->
            val progress = repository.getProgress(fav.workKey)
            val history = historyByWorkKey[fav.workKey]
            TachibkWorkJson(
                sourceId = sourceIdFor(fav.source),
                source = fav.source,
                url = fav.workKey.substringAfter(":"),
                title = fav.title,
                coverUrl = fav.coverUrl,
                totalChapters = fav.totalChapters,
                lastReadChapterNumber = progress?.lastRead?.takeIf { it > 0f },
                lastReadChapterName = history?.chapterTitle,
                adult = false
            )
        }
        return TachibkImporter.encode(
            TachibkBackupJson(
                exportedAt = System.currentTimeMillis(),
                works = works
            )
        )
    }

    /**
     * Importa um backup a partir dos bytes do ficheiro, detetando o
     * formato pelo conteúdo:
     * - JSON do próprio app (começa por `{`): o formato que [exportBackup]
     *   escreve — parseia com [TachibkImporter] e faz round-trip;
     * - .tachibk real do Komikku (gzip + protobuf, formato Mihon):
     *   parseia com [RealTachibkImporter] — as obras de MangaFlix e
     *   Manhastro entram como favoritos + progresso (último capítulo
     *   lido); as de outras fontes vão para `skipped`. O proto do Mihon
     *   não tem flag de adulto, por isso `blockedAdult` é sempre 0
     *   neste formato.
     * - Qualquer outra coisa: erro claro, sem importar nada.
     *
     * Obras de MangaFlix, Manhastro e AnimeFire entram como favoritos +
     * progresso (último capítulo lido); obras de outras fontes vão para
     * `skipped`; obras adultas (só no JSON) vão para `blockedAdult` e
     * nunca são guardadas. Merge: obras que já são favoritas não são
     * duplicadas (mas o progresso importado é gravado).
     */
    suspend fun importBackup(bytes: ByteArray): ImportResult {
        return when {
            startsWithJson(bytes) -> {
                // Tira um eventual BOM UTF-8: o parser JSON rejeita-o no início.
                val parsed = TachibkImporter.parse(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
                val backup = parsed.backup
                    ?: return ImportResult(0, 0, 0, listOf(parsed.error ?: "Backup inválido"))
                importWorks(backup.works, initialSkipped = 0)
            }
            isGzip(bytes) -> {
                val parsed = RealTachibkImporter.parse(bytes)
                if (parsed.error != null) {
                    return ImportResult(0, 0, 0, listOf(parsed.error))
                }
                importWorks(parsed.works.map { it.toWorkJson() }, initialSkipped = parsed.skipped.size)
            }
            else -> ImportResult(
                0, 0, 0,
                listOf("Ficheiro não reconhecido: não é um backup JSON do app nem um .tachibk (gzip+protobuf) do Komikku")
            )
        }
    }

    /** JSON do app: primeiro byte significativo é `{` (ignora BOM e espaços). */
    private fun startsWithJson(bytes: ByteArray): Boolean {
        var i = 0
        // BOM UTF-8 (EF BB BF).
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            i = 3
        }
        while (i < bytes.size) {
            val b = bytes[i]
            // Espaço, \n, \r, \t.
            if (b == 0x20.toByte() || b == 0x0A.toByte() || b == 0x0D.toByte() || b == 0x09.toByte()) {
                i++
                continue
            }
            return b == 0x7B.toByte() // '{'
        }
        return false
    }

    /** gzip: magic 0x1F 0x8B. */
    private fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()

    /** Obra do backup real (.tachibk) convertida para o modelo da importação. */
    private fun RealTachibkWork.toWorkJson(): TachibkWorkJson = TachibkWorkJson(
        sourceId = sourceId,
        source = when (sourceId) {
            MANGAFLIX_SOURCE_ID -> "MANGAFLIX"
            MANHASTRO_SOURCE_ID -> "MANHASTRO"
            else -> ""
        },
        url = url,
        title = title,
        coverUrl = coverUrl,
        totalChapters = totalChapters,
        lastReadChapterNumber = lastReadChapter?.number,
        lastReadChapterName = lastReadChapter?.name,
        // O proto do Mihon não tem flag de adulto.
        adult = false
    )

    /**
     * Grava as obras do backup (de qualquer dos dois formatos) como
     * favoritos + progresso. `initialSkipped` conta as obras que o
     * parse já descartou (ex.: outras fontes no .tachibk real).
     */
    private suspend fun importWorks(items: List<TachibkWorkJson>, initialSkipped: Int): ImportResult {
        var imported = 0
        var skipped = initialSkipped
        var blockedAdult = 0
        val errors = mutableListOf<String>()
        for (item in items) {
            if (item.adult) {
                blockedAdult++
                continue
            }
            val source = sourceFrom(item) ?: run {
                skipped++
                continue
            }
            // O backup guarda o caminho do site no url (ex.:
            // "/br/manga/<hex>") e cada details() espera o id da API —
            // extrai-se o id aqui; o caminho fica guardado em detailUrl.
            val id = WorkIdNormalizer.normalizeId(source, item.url)
                .ifBlank { item.title }
            if (item.title.isBlank() || id.isBlank()) {
                skipped++
                continue
            }
            val work = Work(
                id = id,
                source = source,
                title = item.title,
                coverUrl = item.coverUrl,
                description = "",
                genres = emptyList(),
                status = "",
                detailUrl = item.url,
                extraInfo = "",
                totalChapters = item.totalChapters
            )
            val workKey = LibraryRepository.workKey(work)
            try {
                if (repository.isFavorite(workKey)) {
                    skipped++
                } else {
                    repository.toggleFavorite(work)
                    imported++
                }
                val last = item.lastReadChapterNumber
                if (last != null && last > 0f) {
                    repository.updateProgress(workKey, last)
                    repository.recordHistory(
                        workKey,
                        last,
                        item.lastReadChapterName.orEmpty()
                    )
                }
            } catch (e: Exception) {
                errors.add("${item.title}: ${e.message}")
            }
        }
        return ImportResult(imported, skipped, blockedAdult, errors)
    }

    /** Fonte de uma obra do backup: pelo nome, senão pelo id do .tachibk. */
    private fun sourceFrom(item: TachibkWorkJson): SourceId? {
        val byName = runCatching { SourceId.valueOf(item.source) }.getOrNull()
        if (byName != null) return byName
        return when (item.sourceId) {
            MANGAFLIX_SOURCE_ID -> SourceId.MANGAFLIX
            MANHASTRO_SOURCE_ID -> SourceId.MANHASTRO
            else -> null
        }
    }
}
