// Detecção automática de webtoon (função 5 da 1.4.0), como o MihonSY:
// a primeira página com altura/largura > 2,5 é tira longa, e o modo
// "gruda" por obra no ReaderModeStore (a UI grava a escolha com setMode).
// Fonte da regra: research_notes/apps-leitor-manga-anime-exemplos-20261215-1628/report.md §2.1.
package com.multifontes.leitor.teste.data.webtoon

object WebtoonDetector {

    /** Limiar altura/largura acima do qual uma página conta como webtoon (MihonSY: 2,5). */
    const val WEBTOON_ASPECT_RATIO: Double = 2.5

    /**
     * true quando a página é tira longa (altura/largura > 2,5).
     * Dimensões inválidas (<= 0) devolvem false — nunca é webtoon.
     */
    fun isWebtoonPage(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        return height.toDouble() / width.toDouble() > WEBTOON_ASPECT_RATIO
    }

    /**
     * Modo de leitura desta obra. Se o usuário já fixou um modo por obra
     * ([storedMode] diferente de "AUTO"), ele vence sempre. Senão, deteta
     * pela primeira página: tira longa vira WEBTOON, o resto cai para
     * VERTICAL (o padrão global do app).
     */
    fun decideMode(storedMode: String?, firstPageWidth: Int, firstPageHeight: Int): ReaderMode {
        val stored = ReaderMode.fromName(storedMode)
        if (stored != ReaderMode.AUTO) return stored
        return if (isWebtoonPage(firstPageWidth, firstPageHeight)) {
            ReaderMode.WEBTOON
        } else {
            ReaderMode.VERTICAL
        }
    }
}
