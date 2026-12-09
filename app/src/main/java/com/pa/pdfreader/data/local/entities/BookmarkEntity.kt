package com.pa.pdfreader.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val filePath: String,
    val pageNumber: Int,
    val title: String,
    val createdAtTimestamp: Long = System.currentTimeMillis()
)
