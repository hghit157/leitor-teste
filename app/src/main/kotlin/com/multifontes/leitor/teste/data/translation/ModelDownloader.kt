// Download sob demanda dos modelos da tradução (função 1 da 1.4.0).
//
// Dois mecanismos, porque os modelos vêm de sítios diferentes:
//
// 1. Modelos de TRADUÇÃO (ML Kit Translate): NÃO dá para baixar por HTTP
//    nem embutir em assets/ — o ML Kit só os entrega via Play Services
//    (RemoteModelManager). O download é gerido aqui (ensureTranslateModel /
//    isTranslateModelDownloaded) e o progresso é 0f -> 1f, porque o ML Kit
//    não expõe progresso em bytes: 0f enquanto baixa, 1f quando pronto.
// 2. Ficheiros de modelo genéricos (ex.: modelo ONNX de deteção de balões
//    para o BalloonDetector): download HTTP com OkHttp para
//    context.filesDir/models/, com progresso real em bytes, verificação
//    SHA-256 opcional e escrita atómica (ficheiro temporário + rename).
//
// Decisão de desenho (15/12/2026, atualização do usuário: "pode tacar",
// tamanho do APK NÃO é restrição): o OCR já vem embutido no APK (os
// reconhecedores ML Kit são bundled — o modelo está dentro do AAR); a
// tradução continua sob demanda porque o ML Kit impõe esse caminho; o
// modelo ONNX também fica sob demanda porque ainda não há um ficheiro de
// modelo verificado para embutir em assets/ (nenhuma URL inventada).
// Embutir depois é trivial: copiar o .onnx para assets/ e para models/
// no primeiro arranque — o BalloonDetector só lê de filesDir/models/.
package com.multifontes.leitor.teste.data.translation

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.multifontes.leitor.teste.data.api.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** Estado de um download de ficheiro de modelo (via OkHttp). */
sealed interface ModelDownloadState {
    /**
     * Progresso em bytes. [fraction] é 0f..1f quando o tamanho total é
     * conhecido, ou -1f quando o servidor não informou Content-Length.
     */
    data class Progress(val bytesDownloaded: Long, val totalBytes: Long) : ModelDownloadState {
        val fraction: Float
            get() = if (totalBytes > 0) {
                bytesDownloaded.toFloat() / totalBytes.toFloat()
            } else {
                -1f
            }
    }

    /** Download concluído; [file] é o ficheiro final em filesDir/models/. */
    data class Done(val file: File) : ModelDownloadState

    /** Download falhou; o ficheiro temporário (se houver) foi apagado. */
    data class Failed(val error: Throwable) : ModelDownloadState
}

/**
 * Gere os modelos da tradução. Uma instância por app (o Translator recebe
 * a mesma). Todos os ficheiros de modelo vão para filesDir/models/.
 */
class ModelDownloader(
    context: Context,
    private val okHttpClient: OkHttpClient = ApiClient.client,
) {

    private val appContext: Context = context.applicationContext

    /** Diretório de todos os modelos (criado ao primeiro uso). */
    val modelsDir: File
        get() {
            val dir = File(appContext.filesDir, MODELS_DIR_NAME)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            return dir
        }

    private val remoteModelManager: RemoteModelManager = RemoteModelManager.getInstance()

    private val translationProgressMutable = MutableStateFlow(0f)

    /**
     * Progresso do download do modelo de tradução do par atual: 0f enquanto
     * baixa, 1f quando pronto. O ML Kit não expõe progresso em bytes, por
     * isso não há valores intermédios — a UI deve mostrar "a baixar..." com
     * este valor, não uma barra de percentagem.
     */
    val translationProgress: StateFlow<Float> = translationProgressMutable.asStateFlow()

    /** Modelo de tradução remoto do ML Kit para um par de idiomas. */
    private fun translateModel(sourceLang: String, targetLang: String): TranslateRemoteModel {
        val target = TranslateLanguage.fromLanguageTag(TranslationLanguages.baseTag(targetLang))
            ?: throw UnsupportedTranslationLanguageException(targetLang)
        return TranslateRemoteModel.Builder(target).build()
    }

    /**
     * true se o modelo de tradução sourceLang -> targetLang já está no
     * aparelho. O OCR não precisa disto: os reconhecedores são bundled e
     * estão sempre prontos.
     */
    suspend fun isTranslateModelDownloaded(sourceLang: String, targetLang: String): Boolean {
        val model = translateModel(sourceLang, targetLang)
        return try {
            remoteModelManager.isModelDownloaded(model).awaitTask()
        } catch (e: IllegalArgumentException) {
            throw UnsupportedTranslationLanguageException(targetLang)
        }
    }

    /**
     * Garante que o modelo de tradução do par está baixado. Se já estiver,
     * devolve logo com progresso 1f. Senão baixa via Play Services e atualiza
     * [translationProgress] (0f -> 1f). [requireWifi] impõe Wi-Fi; por
     * omissão baixa em qualquer rede (os modelos têm ~30 MB).
     */
    suspend fun ensureTranslateModel(
        sourceLang: String,
        targetLang: String,
        requireWifi: Boolean = false,
    ) {
        val source = TranslationLanguages.baseTag(sourceLang)
        val target = TranslationLanguages.baseTag(targetLang)
        if (!TranslationLanguages.isSupportedPair(source, target)) {
            throw UnsupportedTranslationLanguageException("$source -> $target")
        }
        val model = translateModel(source, target)
        if (remoteModelManager.isModelDownloaded(model).awaitTask()) {
            translationProgressMutable.value = 1f
            return
        }
        translationProgressMutable.value = 0f
        val conditionsBuilder = DownloadConditions.Builder()
        if (requireWifi) {
            conditionsBuilder.requireWifi()
        }
        remoteModelManager.download(model, conditionsBuilder.build()).awaitTask()
        translationProgressMutable.value = 1f
    }

    /** Apaga o modelo de tradução de um par (liberta espaço). */
    suspend fun deleteTranslateModel(sourceLang: String, targetLang: String) {
        val model = translateModel(sourceLang, targetLang)
        remoteModelManager.deleteDownloadedModel(model).awaitTask()
    }

    /** Ficheiro de modelo já guardado em filesDir/models/, ou null. */
    fun getModelFile(fileName: String): File? {
        val file = File(modelsDir, fileName)
        return if (file.exists() && file.isFile) {
            file
        } else {
            null
        }
    }

    /** Apaga um ficheiro de modelo de filesDir/models/. */
    fun deleteModelFile(fileName: String): Boolean {
        val file = File(modelsDir, fileName)
        return if (file.exists()) {
            file.delete()
        } else {
            false
        }
    }

    /**
     * Baixa um ficheiro de modelo por HTTP para filesDir/models/[fileName].
     * Emite Progress durante o download e Done no fim. Se [expectedSha256]
     * for dado, o ficheiro só é aceite se o SHA-256 (hex, minúsculas)
     * coincidir; senão emite Failed e não deixa ficheiro. A escrita é
     * atómica: escreve para [fileName].tmp e só faz rename no fim.
     */
    fun downloadFile(
        url: String,
        fileName: String,
        expectedSha256: String? = null,
    ): Flow<ModelDownloadState> = flow {
        val dir = modelsDir
        val tmpFile = File(dir, "$fileName.tmp")
        val finalFile = File(dir, fileName)
        try {
            val request = Request.Builder().url(url).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download do modelo falhou: HTTP ${response.code} em $url")
                }
                val body = response.body
                    ?: throw IllegalStateException("Download do modelo falhou: resposta sem corpo em $url")
                val totalBytes = body.contentLength()
                var downloaded = 0L
                val digest: MessageDigest? = if (expectedSha256 != null) {
                    MessageDigest.getInstance("SHA-256")
                } else {
                    null
                }
                FileOutputStream(tmpFile).use { out ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                    body.byteStream().use { input ->
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            out.write(buffer, 0, read)
                            val localDigest = digest
                            if (localDigest != null) {
                                localDigest.update(buffer, 0, read)
                            }
                            downloaded += read
                            emit(ModelDownloadState.Progress(downloaded, totalBytes))
                        }
                    }
                }
                val localDigest = digest
                if (localDigest != null) {
                    val actual = localDigest.digest().joinToString("") { byte ->
                        "%02x".format(byte)
                    }
                    if (!actual.equals(expectedSha256, ignoreCase = true)) {
                        tmpFile.delete()
                        throw IllegalStateException(
                            "SHA-256 do modelo não confere: esperado $expectedSha256, obtido $actual",
                        )
                    }
                }
                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.delete()
                    throw IllegalStateException("Não foi possível guardar o modelo em ${finalFile.path}")
                }
                emit(ModelDownloadState.Done(finalFile))
            }
        } catch (e: Exception) {
            tmpFile.delete()
            emit(ModelDownloadState.Failed(e))
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        /** Nome do diretório de modelos dentro de filesDir. */
        const val MODELS_DIR_NAME = "models"

        /** Tamanho do buffer de leitura do download (8 KB). */
        const val DOWNLOAD_BUFFER_SIZE = 8192
    }
}
