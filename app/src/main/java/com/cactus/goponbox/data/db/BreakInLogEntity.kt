package com.cactus.goponbox.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity storing an audit record for failed vault PIN unlock attempts.
 */
@Entity(tableName = "break_in_logs")
data class BreakInLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long,
    val consecutiveFailures: Int,
    val triggeredLockout: Boolean,
    val vaultFileId: String? = null
)
