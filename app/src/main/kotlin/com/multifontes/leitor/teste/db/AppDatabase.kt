// Banco de dados local do app teste (Room), versão 1.
// Tabelas: favorites, progress, history e downloads.
package com.multifontes.leitor.teste.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        FavoriteEntity::class,
        ProgressEntity::class,
        HistoryEntity::class,
        DownloadedChapterEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun libraryDao(): LibraryDao
}
