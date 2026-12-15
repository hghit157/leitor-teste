// Cliente HTTP partilhado pelas 3 fontes + utilidades de data.
// As APIs respondem JSON direto, sem login — igual às fontes da extensão,
// de onde vêm os endpoints (ver os ficheiros MangaFlixApi/ManhastroApi/
// AnimeFireApi e os cabeçalhos das fontes em
// ~/workspace/manga-extensao-komikku/).
//
// ATENÇÃO — Cloudflare: a partir desta VM, animefire.one, api.animefire.one
// e as APIs de mangá devolvem Cloudflare 403 para certos IPs. O código tem
// de funcionar no telemóvel do usuário, no IP dele; não validar os
// endpoints ao vivo a partir daqui. Erro de HTTP nunca é engolido: cada
// chamada lança Exception com o código e a URL, e a UI mostra "tentar de
// novo" — nunca falha em silêncio.
package com.multifontes.leitor.teste.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

object ApiClient {

    val json = Json { ignoreUnknownKeys = true }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    /** GET simples; lança Exception em HTTP de erro (a UI mostra "tentar de novo"). */
    suspend fun getJson(url: String): String = getText(
        url = url,
        extraHeaders = mapOf("Accept" to "application/json"),
    )

    /**
     * GET com cabeçalhos extra (Referer/Origin quando a fonte exige).
     * Lança Exception em HTTP de erro — nunca devolve corpo vazio disfarçado.
     */
    suspend fun getText(url: String, extraHeaders: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
            for ((name, value) in extraHeaders) {
                builder.header(name, value)
            }
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) throw Exception("HTTP ${response.code} em $url")
                response.body?.string().orEmpty()
            }
        }

    /** "2026-05-25T08:30:53.861-03:00" -> millis; 0 se vazio/inválido. */
    fun parseIsoOffsetDateTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        )
        for (pattern in patterns) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.ENGLISH).parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Tenta o próximo formato.
            }
        }
        // Último recurso: só a parte "yyyy-MM-dd'T'HH:mm:ss" (hora do site, -03:00).
        return parseWpDate(raw.take(19))
    }

    /** "2025-12-24T00:00:00.000Z" -> millis (UTC); 0 se vazio/inválido. */
    fun parseIsoDate(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ENGLISH).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(iso)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    /** "2025-12-28 13:21:24" -> millis (lido como UTC); 0 se vazio/inválido. */
    fun parseDateTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(raw)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    /** "2026-02-06T00:00:00" (hora do site, -03:00) -> millis; 0 se vazio/inválido. */
    fun parseWpDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ENGLISH).apply {
                timeZone = TimeZone.getTimeZone("America/Sao_Paulo")
            }.parse(raw)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
