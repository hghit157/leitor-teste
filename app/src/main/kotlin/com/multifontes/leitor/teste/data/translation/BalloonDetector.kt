// Deteção de balões de fala com ONNX Runtime — passo extra da função 1
// da 1.4.0 (a pesquisa cita deteção de balões como primeiro estágio do
// pipeline; o caminho ML Kit continua a ser o prioritário e funciona sem
// isto).
//
// REQUER a dependência (a adicionar por outro agente — NÃO editar o
// build.gradle.kts aqui):
//   implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
// Verificação do AAR real em 15/12/2026 (ver ~/workspace/tmp-aarcheck-140/):
// minCompileSdk=1, minSdk 24, sem dependências transitivas — CABE no
// compileSdk 35. O AAR tem 59 MB (4 ABIs); com o APK sem restrição de
// tamanho ("pode tacar"), isto não é problema.
//
// O FICHEIRO DO MODELO (.onnx) NÃO vem no APK: é baixado sob demanda com
// ModelDownloader.downloadFile(url, fileName, sha256) para
// filesDir/models/ e lido daí. Ainda NÃO há um modelo escolhido/verificado
// (nenhuma URL inventada): o candidato da pesquisa é um detetor YOLO
// (ex.: AnimeText YOLO12, do LemonMTL) exportado para ONNX. Quando houver
// URL + SHA-256, basta baixar e chamar detectBalloons().
//
// Formato de saída assumido (YOLO de 1 classe, "balão"):
//   [cx, cy, w, h, conf] (5 colunas) ou
//   [cx, cy, w, h, obj, cls...] (6+ colunas, conf = obj * melhor classe).
// Se o modelo escolhido exportar outro layout, só o parseOutput() muda.
package com.multifontes.leitor.teste.data.translation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Um balão de fala detetado, com a caixa normalizada 0..1 na página. */
data class BalloonBox(
    val rect: RectF,
    /** Confiança da deteção, 0f..1f. */
    val confidence: Float,
)

/** Deteta balões de fala numa página. */
interface BalloonDetector {

    /**
     * Deteta os balões da página.
     *
     * @param bitmap página tal como o leitor a tem.
     * @param modelFileName nome do .onnx em filesDir/models/ (por omissão
     *   [OnnxBalloonDetector.DEFAULT_BALLOON_MODEL_FILE]).
     * @throws IllegalStateException se o ficheiro do modelo não existir
     *   em filesDir/models/ (baixar primeiro com ModelDownloader).
     */
    suspend fun detectBalloons(
        bitmap: Bitmap,
        modelFileName: String = OnnxBalloonDetector.DEFAULT_BALLOON_MODEL_FILE,
    ): List<BalloonBox>
}

/**
 * Detetor YOLO genérico com ONNX Runtime. Pré-processamento letterbox
 * 640x640 (padrão YOLO) + NMS. Não sabe nada de tradução: só devolve
 * caixas; o Translator continua a fazer OCR+tradução por cima delas.
 */
class OnnxBalloonDetector(
    private val modelDownloader: ModelDownloader,
) : BalloonDetector {

    private val ortEnvironment: OrtEnvironment by lazy {
        OrtEnvironment.getEnvironment()
    }

    override suspend fun detectBalloons(
        bitmap: Bitmap,
        modelFileName: String,
    ): List<BalloonBox> = withContext(Dispatchers.Default) {
        val modelFile: File = modelDownloader.getModelFile(modelFileName)
            ?: throw IllegalStateException(
                "Modelo de balões \"$modelFileName\" não encontrado em " +
                    "filesDir/models/. Baixar primeiro com " +
                    "ModelDownloader.downloadFile(url, \"$modelFileName\", sha256).",
            )
        val modelBytes = modelFile.readBytes()
        val preprocessed = preprocess(bitmap)
        val inputTensor = OnnxTensor.createTensor(
            ortEnvironment,
            FloatBuffer.wrap(preprocessed.pixels),
            longArrayOf(1, 3, MODEL_INPUT_SIZE.toLong(), MODEL_INPUT_SIZE.toLong()),
        )
        OrtSession.SessionOptions().use { sessionOptions ->
            ortEnvironment.createSession(modelBytes, sessionOptions).use { session ->
                val inputName = session.inputNames.first()
                inputTensor.use {
                    session.run(mapOf(inputName to inputTensor)).use { result ->
                        val output = result[0].value
                        val rows = parseOutputRows(output)
                        val boxes = rows.mapNotNull { row ->
                            rowToBalloon(row, preprocessed)
                        }
                        nonMaxSuppression(boxes, IOU_THRESHOLD)
                    }
                }
            }
        }
    }

    /** Imagem em letterbox 640x640 (CHW, 0f..1f) + geometria do encaixe. */
    private data class Preprocessed(
        val pixels: FloatArray,
        /** Fator de escala aplicado à página original. */
        val scale: Float,
        /** Margem esquerda do letterbox, em píxeis do modelo. */
        val padLeft: Float,
        /** Margem superior do letterbox, em píxeis do modelo. */
        val padTop: Float,
    )

    private fun preprocess(bitmap: Bitmap): Preprocessed {
        val inputSize = MODEL_INPUT_SIZE.toFloat()
        val scale = minOf(inputSize / bitmap.width, inputSize / bitmap.height)
        val scaledWidth = (bitmap.width * scale).toInt()
        val scaledHeight = (bitmap.height * scale).toInt()
        val scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
        val letterboxed = Bitmap.createBitmap(
            MODEL_INPUT_SIZE,
            MODEL_INPUT_SIZE,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(letterboxed)
        val padLeft = (MODEL_INPUT_SIZE - scaledWidth) / 2f
        val padTop = (MODEL_INPUT_SIZE - scaledHeight) / 2f
        canvas.drawBitmap(scaled, padLeft, padTop, null)
        val argb = IntArray(MODEL_INPUT_SIZE * MODEL_INPUT_SIZE)
        letterboxed.getPixels(
            argb,
            0,
            MODEL_INPUT_SIZE,
            0,
            0,
            MODEL_INPUT_SIZE,
            MODEL_INPUT_SIZE,
        )
        val pixels = FloatArray(3 * MODEL_INPUT_SIZE * MODEL_INPUT_SIZE)
        val planeSize = MODEL_INPUT_SIZE * MODEL_INPUT_SIZE
        for (i in argb.indices) {
            val color = argb[i]
            pixels[i] = ((color shr 16) and 0xFF) / 255f
            pixels[planeSize + i] = ((color shr 8) and 0xFF) / 255f
            pixels[2 * planeSize + i] = (color and 0xFF) / 255f
        }
        return Preprocessed(pixels, scale, padLeft, padTop)
    }

    /**
     * Achata a saída do modelo para linhas. Aceita [1, N, C] (valor =
     * Array<Array<FloatArray>>) e [N, C] (valor = Array<FloatArray>).
     */
    private fun parseOutputRows(output: Any?): List<FloatArray> {
        if (output is Array<*>) {
            val first = output.firstOrNull()
            if (first is Array<*>) {
                // Saída [1, N, C]: output[0] é o Array<FloatArray> das linhas.
                @Suppress("UNCHECKED_CAST")
                return (first as Array<FloatArray>).toList()
            }
            if (first is FloatArray) {
                // Saída [N, C]: o próprio output já é Array<FloatArray>.
                @Suppress("UNCHECKED_CAST")
                return (output as Array<FloatArray>).toList()
            }
        }
        return emptyList()
    }

    /**
     * Uma linha YOLO -> BalloonBox (ou null se a confiança for baixa).
     * Coordenadas do modelo (letterbox 640) -> normalizadas 0..1 na página.
     */
    private fun rowToBalloon(row: FloatArray, preprocessed: Preprocessed): BalloonBox? {
        if (row.size < 5) {
            return null
        }
        val confidence: Float = if (row.size == 5) {
            row[4]
        } else {
            var bestClass = 0f
            for (i in 5 until row.size) {
                if (row[i] > bestClass) {
                    bestClass = row[i]
                }
            }
            row[4] * bestClass
        }
        if (confidence < CONFIDENCE_THRESHOLD) {
            return null
        }
        val inputSize = MODEL_INPUT_SIZE.toFloat()
        val centerX = (row[0] - preprocessed.padLeft) / preprocessed.scale / inputSize
        val centerY = (row[1] - preprocessed.padTop) / preprocessed.scale / inputSize
        val halfWidth = row[2] / preprocessed.scale / inputSize / 2f
        val halfHeight = row[3] / preprocessed.scale / inputSize / 2f
        val rect = RectF(
            (centerX - halfWidth).coerceIn(0f, 1f),
            (centerY - halfHeight).coerceIn(0f, 1f),
            (centerX + halfWidth).coerceIn(0f, 1f),
            (centerY + halfHeight).coerceIn(0f, 1f),
        )
        if (rect.width() <= 0f || rect.height() <= 0f) {
            return null
        }
        return BalloonBox(rect, confidence)
    }

    /** Supressão de não-máximos por IoU (caixas sobrepostas -> fica a melhor). */
    private fun nonMaxSuppression(boxes: List<BalloonBox>, iouThreshold: Float): List<BalloonBox> {
        val sorted = boxes.sortedByDescending { box -> box.confidence }
        val kept = ArrayList<BalloonBox>(sorted.size)
        for (candidate in sorted) {
            var overlaps = false
            for (other in kept) {
                if (iou(candidate.rect, other.rect) > iouThreshold) {
                    overlaps = true
                    break
                }
            }
            if (!overlaps) {
                kept.add(candidate)
            }
        }
        return kept
    }

    private fun iou(a: RectF, b: RectF): Float {
        val intersectionLeft = maxOf(a.left, b.left)
        val intersectionTop = maxOf(a.top, b.top)
        val intersectionRight = minOf(a.right, b.right)
        val intersectionBottom = minOf(a.bottom, b.bottom)
        val intersectionWidth = (intersectionRight - intersectionLeft).coerceAtLeast(0f)
        val intersectionHeight = (intersectionBottom - intersectionTop).coerceAtLeast(0f)
        val intersectionArea = intersectionWidth * intersectionHeight
        val unionArea = a.width() * a.height() + b.width() * b.height() - intersectionArea
        return if (unionArea <= 0f) {
            0f
        } else {
            intersectionArea / unionArea
        }
    }

    companion object {
        /** Nome esperado do modelo de balões em filesDir/models/. */
        const val DEFAULT_BALLOON_MODEL_FILE = "balloon-detector.onnx"

        /** Lado da imagem de entrada do modelo (YOLO 640x640). */
        const val MODEL_INPUT_SIZE = 640

        /** Confiança mínima para aceitar uma deteção. */
        const val CONFIDENCE_THRESHOLD = 0.25f

        /** IoU acima disto = mesma deteção (fica só a de maior confiança). */
        const val IOU_THRESHOLD = 0.45f
    }
}
