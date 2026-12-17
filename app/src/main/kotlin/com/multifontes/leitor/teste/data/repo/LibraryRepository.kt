// Repositório da biblioteca local + acesso às fontes (mangá e anime).
// É a única porta de entrada da UI e do player para o catálogo: todo
// método de lista/busca descarta obras adultas, e os detalhes de uma
// obra adulta lançam IllegalStateException — nada de +18 no app, sem
// exceções (ver Work.isAdult, preenchido só pela Manhastro).
package com.multifontes.leitor.teste.data.repo

import com.multifontes.leitor.teste.data.api.AnimeFireApi
import com.multifontes.leitor.teste.data.api.AnimeFireStream
import com.multifontes.leitor.teste.data.api.MangaSource
import com.multifontes.leitor.teste.data.api.Sources
import com.multifontes.leitor.teste.data.api.WorkIdNormalizer
import com.multifontes.leitor.teste.data.extensions.ExtensionRegistry
import com.multifontes.leitor.teste.db.FavoriteEntity
import com.multifontes.leitor.teste.db.HistoryEntity
import com.multifontes.leitor.teste.db.LibraryDao
import com.multifontes.leitor.teste.db.ProgressEntity
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.Episode
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.flow.Flow

class LibraryRepository(private val dao: LibraryDao) {

    companion object {
        /** Chave de uma obra no banco: "${source.name}:${work.id}". */
        fun workKey(work: Work): String = "${work.source.name}:${work.id}"
    }

    // ---------- Favoritos ----------

    /** Favoritos (mangá + anime), do mais recente ao mais antigo. */
    fun favoritesFlow(): Flow<List<FavoriteEntity>> = dao.favorites()

    /** Só os favoritos de anime, do mais recente ao mais antigo. */
    fun animeFavoritesFlow(): Flow<List<FavoriteEntity>> = dao.animeFavorites()

    /**
     * Alterna o favorito: insere se a obra não está favoritada e devolve true,
     * ou remove se já está e devolve false. Obra adulta nunca entra:
     * lança IllegalStateException.
     */
    suspend fun toggleFavorite(work: Work): Boolean {
        if (work.isAdult) throw IllegalStateException("Conteúdo adulto bloqueado")
        val key = workKey(work)
        return if (dao.isFavorite(key)) {
            dao.deleteFavorite(key)
            false
        } else {
            dao.insertFavorite(
                FavoriteEntity(
                    workKey = key,
                    title = work.title,
                    coverUrl = work.coverUrl,
                    source = work.source.name,
                    isAnime = work.source == SourceId.ANIMEFIRE,
                    addedAt = System.currentTimeMillis(),
                    totalChapters = work.totalChapters
                )
            )
            true
        }
    }

    /** true quando a obra já está nos favoritos. */
    suspend fun isFavorite(workKey: String): Boolean = dao.isFavorite(workKey)

    /**
     * Remove uma obra dos favoritos (sem alternar). A migração usa este
     * método quando `removeSource` for true, em vez de `toggleFavorite`.
     */
    suspend fun removeFavorite(workKey: String) {
        dao.deleteFavorite(workKey)
    }

    // ---------- Progresso e histórico ----------

    /** Progresso de uma obra (último capítulo lido), ou null se nunca foi lida. */
    suspend fun getProgress(workKey: String): ProgressEntity? = dao.getProgress(workKey)

    /** Grava o último capítulo lido de uma obra. */
    suspend fun updateProgress(workKey: String, chapter: Float) {
        dao.upsertProgress(
            ProgressEntity(
                workKey = workKey,
                lastRead = chapter,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /** Regista um capítulo aberto no histórico de leitura. */
    suspend fun recordHistory(workKey: String, chapterNumber: Float, chapterTitle: String) {
        dao.upsertHistory(
            HistoryEntity(
                workKey = workKey,
                chapterNumber = chapterNumber,
                chapterTitle = chapterTitle,
                openedAt = System.currentTimeMillis()
            )
        )
    }

    /** Histórico de leitura, da obra aberta mais recentemente à mais antiga. */
    fun historyFlow(): Flow<List<HistoryEntity>> = dao.history()

    // ---------- Catálogo de mangá/manhwa (MangaFlix + Manhastro) ----------

    /** Populares das fontes de mangá ativas (embutidas + extensões), sem obras adultas. */
    suspend fun popularManga(page: Int): List<Work> =
        aggregateManga { source -> source.popular(page) }

    /** Últimos lançamentos das fontes de mangá ativas, sem obras adultas. */
    suspend fun latestManga(page: Int): List<Work> =
        aggregateManga { source -> source.latest(page) }

    /** Busca nas fontes de mangá ativas (embutidas + extensões), sem obras adultas. */
    suspend fun searchManga(query: String, page: Int): List<Work> =
        aggregateManga { source -> source.search(query, page) }

    /**
     * Busca global (tarefa 2b): o mesmo que [searchManga] — agrega
     * TODAS as fontes de mangá ativas, incluindo extensões, com
     * try/catch por fonte. Ponto de entrada nomeado para a UI.
     */
    suspend fun searchAllManga(query: String, page: Int): List<Work> =
        searchManga(query, page)

    /**
     * Agrega uma chamada de lista por TODAS as fontes de mangá
     * ativas (embutidas primeiro, extensões depois), com try/catch
     * POR FONTE — uma extensão má (ou uma embutida fora do ar) não
     * mata a busca das outras. Deduplica por workKey e descarta
     * obras adultas. Mudança de comportamento da 1.5.0: antes, uma
     * fonte embutida a falhar derrubava a chamada toda; agora só
     * contribui com nada (o FeedRepository já tratava o erro
     * por chamada; o isolamento passou a ser por fonte).
     */
    private suspend fun aggregateManga(
        call: suspend (MangaSource) -> List<Work>,
    ): List<Work> {
        val works = mutableListOf<Work>()
        for (source in ExtensionRegistry.activeMangaSources()) {
            val result = runCatching { call(source) }.getOrDefault(emptyList())
            works += result
        }
        val seen = HashSet<String>()
        return works
            .filter { !it.isAdult }
            .filter { work -> seen.add(workKey(work)) }
    }

    // ---------- Catálogo de anime (AnimeFire) ----------

    /** Animes populares, sem obras adultas. */
    suspend fun popularAnime(page: Int): List<Work> =
        Sources.animeFire.popular(page).filter { !it.isAdult }

    /** Animes com episódios recentes, sem obras adultas. */
    suspend fun latestAnime(page: Int): List<Work> =
        Sources.animeFire.latest(page).filter { !it.isAdult }

    /** Busca de animes, sem obras adultas. */
    suspend fun searchAnime(query: String, page: Int): List<Work> =
        Sources.animeFire.search(query, page).filter { !it.isAdult }

    // ---------- Detalhes e páginas ----------

    /**
     * Obra completa + lista de capítulos (ordenada por número).
     * Lança IllegalStateException quando a obra é adulta — nem os
     * detalhes abrem. O id é normalizado para o formato da API antes
     * da chamada (obras vindas do backup guardam o caminho do site).
     */
    suspend fun mangaDetails(work: Work): Pair<Work, List<Chapter>> {
        if (work.isAdult) throw IllegalStateException("Conteúdo adulto bloqueado")
        val source = when (work.source) {
            SourceId.MANGAFLIX -> Sources.mangaFlix
            SourceId.MANHASTRO -> Sources.manhastro
            SourceId.ANIMEFIRE -> throw IllegalArgumentException("Anime não tem capítulos de mangá")
            // Extensão v1: resolve pela fonte ativa; sem ela (desinstalada
            // ou desativada) o erro é claro — a UI mostra "tentar de novo".
            SourceId.EXTENSION -> ExtensionRegistry.sourceForWork(work)
                ?: throw IllegalArgumentException("Extensão da obra não instalada ou desativada")
        }
        val result = if (work.source == SourceId.EXTENSION) {
            // O id de extensão ("<extensão>::<remoto>") não se normaliza.
            source.details(work)
        } else {
            source.details(WorkIdNormalizer.normalizeWork(work))
        }
        if (result.first.isAdult) throw IllegalStateException("Conteúdo adulto bloqueado")
        return result
    }

    /**
     * Anime completo + lista de episódios (ordenada por número).
     * Lança IllegalStateException quando a obra é adulta.
     */
    suspend fun animeDetails(work: Work): Pair<Work, List<Episode>> {
        if (work.isAdult) throw IllegalStateException("Conteúdo adulto bloqueado")
        if (work.source != SourceId.ANIMEFIRE) {
            throw IllegalArgumentException("Só animes do AnimeFire têm episódios")
        }
        val result = Sources.animeFire.details(WorkIdNormalizer.normalizeWork(work))
        if (result.first.isAdult) throw IllegalStateException("Conteúdo adulto bloqueado")
        return result
    }

    /** URLs das imagens das páginas de um capítulo, na ordem de leitura. */
    suspend fun chapterPages(chapter: Chapter): List<String> {
        val source = when (chapter.source) {
            SourceId.MANGAFLIX -> Sources.mangaFlix
            SourceId.MANHASTRO -> Sources.manhastro
            SourceId.ANIMEFIRE -> throw IllegalArgumentException("Anime não tem páginas de capítulo")
            SourceId.EXTENSION -> ExtensionRegistry.sourceForChapter(chapter)
                ?: throw IllegalArgumentException("Extensão do capítulo não instalada ou desativada")
        }
        return source.pages(chapter)
    }

    /**
     * Resolve o stream HLS de um episódio na hora de tocar; null quando
     * não há stream válido (o player cai para o WebView).
     */
    suspend fun resolveAnimeStream(episode: Episode, dubbed: Boolean): AnimeFireStream? {
        val api = Sources.animeFire
        if (api !is AnimeFireApi) return null
        return api.resolveStream(episode, dubbed)
    }

    /** true quando a obra é adulta (+18) e tem de ficar fora do app. */
    fun isAdult(work: Work): Boolean = work.isAdult
}
