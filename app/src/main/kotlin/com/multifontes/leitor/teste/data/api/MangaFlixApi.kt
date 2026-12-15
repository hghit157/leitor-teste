// MangaFlix — https://mangaflix.net
// API OFICIAL, VERIFICADA AO VIVO em 13/12/2026 (sem login, sem bloqueio):
//   Base: https://api.mangaflix.net/v1
//   Popular:  GET /browse -> secção "most-read" (30 obras)
//   Últimos:  GET /latest-releases?selected_language=pt-br
//   Busca:    GET /search/mangas?query={q}&selected_language=pt-br
//   Detalhe:  GET /mangas/{id} (sinopse, poster, géneros, capítulos completos)
//   Páginas:  GET /chapters/{chapterId}?selected_language=pt-br -> images[]
// Adaptado da fonte da extensão (mesmos endpoints e campos).
package com.multifontes.leitor.teste.data.api

import com.multifontes.leitor.teste.data.dto.BrowseResponseDto
import com.multifontes.leitor.teste.data.dto.ChapterDetailsResponseDto
import com.multifontes.leitor.teste.data.dto.LatestResponseDto
import com.multifontes.leitor.teste.data.dto.MangaDetailsResponseDto
import com.multifontes.leitor.teste.data.dto.MangaDto
import com.multifontes.leitor.teste.data.dto.SearchMangaDto
import com.multifontes.leitor.teste.data.dto.SearchResponseDto
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.serialization.json.decodeFromJsonElement
import java.net.URLEncoder

class MangaFlixApi : MangaSource {

    private val apiUrl = "https://api.mangaflix.net/v1"
    private val siteUrl = "https://mangaflix.net"

    override suspend fun popular(page: Int): List<Work> {
        val result = ApiClient.json.decodeFromString<BrowseResponseDto>(
            ApiClient.getJson("$apiUrl/browse"),
        )
        val section = result.data.firstOrNull { it.key == "most-read" }
            ?: result.data.firstOrNull()
        val mangas = section?.items
            ?.let { ApiClient.json.decodeFromJsonElement<List<MangaDto>>(it) }
            .orEmpty()
        return mangas.map { it.toWork() }
    }

    override suspend fun latest(page: Int): List<Work> {
        val result = ApiClient.json.decodeFromString<LatestResponseDto>(
            ApiClient.getJson("$apiUrl/latest-releases?selected_language=pt-br"),
        )
        return result.data.map { it.toWork() }
    }

    override suspend fun search(query: String, page: Int): List<Work> {
        if (query.isBlank()) return latest(page)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val result = ApiClient.json.decodeFromString<SearchResponseDto>(
            ApiClient.getJson("$apiUrl/search/mangas?query=$encoded&selected_language=pt-br"),
        )
        return result.data.works.map { it.toWork() }
    }

    override suspend fun details(work: Work): Pair<Work, List<Chapter>> {
        val details = ApiClient.json.decodeFromString<MangaDetailsResponseDto>(
            ApiClient.getJson("$apiUrl/mangas/${work.id}"),
        ).data
        val fullWork = work.copy(
            title = details.name,
            coverUrl = details.poster?.default_url ?: work.coverUrl,
            description = details.description.orEmpty(),
            genres = details.genres.map { it.name },
            totalChapters = details.chapters.size,
            extraInfo = if (details.chapters.isNotEmpty()) {
                "${details.chapters.size} capítulos"
            } else {
                ""
            },
        )
        val chapters = details.chapters.map { chapter ->
            Chapter(
                id = chapter._id,
                workId = work.id,
                source = SourceId.MANGAFLIX,
                number = chapter.number.toFloatOrNull() ?: 0f,
                name = chapter.name?.ifBlank { null } ?: "Capítulo ${chapter.number}",
                dateMillis = ApiClient.parseIsoDate(chapter.iso_date),
            )
        }.sortedBy { it.number }
        return fullWork to chapters
    }

    override suspend fun pages(chapter: Chapter): List<String> {
        val result = ApiClient.json.decodeFromString<ChapterDetailsResponseDto>(
            ApiClient.getJson("$apiUrl/chapters/${chapter.id}?selected_language=pt-br"),
        )
        return result.data.images
            .sortedBy { it.order }
            .map { it.default_url }
    }

    private fun MangaDto.toWork() = Work(
        id = _id,
        source = SourceId.MANGAFLIX,
        title = name,
        coverUrl = poster?.default_url,
        description = description.orEmpty(),
        genres = genres.map { it.name },
        status = "",
        detailUrl = "$siteUrl/br/manga/$_id",
        extraInfo = "",
    )

    private fun SearchMangaDto.toWork() = Work(
        id = _id,
        source = SourceId.MANGAFLIX,
        title = name,
        coverUrl = poster?.default_url,
        description = description.orEmpty(),
        genres = emptyList(),
        status = "",
        detailUrl = "$siteUrl/br/manga/$_id",
        extraInfo = "",
    )
}
