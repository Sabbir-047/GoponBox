package com.cactus.goponbox.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Application-private Room SQLite database (`vault.db`) storing encrypted file and folder metadata.
 */
@Database(
    entities = [VaultFileEntity::class, FolderEntity::class, BreakInLogEntity::class],
    version = 7,
    exportSchema = false
)
abstract class VaultDatabase : RoomDatabase() {

    abstract fun vaultDao(): VaultDao

    companion object {
        private const val DATABASE_NAME = "vault.db"

        @Volatile
        private var INSTANCE: VaultDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vault_files ADD COLUMN sourceUri TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vault_files ADD COLUMN folderName TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE vault_files ADD COLUMN isNote INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS vault_folders (name TEXT NOT NULL PRIMARY KEY, createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO vault_folders (name, createdAt)
                    SELECT DISTINCT folderName, MIN(createdAt)
                    FROM vault_files
                    WHERE folderName IS NOT NULL AND TRIM(folderName) != ''
                    GROUP BY folderName
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vault_files ADD COLUMN isDecoy INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS break_in_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, timestamp INTEGER NOT NULL, consecutiveFailures INTEGER NOT NULL, triggeredLockout INTEGER NOT NULL, vaultFileId TEXT)"
                )
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vault_files ADD COLUMN deletedAt INTEGER DEFAULT NULL")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7
        )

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
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
