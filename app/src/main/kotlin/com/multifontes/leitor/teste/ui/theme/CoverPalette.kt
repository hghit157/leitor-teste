package com.multifontes.leitor.teste.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Tema automático a partir da capa (função 10b, versão 1.4.0).
// Inspiração (pesquisa 15/12/2026, secção 5.5): Komikku — cor do tema
// automática a partir da capa da obra (na tela da obra e no leitor) —
// e J2K — tela de detalhes com tema gerado a partir da capa.
// Extração com a Palette API (androidx.palette:palette:1.0.0, Apache-2.0):
// AAR real verificado em ~/workspace/tmp-aarcheck-140/ — minSdk 14, sem
// minCompileSdk (biblioteca anterior ao metadata do AGP), por isso cabe
// no compileSdk 35 desta base. Se a Palette não achar nenhum swatch
// aproveitável, cai para a extração manual por amostragem de pixeis.

/** Saturação mínima (HSV) para um pixel contar na média manual. */
private const val MIN_SATURATION = 0.25f

/** Luminosidade mínima (HSV, 0..1) para um pixel contar na média manual. */
private const val MIN_LIGHTNESS = 0.15f

/** Luminosidade máxima (HSV, 0..1) para um pixel contar na média manual. */
private const val MAX_LIGHTNESS = 0.85f

/** Teto de pixeis amostrados na extração manual (o resto é pulado). */
private const val MAX_SAMPLED_PIXELS = 4096

/** Luminância abaixo da qual o texto sobre o destaque deve ser branco. */
private const val LUMINANCE_DARK_THRESHOLD = 0.5f

/**
 * Extrai a cor dominante/vibrante da capa de uma obra.
 *
 * Carrega a imagem com o Coil (o mesmo loader das telas), pede um bitmap
 * de software ([ImageRequest.Builder.allowHardware] a false, porque a
 * Palette precisa de ler os pixeis) e escolhe o swatch vibrante, ou o
 * dominante quando não há vibrante, ou o muted como último recurso.
 * Quando a Palette não devolve nenhum swatch, usa a média dos pixeis
 * saturados do bitmap ([dominantColorManual]).
 *
 * @return a cor em ARGB ([android.graphics.Color]), ou null quando não há
 * capa, o download falha ou a extração não encontra nenhuma cor.
 */
suspend fun dominantColorFromCover(context: Context, coverUrl: String?): Int? {
    if (coverUrl.isNullOrBlank()) return null
    return try {
        withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context)
                .data(coverUrl)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request)
            if (result !is SuccessResult) return@withContext null
            val bitmap = result.drawable.toBitmap()
            extractDominantColor(bitmap)
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Cor de destaque da capa para usar numa tela ([Color] do Compose).
 *
 * Extrai a cor uma vez por URL e guarda-a em estado; enquanto carrega (ou
 * se a extração falhar) devolve [fallback] — o teal do tema por omissão.
 * Quando a URL muda, volta ao [fallback] até a nova cor chegar.
 */
@Composable
fun rememberCoverAccent(coverUrl: String?, fallback: Color): Color {
    val context = LocalContext.current
    val accentState = remember(coverUrl) { mutableStateOf(fallback) }
    LaunchedEffect(coverUrl) {
        accentState.value = fallback
        val extractedArgb = dominantColorFromCover(context, coverUrl)
        if (extractedArgb != null) {
            accentState.value = Color(extractedArgb)
        }
    }
    return accentState.value
}

/**
 * Cor do texto/ícone sobre uma cor de destaque: branco em destaque escuro,
 * preto em destaque claro. (Sobrecarga de [accentOnColor] de Theme.kt, que
 * recebe um [com.multifontes.leitor.teste.ui.settings.Accent]; esta recebe
 * a [Color] já extraída da capa — assinaturas JVM diferentes.)
 */
fun accentOnColor(accent: Color): Color =
    if (accent.luminance() < LUMINANCE_DARK_THRESHOLD) Color.White else Color.Black

/** Extrai a cor dominante de um bitmap: Palette primeiro, média manual depois. */
private fun extractDominantColor(bitmap: Bitmap): Int? {
    val palette = Palette.from(bitmap).generate()
    val swatch = palette.vibrantSwatch
        ?: palette.dominantSwatch
        ?: palette.mutedSwatch
    if (swatch != null) return swatch.rgb
    return dominantColorManual(bitmap)
}

/**
 * Extração manual sem dependência nova: amostra até [MAX_SAMPLED_PIXELS]
 * pixeis do bitmap, ignora os quase cinzentos e os demasiado claros ou
 * escuros, e devolve a média RGB dos restantes. Se nenhum pixel passar no
 * filtro, faz a média de todos os amostrados. Devolve null se o bitmap
 * estiver vazio.
 */
private fun dominantColorManual(bitmap: Bitmap): Int? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    val totalPixels = width * height
    val stride = maxOf(1, totalPixels / MAX_SAMPLED_PIXELS)
    val hsv = FloatArray(3)
    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var kept = 0
    var allR = 0L
    var allG = 0L
    var allB = 0L
    var sampled = 0
    var index = 0
    while (index < totalPixels) {
        val x = index % width
        val y = index / width
        val pixel = bitmap.getPixel(x, y)
        val r = AndroidColor.red(pixel)
        val g = AndroidColor.green(pixel)
        val b = AndroidColor.blue(pixel)
        allR += r
        allG += g
        allB += b
        sampled++
        AndroidColor.colorToHSV(pixel, hsv)
        if (hsv[1] >= MIN_SATURATION && hsv[2] in MIN_LIGHTNESS..MAX_LIGHTNESS) {
            sumR += r
            sumG += g
            sumB += b
            kept++
        }
        index += stride
    }
    if (sampled == 0) return null
    val useKept = kept > 0
    val count = if (useKept) kept else sampled
    val avgR = if (useKept) (sumR / count).toInt() else (allR / count).toInt()
    val avgG = if (useKept) (sumG / count).toInt() else (allG / count).toInt()
    val avgB = if (useKept) (sumB / count).toInt() else (allB / count).toInt()
    return AndroidColor.rgb(avgR, avgG, avgB)
}
