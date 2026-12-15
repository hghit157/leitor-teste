// Feed de lançamentos (função 8 da 1.4.0) — agrega os últimos
// lançamentos das 3 fontes sem depender de tracker nem de login.
//
// Referência (research report §3.2): TachiyomiSY tem aba "Latest" com
// até 5 fontes; o Komikku estendeu o Feed para todas as fontes
// (20 itens), com backup/restauração/sincronização/reordenação.
// Aqui a agregação é mais simples: página 1 de latestManga +
// latestAnime, limitada a ~60 itens.
//
// LIMITAÇÃO DOCUMENTADA — ordenação: as fontes nem sempre devolvem
// data de lançamento (o modelo Work não tem campo de data), por isso
// não dá para ordenar por "mais recente" de forma fiável entre
// fontes. O feed ordena por fonte em blocos — MangaFlix, Manhastro,
// AnimeFire — mantendo dentro de cada bloco a ordem que a fonte
// devolveu (que já é do mais recente ao mais antigo). Se um dia o
// Work ganhar data, basta trocar o comparador aqui.
//
// LIMITAÇÃO DOCUMENTADA — isolamento de falhas: o repositório expõe
// latestManga() como uma só chamada que agrega MangaFlix + Manhastro
// internamente. Se uma das duas fontes de mangá lançar exceção, a
// outra também se perde nessa chamada (o erro vai para `errors` e o
// feed segue só com o anime). O isolamento é por chamada do
// repositório (mangá vs. anime), não por fonte individual, porque
// esta camada não pode chamar as APIs diretamente.
package com.multifontes.leitor.teste.data.feed

import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import java.text.Normalizer
import java.util.Locale

/** Resultado do feed: itens, quando foi carregado e erros por chamada. */
data class FeedData(
    val items: List<Work>,
    val loadedAt: Long,
    val errors: List<String>
)

class FeedRepository {

    companion object {
        /** Teto de itens do feed (Komikku usa 20 por fonte; aqui ~60 no total). */
        const val MAX_ITEMS = 60

        /** Ordem dos blocos no feed. */
        private val SOURCE_ORDER: List<SourceId> =
            listOf(SourceId.MANGAFLIX, SourceId.MANHASTRO, SourceId.ANIMEFIRE)
    }

    /**
     * Carrega o feed: página 1 dos últimos lançamentos de mangá
     * (MangaFlix + Manhastro) e de anime (AnimeFire), misturados em
     * blocos por fonte, sem duplicar a mesma obra (título normalizado
     * + fonte) e sem obras adultas (o repositório já filtra; aqui só
     * se confirma — ver [Work.isAdult]).
     *
     * Se uma chamada falhar, as outras continuam e o erro vai para
     * [FeedData.errors]; nunca lança por falha de fonte.
     */
    suspend fun loadFeed(repository: LibraryRepository): FeedData {
        val errors = mutableListOf<String>()

        val mangaWorks = runCatching { repository.latestManga(1) }
            .onFailure { errors += "Mangá: ${it.message ?: it.javaClass.simpleName}" }
            .getOrDefault(emptyList())

        val animeWorks = runCatching { repository.latestAnime(1) }
            .onFailure { errors += "Anime: ${it.message ?: it.javaClass.simpleName}" }
            .getOrDefault(emptyList())

        // Blocos por fonte, na ordem MangaFlix -> Manhastro -> AnimeFire.
        // O groupBy garante a ordem mesmo que o repositório mude a
        // ordem interna das listas que devolve.
        val bySource = (mangaWorks + animeWorks).groupBy { it.source }
        val ordered = SOURCE_ORDER.flatMap { source -> bySource[source].orEmpty() }

        // Deduplica por título normalizado + fonte (a mesma obra pode
        // aparecer duas vezes na mesma fonte com id/capa diferentes).
        val seen = HashSet<String>()
        val items = ordered
            .filter { work -> !work.isAdult }
            .filter { work -> seen.add(work.source.name + "|" + normalizeTitle(work.title)) }
            .take(MAX_ITEMS)

        return FeedData(
            items = items,
            loadedAt = System.currentTimeMillis(),
            errors = errors
        )
    }
}

/**
 * Normaliza um título para deduplicação: minúsculas, sem acentos,
 * só letras/números/espaços, espaços colapsados.
 */
internal fun normalizeTitle(title: String): String {
    val noAccents = Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace(ACCENT_REGEX, "")
    return noAccents
        .lowercase(Locale.ROOT)
        .replace(NON_ALNUM_REGEX, " ")
        .split(WHITESPACE_REGEX)
        .filter { it.isNotEmpty() }
        .joinToString(" ")
}

private val ACCENT_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N} ]+")
private val WHITESPACE_REGEX = Regex("\\s+")
