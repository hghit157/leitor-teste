// Parser do backup .tachibk REAL do Komikku/Tachiyomi (gzip + protobuf,
// sem esquema fixo) — port do parser do Otaku Life
// (~/workspace/leitor-manga/.../data/backup/TachibkImporter.kt), que já
// parseou este formato no backup real do usuário.
//
// Números de campo verificados a 15/12/2026 com Python no backup real
// ~/workspace/tmp-drive/komikku_2026-09-27.tachibk (2.664 obras,
// 295.989 capítulos, 113.051 com o campo 4 "lido" != 0):
//   Topo:          1 = obra (repetido), 2 = categoria (sub: 1 = nome, 3 = id)
//   Obra:          1 = id da fonte (varint), 2 = url, 3 = título,
//                  5 = artista, 6 = descrição, 7 = género (repetido),
//                  9 = capa (thumbnail), 16 = capítulo (repetido),
//                  17 = id da categoria (varint, repetido), 104 = histórico
//   Capítulo:      1 = url, 2 = nome, 3 = scanlator, 4 = lido (varint,
//                  só presente quando true), 9 = número (fixed32 float)
// Campos desconhecidos são ignorados — nenhum número foi inventado.
//
// Diferenças para o parser do Otaku Life: só MangaFlix e Manhastro são
// importáveis neste app (não há Vegitoons/Império/MangaFire/GoldenManga);
// as obras de outras fontes vão para `skipped` e contam na importação.
// O proto do Mihon NÃO tem flag de adulto: `blockedAdult` é sempre 0
// para o formato real (ver BackupManager).
//
// Arquivo Kotlin puro (só java.util.zip): compila sem o SDK Android e
// não precisa de nenhuma dependência nova de protobuf.
package com.multifontes.leitor.teste.data.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/** Um capítulo dentro de uma obra do backup real. */
data class RealTachibkChapterInfo(
    val url: String,
    val name: String,
    val number: Float,
    val read: Boolean
)

/** Uma obra de fonte importável (MangaFlix ou Manhastro) do backup real. */
data class RealTachibkWork(
    val title: String,
    val sourceId: Long,
    val url: String,
    val coverUrl: String?,
    val totalChapters: Int,
    val readChapters: Int,
    /** Último capítulo lido (maior número entre os lidos), ou null se nenhum. */
    val lastReadChapter: RealTachibkChapterInfo?,
    /** Nomes das categorias do backup (ex.: "lendo", "finalizados"). */
    val categories: List<String>,
    /** Nº de registros de histórico (campo 104). */
    val historyRecords: Int
)

/** Obra de fonte que o app não importa (só conta em `skipped`). */
data class RealSkippedWork(
    val title: String,
    val sourceId: Long
)

/** Resultado do parse de um .tachibk real. */
data class RealTachibkParseResult(
    val totalEntries: Int,
    /** Obras de MangaFlix/Manhastro, prontas para virar favoritos + progresso. */
    val works: List<RealTachibkWork>,
    /** Obras de outras fontes, que não entram na biblioteca. */
    val skipped: List<RealSkippedWork>,
    /** Categorias do backup (id -> nome). */
    val categories: Map<Long, String>,
    /** Mensagem de erro quando o parse falha (works/skipped ficam vazios). */
    val error: String?
)

object RealTachibkImporter {

    /** Ids de fonte do backup que este app importa (ver TachibkImporter.kt). */
    private val IMPORTABLE_SOURCE_IDS: Set<Long> = setOf(
        MANGAFLIX_SOURCE_ID,
        MANHASTRO_SOURCE_ID,
    )

    /** Limite de segurança para o conteúdo descomprimido (512 MiB). */
    private const val MAX_DECOMPRESSED_BYTES = 512L * 1024L * 1024L

    /**
     * Parseia os bytes de um .tachibk real (gzip + protobuf) e separa as
     * obras de MangaFlix/Manhastro das de outras fontes. Nunca lança
     * exceção: em caso de erro devolve [RealTachibkParseResult] com
     * [RealTachibkParseResult.error].
     */
    fun parse(bytes: ByteArray): RealTachibkParseResult {
        val raw = try {
            decompress(bytes)
        } catch (e: Exception) {
            return RealTachibkParseResult(0, emptyList(), emptyList(), emptyMap(), "Falha ao descomprimir o backup: ${e.message}")
        }
        return try {
            parseProtobuf(raw)
        } catch (e: Exception) {
            RealTachibkParseResult(0, emptyList(), emptyList(), emptyMap(), "Falha ao ler o backup: ${e.message}")
        }
    }

    /** Descomprime gzip; se não for gzip, tenta usar os bytes como protobuf puro. */
    private fun decompress(bytes: ByteArray): ByteArray {
        if (bytes.size < 2 || bytes[0] != 0x1f.toByte() || bytes[1] != 0x8b.toByte()) {
            return bytes
        }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
            while (true) {
                val n = gzip.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_DECOMPRESSED_BYTES) {
                    throw IllegalStateException("backup descomprimido maior que 512 MiB")
                }
            }
        }
        return out.toByteArray()
    }

    private fun parseProtobuf(raw: ByteArray): RealTachibkParseResult {
        val categories = mutableMapOf<Long, String>()
        // As categorias (campo 2) vêm DEPOIS das obras (campo 1) no ficheiro
        // — no backup real, as 5 categorias aparecem só depois das 2.664
        // obras. Por isso as obras são guardadas em bruto na 1ª passagem
        // e só parseadas depois de o mapa de categorias estar completo.
        val workPayloads = mutableListOf<ByteArray>()
        var totalEntries = 0

        for (field in parseFields(raw, 0, raw.size)) {
            when (field.number) {
                // Categoria: sub-mensagem com 1 = nome (string), 3 = id (varint).
                2 -> {
                    val payload = field.bytes ?: continue
                    var id: Long? = null
                    var name: String? = null
                    for (sub in parseFields(payload, 0, payload.size)) {
                        when (sub.number) {
                            1 -> name = sub.bytes?.toString(Charsets.UTF_8)
                            3 -> id = sub.varint
                        }
                    }
                    if (id != null && name != null) categories[id] = name
                }
                // Obra: guarda para a 2ª passagem.
                1 -> {
                    val payload = field.bytes ?: continue
                    totalEntries++
                    workPayloads.add(payload)
                }
                // Qualquer outro campo de topo é ignorado.
            }
        }

        val works = mutableListOf<RealTachibkWork>()
        val skipped = mutableListOf<RealSkippedWork>()
        for (payload in workPayloads) {
            parseWork(payload, categories).let { (work, skip) ->
                if (work != null) works.add(work) else if (skip != null) skipped.add(skip)
            }
        }
        return RealTachibkParseResult(totalEntries, works, skipped, categories, null)
    }

    /**
     * Parseia uma obra. Devolve o [RealTachibkWork] quando a fonte é
     * MangaFlix ou Manhastro, ou o [RealSkippedWork] quando é outra
     * fonte. Devolve (null, null) quando a entrada não tem título
     * (não dá para importar nem exibir).
     */
    private fun parseWork(payload: ByteArray, categories: Map<Long, String>): Pair<RealTachibkWork?, RealSkippedWork?> {
        var sourceId: Long? = null
        var url = ""
        var title = ""
        var coverUrl: String? = null
        var totalChapters = 0
        var readChapters = 0
        var lastRead: RealTachibkChapterInfo? = null
        val categoryIds = mutableListOf<Long>()
        var historyRecords = 0

        for (field in parseFields(payload, 0, payload.size)) {
            when (field.number) {
                1 -> if (field.wireType == 0) sourceId = field.varint
                2 -> url = field.bytes?.toString(Charsets.UTF_8) ?: url
                3 -> title = field.bytes?.toString(Charsets.UTF_8) ?: title
                9 -> coverUrl = field.bytes?.toString(Charsets.UTF_8)
                16 -> {
                    val chapterPayload = field.bytes ?: continue
                    totalChapters++
                    parseChapter(chapterPayload)?.let { chapter ->
                        if (chapter.read) {
                            readChapters++
                            if (lastRead == null || chapter.number > lastRead.number) {
                                lastRead = chapter
                            }
                        }
                    }
                }
                17 -> if (field.wireType == 0) categoryIds.add(field.varint)
                104 -> historyRecords++
            }
        }

        if (title.isBlank()) return null to null
        val src = sourceId ?: 0L
        return if (src in IMPORTABLE_SOURCE_IDS) {
            RealTachibkWork(
                title = title,
                sourceId = src,
                url = url,
                coverUrl = coverUrl,
                totalChapters = totalChapters,
                readChapters = readChapters,
                lastReadChapter = lastRead,
                categories = categoryIds.mapNotNull { categories[it] },
                historyRecords = historyRecords
            ) to null
        } else {
            null to RealSkippedWork(title, src)
        }
    }

    /** Parseia um capítulo (campo 16): 1 = url, 2 = nome, 4 = lido, 9 = número. */
    private fun parseChapter(payload: ByteArray): RealTachibkChapterInfo? {
        var url = ""
        var name = ""
        var number = 0f
        var read = false
        for (field in parseFields(payload, 0, payload.size)) {
            when (field.number) {
                1 -> url = field.bytes?.toString(Charsets.UTF_8) ?: url
                2 -> name = field.bytes?.toString(Charsets.UTF_8) ?: name
                4 -> if (field.wireType == 0) read = field.varint != 0L
                9 -> if (field.wireType == 5) number = Float.fromBits(field.fixed32)
            }
        }
        if (name.isBlank() && url.isBlank()) return null
        return RealTachibkChapterInfo(url, name, number, read)
    }

    // ---------- Parser mínimo do formato wire do protobuf ----------

    private const val WT_VARINT = 0
    private const val WT_FIXED64 = 1
    private const val WT_LENGTH_DELIMITED = 2
    private const val WT_FIXED32 = 5

    private data class ProtoField(
        val number: Int,
        val wireType: Int,
        val varint: Long = 0L,
        val fixed32: Int = 0,
        val fixed64: Long = 0L,
        val bytes: ByteArray? = null
    )

    private fun parseFields(data: ByteArray, start: Int, end: Int): List<ProtoField> {
        val out = mutableListOf<ProtoField>()
        var i = start
        while (i < end) {
            val (tag, afterTag) = readVarint(data, i, end)
            i = afterTag
            val number = (tag ushr 3).toInt()
            val wireType = (tag and 7).toInt()
            when (wireType) {
                WT_VARINT -> {
                    val (value, next) = readVarint(data, i, end)
                    i = next
                    out.add(ProtoField(number, wireType, varint = value))
                }
                WT_FIXED64 -> {
                    require(i + 8 <= end) { "fixed64 fora dos limites" }
                    var value = 0L
                    for (b in 0 until 8) value = value or ((data[i + b].toLong() and 0xff) shl (8 * b))
                    i += 8
                    out.add(ProtoField(number, wireType, fixed64 = value))
                }
                WT_LENGTH_DELIMITED -> {
                    val (length, afterLen) = readVarint(data, i, end)
                    i = afterLen
                    require(length >= 0 && i + length <= end) { "length-delimited fora dos limites" }
                    val len = length.toInt()
                    out.add(ProtoField(number, wireType, bytes = data.copyOfRange(i, i + len)))
                    i += len
                }
                WT_FIXED32 -> {
                    require(i + 4 <= end) { "fixed32 fora dos limites" }
                    var value = 0
                    for (b in 0 until 4) value = value or ((data[i + b].toInt() and 0xff) shl (8 * b))
                    i += 4
                    out.add(ProtoField(number, wireType, fixed32 = value))
                }
                else -> throw IllegalArgumentException("wire type inválido: $wireType")
            }
        }
        return out
    }

    private fun readVarint(data: ByteArray, start: Int, end: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var i = start
        while (true) {
            require(i < end) { "varint truncado" }
            require(shift < 64) { "varint longo demais" }
            val b = data[i].toInt() and 0xff
            i++
            result = result or ((b and 0x7f).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
        }
        return result to i
    }
}
