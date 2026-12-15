// Acesso ao banco local da biblioteca: favoritos, progresso, histórico e downloads.
package com.multifontes.leitor.teste.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    // ---------- Favoritos ----------

    /** Todos os favoritos, do mais recente ao mais antigo. */
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun favorites(): Flow<List<FavoriteEntity>>

    /** Só os favoritos de anime, do mais recente ao mais antigo. */
    @Query("SELECT * FROM favorites WHERE isAnime = 1 ORDER BY addedAt DESC")
    fun animeFavorites(): Flow<List<FavoriteEntity>>

    /** true quando a obra já está nos favoritos. */
    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE workKey = :workKey)")
    suspend fun isFavorite(workKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE workKey = :workKey")
    suspend fun deleteFavorite(workKey: String)

    // ---------- Progresso de leitura ----------

    /** Progresso de uma obra (último capítulo lido), ou null se nunca foi lida. */
    @Query("SELECT * FROM progress WHERE workKey = :workKey")
    suspend fun getProgress(workKey: String): ProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: ProgressEntity)

    // ---------- Histórico ----------

    /** Histórico de leitura, da obra aberta mais recentemente à mais antiga. */
    @Query("SELECT * FROM history ORDER BY openedAt DESC")
    fun history(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE workKey = :workKey")
    suspend fun deleteHistory(workKey: String)

    // ---------- Downloads offline ----------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(download: DownloadedChapterEntity)

    /** Capítulos baixados de uma obra, do mais recente ao mais antigo. */
    @Query("SELECT * FROM downloads WHERE workKey = :workKey ORDER BY downloadedAt DESC")
    suspend fun downloadsForWork(workKey: String): List<DownloadedChapterEntity>

    /** true quando o capítulo já está baixado. */
    @Query("SELECT EXISTS(SELECT 1 FROM downloads WHERE chapterKey = :chapterKey)")
    suspend fun isDownloaded(chapterKey: String): Boolean

    /** Registo de um capítulo baixado, ou null se não estiver baixado. */
    @Query("SELECT * FROM downloads WHERE chapterKey = :chapterKey")
    suspend fun getDownload(chapterKey: String): DownloadedChapterEntity?

    @Query("DELETE FROM downloads WHERE chapterKey = :chapterKey")
    suspend fun deleteDownload(chapterKey: String)

    @Query("DELETE FROM downloads WHERE workKey = :workKey")
    suspend fun deleteDownloadsForWork(workKey: String)
}
