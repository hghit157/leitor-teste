// Fonte de mangá genérica movida a ExtensionManifest (extensões v1).
//
// CONTRATO JSON DA API GENÉRICA (também em docs/extensions-v1.md):
//   Base: o baseUrl do manifesto (ex. https://api.exemplo.com/v1).
//   GET {baseUrl}/popular            -> { "works": [Work, ...] }
//   GET {baseUrl}/latest             -> { "works": [Work, ...] }
//   GET {baseUrl}/search?q={texto}   -> { "works": [Work, ...] }
//   GET {baseUrl}/details/{id}       -> { "work": Work, "chapters": [Chapter, ...] }
//   GET {baseUrl}/pages/{chapterId}  -> { "pages": ["https://...", ...] }
//   Work:    { "id", "title", "coverUrl", "description", "genres": [],
//              "status", "totalChapters", "isAdult" }
//   Chapter: { "id", "number", "name" }
//   Os caminhos (/popular, /latest, /search, /details/{id},
//   /pages/{chapterId}) são os defaults do manifesto — uma extensão
//   pode declará-los diferentes em meta-data.
//   Em /details/{id} aceita-se também { "works": [Work] } com um só
//   elemento em vez de "work" (tolerância; o contrato é "work").
//
// REGRAS DURAS:
// - Sem +18: qualquer obra com isAdult = true é descartada nas
//   listas e details() lança IllegalStateException — igual às
//   fontes embutidas. A extensão NÃO pode contornar isto: o filtro
//   é do host, não da extensão.
// - Falha de rede/parse nas LISTAS (popular/latest/search) devolve
//   lista vazia — nunca crash, nunca derruba as fontes embutidas
//   (o repositório ainda isola por fonte). Em details()/pages() a
//   falha lança Exception com mensagem clara (a UI mostra retry).
// - Usa o ApiClient/OkHttp já existente: mesmo User-Agent de
//   navegador e mesmos timeouts das fontes embutidas.
//
// Ids: a obra de extensão guarda o id composto
// "<extensionId>::<id remoto>" (ver [ID_SEPARATOR]) em Work.id, e o
// capítulo guarda o id remoto em Chapter.id com Work.id composto em
// Chapter.workId. É isto que permite ao repositório saber de que
// extensão é uma obra/capítulo sem guardar mais nenhum campo — o
// Work/Chapter não têm campo de extensão.
package com.multifontes.leitor.teste.data.extensions

import com.multifontes.leitor.teste.data.api.ApiClient
import com.multifontes.leitor.teste.data.api.MangaSource
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.serialization.Serializable
import java.net.URLEncoder

@Serializable
private data class GenericWorksResponse(
    val works: List<GenericWorkDto> = emptyList(),
)

@Serializable
private data class GenericWorkDto(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val description: String = "",
    val genres: List<String> = emptyList(),
    val status: String = "",
    val totalChapters: Int = 0,
    val isAdult: Boolean = false,
)

@Serializable
private data class GenericDetailsResponse(
    val work: GenericWorkDto? = null,
    val works: List<GenericWorkDto> = emptyList(),
    val chapters: List<GenericChapterDto> = emptyList(),
)

@Serializable
private data class GenericChapterDto(
    val id: String,
    val number: Float = 0f,
    val name: String? = null,
)

@Serializable
private data class GenericPagesResponse(
    val pages: List<String> = emptyList(),
)

class GenericApiSource(val manifest: ExtensionManifest) : MangaSource {

    companion object {
        /** Separador entre o id da extensão e o id remoto em Work.id. */
        const val ID_SEPARATOR = "::"

        /** Work.id composto a partir do id remoto ("<extensão>::<remoto>"). */
        fun encodeWorkId(extensionId: String, remoteId: String): String =
            "$extensionId$ID_SEPARATOR$remoteId"

        /** Id remoto a partir de um Work.id composto (ou o próprio id). */
        fun remoteWorkId(work: Work): String =
            work.id.substringAfter(ID_SEPARATOR, work.id)

        /** Id da extensão a partir de um Work.id composto ("" se não houver). */
        fun extensionIdOf(workId: String): String =
            workId.substringBefore(ID_SEPARATOR, "")
    }

    override suspend fun popular(page: Int): List<Work> =
        runCatching { fetchWorks(manifest.endpointUrl(manifest.popularPath)) }
            .getOrDefault(emptyList())

    override suspend fun latest(page: Int): List<Work> =
        runCatching { fetchWorks(manifest.endpointUrl(manifest.latestPath)) }
            .getOrDefault(emptyList())

    override suspend fun search(query: String, page: Int): List<Work> {
        if (query.isBlank()) return latest(page)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = manifest.endpointUrl(manifest.searchPath) + "?q=$encoded"
        return runCatching { fetchWorks(url) }.getOrDefault(emptyList())
    }

    override suspend fun details(work: Work): Pair<Work, List<Chapter>> {
        val remoteId = remoteWorkId(work)
        val encoded = URLEncoder.encode(remoteId, "UTF-8")
        val path = manifest.detailsPath.replace("{id}", encoded)
        val body = runCatching { ApiClient.getJson(manifest.endpointUrl(path)) }
            .getOrElse { error ->
                throw Exception("Extensão ${manifest.name}: falha ao carregar detalhes ($error)")
            }
        val parsed = runCatching {
            ApiClient.json.decodeFromString<GenericDetailsResponse>(body)
        }.getOrElse {
            throw Exception("Extensão ${manifest.name}: resposta de detalhes inválida")
        }
        val dto = parsed.work ?: parsed.works.firstOrNull()
            ?: throw Exception("Extensão ${manifest.name}: obra não encontrada")
        if (dto.isAdult) throw IllegalStateException("Conteúdo adulto bloqueado")
        val fullWork = work.copy(
            title = dto.title,
            coverUrl = dto.coverUrl ?: work.coverUrl,
            description = dto.description,
            genres = dto.genres,
            status = dto.status,
            totalChapters = dto.totalChapters,
        )
        val chapters = parsed.chapters.map { chapter ->
            Chapter(
                id = chapter.id,
                workId = work.id,
                source = SourceId.EXTENSION,
                number = chapter.number,
                name = chapter.name?.ifBlank { null }
                    ?: "Capítulo ${chapter.number}",
                dateMillis = 0L,
            )
        }.sortedBy { it.number }
        return fullWork to chapters
    }

    override suspend fun pages(chapter: Chapter): List<String> {
        val encoded = URLEncoder.encode(chapter.id, "UTF-8")
        val path = manifest.pagesPath.replace("{chapterId}", encoded)
        val body = runCatching { ApiClient.getJson(manifest.endpointUrl(path)) }
            .getOrElse { error ->
                throw Exception("Extensão ${manifest.name}: falha ao carregar páginas ($error)")
            }
        val parsed = runCatching {
            ApiClient.json.decodeFromString<GenericPagesResponse>(body)
        }.getOrElse {
            throw Exception("Extensão ${manifest.name}: resposta de páginas inválida")
        }
        return parsed.pages
    }

    /** GET de uma lista de obras; descarta as adultas antes de mapear. */
    private suspend fun fetchWorks(url: String): List<Work> {
        val body = ApiClient.getJson(url)
        val parsed = ApiClient.json.decodeFromString<GenericWorksResponse>(body)
        return parsed.works
            .filter { !it.isAdult }
            .map { it.toWork() }
    }

    private fun GenericWorkDto.toWork() = Work(
        id = encodeWorkId(manifest.id, id),
        source = SourceId.EXTENSION,
        title = title,
        coverUrl = coverUrl,
        description = description,
        genres = genres,
        status = status,
        detailUrl = manifest.endpointUrl(
            manifest.detailsPath.replace("{id}", URLEncoder.encode(id, "UTF-8")),
        ),
        extraInfo = manifest.name,
        totalChapters = totalChapters,
        isAdult = false,
    )
}
