// Catálogo OPDS v1.2 (Atom) da biblioteca local — só montagem de XML,
// sem rede e sem acesso a disco. Quem busca os dados é o OpdsServer.
//
// Referências (pesquisa 15/12/2026, secção 5.4 do relatório):
// Suwayomi-Server (MPL-2.0) expõe OPDS e OPDS-PSE em /api/opds/v1.2;
// Komga (MIT) e Kavita (GPL-3.0) expõem OPDS v1/v2. Aqui só se copia
// o formato aberto (OPDS 1.2 sobre Atom, RFC 4287) — nenhum código
// desses projetos foi reutilizado.
//
// Segurança / conteúdo: o catálogo sai dos favoritos, e favorito só
// entra via LibraryRepository.toggleFavorite, que lança
// IllegalStateException para obra adulta; mangaDetails/animeDetails
// fazem o mesmo. Ou seja, nada +18 chega a este XML — o filtro já
// existe no repositório, o OPDS só publica o que já passou por ele.
package com.multifontes.leitor.teste.data.opds

import com.multifontes.leitor.teste.db.FavoriteEntity
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.Episode
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import java.net.URLEncoder
import java.time.Instant

object OpdsFeed {

    /** Tipo MIME do feed OPDS 1.2 (Atom + perfil OPDS). */
    const val MIME_OPDS = "application/atom+xml;profile=opds-catalog;kind=navigation"

    private const val MIME_ACQUISITION = "application/atom+xml;profile=opds-catalog;kind=acquisition"
    private const val LINK_IMAGE_REL = "http://opds-spec.org/image"
    private const val URN_PREFIX = "urn:otaku-life-teste:opds"

    // ---------- Catálogo raiz: /opds ----------

    /** Feed com uma entrada por favorito (mangá/manhwa + anime). */
    fun catalogFeed(favorites: List<FavoriteEntity>): String {
        val entries = favorites.joinToString("\n") { favorite ->
            val workHref = "/opds/work/" + encodeKey(favorite.workKey)
            val summary = if (favorite.isAnime) {
                "Anime · ${favorite.source}"
            } else {
                val chapters = if (favorite.totalChapters > 0) {
                    "${favorite.totalChapters} capítulos"
                } else {
                    "capítulos"
                }
                "${favorite.source} · $chapters"
            }
            buildString {
                append("  <entry>\n")
                append("    <id>$URN_PREFIX:work:${escapeXml(favorite.workKey)}</id>\n")
                append("    <title>${escapeXml(favorite.title)}</title>\n")
                append("    <link rel=\"subsection\" href=\"${escapeXml(workHref)}\" type=\"$MIME_ACQUISITION\"/>\n")
                val cover = favorite.coverUrl
                if (!cover.isNullOrBlank()) {
                    append("    <link rel=\"$LINK_IMAGE_REL\" href=\"${escapeXml(cover)}\"/>\n")
                }
                append("    <summary>${escapeXml(summary)}</summary>\n")
                append("  </entry>")
            }
        }
        return feed(
            id = "$URN_PREFIX:library",
            title = "Biblioteca — Otaku Life Teste",
            selfHref = "/opds",
            entriesXml = entries
        )
    }

    // ---------- Obra: /opds/work/{workKey} ----------

    /**
     * Reconstrói a obra a partir do favorito para pedir os detalhes ao
     * repositório. O id guardado pode ser o slug do backup (Manhastro);
     * o repositório normaliza o id antes de chamar a API.
     */
    fun workFromFavorite(favorite: FavoriteEntity): Work {
        val workId = favorite.workKey.substringAfter(':')
        return Work(
            id = workId,
            source = SourceId.fromName(favorite.source),
            title = favorite.title,
            coverUrl = favorite.coverUrl,
            description = "",
            genres = emptyList(),
            status = "",
            detailUrl = "",
            extraInfo = ""
        )
    }

    /**
     * Feed com uma entrada por capítulo de mangá/manhwa.
     * [localPageCount] devolve o nº de páginas em disco quando o
     * capítulo está baixado, ou null quando não está: capítulo baixado
     * lista um link de aquisição por página (tudo local); capítulo não
     * baixado lista só o link da página 1 — o servidor redireciona
     * (302) para a URL remota na hora, sem pré-buscar as URLs de todos
     * os capítulos a cada abertura do feed.
     */
    fun mangaFeed(
        favorite: FavoriteEntity,
        chapters: List<Chapter>,
        localPageCount: (String) -> Int?
    ): String {
        val workId = favorite.workKey.substringAfter(':')
        val entries = chapters.joinToString("\n") { chapter ->
            val chapterKey = "${favorite.source}:$workId:${chapter.id}"
            val pageCount = localPageCount(chapterKey)
            val title = chapterTitle(chapter)
            val pageLinks = if (pageCount != null) {
                (1..pageCount).joinToString("\n") { index ->
                    pageLink(chapterKey, index)
                }
            } else {
                pageLink(chapterKey, 1)
            }
            val summary = if (pageCount != null) {
                "$pageCount páginas (baixado)"
            } else {
                "Capítulo não baixado — a página abre da fonte"
            }
            buildString {
                append("  <entry>\n")
                append("    <id>$URN_PREFIX:chapter:${escapeXml(chapterKey)}</id>\n")
                append("    <title>${escapeXml(title)}</title>\n")
                append(pageLinks)
                append("\n    <summary>${escapeXml(summary)}</summary>\n")
                append("  </entry>")
            }
        }
        return feed(
            id = "$URN_PREFIX:work:${escapeXml(favorite.workKey)}",
            title = favorite.title,
            selfHref = "/opds/work/" + encodeKey(favorite.workKey),
            entriesXml = entries
        )
    }

    /** Feed com uma entrada por episódio de anime (só lista; vídeo não é servido). */
    fun animeFeed(favorite: FavoriteEntity, episodes: List<Episode>): String {
        val entries = episodes.joinToString("\n") { episode ->
            val title = "Episódio ${formatNumber(episode.number)} — ${episode.name}"
            buildString {
                append("  <entry>\n")
                append("    <id>$URN_PREFIX:episode:${escapeXml(episode.id)}</id>\n")
                append("    <title>${escapeXml(title)}</title>\n")
                append("    <link rel=\"alternate\" href=\"${escapeXml(episode.pageUrl)}\" type=\"text/html\"/>\n")
                append("    <summary>${escapeXml("Episódio ${formatNumber(episode.number)}")}</summary>\n")
                append("  </entry>")
            }
        }
        return feed(
            id = "$URN_PREFIX:work:${escapeXml(favorite.workKey)}",
            title = favorite.title,
            selfHref = "/opds/work/" + encodeKey(favorite.workKey),
            entriesXml = entries
        )
    }

    // ---------- Utilidades ----------

    /** Codifica uma chave (workKey/chapterKey) para caber num segmento de URL. */
    fun encodeKey(key: String): String = URLEncoder.encode(key, "UTF-8")

    /** Escapa texto para XML (títulos e URLs vêm das fontes e do usuário). */
    fun escapeXml(value: String): String {
        val builder = StringBuilder(value.length)
        for (char in value) {
            when (char) {
                '&' -> builder.append("&amp;")
                '<' -> builder.append("&lt;")
                '>' -> builder.append("&gt;")
                '"' -> builder.append("&quot;")
                '\'' -> builder.append("&apos;")
                else -> builder.append(char)
            }
        }
        return builder.toString()
    }

    private fun feed(id: String, title: String, selfHref: String, entriesXml: String): String {
        val updated = Instant.now().toString()
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:opds=\"http://opds-spec.org/2010/catalog\">\n" +
            "  <id>${escapeXml(id)}</id>\n" +
            "  <title>${escapeXml(title)}</title>\n" +
            "  <updated>$updated</updated>\n" +
            "  <link rel=\"self\" href=\"${escapeXml(selfHref)}\" type=\"$MIME_OPDS\"/>\n" +
            "  <link rel=\"start\" href=\"/opds\" type=\"$MIME_OPDS\"/>\n" +
            entriesXml + "\n" +
            "</feed>\n"
    }

    private fun pageLink(chapterKey: String, index: Int): String {
        val href = "/opds/page/" + encodeKey(chapterKey) + "/$index"
        return "    <link rel=\"http://opds-spec.org/acquisition\" href=\"${escapeXml(href)}\" type=\"image/jpeg\"/>"
    }

    private fun chapterTitle(chapter: Chapter): String {
        val number = "Capítulo ${formatNumber(chapter.number)}"
        return if (chapter.name.isBlank() || chapter.name == number) number else "$number — ${chapter.name}"
    }

    /** "1" em vez de "1.0"; "1.5" continua "1.5". */
    private fun formatNumber(number: Float): String {
        val asInt = number.toInt()
        return if (asInt.toFloat() == number) asInt.toString() else number.toString()
    }
}
