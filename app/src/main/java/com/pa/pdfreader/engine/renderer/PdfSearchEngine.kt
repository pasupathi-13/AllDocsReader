package com.pa.pdfreader.engine.renderer

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

data class SearchMatch(
    val pageIndex: Int,
    val pageNumber: Int,
    val snippet: String,
    val occurrenceIndex: Int
)

class PdfSearchEngine {

    suspend fun searchInPdf(
        file: File,
        query: String,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): List<SearchMatch> = withContext(Dispatchers.IO) {
        val results = mutableListOf<SearchMatch>()
        if (query.trim().isEmpty() || !file.exists()) return@withContext results

        var document: PDDocument? = null
        try {
            document = PDDocument.load(file)
            val totalPages = document.numberOfPages
            val textStripper = PDFTextStripper()
            val lowerQuery = query.trim().lowercase()

            for (pageIndex in 0 until totalPages) {
                textStripper.startPage = pageIndex + 1
                textStripper.endPage = pageIndex + 1

                val pageText = textStripper.getText(document)
                val lowerPageText = pageText.lowercase()

                var searchIndex = 0
                var occurrence = 1
                while (searchIndex < lowerPageText.length) {
                    val foundIndex = lowerPageText.indexOf(lowerQuery, searchIndex)
                    if (foundIndex == -1) break

                    // Extract snippet around match
                    val start = max(0, foundIndex - 30)
                    val end = min(pageText.length, foundIndex + lowerQuery.length + 30)
                    val prefix = if (start > 0) "..." else ""
                    val suffix = if (end < pageText.length) "..." else ""
                    val snippet = prefix + pageText.substring(start, end).replace("\n", " ").trim() + suffix

                    results.add(
                        SearchMatch(
                            pageIndex = pageIndex,
                            pageNumber = pageIndex + 1,
                            snippet = snippet,
                            occurrenceIndex = occurrence++
                        )
                    )

                    searchIndex = foundIndex + lowerQuery.length
                }

                onProgress(pageIndex + 1, totalPages)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try {
                document?.close()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return@withContext results
    }
}
