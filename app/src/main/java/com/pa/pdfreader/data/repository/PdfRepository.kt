package com.pa.pdfreader.data.repository

import android.content.Context
import androidx.lifecycle.LiveData
import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.data.local.db.AppDatabase
import com.pa.pdfreader.data.local.entities.BookmarkEntity
import com.pa.pdfreader.data.local.entities.RecentFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PdfRepository(private val context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val recentFileDao = db.recentFileDao()
    private val bookmarkDao = db.bookmarkDao()

    val allRecentFiles: LiveData<List<RecentFileEntity>> = recentFileDao.getAllRecentFiles()
    val topRecentFiles: LiveData<List<RecentFileEntity>> = recentFileDao.getTopRecentFiles(15)

    suspend fun recordOpenedFile(file: File, pageCount: Int, initialPage: Int = 0) = withContext(Dispatchers.IO) {
        val cleanName = FileUtils.cleanDisplayName(file.name)
        val existing = recentFileDao.getRecentFileByPath(file.absolutePath)
        val entity = if (existing != null) {
            existing.copy(
                fileName = cleanName,
                lastOpenedTimestamp = System.currentTimeMillis(),
                pageCount = if (pageCount > 0) pageCount else existing.pageCount,
                fileSize = file.length()
            )
        } else {
            RecentFileEntity(
                filePath = file.absolutePath,
                fileName = cleanName,
                fileSize = file.length(),
                pageCount = pageCount,
                lastOpenedTimestamp = System.currentTimeMillis(),
                lastReadPage = initialPage
            )
        }
        recentFileDao.insertOrUpdate(entity)
    }

    suspend fun updateReadingProgress(filePath: String, pageNumber: Int) = withContext(Dispatchers.IO) {
        recentFileDao.updateProgress(filePath, pageNumber)
    }

    suspend fun removeRecentFile(id: Long) = withContext(Dispatchers.IO) {
        recentFileDao.deleteById(id)
    }

    suspend fun clearAllRecent() = withContext(Dispatchers.IO) {
        recentFileDao.clearAll()
    }

    fun getBookmarks(filePath: String): LiveData<List<BookmarkEntity>> {
        return bookmarkDao.getBookmarksForFile(filePath)
    }

    suspend fun isBookmarked(filePath: String, pageNumber: Int): Boolean = withContext(Dispatchers.IO) {
        bookmarkDao.getBookmark(filePath, pageNumber) != null
    }

    suspend fun toggleBookmark(filePath: String, pageNumber: Int, title: String): Boolean = withContext(Dispatchers.IO) {
        val existing = bookmarkDao.getBookmark(filePath, pageNumber)
        if (existing != null) {
            bookmarkDao.deleteBookmark(filePath, pageNumber)
            false
        } else {
            bookmarkDao.insert(
                BookmarkEntity(
                    filePath = filePath,
                    pageNumber = pageNumber,
                    title = title
                )
            )
            true
        }
    }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        bookmarkDao.deleteById(id)
    }
}
