package com.pa.pdfreader.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recent_files")
data class RecentFileEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val filePath: String,
    val fileName: String,
    val fileSize: Long,
    val pageCount: Int,
    val lastOpenedTimestamp: Long = System.currentTimeMillis(),
    val lastReadPage: Int = 0
)
