package com.pa.pdfreader.engine.renderer

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PdfOutlineNode(
    val title: String,
    val pageNumber: Int,
    val depth: Int
)

class PdfOutlineEngine {

    suspend fun extractOutline(file: File): List<PdfOutlineNode> = withContext(Dispatchers.IO) {
        val outlineList = mutableListOf<PdfOutlineNode>()
        if (!file.exists()) return@withContext outlineList

        var document: PDDocument? = null
        try {
            document = PDDocument.load(file)
            val docOutline = document.documentCatalog.documentOutline
            if (docOutline != null) {
                parseOutlineNode(document, docOutline, 0, outlineList)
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
        return@withContext outlineList
    }

    private fun parseOutlineNode(
        document: PDDocument,
        node: PDOutlineNode,
        depth: Int,
        results: MutableList<PdfOutlineNode>
    ) {
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            val title = current.title ?: "Untitled Section"
            var targetPageNumber = 1
            try {
                val page = current.findDestinationPage(document)
                if (page != null) {
                    val index = document.pages.indexOf(page)
                    if (index >= 0) {
                        targetPageNumber = index + 1
                    }
                }
            } catch (e: Exception) {
                // Keep default target page
            }

            results.add(PdfOutlineNode(title = title, pageNumber = targetPageNumber, depth = depth))

            // Parse child items recursively
            if (current.hasChildren()) {
                parseOutlineNode(document, current, depth + 1, results)
            }

            current = current.nextSibling
        }
    }
}
