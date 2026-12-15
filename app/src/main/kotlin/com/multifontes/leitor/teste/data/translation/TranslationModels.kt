// Tradução de mangá no aparelho — modelos de dados (função 1 da 1.4.0).
//
// Modo v1 (ver a pesquisa em
// ~/workspace/research_notes/apps-leitor-manga-anime-exemplos-20261215-1628/report.md
// secção 5.1 — Manga Translator Android, Kazeko, LemonMTL): OCR + tradução
// exibida como OVERLAY tocável sobre a página. Sem inpainting nem
// typesetting embutido nesta versão: a UI desenha os TextBox por cima da
// imagem original e o toque mostra original/traduzido.
//
// Pipeline: OCR (ML Kit Text Recognition, modelos bundled dentro do APK) ->
// tradução linha a linha (ML Kit Translate, modelo baixado sob demanda via
// Play Services) -> TranslationResult com caixas normalizadas 0..1.
//
// Nada de conteúdo +18 aqui: esta função não toca em Work.isAdult nem no
// bloqueio do repositório; só traduz a imagem que o leitor já mostra.
package com.multifontes.leitor.teste.data.translation

import android.graphics.RectF

/**
 * Uma caixa de texto detetada numa página, com o texto original e a
 * tradução. A UI desenha o overlay com [rect] (coordenadas normalizadas
 * 0..1 relativas à página) e mostra [translatedText] por cima do original.
 */
data class TextBox(
    /** Texto original tal como o OCR leu (ex.: japonês, coreano, chinês). */
    val originalText: String,
    /** Texto traduzido para [TranslationResult.targetLang]. */
    val translatedText: String,
    /**
     * Retângulo normalizado 0..1 relativo à página (esquerda/topo/direita/
     * fundo). A UI multiplica por largura/altura exibidas. Normalizado para
     * não depender da resolução do bitmap nem do zoom do leitor.
     */
    val rect: RectF,
    /** Idioma detetado pelo OCR nesta linha, quando o reconhecedor informa. */
    val detectedLanguage: String?,
)

/** Resultado da tradução de uma página inteira. */
data class TranslationResult(
    /** Caixas de texto (uma por linha detetada), na ordem de leitura do OCR. */
    val boxes: List<TextBox>,
    /** Idioma de origem usado (tag base, ex.: "ja", "ko", "zh", "en"). */
    val sourceLang: String,
    /** Idioma de destino (tag base, ex.: "pt"). */
    val targetLang: String,
    /** Largura da página em píxeis (bitmap original). */
    val pageWidth: Int,
    /** Altura da página em píxeis (bitmap original). */
    val pageHeight: Int,
    /** Texto original completo (linhas unidas por "\n"). */
    val fullOriginalText: String,
    /** Texto traduzido completo (linhas unidas por "\n", mesma ordem). */
    val fullTranslatedText: String,
)

/**
 * Que reconhecedor de OCR usar para um idioma de origem. O ML Kit tem um
 * reconhecedor bundled por escrita: latim (cobre pt/en/es/fr/de/it...),
 * japonês, coreano e chinês. Todos são bundled — o modelo já vem no APK,
 * sem download.
 */
enum class OcrScript {
    LATIN,
    JAPANESE,
    KOREAN,
    CHINESE,
}

/** Idioma de origem sem suporte de tradução/OCR nesta versão. */
class UnsupportedTranslationLanguageException(languageTag: String) :
    IllegalArgumentException(
        "Idioma sem suporte para tradução no aparelho: \"$languageTag\". " +
            "Origens com OCR próprio: ja, ko, zh; latim (en, pt, es, fr, de, it...) " +
            "usa o reconhecedor latino. Destino tem de ser um idioma do ML Kit Translate.",
    )

/** O modelo de tradução do par pedido ainda não foi baixado no aparelho. */
class ModelNotDownloadedException(sourceLang: String, targetLang: String) :
    IllegalStateException(
        "Modelo de tradução $sourceLang -> $targetLang ainda não baixado. " +
            "Chamar Translator.ensureModelsDownloaded() (ou ModelDownloader." +
            "ensureTranslateModel()) antes de traduzir.",
    )

/**
 * Idiomas e normalização de tags. As tags chegam como BCP-47 ("pt-BR",
 * "zh-Hans"); aqui ficam só com a parte base ("pt", "zh"), que é o que o
 * ML Kit Translate e a escolha do reconhecedor usam.
 */
object TranslationLanguages {

    /** Tag base de uma tag BCP-47 (ex.: "pt-BR" -> "pt"). */
    fun baseTag(languageTag: String): String {
        val tag = languageTag.trim().lowercase()
        val base = tag.substringBefore('-').substringBefore('_')
        return base
    }

    /** Reconhecedor de OCR para um idioma de origem. */
    fun ocrScriptFor(sourceLang: String): OcrScript {
        val base = baseTag(sourceLang)
        return when (base) {
            "ja" -> OcrScript.JAPANESE
            "ko" -> OcrScript.KOREAN
            "zh" -> OcrScript.CHINESE
            else -> OcrScript.LATIN
        }
    }

    /**
     * Pares origem->destino que o ML Kit Translate aceita nesta versão.
     * O ML Kit Translate suporta ~60 idiomas; aqui só se bloqueia o que é
     * certo não existir (tag vazia ou igual nos dois lados). O resto é
     * validado pelo próprio ML Kit ao criar o Translator — se a tag não
     * existir, TranslateLanguage.fromLanguageTag lança IllegalArgumentException
     * e o Translator converte para UnsupportedTranslationLanguageException.
     */
    fun isSupportedPair(sourceLang: String, targetLang: String): Boolean {
        val source = baseTag(sourceLang)
        val target = baseTag(targetLang)
        return source.isNotEmpty() && target.isNotEmpty() && source != target
    }
}
