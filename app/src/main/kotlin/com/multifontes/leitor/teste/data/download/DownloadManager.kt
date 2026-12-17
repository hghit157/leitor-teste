// Downloads de capítulos para leitura offline — só mangá/manhwa.
// As imagens ficam no armazenamento interno privado do app, em
//   files/downloads/<chapterKey>/001.jpg, 002.jpg...
// e o registo fica na tabela Room `downloads` (ver db/Entities.kt).
//
// Downloader próprio com OkHttp + coroutines, sem dependência nova
// (decisão documentada no relatório da camada de dados):
// - Fetch 3.5.3 exige compileSdk 36 (README oficial) e esta base usa
//   35 com AGP 8.9.2 — subir o SDK era o caminho mais arriscado.
// - WorkManager 2.12.0 existe e é estável, mas é para trabalho
//   adiável em segundo plano; o download aqui é a pedido, na sessão
//   de leitura, e o contrato é um suspend simples.
// - Este padrão é o mesmo do Otaku Life (data/downloads/DownloadManager),
//   já provado: sem mexer no build.gradle, sem JitPack.
//
// Limites:
// - Sem WorkManager: o download corre numa coroutine e pára se o app
//   for fechado a meio — o capítulo fica por baixar e pode ser
//   retomado com um toque (nada fica meio-gravado: primeiro grava-se
//   numa pasta temporária e só no fim se move para o destino).
// - Anime não entra aqui: episódios são vídeo, não há download de vídeo.
package com.multifontes.leitor.teste.data.download

import android.content.Context
import com.multifontes.leitor.teste.data.api.ApiClient
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.db.DownloadedChapterEntity
import com.multifontes.leitor.teste.db.LibraryDao
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

/**
 * @param repository opcional, só para [enqueueNextChapter] resolver
 * as páginas do próximo capítulo. A integração tem de passar o
 * repositório ao construir o DownloadManager (a DetailsScreen da
 * 1.5.0 já passa; o SettingsViewModel ainda constrói sem ele — sem
 * repositório, enqueueNextChapter devolve sempre false). O resto
 * funciona sem.
 */
class DownloadManager(
    private val context: Context,
    private val dao: LibraryDao,
    private val repository: LibraryRepository? = null,
) {

    /** Chave do capítulo no Room e nome da pasta: "$workKey:${chapter.id}". */
    fun chapterKey(work: Work, chapter: Chapter): String =
        "${work.source.name}:${work.id}:${chapter.id}"

    /** Pasta de um capítulo: files/downloads/<chapterKey>/. */
    fun chapterDir(work: Work, chapter: Chapter): File =
        File(File(context.filesDir, "downloads"), chapterKey(work, chapter))

    /**
     * Baixa um capítulo: grava as imagens das [pageUrls] em
     * files/downloads/<chapterKey>/001.jpg, 002.jpg... e regista o
     * capítulo no Room. Lança exceção em falha de rede/HTTP/disco (a
     * pasta temporária é apagada e nada fica meio-gravado). Lista vazia
     * não faz nada.
     */
    suspend fun enqueueChapter(work: Work, chapter: Chapter, pageUrls: List<String>) =
        withContext(Dispatchers.IO) {
            if (pageUrls.isEmpty()) return@withContext
            val key = chapterKey(work, chapter)
            val destDir = chapterDir(work, chapter)
            val tempDir = File(destDir.parentFile, "$key.tmp")
            tempDir.deleteRecursively()
            tempDir.mkdirs()
            try {
                pageUrls.forEachIndexed { index, url ->
                    downloadImage(url, File(tempDir, pageFileName(index, url)))
                }
            } catch (e: Exception) {
                tempDir.deleteRecursively()
                throw e
            }
            // Troca atómica: apaga um download antigo do mesmo capítulo e move a pasta.
            destDir.deleteRecursively()
            if (!tempDir.renameTo(destDir)) {
                tempDir.deleteRecursively()
                throw IllegalStateException("Não foi possível guardar o capítulo.")
            }
            dao.insertDownload(
                DownloadedChapterEntity(
                    chapterKey = key,
                    workKey = "${work.source.name}:${work.id}",
                    chapterNumber = chapter.number,
                    downloadedAt = System.currentTimeMillis(),
                    pageCount = pageUrls.size
                )
            )
        }

    /**
     * Baixa o PRÓXIMO capítulo a seguir a [current] (o de menor
     * número maior que o atual): resolve as páginas via
     * repository.chapterPages e enfileira com [enqueueChapter].
     * Devolve true quando enfileirou, false quando não há próximo,
     * o próximo já está baixado, as páginas falharam/vieram vazias,
     * ou não há repositório ligado (ver o comentário da classe).
     * Não precisa de ViewModel — é um suspend direto, como o resto.
     */
    suspend fun enqueueNextChapter(
        work: Work,
        chapters: List<Chapter>,
        current: Chapter,
    ): Boolean {
        val next = chapters
            .filter { it.number > current.number }
            .minByOrNull { it.number }
            ?: return false
        if (isDownloaded(chapterKey(work, next))) return false
        val repo = repository ?: return false
        val pages = runCatching { repo.chapterPages(next) }
            .getOrDefault(emptyList())
        if (pages.isEmpty()) return false
        enqueueChapter(work, next, pages)
        return true
    }

    /** Capítulos baixados de uma obra, do mais recente ao mais antigo. */
    suspend fun downloadedChapters(workKey: String): List<DownloadedChapterEntity> =
        dao.downloadsForWork(workKey)

    /** true quando o capítulo já está baixado. */
    suspend fun isDownloaded(chapterKey: String): Boolean = dao.isDownloaded(chapterKey)

    /**
     * Páginas locais de um capítulo baixado, como URIs `file://` prontas
     * para o Coil, na ordem de leitura; null quando o capítulo não está
     * baixado (ou o registo/ficheiros estão incompletos — nesse caso o
     * leitor vai à rede).
     */
    suspend fun localPages(work: Work, chapter: Chapter): List<String>? =
        withContext(Dispatchers.IO) {
            val record = dao.getDownload(chapterKey(work, chapter)) ?: return@withContext null
            val dir = chapterDir(work, chapter)
            if (!dir.isDirectory) return@withContext null
            val files = dir.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.name }
                .orEmpty()
            if (files.size != record.pageCount || files.isEmpty()) return@withContext null
            files.map { "file://${it.absolutePath}" }
        }

    /** Apaga um capítulo baixado (ficheiros + registo). */
    suspend fun deleteChapter(work: Work, chapter: Chapter) = withContext(Dispatchers.IO) {
        chapterDir(work, chapter).deleteRecursively()
        dao.deleteDownload(chapterKey(work, chapter))
    }

    /** Baixa uma imagem com o cliente partilhado (mesmo User-Agent das fontes). */
    private fun downloadImage(url: String, dest: File) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ApiClient.USER_AGENT)
            .build()
        ApiClient.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("HTTP ${response.code} em $url")
            val body = response.body ?: throw Exception("Resposta vazia em $url")
            body.byteStream().use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
        }
    }

    /** "001.jpg", "002.png"... — extensão tirada da URL, .jpg quando não dá para saber. */
    private fun pageFileName(index: Int, url: String): String {
        val ext = url.substringBefore("?").substringAfterLast(".", "")
            .lowercase()
            .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") }
            ?: "jpg"
        return "%03d.$ext".format(index + 1)
    }
}
