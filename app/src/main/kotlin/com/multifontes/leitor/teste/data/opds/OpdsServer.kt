// Servidor HTTP mínimo embutido no app (função 9 da 1.4.0): publica a
// biblioteca local como catálogo OPDS v1.2 na rede local, para ler no
// navegador, no PC ou num e-reader — na linha do Suwayomi (MPL-2.0),
// do Komga (MIT) e do Kavita (GPL-3.0), que expõem OPDS nos próprios
// servidores (ver secção 5.4 do relatório de pesquisa). Aqui o servidor
// vive dentro do app e só publica o que já está na biblioteca local.
//
// Dependência: NanoHTTPD 2.3.2 NÃO EXISTE no Maven Central (o mais
// recente é o 2.3.1, de 2016) — a coordenada certa é
// `org.nanohttpd:nanohttpd:2.3.1`. Jar Java puro de 51 KB, bytecode
// Java 6 (major 50), sem AndroidManifest (sem minCompileSdk) e sem
// nenhuma dependência de runtime (só httpclient/httpmime em escopo
// de teste) — verificado no jar real em
// ~/workspace/tmp-aarcheck-140/nanohttpd-2.3.1.jar. Cabe no
// compileSdk 35 / minSdk 26 sem tocar no SDK. Licença Apache-2.0.
//
// SEGURANÇA — sem autenticação nesta versão, por decisão do projeto:
// o servidor só existe na rede local (Wi-Fi) e só serve a biblioteca
// que já está no aparelho. Não exponha esta porta fora da rede local
// (sem redirecionamento de porta no roteador) e não ligue o servidor
// em rede pública. O catálogo sai dos favoritos, que já passam pelo
// filtro +18 do LibraryRepository — nada adulto é publicado aqui.
// O acesso a ficheiros passa por verificação de caminho canónico
// (ver downloadsDirFor): um cliente da rede não consegue sair de
// files/downloads/ com "..".
//
// Rotas (só GET; o resto dá 405):
//   GET /opds                    catálogo OPDS da biblioteca (favoritos)
//   GET /opds/work/{workKey}    capítulos/episódios de uma obra
//   GET /opds/page/{chapterKey}/{index}  imagem da página (1-based);
//     capítulo baixado -> ficheiro local; senão -> 302 para a URL
//     remota da página, resolvida na hora via chapterPages.
package com.multifontes.leitor.teste.data.opds

import android.content.Context
import android.net.wifi.WifiManager
import com.multifontes.leitor.teste.data.download.DownloadManager
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.SourceId
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.MIME_PLAINTEXT
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.Response.Status
import fi.iki.elonen.NanoHTTPD.newFixedLengthResponse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLDecoder

class OpdsServer(
    context: Context,
    private val repository: LibraryRepository,
    private val downloadManager: DownloadManager
) {

    private val appContext = context.applicationContext

    @Volatile
    private var httpd: OpdsHttpServer? = null

    @Volatile
    private var runningPort: Int = 0

    /**
     * Liga o servidor na porta dada e devolve a URL base
     * (ex.: "http://192.168.0.10:8080"), ou null se não foi possível
     * ligar (porta ocupada, sem rede) — nesse caso nada fica ligado.
     * Se já estiver ligado, devolve a URL atual sem reiniciar.
     */
    fun start(port: Int = 8080): String? {
        val existing = httpd
        if (existing != null && existing.isAlive) return baseUrl(appContext)
        return try {
            val server = OpdsHttpServer(port)
            server.start()
            httpd = server
            runningPort = port
            baseUrl(appContext)
        } catch (e: Exception) {
            httpd = null
            runningPort = 0
            null
        }
    }

    /** Desliga o servidor (não faz nada se já estiver desligado). */
    fun stop() {
        val server = httpd
        httpd = null
        runningPort = 0
        server?.stop()
    }

    /** true enquanto o servidor está ligado e a escutar. */
    fun isRunning(): Boolean {
        val server = httpd
        return server != null && server.isAlive
    }

    /**
     * URL base do servidor ("http://<ip-local>:<porta>"), ou null
     * quando não dá para descobrir o IP local. Se o servidor não
     * estiver ligado, usa a porta padrão (8080) — a URL só vale
     * depois de [start].
     */
    fun baseUrl(context: Context): String? {
        val ip = localIpAddress(context) ?: return null
        val port = runningPortOrDefault()
        return "http://$ip:$port"
    }

    private fun runningPortOrDefault(): Int {
        val port = runningPort
        return if (port != 0) port else DEFAULT_PORT
    }

    // ---------- Descoberta do IP local ----------

    /**
     * IP local via WifiManager (precisa de ACCESS_WIFI_STATE no
     * manifesto); cai para a enumeração das interfaces de rede quando
     * o Wi-Fi não devolve um IP (ex.: hotspot, Wi-Fi desligado).
     */
    private fun localIpAddress(context: Context): String? {
        wifiIpAddress(context)?.let { return it }
        return networkInterfaceIpAddress()
    }

    @Suppress("DEPRECATION")
    private fun wifiIpAddress(context: Context): String? {
        return try {
            val wifi = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return null
            val ip = wifi.connectionInfo?.ipAddress ?: 0
            if (ip == 0) return null
            // connectionInfo.ipAddress vem em little-endian.
            "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
        } catch (e: Exception) {
            null
        }
    }

    private fun networkInterfaceIpAddress(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val addresses = interfaces.nextElement().inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address is Inet4Address &&
                        !address.isLoopbackAddress &&
                        address.isSiteLocalAddress
                    ) {
                        return address.hostAddress
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Servidor NanoHTTPD ----------

    private inner class OpdsHttpServer(port: Int) : NanoHTTPD(port) {

        override fun serve(session: IHTTPSession): Response {
            if (session.method != Method.GET) {
                return newFixedLengthResponse(
                    Status.METHOD_NOT_ALLOWED,
                    MIME_PLAINTEXT,
                    "Método não permitido"
                )
            }
            return try {
                route(session.uri)
            } catch (e: Exception) {
                newFixedLengthResponse(
                    Status.INTERNAL_ERROR,
                    MIME_PLAINTEXT,
                    "Erro interno"
                )
            }
        }
    }

    private fun route(uri: String): Response {
        // NanoHTTPD já descodifica %XX no uri; as chaves podem conter
        // ":" e "/" (workKey/chapterKey), por isso o resto do caminho
        // é tomado por inteiro em vez de partido por "/".
        val path = uri.trimEnd('/')
        return when {
            path == "/opds" -> catalogResponse()
            path.startsWith("/opds/work/") ->
                workResponse(decodeKey(path.removePrefix("/opds/work/")))
            path.startsWith("/opds/page/") -> {
                val rest = path.removePrefix("/opds/page/")
                val slash = rest.lastIndexOf('/')
                if (slash <= 0) return notFound()
                val chapterKey = decodeKey(rest.substring(0, slash))
                val index = rest.substring(slash + 1).toIntOrNull() ?: return notFound()
                pageResponse(chapterKey, index)
            }
            else -> notFound()
        }
    }

    /** Só descodifica quando ainda há "%" — o uri já pode vir descodificado. */
    private fun decodeKey(raw: String): String {
        val value = raw.trim()
        if ('%' !in value) return value
        return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }

    // ---------- Rotas ----------

    private fun catalogResponse(): Response {
        val favorites = runBlocking { repository.favoritesFlow().first() }
        val xml = OpdsFeed.catalogFeed(favorites)
        return newFixedLengthResponse(Status.OK, OpdsFeed.MIME_OPDS, xml)
    }

    private fun workResponse(workKey: String): Response {
        return try {
            val xml = runBlocking {
                val favorites = repository.favoritesFlow().first()
                val favorite = favorites.firstOrNull { it.workKey == workKey }
                    ?: return@runBlocking null
                val work = OpdsFeed.workFromFavorite(favorite)
                if (favorite.isAnime) {
                    val episodes = repository.animeDetails(work).second
                    OpdsFeed.animeFeed(favorite, episodes)
                } else {
                    val chapters = repository.mangaDetails(work).second
                    OpdsFeed.mangaFeed(favorite, chapters) { key -> localPageCount(key) }
                }
            } ?: return notFound()
            newFixedLengthResponse(Status.OK, OpdsFeed.MIME_OPDS, xml)
        } catch (e: IllegalStateException) {
            // Obra adulta ou argumento inválido: fora do catálogo.
            notFound()
        } catch (e: Exception) {
            newFixedLengthResponse(
                Status.INTERNAL_ERROR,
                MIME_PLAINTEXT,
                "Erro ao montar o catálogo"
            )
        }
    }

    /**
     * Página de um capítulo (índice 1-based).
     * Baixado -> ficheiro local; não baixado -> 302 para a URL remota.
     * Índice fora do intervalo num capítulo baixado dá 404 (o capítulo
     * está completo no disco; não há nada na rede para mostrar).
     */
    private fun pageResponse(chapterKey: String, index: Int): Response {
        if (index < 1) return notFound()
        val dir = downloadsDirFor(chapterKey)
        if (dir != null && dir.isDirectory) {
            val files = dir.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.name }
                .orEmpty()
            val file = files.getOrNull(index - 1)
            if (file != null) {
                return try {
                    val stream = FileInputStream(file)
                    newFixedLengthResponse(Status.OK, mimeFor(file.name), stream, file.length())
                } catch (e: Exception) {
                    notFound()
                }
            }
            if (files.isNotEmpty()) return notFound()
        }
        return redirectToRemotePage(chapterKey, index)
    }

    private fun redirectToRemotePage(chapterKey: String, index: Int): Response {
        return try {
            val chapter = chapterFromKey(chapterKey) ?: return notFound()
            val pages = runBlocking { repository.chapterPages(chapter) }
            val url = pages.getOrNull(index - 1) ?: return notFound()
            val response = newFixedLengthResponse(Status.REDIRECT, MIME_PLAINTEXT, "")
            response.addHeader("Location", url)
            response
        } catch (e: Exception) {
            notFound()
        }
    }

    // ---------- Apoio ----------

    /**
     * Pasta de um capítulo em files/downloads/<chapterKey>/, ou null
     * quando a chave a tentaria tirar de dentro de files/downloads/
     * (caminho canónico fora da base -> pedido rejeitado).
     */
    private fun downloadsDirFor(chapterKey: String): File? {
        return try {
            val base = File(appContext.filesDir, "downloads").canonicalFile
            val dir = File(base, chapterKey).canonicalFile
            val inside = dir.path.startsWith(base.path + File.separator)
            if (!inside) null else dir
        } catch (e: Exception) {
            null
        }
    }

    /** Nº de páginas em disco de um capítulo baixado, ou null se não está baixado. */
    private fun localPageCount(chapterKey: String): Int? {
        val dir = downloadsDirFor(chapterKey) ?: return null
        if (!dir.isDirectory) return null
        val count = dir.listFiles()?.count { it.isFile } ?: 0
        return if (count == 0) null else count
    }

    /**
     * Reconstrói o Chapter a partir da chapterKey
     * ("$workKey:${chapter.id}" = "FONTE:workId:chapterId").
     * pages() só usa chapter.id e a fonte (ver MangaFlixApi e
     * ManhastroApi), por isso o número fica a 0 — não faz falta aqui.
     */
    private fun chapterFromKey(chapterKey: String): Chapter? {
        val firstColon = chapterKey.indexOf(':')
        val lastColon = chapterKey.lastIndexOf(':')
        if (firstColon <= 0 || lastColon <= firstColon) return null
        val sourceName = chapterKey.substring(0, firstColon)
        val workId = chapterKey.substring(firstColon + 1, lastColon)
        val chapterId = chapterKey.substring(lastColon + 1)
        if (workId.isEmpty() || chapterId.isEmpty()) return null
        val source = SourceId.fromName(sourceName)
        if (source == SourceId.ANIMEFIRE) return null
        return Chapter(
            id = chapterId,
            workId = workId,
            source = source,
            number = 0f,
            name = "",
            dateMillis = 0L
        )
    }

    private fun mimeFor(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "avif" -> "image/avif"
            else -> "image/jpeg"
        }
    }

    private fun notFound(): Response =
        newFixedLengthResponse(Status.NOT_FOUND, MIME_PLAINTEXT, "Não encontrado")

    companion object {
        /** Porta padrão quando o servidor ainda não foi ligado. */
        private const val DEFAULT_PORT = 8080
    }
}
