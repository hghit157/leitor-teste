// Cliente WebDAV mínimo sobre o OkHttp do projeto (4.12.0, já dependência).
// Só o que o sync precisa: PUT do ficheiro, GET dele e PROPFIND opcional
// para checar existência. Autenticação Basic (usuário/senha do WebDavStore).
//
// Erro de HTTP nunca é engolido: GET de ficheiro inexistente devolve
// null (404 é "ainda não há sync", não é erro); qualquer outro código
// de erro lança Exception com o código e a URL, no padrão do ApiClient.
package com.multifontes.leitor.teste.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class WebDavClient(
    private val baseUrl: String,
    username: String,
    password: String,
    client: OkHttpClient? = null
) {
    private val cleanBaseUrl = baseUrl.trim().trimEnd('/')
    private val authHeader = Credentials.basic(username, password)
    private val httpClient: OkHttpClient = client ?: OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** URL completa do ficheiro de sync dentro da pasta base. */
    fun syncFileUrl(): String = "$cleanBaseUrl/$SYNC_FILE_NAME"

    private fun requestBuilder(url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Authorization", authHeader)

    /** Envia o conteúdo do ficheiro de sync (PUT). Lança Exception em erro HTTP. */
    suspend fun putSyncFile(json: String): Unit = withContext(Dispatchers.IO) {
        val url = syncFileUrl()
        val body = json.toRequestBody("application/json".toMediaType())
        val request = requestBuilder(url).put(body).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("HTTP ${response.code} em $url")
        }
    }

    /**
     * Lê o ficheiro de sync (GET). Devolve null quando não existe (404)
     * e lança Exception em qualquer outro erro HTTP.
     */
    suspend fun getSyncFile(): String? = withContext(Dispatchers.IO) {
        val url = syncFileUrl()
        val request = requestBuilder(url).get().build()
        httpClient.newCall(request).execute().use { response ->
            when {
                response.code == 404 -> null
                !response.isSuccessful -> throw Exception("HTTP ${response.code} em $url")
                else -> response.body?.string()
            }
        }
    }

    /**
     * Checa se o ficheiro de sync existe (PROPFIND). true quando o
     * servidor responde 2xx, false em 404; lança Exception noutro erro.
     * O PROPFIND exige corpo no OkHttp — vai um corpo mínimo padrão.
     */
    suspend fun syncFileExists(): Boolean = withContext(Dispatchers.IO) {
        val url = syncFileUrl()
        val propfindBody = "<?xml version=\"1.0\" encoding=\"utf-8\" ?>" +
            "<propfind xmlns=\"DAV:\"><propname/></propfind>"
        val body = propfindBody.toRequestBody("application/xml".toMediaType())
        val request = requestBuilder(url).method("PROPFIND", body).build()
        httpClient.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> true
                response.code == 404 -> false
                else -> throw Exception("HTTP ${response.code} em $url")
            }
        }
    }
}
