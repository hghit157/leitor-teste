// Recomendações sem tracker (função 8 da 1.4.0) — sem login em
// MAL/AniList: usa só os géneros das obras favoritas e os populares
// das 3 fontes.
//
// Referência (research report §3.2): o TachiyomiSY recomenda via MAL
// e AniList + "Similar Manga" do Neko; o Komikku mostra as
// "Suggestions" do próprio site da fonte; o Kotatsu tem recomendações
// com filtros. Sem tracker, o equivalente local é a sobreposição de
// géneros com os populares — é o que está implementado aqui.
//
// ESCOLHA DOCUMENTADA — géneros dos favoritos: a assinatura recebe
// List<Work>, e os favoritos guardados no banco (FavoriteEntity) só
// têm título/capa/fonte — o Work completo nem sempre está guardado.
// Por isso:
//  1. usam-se primeiro os géneros que já vêm em cada Work passado;
//  2. só os favoritos com géneros vazios é que pedem detalhes ao
//     repositório (mangaDetails/animeDetails), até
//     MAX_DETAIL_CALLS chamadas, e cada falha é ignorada em silêncio
//     (o favorito continua a contar sem géneros).
// Isto evita uma chamada de rede por favorito quando a UI já tem os
// géneros, e limita o custo quando não tem.
//
// +18: os candidatos vêm de popularManga/popularAnime, que já filtram
// obras adultas no repositório; aqui confirma-se de novo com
// !isAdult por defesa, sem tocar no filtro do repositório.
package com.multifontes.leitor.teste.data.feed

import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import java.util.Locale

/** Teto de recomendações devolvidas. */
const val MAX_RECOMMENDATIONS = 20

/** Teto de chamadas de detalhes para enriquecer favoritos sem géneros. */
const val MAX_DETAIL_CALLS = 5

/**
 * Recomenda obras a partir dos favoritos: devolve obras de
 * popularManga/popularAnime que partilhem géneros com os favoritos e
 * NÃO estejam nos favoritos, ordenadas pelo nº de géneros em comum
 * (desempate por título, para a ordem ser estável).
 *
 * Sem favoritos (ou sem géneros em nenhum deles) devolve lista vazia:
 * não há base para recomendar sem inventar. Se as chamadas de
 * populares falharem, devolve o que conseguiu juntar (ou vazio) —
 * nunca lança por falha de fonte.
 */
suspend fun recommend(
    repository: LibraryRepository,
    favoriteWorks: List<Work>
): List<Work> {
    if (favoriteWorks.isEmpty()) return emptyList()

    val favoriteGenres = favoriteGenres(repository, favoriteWorks)
    if (favoriteGenres.isEmpty()) return emptyList()

    val favoriteKeys = favoriteWorks
        .map { work -> LibraryRepository.workKey(work) }
        .toSet()
    val favoriteTitles = favoriteWorks
        .map { work -> work.source.name + "|" + normalizeTitle(work.title) }
        .toSet()

    val candidates = mutableListOf<Work>()
    runCatching { repository.popularManga(1) }
        .onSuccess { works -> candidates += works }
    runCatching { repository.popularAnime(1) }
        .onSuccess { works -> candidates += works }

    val scored = candidates
        .filter { work -> !work.isAdult }
        .filter { work -> LibraryRepository.workKey(work) !in favoriteKeys }
        .filter { work -> work.source.name + "|" + normalizeTitle(work.title) !in favoriteTitles }
        .map { work -> work to sharedGenreCount(work, favoriteGenres) }
        .filter { scoredWork -> scoredWork.second > 0 }
        .sortedWith(
            compareByDescending<Pair<Work, Int>> { it.second }
                .thenBy { it.first.title.lowercase(Locale.ROOT) }
        )

    return scored.take(MAX_RECOMMENDATIONS).map { scoredWork -> scoredWork.first }
}

/**
 * Géneros normalizados de todos os favoritos. Usa os géneros do Work
 * quando existem; para os favoritos sem géneros, busca os detalhes
 * (limitado a [MAX_DETAIL_CALLS] chamadas; falhas ignoradas).
 */
private suspend fun favoriteGenres(
    repository: LibraryRepository,
    favoriteWorks: List<Work>
): Set<String> {
    val genres = HashSet<String>()
    var detailCalls = 0

    for (work in favoriteWorks) {
        val workGenres = work.genres
        if (workGenres.isNotEmpty()) {
            genres += workGenres.map { genre -> normalizeGenre(genre) }
            continue
        }
        if (detailCalls >= MAX_DETAIL_CALLS) continue
        detailCalls++
        val detailed = runCatching {
            when (work.source) {
                SourceId.ANIMEFIRE -> repository.animeDetails(work).first
                SourceId.MANGAFLIX, SourceId.MANHASTRO, SourceId.EXTENSION ->
                    repository.mangaDetails(work).first
            }
        }.getOrNull()
        val detailedGenres = detailed?.genres.orEmpty()
        genres += detailedGenres.map { genre -> normalizeGenre(genre) }
    }

    return genres
}

/** Nº de géneros que a obra partilha com os favoritos. */
private fun sharedGenreCount(work: Work, favoriteGenres: Set<String>): Int {
    var count = 0
    for (genre in work.genres) {
        if (normalizeGenre(genre) in favoriteGenres) count++
    }
    return count
}

/** Normaliza um género para comparação: minúsculas, sem espaços extra. */
private fun normalizeGenre(genre: String): String =
    genre.trim().lowercase(Locale.ROOT)
