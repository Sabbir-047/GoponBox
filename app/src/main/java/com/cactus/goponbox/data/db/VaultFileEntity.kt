package com.cactus.goponbox.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity representing metadata for a single encrypted file inside the private vault.
 *
 * Plaintext file contents are never stored in SQLite; the corresponding ciphertext blob
 * resides strictly inside app-private storage (`getFilesDir()`) under [encryptedFileName].
 */
@Entity(tableName = "vault_files")
data class VaultFileEntity(
    @PrimaryKey
    val id: String,
    val originalName: String,
    val mimeType: String,
    val encryptedFileName: String,
    val fileSizeBytes: Long,
    val createdAt: Long,
    val sourceUri: String? = null,
    val folderName: String? = null,
    val isNote: Boolean = false,
    val isDecoy: Boolean = false,
    val deletedAt: Long? = null
)
