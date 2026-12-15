// Modo de leitura de uma obra (função 5 da 1.4.0 — detecção de webtoon).
// Camada de dados: não depende da UI. A UI mapeia VERTICAL/PAGED para o
// seu ReadingLayout e WEBTOON para a tira longa contínua.
package com.multifontes.leitor.teste.data.webtoon

/** Modo de leitura guardado por obra no ReaderModeStore. */
enum class ReaderMode {
    /** Rolagem vertical contínua (padrão global do app). */
    VERTICAL,

    /** Páginas viradas uma a uma. */
    PAGED,

    /** Tira longa (webtoon): rolagem vertical contínua, sem zoom por pinça. */
    WEBTOON,

    /** Sem modo fixo: detetar pela primeira página (ver WebtoonDetector). */
    AUTO;

    companion object {
        /** Nome guardado ("VERTICAL"/"PAGED"/"WEBTOON"/"AUTO"); null, vazio ou inválido cai para AUTO. */
        fun fromName(name: String?): ReaderMode =
            runCatching { valueOf(name?.trim()?.uppercase().orEmpty()) }.getOrDefault(AUTO)
    }
}
