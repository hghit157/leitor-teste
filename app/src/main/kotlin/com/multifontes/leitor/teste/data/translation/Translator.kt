// Tradução de página de mangá no aparelho (função 1 da 1.4.0).
//
// Caminho prioritário desta versão (modo mais simples da pesquisa):
// OCR com ML Kit Text Recognition (modelos bundled, já dentro do APK) +
// tradução com ML Kit Translate (modelo baixado sob demanda via Play
// Services, gerido pelo ModelDownloader) + overlay tocável na UI — sem
// inpainting nem typesetting embutido.
//
// Fluxo da UI:
//   1. translator.isModelReady() — se false, mostrar download.
//   2. translator.ensureModelsDownloaded(source, target) — ou deixar o
//      translatePage() tratar disso sozinho (ele baixa se faltar e o
//      progresso aparece em modelDownloadProgress()).
//   3. translator.translatePage(bitmap, "ja", "pt") — devolve as caixas
//      normalizadas 0..1; a UI desenha o overlay por cima da página.
//
// Tudo corre no aparelho, sem servidor: OCR bundled + modelo de tradução
// local. Requer Google Play Services no aparelho (ML Kit Translate).
package com.multifontes.leitor.teste.data.translation

import android.graphics.Bitmap
import android.graphics.RectF
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.flow.Flow

/**
 * API pública da tradução para a UI. Uma instância serve para qualquer par
 * de idiomas: o par é dado em cada chamada e guardado como "par atual"
 * para o [isModelReady] sem argumentos.
 */
interface Translator {

    /**
     * Traduz uma página. OCR + tradução linha a linha. Se o modelo de
     * tradução do par ainda não estiver baixado, baixa-o primeiro (o
     * progresso aparece em [modelDownloadProgress]).
     *
     * @param bitmap página tal como o leitor a tem (qualquer resolução).
     * @param sourceLang idioma original, tag BCP-47 (ex.: "ja", "ko",
     *   "zh", "en"). "pt-BR" vira "pt".
     * @param targetLang idioma de destino, por omissão "pt".
     * @throws UnsupportedTranslationLanguageException se o par não for
     *   suportado pelo ML Kit Translate.
     * @throws IllegalStateException se o download do modelo falhar.
     */
    suspend fun translatePage(
        bitmap: Bitmap,
        sourceLang: String,
        targetLang: String = "pt",
    ): TranslationResult

    /**
     * true se o modelo de tradução do par atual (último par usado em
     * [translatePage] ou [ensureModelsDownloaded]; por omissão "ja"->"pt")
     * já está baixado no aparelho. O OCR está sempre pronto (bundled).
     */
    suspend fun isModelReady(): Boolean

    /**
     * Progresso do download do modelo de tradução do par atual: 0f
     * enquanto baixa, 1f quando pronto. O ML Kit não expõe progresso em
     * bytes — não há valores intermédios.
     */
    fun modelDownloadProgress(): Flow<Float>
}

/** Implementação com ML Kit (OCR bundled + Translate sob demanda). */
class MlKitTranslator(
    private val modelDownloader: ModelDownloader,
) : Translator {

    @Volatile
    private var currentSourceLang: String = "ja"

    @Volatile
    private var currentTargetLang: String = "pt"

    /**
     * Garante o modelo de tradução do par (baixa se faltar). O
     * [translatePage] já chama isto sozinho; a UI usa este método quando
     * quer pré-baixar o modelo (ex.: ao abrir os ajustes) sem traduzir.
     */
    suspend fun ensureModelsDownloaded(
        sourceLang: String,
        targetLang: String,
        requireWifi: Boolean = false,
    ) {
        val source = TranslationLanguages.baseTag(sourceLang)
        val target = TranslationLanguages.baseTag(targetLang)
        currentSourceLang = source
        currentTargetLang = target
        modelDownloader.ensureTranslateModel(source, target, requireWifi)
    }

    override suspend fun isModelReady(): Boolean {
        val source = currentSourceLang
        val target = currentTargetLang
        return modelDownloader.isTranslateModelDownloaded(source, target)
    }

    override fun modelDownloadProgress(): Flow<Float> {
        return modelDownloader.translationProgress
    }

    override suspend fun translatePage(
        bitmap: Bitmap,
        sourceLang: String,
        targetLang: String,
    ): TranslationResult {
        val source = TranslationLanguages.baseTag(sourceLang)
        val target = TranslationLanguages.baseTag(targetLang)
        if (!TranslationLanguages.isSupportedPair(source, target)) {
            throw UnsupportedTranslationLanguageException("$source -> $target")
        }
        currentSourceLang = source
        currentTargetLang = target

        // Valida as tags no ML Kit antes de gastar tempo com OCR: se uma
        // tag não existir no Translate, fromLanguageTag devolve null (ou
        // lança IllegalArgumentException) e o par é rejeitado.
        val sourceCode: String
        val targetCode: String
        try {
            sourceCode = TranslateLanguage.fromLanguageTag(source)
                ?: throw UnsupportedTranslationLanguageException("$source -> $target")
            targetCode = TranslateLanguage.fromLanguageTag(target)
                ?: throw UnsupportedTranslationLanguageException("$source -> $target")
        } catch (e: IllegalArgumentException) {
            throw UnsupportedTranslationLanguageException("$source -> $target")
        }

        // Modelo de tradução primeiro (baixa se faltar); OCR é bundled.
        modelDownloader.ensureTranslateModel(source, target)

        val pageWidth = bitmap.width
        val pageHeight = bitmap.height
        val ocrText = runOcr(bitmap, source)
        val lines = flattenLines(ocrText, pageWidth, pageHeight)
        if (lines.isEmpty()) {
            return TranslationResult(
                boxes = emptyList(),
                sourceLang = source,
                targetLang = target,
                pageWidth = pageWidth,
                pageHeight = pageHeight,
                fullOriginalText = "",
                fullTranslatedText = "",
            )
        }

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceCode)
            .setTargetLanguage(targetCode)
            .build()
        val translator = Translation.getClient(options)
        try {
            val boxes = ArrayList<TextBox>(lines.size)
            for (line in lines) {
                val translated = translator.translate(line.text).awaitTask()
                boxes.add(
                    TextBox(
                        originalText = line.text,
                        translatedText = translated,
                        rect = line.rect,
                        detectedLanguage = line.detectedLanguage,
                    ),
                )
            }
            return TranslationResult(
                boxes = boxes,
                sourceLang = source,
                targetLang = target,
                pageWidth = pageWidth,
                pageHeight = pageHeight,
                fullOriginalText = lines.joinToString("\n") { line -> line.text },
                fullTranslatedText = boxes.joinToString("\n") { box -> box.translatedText },
            )
        } finally {
            translator.close()
        }
    }

    /** Uma linha de OCR com a caixa já normalizada 0..1. */
    private data class OcrLine(
        val text: String,
        val rect: RectF,
        val detectedLanguage: String?,
    )

    /** Corre o OCR na página e devolve o texto estruturado do ML Kit. */
    private suspend fun runOcr(bitmap: Bitmap, sourceLang: String): Text {
        val script = TranslationLanguages.ocrScriptFor(sourceLang)
        val recognizer = createRecognizer(script)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            return recognizer.process(image).awaitTask()
        } finally {
            recognizer.close()
        }
    }

    private fun createRecognizer(script: OcrScript): TextRecognizer {
        return when (script) {
            OcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            OcrScript.JAPANESE -> TextRecognition.getClient(
                JapaneseTextRecognizerOptions.Builder().build(),
            )
            OcrScript.KOREAN -> TextRecognition.getClient(
                KoreanTextRecognizerOptions.Builder().build(),
            )
            OcrScript.CHINESE -> TextRecognition.getClient(
                ChineseTextRecognizerOptions.Builder().build(),
            )
        }
    }

    /**
     * Achata blocos -> linhas. Uma linha vira uma caixa de overlay: é a
     * unidade certa para mangá (uma fala ocupa quase sempre 1-2 linhas e o
     * toque numa linha mostra a tradução dela). Linhas sem texto ou sem
     * caixa são ignoradas.
     */
    private fun flattenLines(text: Text, pageWidth: Int, pageHeight: Int): List<OcrLine> {
        val lines = ArrayList<OcrLine>()
        for (block in text.textBlocks) {
            val blockLanguage = block.recognizedLanguage
            for (line in block.lines) {
                val rawText = line.text.trim()
                if (rawText.isEmpty()) {
                    continue
                }
                val box = line.boundingBox ?: continue
                val width = pageWidth.toFloat()
                val height = pageHeight.toFloat()
                val rect = RectF(
                    box.left / width,
                    box.top / height,
                    box.right / width,
                    box.bottom / height,
                )
                lines.add(OcrLine(rawText, rect, blockLanguage))
            }
        }
        return lines
    }
}
