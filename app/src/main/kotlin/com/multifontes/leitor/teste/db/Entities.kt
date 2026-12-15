// Entidades Room da biblioteca local do app teste "Otaku Life Teste".
// Adaptado de ~/workspace/leitor-manga/.../db/Entities.kt, simplificado
// para o modelo do app teste: sem categorias próprias, sem géneros
// guardados, e com o progresso/histórico reduzidos ao que a UI e o
// player vão usar (último capítulo lido + último capítulo aberto).
package com.multifontes.leitor.teste.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Obra marcada como favorita.
 * A chave primária é o workKey: "${source.name}:${work.id}"
 * (ex.: "MANGAFLIX:6513a5c4...").
 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val workKey: String,
    val title: String,
    val coverUrl: String?,
    /** Nome da fonte (SourceId.name): "MANGAFLIX", "MANHASTRO" ou "ANIMEFIRE". */
    val source: String,
    /** true quando a obra é anime (fonte ANIMEFIRE). */
    val isAnime: Boolean,
    /** Momento em que a obra foi favoritada, em milissegundos desde a época Unix. */
    val addedAt: Long,
    /** Total de capítulos conhecido (0 = desconhecido). */
    val totalChapters: Int = 0
)

/** Posição de leitura de uma obra: último capítulo lido. */
@Entity(tableName = "progress")
data class ProgressEntity(
    @PrimaryKey val workKey: String,
    /** Número do último capítulo lido (0 = nunca lido). */
    val lastRead: Float = 0f,
    /** Última atualização, em milissegundos desde a época Unix. */
    val updatedAt: Long
)

/** Último capítulo aberto de uma obra, para o histórico de leitura. */
@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val workKey: String,
    val chapterNumber: Float,
    val chapterTitle: String,
    /** Momento em que o capítulo foi aberto, em milissegundos desde a época Unix. */
    val openedAt: Long
)

/**
 * Capítulo baixado para leitura offline.
 * As imagens ficam no armazenamento interno privado do app, em
 * `files/downloads/<chapterKey>/001.jpg, 002.jpg...` (ver
 * [com.multifontes.leitor.teste.data.download.DownloadManager]); esta
 * tabela só guarda o registo — sem ela o leitor não sabe que o capítulo
 * está completo no disco.
 * A chave primária é o chapterKey: "$workKey:${chapter.id}".
 */
@Entity(tableName = "downloads")
data class DownloadedChapterEntity(
    @PrimaryKey val chapterKey: String,
    val workKey: String,
    val chapterNumber: Float,
    /** Momento do download, em milissegundos desde a época Unix. */
    val downloadedAt: Long,
    /** Nº de páginas guardadas no disco. */
    val pageCount: Int
)
