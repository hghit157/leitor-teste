// "Recents" (função 6b da 1.4.0 — página "Recents" do TachiyomiJ2K;
// ver report.md §1.4 e §3.1): continuar de onde parou, obras novas e
// capítulos novos. Tudo a partir do Room + dos endpoints de lançamentos
// que o LibraryRepository já tem — nenhum endpoint novo.
package com.multifontes.leitor.teste.data.stats

import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope

/** Uma obra para "continuar de onde parou". */
data class RecentContinue(
    val workKey: String,
    val title: String,
    val coverUrl: String?,
    val isAnime: Boolean,
    /** Último capítulo/episódio aberto. */
    val lastChapterNumber: Float,
    val lastChapterTitle: String,
    /** Próximo capítulo a ler (`lastRead + 1`), ou null se nunca foi lido. */
    val nextChapterNumber: Float?,
    /** Fracção lida (0..1), ou null quando o total é desconhecido. */
    val progressFraction: Float?,
    val openedAt: Long,
)

/** Uma obra favoritada recentemente. */
data class RecentWork(
    val workKey: String,
    val title: String,
    val coverUrl: String?,
    val isAnime: Boolean,
    val addedAt: Long,
)

data class RecentsData(
    /** Obras do histórico, da mais recente à mais antiga. */
    val continueReading: List<RecentContinue> = emptyList(),
    /** Favoritos mais recentes, por `addedAt`. */
    val newWorks: List<RecentWork> = emptyList(),
    /**
     * "Capítulos novos": NÃO há endpoint de updates por obra nesta
     * versão (nenhuma fonte devolve "o que há de novo nesta obra"), por
     * isso este campo é preenchido com os últimos lançamentos das
     * fontes (`latestManga(1)` + `latestAnime(1)`) — é uma aproximação
     * de descoberta, não os capítulos novos das obras da biblioteca.
     * Falha de rede aqui não quebra o resto: devolve lista vazia.
     */
    val newChapters: List<Work> = emptyList(),
)

object RecentsRepository {

    /** Nº máximo de itens em cada secção. */
    private const val MAX_ITEMS: Int = 10

    suspend fun recents(repository: LibraryRepository): RecentsData {
        val favorites = repository.favoritesFlow().first()
        val history = repository.historyFlow().first()
        val favoritesByKey = favorites.associateBy { it.workKey }

        val continueReading = supervisorScope {
            history.take(MAX_ITEMS).map { entry ->
                async {
                    val fav = favoritesByKey[entry.workKey]
                    val lastRead = runCatching {
                        repository.getProgress(entry.workKey)?.lastRead
                    }.getOrNull()
                    val total = (fav?.totalChapters ?: 0).toFloat()
                    RecentContinue(
                        workKey = entry.workKey,
                        title = fav?.title ?: entry.chapterTitle,
                        coverUrl = fav?.coverUrl,
                        isAnime = fav?.isAnime ?: false,
                        lastChapterNumber = entry.chapterNumber,
                        lastChapterTitle = entry.chapterTitle,
                        nextChapterNumber = lastRead?.takeIf { it > 0f }?.plus(1f),
                        progressFraction = if (total > 0f) {
                            (entry.chapterNumber / total).coerceIn(0f, 1f)
                        } else {
                            null
                        },
                        openedAt = entry.openedAt,
                    )
                }
            }.awaitAll()
        }

        val newWorks = favorites.take(MAX_ITEMS).map { fav ->
            RecentWork(
                workKey = fav.workKey,
                title = fav.title,
                coverUrl = fav.coverUrl,
                isAnime = fav.isAnime,
                addedAt = fav.addedAt,
            )
        }

        // Últimos lançamentos das fontes (ver KDoc de RecentsData).
        // Uma fonte fora do ar não pode deitar os Recents abaixo.
        val newChapters = supervisorScope {
            val manga = async { runCatching { repository.latestManga(1) }.getOrDefault(emptyList()) }
            val anime = async { runCatching { repository.latestAnime(1) }.getOrDefault(emptyList()) }
            (manga.await() + anime.await()).take(MAX_ITEMS)
        }

        return RecentsData(
            continueReading = continueReading,
            newWorks = newWorks,
            newChapters = newChapters,
        )
    }
}
