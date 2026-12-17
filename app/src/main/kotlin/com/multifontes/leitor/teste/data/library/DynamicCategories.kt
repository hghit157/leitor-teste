// Categorias dinâmicas (função 7a da 1.4.0 — Categorias Dinâmicas do
// TachiyomiSY/J2K/Komikku; ver report.md §3.1): a biblioteca agrupa-se
// sozinha, sem pastas manuais. Os géneros vêm do mapa `genresByWork`
// que o `LibraryViewModel` já resolve via detalhes (a entidade de
// favorito não guarda géneros); as outras dimensões vêm só do Room.
package com.multifontes.leitor.teste.data.library

import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.SourceId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope

/** Um grupo gerado automaticamente da biblioteca. */
data class DynamicCategory(
    val name: String,
    val workKeys: List<String>,
)

object DynamicCategories {

    /**
     * Agrupa os favoritos em categorias, por ordem fixa: tipo
     * (mangá/anime), fonte, status e género. Só entram categorias
     * não vazias; dentro de cada dimensão a ordem é determinística
     * (géneros por ordem alfabética). O status usa a mesma regra do
     * `LibraryViewModel.stats`: concluído quando
     * `lastRead >= totalChapters` (e `totalChapters > 0`).
     */
    suspend fun group(
        repository: LibraryRepository,
        genresByWork: Map<String, List<String>>,
    ): List<DynamicCategory> {
        val favorites = repository.favoritesFlow().first()
        if (favorites.isEmpty()) return emptyList()

        val progressByWork = supervisorScope {
            favorites.map { fav ->
                async {
                    val last = runCatching {
                        repository.getProgress(fav.workKey)?.lastRead
                    }.getOrNull() ?: 0f
                    fav.workKey to last
                }
            }.awaitAll().toMap()
        }

        val categories = mutableListOf<DynamicCategory>()

        // Por tipo.
        val mangaKeys = favorites.filter { !it.isAnime }.map { it.workKey }
        val animeKeys = favorites.filter { it.isAnime }.map { it.workKey }
        if (mangaKeys.isNotEmpty()) categories.add(DynamicCategory("Mangás", mangaKeys))
        if (animeKeys.isNotEmpty()) categories.add(DynamicCategory("Animes", animeKeys))

        // Por fonte.
        for (source in SourceId.entries) {
            val keys = favorites
                .filter { it.source == source.name }
                .map { it.workKey }
            if (keys.isNotEmpty()) {
                val label = when (source) {
                    SourceId.MANGAFLIX -> "MangaFlix"
                    SourceId.MANHASTRO -> "Manhastro"
                    SourceId.ANIMEFIRE -> "AnimeFire"
                    SourceId.EXTENSION -> "Extensão"
                }
                categories.add(DynamicCategory("Fonte: $label", keys))
            }
        }

        // Por status.
        val reading = mutableListOf<String>()
        val completed = mutableListOf<String>()
        val notStarted = mutableListOf<String>()
        for (fav in favorites) {
            val last = progressByWork[fav.workKey] ?: 0f
            when {
                last <= 0f -> notStarted.add(fav.workKey)
                fav.totalChapters > 0 && last >= fav.totalChapters -> completed.add(fav.workKey)
                else -> reading.add(fav.workKey)
            }
        }
        if (reading.isNotEmpty()) categories.add(DynamicCategory("Lendo", reading))
        if (completed.isNotEmpty()) categories.add(DynamicCategory("Concluídos", completed))
        if (notStarted.isNotEmpty()) categories.add(DynamicCategory("Não iniciados", notStarted))

        // Por género (só os géneros conhecidos no mapa; obras sem género
        // resolvido não entram em nenhuma categoria de género).
        val byGenre = mutableMapOf<String, MutableList<String>>()
        for (fav in favorites) {
            val genres = genresByWork[fav.workKey].orEmpty()
            for (genre in genres) {
                val clean = genre.trim()
                if (clean.isEmpty()) continue
                byGenre.getOrPut(clean) { mutableListOf() }.add(fav.workKey)
            }
        }
        for (genre in byGenre.keys.sorted()) {
            val keys = byGenre[genre].orEmpty()
            if (keys.isNotEmpty()) categories.add(DynamicCategory("Género: $genre", keys))
        }

        return categories
    }
}
