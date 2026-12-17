// Atualização da biblioteca (v1.5.0, tarefa 2a) — por botão
// "Atualizar tudo" na UI. NÃO usa WorkManager (não está nas
// dependências): é uma verificação a pedido, na sessão.
//
// Para cada favorito de mangá, chama mangaDetails, compara o maior
// número de capítulo com o progresso guardado e devolve os que têm
// capítulos novos. Uma obra que falhe (fonte fora do ar, extensão
// desinstalada, obra adulta) é ignorada — nunca trava a verificação
// das outras. Animes não entram aqui (não têm capítulos de mangá).
package com.multifontes.leitor.teste.data.library

import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.db.FavoriteEntity
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.flow.first

/** Uma obra favorita com capítulos novos por ler. */
data class LibraryUpdate(
    val work: Work,
    val newChapters: Int,
    val latestChapter: Float,
)

class LibraryUpdateChecker {

    /**
     * Verifica os favoritos de mangá e devolve só os que têm
     * capítulos novos (número maior que o último lido). Lista vazia
     * quando não há nada novo ou quando tudo falhou.
     */
    suspend fun checkUpdates(repository: LibraryRepository): List<LibraryUpdate> {
        val favorites = runCatching { repository.favoritesFlow().first() }
            .getOrDefault(emptyList())
        val updates = mutableListOf<LibraryUpdate>()
        for (favorite in favorites) {
            if (favorite.isAnime) continue
            val update = runCatching { checkOne(repository, favorite) }.getOrNull()
            if (update != null) updates += update
        }
        return updates
    }

    /** Verificação de um favorito; null quando não há capítulos novos. */
    private suspend fun checkOne(
        repository: LibraryRepository,
        favorite: FavoriteEntity,
    ): LibraryUpdate? {
        val separator = favorite.workKey.indexOf(':')
        if (separator <= 0) return null
        val source = SourceId.fromName(favorite.workKey.substring(0, separator))
        if (source == SourceId.ANIMEFIRE) return null
        val work = Work(
            id = favorite.workKey.substring(separator + 1),
            source = source,
            title = favorite.title,
            coverUrl = favorite.coverUrl,
            description = "",
            genres = emptyList(),
            status = "",
            detailUrl = "",
            extraInfo = "",
            totalChapters = favorite.totalChapters,
        )
        val result = repository.mangaDetails(work)
        val chapters = result.second
        if (chapters.isEmpty()) return null
        val latest = chapters.maxOf { it.number }
        val lastRead = repository.getProgress(favorite.workKey)?.lastRead ?: 0f
        val newCount = chapters.count { it.number > lastRead }
        if (newCount <= 0) return null
        return LibraryUpdate(
            work = result.first,
            newChapters = newCount,
            latestChapter = latest,
        )
    }
}
