package com.pa.pdfreader.data.local.db

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.pa.pdfreader.data.local.entities.RecentFileEntity

@Dao
interface RecentFileDao {

    @Query("SELECT * FROM recent_files ORDER BY lastOpenedTimestamp DESC")
    fun getAllRecentFiles(): LiveData<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files ORDER BY lastOpenedTimestamp DESC LIMIT :limit")
    fun getTopRecentFiles(limit: Int = 10): LiveData<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files WHERE filePath = :filePath LIMIT 1")
    suspend fun getRecentFileByPath(filePath: String): RecentFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(file: RecentFileEntity): Long

    @Update
    suspend fun update(file: RecentFileEntity)

    @Query("UPDATE recent_files SET lastReadPage = :pageNumber, lastOpenedTimestamp = :timestamp WHERE filePath = :filePath")
    suspend fun updateProgress(filePath: String, pageNumber: Int, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM recent_files WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM recent_files WHERE filePath = :filePath")
    suspend fun deleteByPath(filePath: String)

    @Query("DELETE FROM recent_files")
    suspend fun clearAll()
}
