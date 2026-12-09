package com.pa.pdfreader

import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.data.models.PdfToolsRegistry
import com.pa.pdfreader.data.models.ToolCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfToolkitUnitTest {

    @Test
    fun testFileSizeFormatting() {
        assertEquals("0 B", FileUtils.formatFileSize(0))
        assertEquals("500 B", FileUtils.formatFileSize(500))
        assertEquals("1 KB", FileUtils.formatFileSize(1024))
        assertEquals("1.5 KB", FileUtils.formatFileSize(1536))
        assertEquals("1 MB", FileUtils.formatFileSize(1048576))
        assertEquals("2.5 MB", FileUtils.formatFileSize((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun testCleanDisplayName() {
        assertEquals("Chapter_1_Notes.pdf", FileUtils.cleanDisplayName("1730645600000_Chapter_1_Notes.pdf"))
        assertEquals("Sample_Document.pdf", FileUtils.cleanDisplayName("1730645678901_Sample_Document.pdf"))
        assertEquals("Resume.pdf", FileUtils.cleanDisplayName("Resume.pdf"))
        assertEquals("Document.pdf", FileUtils.cleanDisplayName(".pdf"))
    }

    @Test
    fun testToolsRegistryCompleteness() {
        val tools = PdfToolsRegistry.allTools
        assertTrue("Toolkit should contain at least 15 tools", tools.size >= 15)

        // Verify each tool has valid metadata
        for (tool in tools) {
            assertTrue("Tool ID must not be empty", tool.id.isNotEmpty())
            assertTrue("Tool title must not be empty", tool.title.isNotEmpty())
            assertTrue("Tool description must not be empty", tool.description.isNotEmpty())
            assertNotNull("Tool must have a category", tool.category)
            assertTrue("Tool icon must be a valid resource", tool.iconRes != 0)
        }

        // Verify all 5 categories are represented
        val categories = tools.map { it.category }.toSet()
        assertTrue(categories.contains(ToolCategory.MANAGEMENT))
        assertTrue(categories.contains(ToolCategory.CONVERSION))
        assertTrue(categories.contains(ToolCategory.SCANNER))
        assertTrue(categories.contains(ToolCategory.PRODUCTIVITY))
    }

    @Test
    fun testQuickTools() {
        val quickTools = PdfToolsRegistry.getQuickTools()
        assertTrue("Quick tools must have at least 4 items", quickTools.size >= 4)
        val toolIds = quickTools.map { it.id }
        assertTrue(toolIds.contains(PdfToolsRegistry.TOOL_MERGE))
        assertTrue(toolIds.contains(PdfToolsRegistry.TOOL_SCANNER))
        assertTrue(toolIds.contains(PdfToolsRegistry.TOOL_IMAGE_TO_PDF))
    }

    @Test
    fun testPdfDocumentItem() {
        val doc = com.pa.pdfreader.data.models.PdfDocumentItem(
            id = 1L,
            displayName = "Contract.pdf",
            filePath = "/storage/emulated/0/Download/Contract.pdf",
            sizeBytes = 2048576,
            formattedSize = "2 MB",
            dateModified = 1730000000000L
        )
        assertEquals("Contract.pdf", doc.displayName)
        assertEquals("/storage/emulated/0/Download/Contract.pdf", doc.filePath)
        assertEquals("2 MB", doc.formattedSize)
        assertTrue(doc.formattedDate.isNotEmpty())
    }
}
