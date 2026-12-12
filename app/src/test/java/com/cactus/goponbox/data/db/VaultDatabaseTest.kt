package com.cactus.goponbox.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultDatabaseTest {

    private lateinit var context: Context
    private lateinit var database: VaultDatabase
    private lateinit var dao: VaultDao

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.vaultDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertAndRetrieveFileById() = runTest {
        val entity = VaultFileEntity(
            id = "uuid-001",
            originalName = "passport_scan.pdf",
            mimeType = "application/pdf",
            encryptedFileName = "uuid-001.enc",
            fileSizeBytes = 204_800L,
            createdAt = 1_700_000_000_000L
        )

        dao.insertFile(entity)
        val loaded = dao.getFileById("uuid-001")

        assertNotNull(loaded)
        assertEquals(entity.id, loaded?.id)
        assertEquals(entity.originalName, loaded?.originalName)
        assertEquals(entity.mimeType, loaded?.mimeType)
        assertEquals(entity.encryptedFileName, loaded?.encryptedFileName)
        assertEquals(entity.fileSizeBytes, loaded?.fileSizeBytes)
        assertEquals(entity.createdAt, loaded?.createdAt)
    }

    @Test
    fun getAllFilesReturnsNewestFirst() = runTest {
        val oldest = VaultFileEntity("id-1", "old.txt", "text/plain", "id-1.enc", 10L, 1000L)
        val middle = VaultFileEntity("id-2", "mid.txt", "text/plain", "id-2.enc", 20L, 2000L)
        val newest = VaultFileEntity("id-3", "new.txt", "text/plain", "id-3.enc", 30L, 3000L)

        dao.insertFile(oldest)
        dao.insertFile(newest)
        dao.insertFile(middle)

        val ordered = dao.getAllFiles().first()

        assertEquals(listOf("id-3", "id-2", "id-1"), ordered.map { it.id })
    }

    @Test
    fun insertWithDuplicateIdReplacesCleanly() = runTest {
        val initial = VaultFileEntity(
            id = "dup-id",
            originalName = "draft_v1.docx",
            mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            encryptedFileName = "dup-id.enc",
            fileSizeBytes = 1024L,
            createdAt = 1000L
        )
        val updated = initial.copy(
            originalName = "final_v2.docx",
            fileSizeBytes = 4096L,
            createdAt = 5000L
        )

        dao.insertFile(initial)
        dao.insertFile(updated)

        val all = dao.getAllFiles().first()
        val fetched = dao.getFileById("dup-id")

        assertEquals(1, all.size)
        assertEquals("final_v2.docx", fetched?.originalName)
        assertEquals(4096L, fetched?.fileSizeBytes)
        assertEquals(5000L, fetched?.createdAt)
    }

    @Test
    fun deleteByIdRemovesOnlyTargetRecord() = runTest {
        val keepA = VaultFileEntity("keep-a", "a.png", "image/png", "keep-a.enc", 111L, 100L)
        val target = VaultFileEntity("target-b", "b.png", "image/png", "target-b.enc", 222L, 200L)
        val keepC = VaultFileEntity("keep-c", "c.png", "image/png", "keep-c.enc", 333L, 300L)

        dao.insertFile(keepA)
        dao.insertFile(target)
        dao.insertFile(keepC)

        dao.deleteFileById("target-b")

        assertNull(dao.getFileById("target-b"))
        val remainingIds = dao.getAllFiles().first().map { it.id }
        assertEquals(listOf("keep-c", "keep-a"), remainingIds)
    }

    @Test
    fun queryAndDeleteNonExistentIdHandledGracefully() = runTest {
        val existing = VaultFileEntity("exists-1", "doc.txt", "text/plain", "exists-1.enc", 64L, 500L)
        dao.insertFile(existing)

        val missing = dao.getFileById("non-existent-uuid-999")
        dao.deleteFileById("non-existent-uuid-999")

        assertNull(missing)
        assertEquals(1, dao.getAllFiles().first().size)
    }

    @Test
    fun singletonDatabaseReturnsSameInstance() {
        val firstInstance = VaultDatabase.getInstance(context)
        val secondInstance = VaultDatabase.getInstance(context)

        assertSame(firstInstance, secondInstance)
    }

    @Test
    fun updateFolderNameNoteMetadataAndObserveFolderNames() = runTest {
        val note = VaultFileEntity(
            id = "note-1",
            originalName = "Recovery Pin",
            mimeType = "text/plain",
            encryptedFileName = "note-1.dat",
            fileSizeBytes = 32L,
            createdAt = 1000L,
            folderName = "Finance",
            isNote = true
        )
        val doc = VaultFileEntity(
            id = "doc-1",
            originalName = "Passport.pdf",
            mimeType = "application/pdf",
            encryptedFileName = "doc-1.dat",
            fileSizeBytes = 2048L,
            createdAt = 2000L,
            folderName = null,
            isNote = false
        )

        dao.insertFile(note)
        dao.insertFile(doc)

        assertEquals(listOf("Finance"), dao.observeFolderNames().first())
        assertTrue(dao.getFileById("note-1")?.isNote == true)
        assertFalse(dao.getFileById("doc-1")?.isNote ?: true)

        assertEquals(1, dao.updateFolderName("doc-1", "Identity"))
        assertEquals(listOf("Finance", "Identity"), dao.observeFolderNames().first())

        assertEquals(1, dao.updateNoteMetadata("note-1", "Recovery Key Updated", 64L, "Security"))
        val updatedNote = dao.getFileById("note-1")
        assertEquals("Recovery Key Updated", updatedNote?.originalName)
        assertEquals(64L, updatedNote?.fileSizeBytes)
        assertEquals("Security", updatedNote?.folderName)
        assertTrue(updatedNote?.isNote == true)

        assertEquals(1, dao.updateFolderName("doc-1", null))
        assertNull(dao.getFileById("doc-1")?.folderName)
        assertEquals(listOf("Security"), dao.observeFolderNames().first())
        assertEquals(0, dao.updateFolderName("missing-id", "Legal"))

        // Empty folder inserted directly into vault_folders appears in observeFolderNames() without mutating files.
        dao.insertFolder(FolderEntity(name = "EmptyOnly", createdAt = 3000L))
        assertEquals(listOf("EmptyOnly", "Security"), dao.observeFolderNames().first())
        assertNull(dao.getFileById("doc-1")?.folderName)
    }

    @Test
    fun migrationsPreserveExistingVaultFilesAcrossV1V2V3AndBackfillFolders() = runTest {
        val dbName = "migration_test_vault.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Step A: Build a raw v1 SQLite database with one existing file row and upgrade v1 -> v4.
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { sqlDb ->
            sqlDb.execSQL(
                """
                CREATE TABLE vault_files (
                    id TEXT NOT NULL PRIMARY KEY,
                    originalName TEXT NOT NULL,
                    mimeType TEXT NOT NULL,
                    encryptedFileName TEXT NOT NULL,
                    fileSizeBytes INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            sqlDb.execSQL(
                "INSERT INTO vault_files (id, originalName, mimeType, encryptedFileName, fileSizeBytes, createdAt) " +
                    "VALUES ('v1-id', 'BirthCert.pdf', 'application/pdf', 'v1-id.dat', 4096, 1700000100000)"
            )
            sqlDb.version = 1
        }

        val migratedFromV1 = Room.databaseBuilder(context, VaultDatabase::class.java, dbName)
            .addMigrations(*VaultDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val v1Row = migratedFromV1.vaultDao().getFileById("v1-id")
            assertNotNull(v1Row)
            assertEquals("BirthCert.pdf", v1Row?.originalName)
            assertNull(v1Row?.sourceUri)
            assertNull(v1Row?.folderName)
            assertFalse(v1Row?.isNote ?: true)
            migratedFromV1.vaultDao().insertFolder(FolderEntity("PostUpgrade", 5000L))
            assertEquals(listOf("PostUpgrade"), migratedFromV1.vaultDao().observeFolderNames().first())
        } finally {
            migratedFromV1.close()
            context.deleteDatabase(dbName)
        }

        // Step B: Build a raw v3 SQLite database with existing note/folder rows and upgrade v3 -> v4.
        val v3DbName = "migration_test_v3_vault.db"
        context.deleteDatabase(v3DbName)
        val v3File = context.getDatabasePath(v3DbName)
        v3File.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(v3File, null).use { sqlDb ->
            sqlDb.execSQL(
                """
                CREATE TABLE vault_files (
                    id TEXT NOT NULL PRIMARY KEY,
                    originalName TEXT NOT NULL,
                    mimeType TEXT NOT NULL,
                    encryptedFileName TEXT NOT NULL,
                    fileSizeBytes INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    sourceUri TEXT DEFAULT NULL,
                    folderName TEXT DEFAULT NULL,
                    isNote INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            sqlDb.execSQL(
                "INSERT INTO vault_files (id, originalName, mimeType, encryptedFileName, fileSizeBytes, createdAt, sourceUri, folderName, isNote) " +
                    "VALUES ('v3-note', 'Emergency Key', 'text/plain', 'v3-note.dat', 128, 1700000200000, NULL, 'Recovery', 1)"
            )
            sqlDb.version = 3
        }

        val migratedFromV3 = Room.databaseBuilder(context, VaultDatabase::class.java, v3DbName)
            .addMigrations(*VaultDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val v3Row = migratedFromV3.vaultDao().getFileById("v3-note")
            assertNotNull(v3Row)
            assertEquals("Emergency Key", v3Row?.originalName)
            assertTrue(v3Row?.isNote == true)
            assertEquals("Recovery", v3Row?.folderName)
            assertEquals(listOf("Recovery"), migratedFromV3.vaultDao().observeFolderNames().first())
        } finally {
            migratedFromV3.close()
            context.deleteDatabase(v3DbName)
        }

        // Step C: Build a raw v4 SQLite database without isDecoy column and upgrade v4 -> v5 via MIGRATION_4_5.
        val v4DbName = "migration_test_v4_vault.db"
        context.deleteDatabase(v4DbName)
        val v4File = context.getDatabasePath(v4DbName)
        v4File.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(v4File, null).use { sqlDb ->
            sqlDb.execSQL(
                """
                CREATE TABLE vault_files (
                    id TEXT NOT NULL PRIMARY KEY,
                    originalName TEXT NOT NULL,
                    mimeType TEXT NOT NULL,
                    encryptedFileName TEXT NOT NULL,
                    fileSizeBytes INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    sourceUri TEXT DEFAULT NULL,
                    folderName TEXT DEFAULT NULL,
                    isNote INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            sqlDb.execSQL(
                "CREATE TABLE vault_folders (name TEXT NOT NULL PRIMARY KEY, createdAt INTEGER NOT NULL)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_folders (name, createdAt) VALUES ('Identity', 1700000300000)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_files (id, originalName, mimeType, encryptedFileName, fileSizeBytes, createdAt, sourceUri, folderName, isNote) " +
                    "VALUES ('v4-doc', 'NationalID.pdf', 'application/pdf', 'v4-doc.dat', 512, 1700000300000, NULL, 'Identity', 0)"
            )
            sqlDb.version = 4
        }

        val migratedFromV4 = Room.databaseBuilder(context, VaultDatabase::class.java, v4DbName)
            .addMigrations(*VaultDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val v4Row = migratedFromV4.vaultDao().getFileById("v4-doc")
            assertNotNull(v4Row)
            assertEquals("NationalID.pdf", v4Row?.originalName)
            assertFalse(v4Row?.isDecoy ?: true)
            assertEquals(listOf("Identity"), migratedFromV4.vaultDao().observeFolderNames(isDecoy = false).first())
            assertTrue(migratedFromV4.vaultDao().observeFolderNames(isDecoy = true).first().isEmpty())

            // Inserting a decoy row keeps primary and decoy queries completely isolated.
            val decoyRow = VaultFileEntity(
                id = "decoy-1",
                originalName = "ShoppingList.txt",
                mimeType = "text/plain",
                encryptedFileName = "decoy-1.dat",
                fileSizeBytes = 24L,
                createdAt = 1700000400000L,
                folderName = "Errands",
                isNote = true,
                isDecoy = true
            )
            migratedFromV4.vaultDao().insertFile(decoyRow)
            assertEquals(listOf("v4-doc"), migratedFromV4.vaultDao().observeFilesByMode(isDecoy = false).first().map { it.id })
            assertEquals(listOf("decoy-1"), migratedFromV4.vaultDao().observeFilesByMode(isDecoy = true).first().map { it.id })
            assertEquals(listOf("Identity"), migratedFromV4.vaultDao().observeFolderNames(isDecoy = false).first())
            assertEquals(listOf("Errands"), migratedFromV4.vaultDao().observeFolderNames(isDecoy = true).first())
        } finally {
            migratedFromV4.close()
            context.deleteDatabase(v4DbName)
        }
    }

    @Test
    fun migration5To6PreservesFilesAndFoldersAndCreatesBreakInLogsTable() = runTest {
        val v5DbName = "migration_test_v5_vault.db"
        context.deleteDatabase(v5DbName)
        val v5File = context.getDatabasePath(v5DbName)
        v5File.parentFile?.mkdirs()

        SQLiteDatabase.openOrCreateDatabase(v5File, null).use { sqlDb ->
            sqlDb.execSQL(
                """
                CREATE TABLE vault_files (
                    id TEXT NOT NULL PRIMARY KEY,
                    originalName TEXT NOT NULL,
                    mimeType TEXT NOT NULL,
                    encryptedFileName TEXT NOT NULL,
                    fileSizeBytes INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    sourceUri TEXT DEFAULT NULL,
                    folderName TEXT DEFAULT NULL,
                    isNote INTEGER NOT NULL DEFAULT 0,
                    isDecoy INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            sqlDb.execSQL(
                "CREATE TABLE vault_folders (name TEXT NOT NULL PRIMARY KEY, createdAt INTEGER NOT NULL)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_folders (name, createdAt) VALUES ('Archive', 1700000500000)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_files (id, originalName, mimeType, encryptedFileName, fileSizeBytes, createdAt, sourceUri, folderName, isNote, isDecoy) " +
                    "VALUES ('v5-real', 'Contract.pdf', 'application/pdf', 'v5-real.dat', 1024, 1700000500000, NULL, 'Archive', 0, 0)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_files (id, originalName, mimeType, encryptedFileName, fileSizeBytes, createdAt, sourceUri, folderName, isNote, isDecoy) " +
                    "VALUES ('v5-decoy', 'Notes.txt', 'text/plain', 'v5-decoy.dat', 64, 1700000505000, NULL, 'Misc', 1, 1)"
            )
            sqlDb.version = 5
        }

        val migratedFromV5 = Room.databaseBuilder(context, VaultDatabase::class.java, v5DbName)
            .addMigrations(*VaultDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedDao = migratedFromV5.vaultDao()
            val realRow = migratedDao.getFileById("v5-real")
            val decoyRow = migratedDao.getFileById("v5-decoy")
            assertNotNull(realRow)
            assertNotNull(decoyRow)
            assertFalse(realRow?.isDecoy ?: true)
            assertTrue(decoyRow?.isDecoy ?: false)
            assertEquals(listOf("Archive"), migratedDao.observeFolderNames(isDecoy = false).first())

            val log1Id = migratedDao.insertBreakInLog(
                BreakInLogEntity(
                    timestamp = 1700000600000L,
                    consecutiveFailures = 1,
                    triggeredLockout = false
                )
            )
            val log3Id = migratedDao.insertBreakInLog(
                BreakInLogEntity(
                    timestamp = 1700000700000L,
                    consecutiveFailures = 3,
                    triggeredLockout = false
                )
            )
            assertTrue(log1Id > 0L)
            assertTrue(log3Id > log1Id)

            migratedDao.updateBreakInLogVaultFileId(log3Id, "snap-doc-3")
            val logs = migratedDao.observeBreakInLogs().first()
            assertEquals(2, logs.size)
            assertEquals(log3Id, logs[0].id)
            assertEquals("snap-doc-3", logs[0].vaultFileId)
            assertEquals(log1Id, logs[1].id)
            assertNull(logs[1].vaultFileId)

            migratedDao.clearBreakInLogs()
            assertTrue(migratedDao.observeBreakInLogs().first().isEmpty())
        } finally {
            migratedFromV5.close()
            context.deleteDatabase(v5DbName)
        }
    }

    @Test
    fun migration6To7PreservesExistingDataAndSupportsRecycleBinQueries() = runTest {
        val v6DbName = "migration_test_v6_vault.db"
        context.deleteDatabase(v6DbName)
        val v6File = context.getDatabasePath(v6DbName)
        v6File.parentFile?.mkdirs()

        SQLiteDatabase.openOrCreateDatabase(v6File, null).use { sqlDb ->
            sqlDb.execSQL(
                """
                CREATE TABLE vault_files (
                    id TEXT NOT NULL PRIMARY KEY,
                    originalName TEXT NOT NULL,
                    mimeType TEXT NOT NULL,
                    encryptedFileName TEXT NOT NULL,
                    fileSizeBytes INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    sourceUri TEXT DEFAULT NULL,
                    folderName TEXT DEFAULT NULL,
                    isNote INTEGER NOT NULL DEFAULT 0,
                    isDecoy INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            sqlDb.execSQL(
                "CREATE TABLE vault_folders (name TEXT NOT NULL PRIMARY KEY, createdAt INTEGER NOT NULL)"
            )
            sqlDb.execSQL(
                "CREATE TABLE break_in_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, timestamp INTEGER NOT NULL, consecutiveFailures INTEGER NOT NULL, triggeredLockout INTEGER NOT NULL, vaultFileId TEXT)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_folders (name, createdAt) VALUES ('Legal', 1700001000000)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_files (id, originalName, mimeType, encryptedFileName, fileSizeBytes, createdAt, sourceUri, folderName, isNote, isDecoy) " +
                    "VALUES ('v6-real', 'Will.pdf', 'application/pdf', 'v6-real.dat', 2048, 1700001000000, NULL, 'Legal', 0, 0)"
            )
            sqlDb.execSQL(
                "INSERT INTO vault_files (id, originalName, mimeType, encryptedFileName, fileSizeBytes, createdAt, sourceUri, folderName, isNote, isDecoy) " +
                    "VALUES ('v6-decoy', 'Recipe.txt', 'text/plain', 'v6-decoy.dat', 42, 1700001005000, NULL, 'Kitchen', 1, 1)"
            )
            sqlDb.execSQL(
                "INSERT INTO break_in_logs (timestamp, consecutiveFailures, triggeredLockout, vaultFileId) " +
                    "VALUES (1700001010000, 3, 0, NULL)"
            )
            sqlDb.version = 6
        }

        val migratedFromV6 = Room.databaseBuilder(context, VaultDatabase::class.java, v6DbName)
            .addMigrations(*VaultDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedDao = migratedFromV6.vaultDao()
            val realRow = migratedDao.getFileById("v6-real")
            val decoyRow = migratedDao.getFileById("v6-decoy")
            assertNotNull(realRow)
            assertNotNull(decoyRow)
            assertNull(realRow?.deletedAt)
            assertNull(decoyRow?.deletedAt)
            assertEquals(1, migratedDao.observeBreakInLogs().first().size)

            // Moving v6-real and v6-decoy to trash hides them from active lists and scopes trashed lists cleanly.
            migratedDao.updateDeletedAt("v6-real", 10_000L)
            migratedDao.updateDeletedAt("v6-decoy", 20_000L)
            assertTrue(migratedDao.observeFilesByMode(isDecoy = false).first().isEmpty())
            assertTrue(migratedDao.observeFilesByMode(isDecoy = true).first().isEmpty())
            assertEquals(listOf("v6-real"), migratedDao.observeTrashedFiles(isDecoy = false).first().map { it.id })
            assertEquals(listOf("v6-decoy"), migratedDao.observeTrashedFiles(isDecoy = true).first().map { it.id })
            assertTrue(migratedDao.observeFolderNames(isDecoy = true).first().isEmpty())

            // Both trashed rows remain in getAllTrackedBlobIds so orphan recovery skips them.
            assertEquals(setOf("v6-real", "v6-decoy"), migratedDao.getAllTrackedBlobIds().toSet())

            // Expiry cutoff query returns only items deleted on or before cutoff.
            assertEquals(listOf("v6-real"), migratedDao.getExpiredTrashedFiles(15_000L).map { it.id })

            // Clearing deletedAt restores item back into active queries.
            migratedDao.updateDeletedAt("v6-real", null)
            assertEquals(listOf("v6-real"), migratedDao.observeFilesByMode(isDecoy = false).first().map { it.id })
            assertTrue(migratedDao.observeTrashedFiles(isDecoy = false).first().isEmpty())
        } finally {
            migratedFromV6.close()
            context.deleteDatabase(v6DbName)
        }
    }
}

