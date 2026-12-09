package com.pa.pdfreader.data.local.db

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.pa.pdfreader.data.local.entities.BookmarkEntity

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmarks WHERE filePath = :filePath ORDER BY pageNumber ASC")
    fun getBookmarksForFile(filePath: String): LiveData<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE filePath = :filePath AND pageNumber = :pageNumber LIMIT 1")
    suspend fun getBookmark(filePath: String, pageNumber: Int): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE filePath = :filePath AND pageNumber = :pageNumber")
    suspend fun deleteBookmark(filePath: String, pageNumber: Int)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks WHERE filePath = :filePath")
    suspend fun deleteForFile(filePath: String)
}
