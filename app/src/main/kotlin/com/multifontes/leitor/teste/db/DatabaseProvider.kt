// Fornece a instância única (singleton) do [AppDatabase].
// Usa o contexto da aplicação para não vazar referência de Activity.
package com.multifontes.leitor.teste.db

import android.content.Context
import androidx.room.Room

object DatabaseProvider {

    @Volatile
    private var instance: AppDatabase? = null

    fun get(context: Context): AppDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "leitor-teste.db"
            )
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
}
