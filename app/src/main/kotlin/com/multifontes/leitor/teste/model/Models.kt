// Modelos da camada de dados do app teste "Otaku Life Teste".
// Contratos partilhados pelas telas, pelo repositório e pela biblioteca —
// os nomes e tipos seguem os do Otaku Life (package com.multifontes.leitor)
// para as telas e o repositório encaixarem sem tradução de campos.
// Só três fontes embutidas: MANGAFLIX, MANHASTRO e ANIMEFIRE —
// mais EXTENSION (1.5.0), para as fontes de extensão v1. Nada de Animes Online,
// nada de conteúdo +18.
package com.multifontes.leitor.teste.model

/** Fonte de uma obra. O nome é a chave guardada no banco ("FONTE:id"). */
enum class SourceId {
    MANGAFLIX,
    MANHASTRO,
    ANIMEFIRE,
    /**
     * Fonte de extensão v1 (1.5.0): o id da obra é composto
     * "<id da extensão>::<id remoto>" — ver GenericApiSource.
     */
    EXTENSION;

    companion object {
        /** Converte o nome guardado; cai para MANGAFLIX se for inválido. */
        fun fromName(name: String): SourceId =
            runCatching { valueOf(name) }.getOrDefault(MANGAFLIX)
    }
}

/** Obra (mangá, manhwa ou anime) listada ou detalhada. */
data class Work(
    val id: String,
    val source: SourceId,
    val title: String,
    val coverUrl: String?,
    val description: String,
    val genres: List<String>,
    val status: String,
    val detailUrl: String,
    val extraInfo: String,
    /** Total de capítulos conhecido (0 = desconhecido). Vem do backup na importação ou da lista buscada. */
    val totalChapters: Int = 0,
    /** Nota da obra quando a fonte a devolve (ex. AnimeFire); null quando não há. */
    val rating: Float? = null,
    /**
     * Obra adulta (+18). Só a Manhastro preenche (campo `adulta` do DTO);
     * MangaFlix e AnimeFire ficam sempre false. O repositório filtra
     * tudo o que tem isto a true — nada de +18 no app, sem exceções.
     */
    val isAdult: Boolean = false,
)

/** Capítulo de mangá/manhwa. */
data class Chapter(
    val id: String,
    val workId: String,
    val source: SourceId,
    val number: Float,
    val name: String,
    val dateMillis: Long,
)

/**
 * Capítulo de novel (só texto, sem imagens). O texto vem de
 * `ManhastroApi.textContent()`; o `Chapter` continua igual para todos os
 * capítulos — o leitor de texto recebe este par em vez de uma lista de
 * URLs de páginas.
 */
data class TextChapter(
    val chapter: Chapter,
    val content: String,
)

/** Episódio de anime. A página do episódio (pageUrl) é o que o player abre no WebView. */
data class Episode(
    val id: String,
    val workId: String,
    val number: Float,
    val name: String,
    val dateMillis: Long,
    val pageUrl: String,
    /** URL da página do player (embed) quando a fonte a devolve; null nas fontes sem embed. */
    val embedUrl: String? = null,
    /** Id opaco do episódio para a API de playback (AnimeFire: GET /episode/{playbackRef}); null nas fontes sem playback por API. */
    val playbackRef: String? = null,
)
