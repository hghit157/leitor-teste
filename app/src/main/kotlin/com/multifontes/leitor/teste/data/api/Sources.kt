// Contratos das fontes, usados pela UI (Home/Search/Details/Anime/Reader).
package com.multifontes.leitor.teste.data.api

import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.Episode
import com.multifontes.leitor.teste.model.Work

/** Fonte de mangá/manhwa (MangaFlix, Manhastro). */
interface MangaSource {
    /** Populares (page ignorado quando a API não pagina — devolve a lista toda). */
    suspend fun popular(page: Int): List<Work>

    /** Últimos lançamentos. */
    suspend fun latest(page: Int): List<Work>

    /** Busca por texto; sem texto, cai para os últimos lançamentos. */
    suspend fun search(query: String, page: Int): List<Work>

    /** Obra completa + lista de capítulos (ordenada por número). */
    suspend fun details(work: Work): Pair<Work, List<Chapter>>

    /** URLs das imagens das páginas de um capítulo, na ordem de leitura. */
    suspend fun pages(chapter: Chapter): List<String>

    /**
     * Texto de um capítulo de novel, ou null quando a fonte não tem
     * capítulos de texto ou o capítulo é de imagens. Por omissão null —
     * só a Manhastro implementa (o texto vem em `GET /paginas/{id}` com
     * `data.text == true`). A UI deve chamar isto antes de `pages()`:
     * se devolver texto, abre o leitor de texto; senão, `pages()`.
     */
    suspend fun textContent(chapter: Chapter): String? = null
}

/** Fonte de anime (AnimeFire): listagem + player nativo via API interna. */
interface AnimeSource {
    suspend fun popular(page: Int): List<Work>
    suspend fun latest(page: Int): List<Work>
    suspend fun search(query: String, page: Int): List<Work>

    /** Anime completo + lista de episódios (ordenada por número). */
    suspend fun details(work: Work): Pair<Work, List<Episode>>
}

/** As fontes do app, já instanciadas. Só estas três — nada de Animes Online, nada +18. */
object Sources {
    val mangaFlix: MangaSource = MangaFlixApi()
    val manhastro: MangaSource = ManhastroApi()
    val animeFire: AnimeSource = AnimeFireApi()

    /** Fontes de mangá/manhwa (para a busca em "Todas"). */
    val mangaSources: List<MangaSource> = listOf(mangaFlix, manhastro)
}
