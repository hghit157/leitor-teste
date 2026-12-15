// AnimeFire — https://animefire.one
// API INTERNA DO SITE (não pública/documentada), reproduzida da extensão
// yuzuno CloudStream/Aniyomi para AnimeFire, commit 6a16bf79 (2026-10-05,
// domínio animefire.one), ficheiro src/pt/animefire — AnimeFire.kt +
// dto/AnimeFireDto.kt. Mesmos endpoints, mesmos campos, mesmos cabeçalhos.
//   Base: https://api.animefire.one (todas as chamadas levam ?v=3)
//   Popular:  GET /animes?v=3&page={p} -> AFResponse<List<AFAnime>> (+ meta)
//   Últimos:  GET /home?v=3 -> AFResponse<AFHome> (carrossel "new-episodes"
//             com ids de episódios; o anime-pai de cada um vem de /episode)
//   Busca:    GET /animes/pesquisar?v=3&q={q}&page={p}
//   Detalhe:  GET /anime/{id}?v=3 -> AFResponse<AFDetails>
//             (hero, seasons, episodes, relations, recommendations)
//   Playback: GET /episode/{episodeId}?v=3 -> AFResponse<AFPlayback>
//             (anime, streams[]: audio, url, is_offline, is_mtl)
//             A url do stream é a playlist-mestra HLS do CDN do site —
//             resolve-se na hora de tocar (ver resolveStream).
// VERIFICAÇÃO AO VIVO (14/12/2026, VM): NÃO FOI POSSÍVEL — animefire.one,
// api.animefire.one e animefire.io devolvem todos Cloudflare 403
// "Attention Required" a partir do IP desta VM (a extensão regista o
// mesmo: "every animefire domain returns a Cloudflare [challenge]" para
// certos IPs; noutra sessão, sem desafio, o site abriu normal). Os
// endpoints acima são os da extensão em produção, não foram inventados,
// mas TÊM DE SER TESTADOS no telemóvel / IP do Brasil antes de confiar
// neles. Se o Cloudflare bloquear, o catálogo falha como as outras fontes
// (a UI mostra "tentar de novo") e o resolveStream devolve null — o
// player cai para o WebView, que já captura o HLS por sondas.
// IDs OPACOS: o id do anime e o id do episódio vêm sempre da API; nunca
// se adivinha URL de episódio. pageUrl do episódio é a URL real do site
// ("/anime/<id>?episode=<id>"), igual à extensão.
// Sem MP4 de download nem tempos de abertura na API: mp4Url e
// introStartSec/introEndSec são sempre null (ver resolveStream).
package com.multifontes.leitor.teste.data.api

import com.multifontes.leitor.teste.model.Episode
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.URLEncoder
import java.util.Locale

/** Variante de qualidade do stream (uma linha #EXT-X-STREAM-INF da playlist-mestra). */
data class AnimeFireVariant(val label: String, val streamUrl: String)

/** Stream resolvido para o player nativo (ExoPlayer/HLS). */
data class AnimeFireStream(
    val hlsUrl: String,
    val mp4Url: String?,
    val introStartSec: Float?,
    val introEndSec: Float?,
    val variants: List<AnimeFireVariant>,
    /** Áudios da resposta (ex. "legendado", "dublado") — alimenta o seletor de idioma. */
    val availableAudios: List<String> = emptyList(),
)

@Serializable
class AFResponse<T>(
    val data: T,
    val meta: AFMeta? = null,
)

@Serializable
class AFMeta(
    @SerialName("current_page") val currentPage: Int,
    @SerialName("last_page") val lastPage: Int,
)

@Serializable
class AFAnime(
    val id: String,
    val titles: Map<String, String>,
    @SerialName("poster_src") val posterSrc: String,
    val status: String? = null,
    val synopsis: String? = null,
    val audio: String? = null,
    val genres: List<String> = emptyList(),
    @SerialName("published_at") val publishedAt: String? = null,
)

@Serializable
class AFHome(
    val carousels: List<AFCarousel>,
)

@Serializable
class AFCarousel(
    val key: String,
    val items: List<AFRecentEpisode>,
)

@Serializable
class AFRecentEpisode(
    val id: String,
    val titles: Map<String, String>,
    @SerialName("poster_src") val posterSrc: String,
)

@Serializable
class AFDetails(
    val hero: AFAnime,
    val seasons: List<AFSeason>,
    val episodes: List<AFEpisode>,
    val relations: AFRelated? = null,
    val recommendations: AFRelated? = null,
)

@Serializable
class AFRelated(
    val items: List<AFAnime> = emptyList(),
)

@Serializable
class AFSeason(
    val number: Int,
    val title: String? = null,
    @SerialName("first_episode_number") val firstEpisodeNumber: Int,
)

@Serializable
class AFEpisode(
    val id: String,
    val number: Float,
    val season: Int? = null,
    val title: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
class AFPlayback(
    val anime: AFAnime,
    val streams: List<AFStream>,
)

@Serializable
class AFStream(
    val audio: String,
    val url: String? = null,
    @SerialName("is_offline") val isOffline: Boolean = false,
    @SerialName("is_mtl") val isMtl: Boolean = false,
)

class AnimeFireApi : AnimeSource {

    private val siteUrl = "https://animefire.one"
    private val apiUrl = "https://api.animefire.one"

    /** Cabeçalhos que o site espera em todas as chamadas da API. */
    private fun apiHeaders(): Map<String, String> = mapOf(
        "Referer" to "$siteUrl/",
        "Origin" to siteUrl,
        "Accept-Language" to "pt-BR,pt;q=0.9,en;q=0.7",
        "Accept" to "application/json",
    )

    override suspend fun popular(page: Int): List<Work> {
        val result = ApiClient.json.decodeFromString<AFResponse<List<AFAnime>>>(
            ApiClient.getText("$apiUrl/animes?v=3&page=$page", apiHeaders()),
        )
        return result.data.map { it.toWork() }
    }

    override suspend fun latest(page: Int): List<Work> {
        val home = ApiClient.json.decodeFromString<AFResponse<AFHome>>(
            ApiClient.getText("$apiUrl/home?v=3", apiHeaders()),
        )
        val episodeIds = home.data.carousels
            .firstOrNull { it.key == "new-episodes" }
            ?.items.orEmpty()
            .distinctBy { it.id }
            .map { it.id }
        if (episodeIds.isEmpty()) return emptyList()
        // Os cartões recentes trazem ids de EPISÓDIO; o anime-pai de cada
        // um só vem de /episode/{id} — igual à extensão (de 3 em 3).
        val offset = (page - 1) * LATEST_PAGE_SIZE
        val animes = linkedMapOf<String, Work>()
        var batches = 0
        for (batch in episodeIds.chunked(3)) {
            if (animes.size > offset + LATEST_PAGE_SIZE) break
            // Teto de segurança: no máximo 12 lotes (36 lookups) por chamada.
            if (batches >= MAX_LATEST_BATCHES) break
            batches++
            for (episodeId in batch) {
                val parent = runCatching {
                    ApiClient.json.decodeFromString<AFResponse<AFPlayback>>(
                        ApiClient.getText("$apiUrl/episode/$episodeId?v=3", apiHeaders()),
                    ).data.anime
                }.getOrNull() ?: continue
                animes.getOrPut(parent.id) { parent.toWork() }
            }
        }
        if (animes.isEmpty()) {
            throw Exception("AnimeFire: não foi possível resolver os episódios recentes (o site pode estar a bloquear o acesso).")
        }
        return animes.values.drop(offset).take(LATEST_PAGE_SIZE)
    }

    override suspend fun search(query: String, page: Int): List<Work> {
        if (query.isBlank()) return latest(page)
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val result = ApiClient.json.decodeFromString<AFResponse<List<AFAnime>>>(
            ApiClient.getText("$apiUrl/animes/pesquisar?v=3&q=$encoded&page=$page", apiHeaders()),
        )
        return result.data.map { it.toWork() }
    }

    override suspend fun details(work: Work): Pair<Work, List<Episode>> {
        val details = ApiClient.json.decodeFromString<AFResponse<AFDetails>>(
            ApiClient.getText("$apiUrl/anime/${work.id}?v=3", apiHeaders()),
        ).data
        val hero = details.hero
        val fullWork = work.copy(
            title = hero.preferredTitle(),
            coverUrl = hero.posterSrc.ifBlank { work.coverUrl },
            description = listOfNotNull(
                stripHtml(hero.synopsis).ifBlank { null },
                hero.audio?.let { "Áudio: $it" },
                hero.publishedAt?.let { "Lançamento: $it" },
                "Os episódios abrem no player do app.",
            ).joinToString("\n\n"),
            genres = hero.genres,
            status = when (hero.status?.lowercase(Locale.ENGLISH)) {
                "completed", "concluído", "finalizado" -> "Concluído"
                "airing", "em andamento" -> "Em andamento"
                else -> ""
            },
            totalChapters = details.episodes.size,
            extraInfo = hero.publishedAt ?: "",
        )
        // Números únicos entre temporadas: igual à extensão — o número
        // dentro da temporada soma o primeiro episódio dessa temporada - 1.
        val firstNumbers = details.seasons.associate { it.number to it.firstEpisodeNumber }
        val episodes = details.episodes
            .sortedWith(compareBy<AFEpisode> { it.season ?: 0 }.thenBy { it.number })
            .map { episode ->
                val number = episode.number + (firstNumbers[episode.season] ?: 1) - 1
                Episode(
                    id = episode.id,
                    workId = work.id,
                    number = number,
                    name = buildString {
                        episode.season?.let { append("T$it ") }
                        append("EP. ${episode.number.toInt()}")
                        episode.title?.takeIf { it.isNotBlank() }?.let { append(" - $it") }
                    },
                    dateMillis = ApiClient.parseIsoDate(episode.createdAt),
                    pageUrl = "$siteUrl/anime/${hero.id}?episode=${episode.id}",
                    embedUrl = null,
                    playbackRef = episode.id,
                )
            }
        return fullWork to episodes
    }

    /**
     * Resolve o stream HLS de um episódio NA HORA de tocar (a URL da
     * playlist-mestra pode ter token/limite de tempo).
     *   1. GET /episode/{playbackRef}?v=3 -> streams[] (legendado/dublado).
     *   2. Escolhe o áudio pedido (dublado=true) ou legendado; sem stream
     *      válido, devolve null (o player cai para o WebView). Os áudios
     *      disponíveis ficam em availableAudios (seletor de idioma).
     *   3. Baixa a playlist-mestra e extrai as variantes
     *      (#EXT-X-STREAM-INF: RESOLUTION + CODECS — a mestra tem variantes
     *      AV1 e H.264 a 720p); se a playlist não baixar, devolve na mesma
     *      o stream com a URL-mestra e variants vazia — o ExoPlayer lê a
     *      mestra diretamente.
     * mp4Url e introStartSec/introEndSec são sempre null: a API do
     * AnimeFire não expõe link MP4 de download nem tempos de abertura.
     * Devolve null em qualquer falha (Cloudflare 403 incluído).
     */
    suspend fun resolveStream(episode: Episode, dubbed: Boolean = false): AnimeFireStream? {
        val episodeId = episode.playbackRef ?: episode.id
        if (episodeId.isBlank()) return null
        val playback = runCatching {
            ApiClient.json.decodeFromString<AFResponse<AFPlayback>>(
                ApiClient.getText("$apiUrl/episode/$episodeId?v=3", apiHeaders()),
            ).data
        }.getOrNull() ?: return null
        val available = playback.streams.filter { !it.isOffline && !it.url.isNullOrBlank() }
        if (available.isEmpty()) return null
        val chosen = when {
            dubbed -> available.firstOrNull { it.audio == "dublado" }
            else -> available.firstOrNull { it.audio != "dublado" }
        } ?: available.first()
        val masterUrl = chosen.url ?: return null
        val variants = parseMasterPlaylist(masterUrl)
        return AnimeFireStream(
            hlsUrl = masterUrl,
            mp4Url = null,
            introStartSec = null,
            introEndSec = null,
            variants = variants,
            availableAudios = available.map { it.audio }.distinct(),
        )
    }

    /**
     * Lê a playlist-mestra HLS e devolve as variantes (qualidade + codec).
     * Sem variantes legíveis (ou sem conseguir baixar a playlist), lista
     * vazia — nunca lança.
     */
    private suspend fun parseMasterPlaylist(masterUrl: String): List<AnimeFireVariant> {
        val text = runCatching {
            ApiClient.getText(masterUrl, apiHeaders())
        }.getOrNull() ?: return emptyList()
        val master = runCatching { masterUrl.toHttpUrl() }.getOrNull() ?: return emptyList()
        val variants = mutableListOf<AnimeFireVariant>()
        var info: String? = null
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF:") -> info = line
                line.isEmpty() || line.startsWith("#") -> Unit
                info != null -> {
                    val infoLine = info
                    info = null
                    val quality = RESOLUTION_REGEX.find(infoLine)?.groupValues?.get(1)
                        ?.let { "${it}p" } ?: "Auto"
                    val codec = CODECS_REGEX.find(infoLine)?.groupValues?.get(1)
                        ?.let { codecLabel(it) }
                    val label = if (codec != null) "$quality ($codec)" else quality
                    val resolved = master.resolve(line)?.toString() ?: continue
                    variants.add(AnimeFireVariant(label, resolved))
                }
            }
        }
        return variants
    }

    private fun codecLabel(codecs: String): String? {
        val first = codecs.split(',').firstOrNull() ?: return null
        return when {
            first.startsWith("av01") -> "AV1"
            first.startsWith("avc1") -> "H.264"
            first.startsWith("hvc1") || first.startsWith("hev1") -> "HEVC"
            first.startsWith("vp09") -> "VP9"
            else -> null
        }
    }

    // ---------- Mapeamento ----------

    private fun AFAnime.toWork() = Work(
        id = id,
        source = SourceId.ANIMEFIRE,
        title = preferredTitle(),
        coverUrl = posterSrc,
        description = listOfNotNull(
            stripHtml(synopsis).ifBlank { null },
            audio?.let { "Áudio: $it" },
        ).joinToString("\n\n"),
        genres = genres,
        status = when (status?.lowercase(Locale.ENGLISH)) {
            "completed", "concluído", "finalizado" -> "Concluído"
            "airing", "em andamento" -> "Em andamento"
            else -> ""
        },
        detailUrl = "$siteUrl/anime/$id",
        extraInfo = publishedAt ?: "",
    )

    /** Título BR, senão US, senão JP, senão o primeiro que houver. */
    private fun AFAnime.preferredTitle(): String =
        listOf("BR", "US", "JP").firstNotNullOfOrNull { titles[it]?.takeIf(String::isNotBlank) }
            ?: titles.values.firstOrNull { it.isNotBlank() } ?: id

    /** Tira tags HTML e descodifica entidades (sinopse da API). */
    private fun stripHtml(html: String?): String {
        if (html.isNullOrBlank()) return ""
        var text = html.replace(Regex("<[^>]+>"), " ")
        text = text.replace(Regex("&#(\\d+);")) { match ->
            val code = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            code.toChar().toString()
        }
        text = text.replace("&amp;", "&")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
        return text.replace(Regex("\\s+"), " ").trim()
    }

    companion object {
        private const val LATEST_PAGE_SIZE = 9
        private const val MAX_LATEST_BATCHES = 12
        private val RESOLUTION_REGEX = Regex("""RESOLUTION=\d+x(\d+)""")
        private val CODECS_REGEX = Regex("""CODECS="([^"]+)"""")
    }
}
