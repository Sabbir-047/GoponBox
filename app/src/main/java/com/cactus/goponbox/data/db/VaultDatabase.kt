package com.cactus.goponbox.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Application-private Room SQLite database (`vault.db`) storing encrypted file metadata.
 */
@Database(
    entities = [VaultFileEntity::class],
    version = 2,
    exportSchema = false
)
abstract class VaultDatabase : RoomDatabase() {

    abstract fun vaultDao(): VaultDao

    companion object {
        private const val DATABASE_NAME = "vault.db"

        @Volatile
        private var INSTANCE: VaultDatabase? = null

        /**
         * Returns the thread-safe singleton [VaultDatabase] instance backed by `vault.db`.
         */
        fun getInstance(context: Context): VaultDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VaultDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
