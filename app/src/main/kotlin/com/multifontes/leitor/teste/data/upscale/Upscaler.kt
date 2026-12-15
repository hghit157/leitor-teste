// Upscaling e denoise de páginas do leitor (função 2 da 1.4.0).
//
// Motor principal: OpenCV Android (org.opencv:opencv:4.12.0 — AAR real
// verificado em 15/12/2026: minCompileSdk=1, minSdk 21, logo cabe no
// compileSdk 35 / minSdk 26 desta base; AAR de 117,7 MB — o APK universal
// cresce ~110 MB, dentro do que o usuário aceitou para o app de testes).
//   - upscale: Imgproc.resize com INTER_LANCZOS4 (o mesmo filtro que o
//     MihonSY usa como opção não-IA, 1,5x–3x).
//   - denoise: Photo.fastNlMeansDenoisingColored.
// Se o OpenCV não carregar em runtime (initLocal() = false, ex.: .so
// ausente numa ABI), cai para o caminho sem dependência: scaling em dois
// passos com Bitmap.createScaledBitmap(filter = true) + denoise por média
// de vizinhança 3x3 em Kotlin puro. Nenhum dos dois caminhos usa
// RenderScript (depreciado).
//
// O toggle na UI fica DESLIGADO por padrão (o agente de UI cuida disso);
// este módulo só processa o bitmap que recebe. Tudo roda em
// Dispatchers.Default — nunca chamar na main thread.
//
// ncnn / Real-CUGAN (upscaling por IA de verdade, como o MihonSY):
// PENDENTE. Não há AAR oficial pronto no Maven Central; exigiria compilar
// o ncnn + modelos Real-CUGAN via JNI/NDK e empacotar os pesos
// (~10–30 MB por modelo) — fora do escopo deste backend. O caminho
// Lanczos + denoise acima é o que a função 2 entrega nesta versão.
package com.multifontes.leitor.teste.data.upscale

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo

object Upscaler {

    /** Escala mínima/máxima aceite (igual à faixa do MihonSY: 1,5x–3x). */
    const val MIN_SCALE: Float = 1.5f
    const val MAX_SCALE: Float = 3.0f

    /** Lado maior máximo do bitmap de saída — evita OOM em páginas grandes. */
    private const val MAX_OUTPUT_SIDE: Int = 4096

    /** h do fastNlMeansDenoisingColored (força do denoise, 10 = padrão). */
    private const val DENOISE_H: Float = 10.0f

    /** Resultado do initLocal() guardado — carregar a lib nativa é caro. */
    @Volatile
    private var openCvReady: Boolean? = null

    private fun isOpenCvReady(): Boolean {
        val cached = openCvReady
        if (cached != null) return cached
        val loaded = try {
            OpenCVLoader.initLocal()
        } catch (_: Throwable) {
            false
        }
        openCvReady = loaded
        return loaded
    }

    /**
     * Amplia [bitmap] por [scale] (limitado a 1,5x–3x).
     * Devolve um bitmap NOVO; o original não é alterado nem reciclado.
     * OpenCV (Lanczos4) quando disponível, senão scaling em dois passos.
     */
    suspend fun upscale(bitmap: Bitmap, scale: Float): Bitmap =
        withContext(Dispatchers.Default) {
            val clamped = scale.coerceIn(MIN_SCALE, MAX_SCALE)
            val targetWidth = (bitmap.width * clamped).toInt()
                .coerceAtMost(MAX_OUTPUT_SIDE)
            val targetHeight = (bitmap.height * clamped).toInt()
                .coerceAtMost(MAX_OUTPUT_SIDE)
            if (targetWidth <= bitmap.width && targetHeight <= bitmap.height) {
                return@withContext bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            if (isOpenCvReady()) {
                upscaleOpenCv(bitmap, targetWidth, targetHeight)
            } else {
                upscaleFallback(bitmap, targetWidth, targetHeight)
            }
        }

    /**
     * Reduz o ruído de [bitmap] sem mudar o tamanho.
     * Devolve um bitmap NOVO; o original não é alterado nem reciclado.
     * OpenCV (fastNlMeansDenoisingColored) quando disponível, senão blur
     * leve por média de vizinhança 3x3 em Kotlin puro.
     */
    suspend fun denoise(bitmap: Bitmap): Bitmap =
        withContext(Dispatchers.Default) {
            val source = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            try {
                if (isOpenCvReady()) {
                    denoiseOpenCv(source)
                } else {
                    denoiseFallback(source)
                }
            } finally {
                source.recycle()
            }
        }

    // ---- OpenCV ----

    private fun upscaleOpenCv(bitmap: Bitmap, width: Int, height: Int): Bitmap {
        val src = Mat()
        val dst = Mat()
        val argb = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        try {
            Utils.bitmapToMat(argb, src)
            Imgproc.resize(src, dst, Size(width.toDouble(), height.toDouble()), 0.0, 0.0, Imgproc.INTER_LANCZOS4)
            val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(dst, out)
            return out
        } finally {
            src.release()
            dst.release()
            argb.recycle()
        }
    }

    private fun denoiseOpenCv(source: Bitmap): Bitmap {
        val src = Mat()
        val dst = Mat()
        try {
            Utils.bitmapToMat(source, src)
            // fastNlMeansDenoisingColored só aceita 8UC3/8UC4; o Mat vindo
            // de um ARGB_8888 é CV_8UC4 — válido.
            Photo.fastNlMeansDenoisingColored(src, dst, DENOISE_H, DENOISE_H, 7, 21)
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(dst, out)
            return out
        } finally {
            src.release()
            dst.release()
        }
    }

    // ---- Fallback sem dependência nova ----

    /**
     * Scaling em dois passos: dividir a ampliação em duas metades reduz o
     * serrilhado face a um único createScaledBitmap com o fator total.
     */
    private fun upscaleFallback(bitmap: Bitmap, width: Int, height: Int): Bitmap {
        val step = kotlin.math.sqrt(width.toDouble() / bitmap.width.toDouble())
        val midWidth = (bitmap.width * step).toInt().coerceAtLeast(1)
        val midHeight = (bitmap.height * step).toInt().coerceAtLeast(1)
        val mid = Bitmap.createScaledBitmap(bitmap, midWidth, midHeight, true)
        val out = Bitmap.createScaledBitmap(mid, width, height, true)
        if (mid != out) mid.recycle()
        return out
    }

    /**
     * Denoise simples: cada pixel vira a média dele + vizinhos 3x3.
     * Suaviza o ruído de scans de baixa qualidade; não é milagre.
     */
    private fun denoiseFallback(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val out = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sumR = 0
                var sumG = 0
                var sumB = 0
                var count = 0
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= height) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx < 0 || nx >= width) continue
                        val pixel = pixels[ny * width + nx]
                        sumR += (pixel shr 16) and 0xFF
                        sumG += (pixel shr 8) and 0xFF
                        sumB += pixel and 0xFF
                        count++
                    }
                }
                val pixel = pixels[y * width + x]
                val alpha = pixel and -0x1000000
                out[y * width + x] = alpha or
                    ((sumR / count) shl 16) or
                    ((sumG / count) shl 8) or
                    (sumB / count)
            }
        }
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, width, 0, 0, width, height)
        return result
    }
}
