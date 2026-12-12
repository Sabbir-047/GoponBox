package com.cactus.goponbox.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for querying and mutating encrypted vault file metadata.
 */
@Dao
interface VaultDao {

    @Query("SELECT * FROM vault_files WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun getAllFiles(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE isDecoy = :isDecoy AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeFilesByMode(isDecoy: Boolean): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE isDecoy = :isDecoy AND deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashedFiles(isDecoy: Boolean): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM vault_files WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoffTimestamp")
    suspend fun getExpiredTrashedFiles(cutoffTimestamp: Long): List<VaultFileEntity>

    @Query("SELECT * FROM vault_files WHERE id = :id LIMIT 1")
    suspend fun getFileById(id: String): VaultFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: VaultFileEntity)

    @Delete
    suspend fun deleteFile(file: VaultFileEntity)

    @Query("DELETE FROM vault_files WHERE id = :id")
    suspend fun deleteFileById(id: String)

    @Query("SELECT encryptedFileName FROM vault_files")
    suspend fun getAllEncryptedFileNames(): List<String>

    @Query("SELECT id FROM vault_files")
    suspend fun getAllTrackedBlobIds(): List<String>

    @Query("UPDATE vault_files SET deletedAt = :deletedAt WHERE id = :fileId")
    suspend fun updateDeletedAt(fileId: String, deletedAt: Long?): Int

    @Query("UPDATE vault_files SET folderName = :folderName WHERE id = :id")
    suspend fun updateFolderName(id: String, folderName: String?): Int

    @Query("UPDATE vault_files SET folderName = :folderName WHERE id = :id AND isDecoy = :isDecoy")
    suspend fun updateFolderNameByMode(id: String, folderName: String?, isDecoy: Boolean): Int

    @Query("UPDATE vault_files SET originalName = :originalName, fileSizeBytes = :fileSizeBytes, folderName = :folderName WHERE id = :id")
    suspend fun updateNoteMetadata(
        id: String,
        originalName: String,
        fileSizeBytes: Long,
        folderName: String?
    ): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: FolderEntity)

    @Query("DELETE FROM vault_folders WHERE name = :folderName")
    suspend fun deleteFolder(folderName: String): Int

    @Query("UPDATE vault_files SET folderName = :newName WHERE folderName = :oldName AND isDecoy = :isDecoy")
    suspend fun renameFileFoldersByMode(oldName: String, newName: String?, isDecoy: Boolean): Int

    @Query(
        """
        SELECT name FROM vault_folders WHERE :isDecoy = 0
        UNION
        SELECT DISTINCT folderName AS name FROM vault_files
        WHERE isDecoy = :isDecoy AND deletedAt IS NULL AND folderName IS NOT NULL AND TRIM(folderName) != ''
        ORDER BY name COLLATE NOCASE ASC
        """
    )
    fun observeFolderNames(isDecoy: Boolean = false): Flow<List<String>>

    @Insert
    suspend fun insertBreakInLog(log: BreakInLogEntity): Long

    @Query("UPDATE break_in_logs SET vaultFileId = :vaultFileId WHERE id = :logId")
    suspend fun updateBreakInLogVaultFileId(logId: Long, vaultFileId: String)

    @Query("SELECT * FROM break_in_logs ORDER BY timestamp DESC, id DESC")
    fun observeBreakInLogs(): Flow<List<BreakInLogEntity>>

    @Query("DELETE FROM break_in_logs")
    suspend fun clearBreakInLogs()
}

