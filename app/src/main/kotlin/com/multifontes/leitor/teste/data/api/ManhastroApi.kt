// Manhastro — https://manhastro.net
// API PRÓPRIA DO SITE (SPA React), VERIFICADA AO VIVO em 13/12/2026
// (sem login, sem bloqueio — a API responde direto):
//   Base: https://api.manhastro.net
//   Popular:  GET /rank/mensal/all (20 obras)
//   Últimos:  GET /lancamentos/all (obras com capítulo recente)
//   Busca:    GET /dados?page={p}&limit=50&nome={q}
//   Detalhe:  GET /dados?manga_id={id}&page=1&limit=1
//   Capítulos: GET /dados/{mangaId} (lista completa, NÃO ordenada — ordenar aqui)
//   Páginas:  GET /paginas/{capituloId} -> {baseUrl}/{hash}/{ficheiro}
//             Se data.text == true, o capítulo é NOVEL (só texto) e não
//             tem imagens — lança erro nesse caso.
//   Capas: campo imagem/capa sem esquema — prefixar https:// e trocar
//   host .manhastro.com -> .manhastro.net (igual ao JS do site).
// Adaptado da fonte da extensão (mesmos endpoints e campos).
//
// A API devolve um campo "adulta" por obra — o app teste NÃO lista nem
// abre obras +18 (decisão do usuário); a filtragem fica para a camada
// de listagem/repositório, que deve descartar obras com adulta == true.
package com.multifontes.leitor.teste.data.api

import com.multifontes.leitor.teste.data.dto.ManhastroCatalogResponseDto
import com.multifontes.leitor.teste.data.dto.ManhastroChaptersResponseDto
import com.multifontes.leitor.teste.data.dto.ManhastroMangaDto
import com.multifontes.leitor.teste.data.dto.ManhastroPagesResponseDto
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import java.net.URLEncoder
import java.util.Locale

class ManhastroApi : MangaSource {

    private val apiUrl = "https://api.manhastro.net"
    private val siteUrl = "https://manhastro.net"

    override suspend fun popular(page: Int): List<Work> {
        val result = ApiClient.json.decodeFromString<ManhastroCatalogResponseDto>(
            ApiClient.getJson("$apiUrl/rank/mensal/all"),
        )
        return result.data.map { it.toWork() }
    }

    override suspend fun latest(page: Int): List<Work> {
        val result = ApiClient.json.decodeFromString<ManhastroCatalogResponseDto>(
            ApiClient.getJson("$apiUrl/lancamentos/all"),
        )
        val seen = mutableSetOf<Int>()
        return result.data
            .filter { seen.add(it.manga_id) }
            .map { it.toWork() }
    }

    override suspend fun search(query: String, page: Int): List<Work> {
        if (query.isBlank()) return latest(page)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val result = ApiClient.json.decodeFromString<ManhastroCatalogResponseDto>(
            ApiClient.getJson("$apiUrl/dados?page=$page&limit=50&nome=$encoded"),
        )
        return result.data.map { it.toWork() }
    }

    override suspend fun details(work: Work): Pair<Work, List<Chapter>> {
        // Obras importadas do backup antigo guardam o slug no id
        // ("/manga/<slug>/") e a API só aceita o manga_id numérico —
        // resolve o slug por busca de título (1º resultado). Obras com id
        // numérico (busca, ou importação nova) não passam por aqui.
        val numericId = work.id.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?: resolveIdByTitle(work.title)?.toString()
            ?: return work to emptyList()
        val details = ApiClient.json.decodeFromString<ManhastroCatalogResponseDto>(
            ApiClient.getJson("$apiUrl/dados?manga_id=$numericId&page=1&limit=1"),
        ).data.firstOrNull()
        val fullWork = if (details != null) {
            work.copy(
                id = numericId,
                title = details.titulo_brasil?.ifBlank { null } ?: details.titulo,
                coverUrl = coverUrl(details.imagem ?: details.capa),
                description = details.descricao_brasil?.ifBlank { null } ?: details.descricao.orEmpty(),
                genres = details.generos,
                status = mapStatus(details.status),
                totalChapters = details.qnt_capitulo ?: 0,
                extraInfo = details.qnt_capitulo?.let { "$it capítulos" } ?: "",
            )
        } else {
            work.copy(id = numericId)
        }
        val chapters = ApiClient.json.decodeFromString<ManhastroChaptersResponseDto>(
            ApiClient.getJson("$apiUrl/dados/$numericId"),
        ).data.map { chapter ->
            Chapter(
                id = chapter.capitulo_id.toString(),
                // O id numérico da API — o id guardado pode ser o slug do backup.
                workId = numericId,
                source = SourceId.MANHASTRO,
                number = chapterNumberFrom(chapter.capitulo_nome),
                name = chapter.capitulo_nome.ifBlank { "Capítulo" },
                dateMillis = ApiClient.parseDateTime(chapter.capitulo_data),
            )
        }.sortedBy { it.number }
        return fullWork to chapters
    }

    /** Primeiro manga_id da busca por título, ou null quando não há resultado. */
    private suspend fun resolveIdByTitle(title: String): Int? {
        if (title.isBlank()) return null
        val encoded = URLEncoder.encode(title, "UTF-8")
        val result = ApiClient.json.decodeFromString<ManhastroCatalogResponseDto>(
            ApiClient.getJson("$apiUrl/dados?page=1&limit=5&nome=$encoded"),
        )
        return result.data.firstOrNull()?.manga_id
    }

    override suspend fun pages(chapter: Chapter): List<String> {
        val result = ApiClient.json.decodeFromString<ManhastroPagesResponseDto>(
            ApiClient.getJson("$apiUrl/paginas/${chapter.id}"),
        )
        val data = result.data
            ?: throw Exception("Manhastro: resposta de páginas vazia (capítulo ${chapter.id})")
        if (data.text) {
            throw Exception("Manhastro: capítulo em texto (novel) não suportado")
        }
        val pages = data.chapter
            ?: throw Exception("Manhastro: capítulo sem imagens (capítulo ${chapter.id})")
        return pages.data.map { file -> "${pages.baseUrl}/${pages.hash}/$file" }
    }

    private fun ManhastroMangaDto.toWork() = Work(
        id = manga_id.toString(),
        source = SourceId.MANHASTRO,
        title = titulo_brasil?.ifBlank { null } ?: titulo,
        coverUrl = coverUrl(imagem ?: capa),
        description = descricao_brasil?.ifBlank { null } ?: descricao.orEmpty(),
        genres = generos,
        status = mapStatus(status),
        detailUrl = "$siteUrl/manga/$manga_id",
        totalChapters = qnt_capitulo ?: 0,
        extraInfo = qnt_capitulo?.let { "$it capítulos" } ?: "",
        // Filtro +18: o repositório descarta tudo o que chega com isto a true.
        isAdult = adulta,
    )

    private fun mapStatus(raw: String?): String = when (raw?.lowercase(Locale.ENGLISH)) {
        "on-going", "ongoing", "em andamento" -> "Em andamento"
        "end", "completed", "completo", "finalizado" -> "Concluído"
        "hiatus", "hiato", "pausado" -> "Em hiato"
        else -> ""
    }

    /** "temp2.manhastro.com/..." -> "https://temp2.manhastro.net/..." */
    private fun coverUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var url = raw.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://$url"
        }
        return url.replace(".manhastro.com/", ".manhastro.net/")
    }

    /** "Capitulo 86.5" -> 86.5f; "Capitulo 2" -> 2f; sem número -> 0f. */
    private fun chapterNumberFrom(name: String): Float {
        val match = Regex("""\d+(?:[.,]\d+)?""").find(name)?.value
            ?.replace(',', '.')
            ?: return 0f
        return match.toFloatOrNull() ?: 0f
    }
}
