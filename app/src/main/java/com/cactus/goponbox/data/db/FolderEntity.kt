package com.cactus.goponbox.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity persisting user-created vault folders independently of file entries.
 */
@Entity(tableName = "vault_folders")
data class FolderEntity(
    @PrimaryKey
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)
