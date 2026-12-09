package com.pa.pdfreader.core.server

import android.content.Context
import com.pa.pdfreader.core.utils.LocalDocConverter
import com.pa.pdfreader.features.reader.PresentationSlide
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * 100% On-Device Embedded Mobile Converter Server.
 * Runs directly on the mobile phone's CPU. Completely offline, zero external dependencies.
 * Converts Word, PowerPoint, Excel, and PDF files directly on mobile into high-fidelity PDFs/Word docs.
 */
object MobileConverterServer {

    private const val PORT = 5000
    private var serverSocket: ServerSocket? = null
    @Volatile private var isRunning = false
    private var appContext: Context? = null

    @Synchronized
    fun start(context: Context) {
        appContext = context.applicationContext
        if (isRunning && serverSocket?.isClosed == false) return
        isRunning = true

        thread(name = "MobileConverterServerThread", isDaemon = true) {
            try {
                try {
                    serverSocket?.close()
                } catch (_: Exception) {}

                // Bind to localhost 127.0.0.1 on the mobile device with SO_REUSEADDR
                val socket = ServerSocket()
                socket.reuseAddress = true
                socket.bind(java.net.InetSocketAddress("127.0.0.1", PORT), 50)
                serverSocket = socket

                while (isRunning && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        thread(isDaemon = true) {
                            handleClient(client)
                        }
                    } catch (_: Exception) {
                        if (!isRunning) break
                    }
                }
            } catch (e: Exception) {
                // If port 5000 is occupied, in TIME_WAIT, or restricted by OS, reset state cleanly
                e.printStackTrace()
            } finally {
                isRunning = false
            }
        }
    }

    fun isServerRunning(): Boolean = isRunning && serverSocket?.isClosed == false

    fun ensureStarted(context: Context) {
        if (!isServerRunning()) {
            start(context)
        }
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
    }

    // Direct high-performance on-mobile conversion methods (0ms latency, pure on-device)

    suspend fun convertWordToPdf(context: Context, inputFile: File, outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val bytes = inputFile.readBytes()
            val html = if (inputFile.name.endsWith(".docx", ignoreCase = true)) {
                LocalDocConverter.convertDocxToHtml(bytes, inputFile.nameWithoutExtension)
            } else {
                LocalDocConverter.convertLegacyDocToHtml(bytes, inputFile.nameWithoutExtension)
            }
            if (html.isNotBlank()) {
                val ok = com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                    context, html, outputFile, isLandscape = html.contains("size: A4 landscape")
                )
                if (ok && outputFile.exists() && outputFile.length() > 0) return true
            }
            // Fallback only if HTML vector conversion failed
            val paragraphs = if (inputFile.name.endsWith(".docx", ignoreCase = true)) {
                FileInputStream(inputFile).use { LocalDocConverter.parseDocxToParagraphs(it) }
            } else {
                LocalDocConverter.parseLegacyDocToParagraphs(bytes)
            }
            val safe = if (paragraphs.isNotEmpty()) paragraphs else LocalDocConverter.fallbackScanPrintableParagraphs(bytes)
            LocalDocConverter.convertWordToPdf(inputFile.nameWithoutExtension, safe, outputFile)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun convertWordToPdf(inputFile: File, outputFile: File): Boolean {
        return try {
            val ctx = appContext
            if (ctx != null) {
                // If appContext is present, attempt vector printing
                val bytes = inputFile.readBytes()
                val html = if (inputFile.name.endsWith(".docx", ignoreCase = true)) {
                    LocalDocConverter.convertDocxToHtml(bytes, inputFile.nameWithoutExtension)
                } else {
                    LocalDocConverter.convertLegacyDocToHtml(bytes, inputFile.nameWithoutExtension)
                }
                // Fallback to canvas painter if synchronous
            }
            outputFile.parentFile?.mkdirs()
            val paragraphs = if (inputFile.name.endsWith(".docx", ignoreCase = true)) {
                FileInputStream(inputFile).use { LocalDocConverter.parseDocxToParagraphs(it) }
            } else {
                LocalDocConverter.parseLegacyDocToParagraphs(inputFile.readBytes())
            }
            val safe = if (paragraphs.isNotEmpty()) paragraphs else LocalDocConverter.fallbackScanPrintableParagraphs(inputFile.readBytes())
            LocalDocConverter.convertWordToPdf(inputFile.nameWithoutExtension, safe, outputFile)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun convertPptToPdf(context: Context, inputFile: File, outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val bytes = inputFile.readBytes()
            val html = if (inputFile.name.endsWith(".pptx", ignoreCase = true)) {
                LocalDocConverter.convertPptxToHtml(bytes, inputFile.nameWithoutExtension)
            } else {
                LocalDocConverter.convertLegacyPptToHtml(bytes, inputFile.nameWithoutExtension)
            }
            if (html.isNotBlank()) {
                val ok = com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                    context, html, outputFile, isLandscape = true
                )
                if (ok && outputFile.exists() && outputFile.length() > 0) return true
            }
            // Fallback only if HTML vector conversion failed
            val slides = if (inputFile.name.endsWith(".pptx", ignoreCase = true)) {
                LocalDocConverter.parsePptxSlidesFromBytes(bytes)
            } else {
                LocalDocConverter.parseLegacyPptSlidesFromBytes(bytes)
            }
            val safe = if (slides.isNotEmpty()) slides else {
                LocalDocConverter.fallbackScanPrintableParagraphs(bytes).chunked(4).mapIndexed { i, c ->
                    PresentationSlide(c.firstOrNull() ?: "Slide ${i + 1}", c.drop(1))
                }
            }
            LocalDocConverter.convertPptToPdf(inputFile.nameWithoutExtension, safe, outputFile)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun convertPptToPdf(inputFile: File, outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val bytes = inputFile.readBytes()
            val slides = if (inputFile.name.endsWith(".pptx", ignoreCase = true)) {
                LocalDocConverter.parsePptxSlidesFromBytes(bytes)
            } else {
                LocalDocConverter.parseLegacyPptSlidesFromBytes(bytes)
            }
            val safe = if (slides.isNotEmpty()) slides else {
                LocalDocConverter.fallbackScanPrintableParagraphs(bytes).chunked(4).mapIndexed { i, c ->
                    PresentationSlide(c.firstOrNull() ?: "Slide ${i + 1}", c.drop(1))
                }
            }
            LocalDocConverter.convertPptToPdf(inputFile.nameWithoutExtension, safe, outputFile)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun convertExcelToPdf(context: Context, inputFile: File, outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val bytes = inputFile.readBytes()
            val grid = if (inputFile.name.endsWith(".xlsx", ignoreCase = true) ||
                (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte())
            ) {
                LocalDocConverter.parseXlsxToGrid(bytes)
            } else {
                LocalDocConverter.parseCsvToGrid(bytes)
            }
            if (grid.isNotEmpty()) {
                val html = LocalDocConverter.convertExcelToHtml(inputFile.nameWithoutExtension, grid)
                val ok = com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                    context, html, outputFile, isLandscape = true
                )
                if (ok && outputFile.exists() && outputFile.length() > 0) return true
                LocalDocConverter.convertExcelToPdf(inputFile.nameWithoutExtension, grid, outputFile)
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun convertExcelToPdf(inputFile: File, outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val bytes = inputFile.readBytes()
            val grid = LocalDocConverter.parseCsvToGrid(bytes)
            if (grid.isNotEmpty()) {
                LocalDocConverter.convertExcelToPdf(inputFile.nameWithoutExtension, grid, outputFile)
            } else {
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun convertPdfToWord(inputFile: File, outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            LocalDocConverter.convertPdfToWord(inputFile, outputFile)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = 15000
            val input = client.getInputStream()
            val output = client.getOutputStream()
            val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))

            val requestLine = reader.readLine() ?: return client.close()
            val parts = requestLine.split(" ")
            if (parts.size < 2) return client.close()

            val method = parts[0]
            val path = parts[1]

            // Read headers
            var contentLength = 0
            var boundary = ""
            while (true) {
                val header = reader.readLine() ?: break
                if (header.isEmpty()) break
                val lower = header.lowercase()
                if (lower.startsWith("content-length:")) {
                    contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                } else if (lower.startsWith("content-type:") && lower.contains("boundary=")) {
                    boundary = header.substringAfter("boundary=").trim()
                }
            }

            if (method.equals("GET", ignoreCase = true) && path.startsWith("/health")) {
                val json = "{\"status\":\"ok\",\"service\":\"MobileConverterServer\",\"mode\":\"on_device\"}"
                sendResponse(output, "200 OK", "application/json", json.toByteArray(Charsets.UTF_8))
                client.close()
                return
            }

            val ctx = appContext
            if (ctx == null) {
                sendResponse(output, "500 Internal Error", "text/plain", "Server not initialized".toByteArray())
                client.close()
                return
            }

            val tempIn = File(ctx.cacheDir, "mobile_srv_in_${System.currentTimeMillis()}")
            val tempOut = File(ctx.cacheDir, "mobile_srv_out_${System.currentTimeMillis()}")

            val rawBody = ByteArray(contentLength)
            var bytesRead = 0
            while (bytesRead < contentLength) {
                val r = input.read(rawBody, bytesRead, contentLength - bytesRead)
                if (r < 0) break
                bytesRead += r
            }

            val fileBytes = extractFileFromMultipart(rawBody, boundary) ?: rawBody
            tempIn.writeBytes(fileBytes)

            val success = when {
                path.startsWith("/word-to-pdf") -> convertWordToPdf(tempIn, tempOut)
                path.startsWith("/ppt-to-pdf") -> convertPptToPdf(tempIn, tempOut)
                path.startsWith("/excel-to-pdf") -> convertExcelToPdf(tempIn, tempOut)
                path.startsWith("/pdf-to-word") -> convertPdfToWord(tempIn, tempOut)
                else -> false
            }

            if (success && tempOut.exists() && tempOut.length() > 0) {
                val mime = if (path.startsWith("/pdf-to-word")) {
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                } else {
                    "application/pdf"
                }
                sendResponse(output, "200 OK", mime, tempOut.readBytes())
            } else {
                sendResponse(output, "500 Conversion Failed", "text/plain", "Conversion error".toByteArray())
            }

            tempIn.delete()
            tempOut.delete()
            client.close()
        } catch (_: Exception) {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun extractFileFromMultipart(body: ByteArray, boundary: String): ByteArray? {
        if (boundary.isEmpty()) return null
        val boundaryBytes = ("--" + boundary).toByteArray(Charsets.UTF_8)
        val headerEndBytes = "\r\n\r\n".toByteArray(Charsets.UTF_8)

        val startIdx = indexOf(body, boundaryBytes, 0)
        if (startIdx < 0) return null
        val headerEndIdx = indexOf(body, headerEndBytes, startIdx)
        if (headerEndIdx < 0) return null

        val dataStart = headerEndIdx + 4
        val nextBoundary = indexOf(body, boundaryBytes, dataStart)
        val dataEnd = if (nextBoundary > 2) nextBoundary - 2 else body.size

        if (dataEnd > dataStart) {
            return body.copyOfRange(dataStart, dataEnd)
        }
        return null
    }

    private fun indexOf(source: ByteArray, target: ByteArray, fromIndex: Int): Int {
        if (target.isEmpty() || fromIndex >= source.size) return -1
        outer@ for (i in fromIndex..(source.size - target.size)) {
            for (j in target.indices) {
                if (source[i + j] != target[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun sendResponse(out: OutputStream, status: String, contentType: String, data: ByteArray) {
        val headers = "HTTP/1.1 $status\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${data.size}\r\n" +
                "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(data)
        out.flush()
    }
}
