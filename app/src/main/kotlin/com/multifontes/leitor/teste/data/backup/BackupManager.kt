// Backup próprio do app em JSON (formato .tachibk — ver TachibkImporter).
//
// A exportação guarda favoritos + progresso (último capítulo lido de
// cada obra). A importação faz merge: o que já é favorito não é
// duplicado, e o progresso importado só é gravado quando a obra entrou
// (ou já estava) na biblioteca. Obras adultas são BLOQUEADAS na
// importação e contadas em [ImportResult.blockedAdult] — nunca guardadas.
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
     * Importa um backup JSON: obras de MangaFlix, Manhastro e AnimeFire
     * entram como favoritos + progresso (último capítulo lido); obras de
     * outras fontes vão para `skipped`; obras adultas vão para
     * `blockedAdult` e nunca são guardadas. Merge: obras que já são
     * favoritas não são duplicadas (mas o progresso importado é gravado).
     */
    suspend fun importBackup(json: String): ImportResult {
        val parsed = TachibkImporter.parse(json)
        val backup = parsed.backup
            ?: return ImportResult(0, 0, 0, listOf(parsed.error ?: "Backup inválido"))
        var imported = 0
        var skipped = 0
        var blockedAdult = 0
        val errors = mutableListOf<String>()
        for (item in backup.works) {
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
