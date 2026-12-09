package com.pa.pdfreader.core.utils



import android.graphics.Canvas

import android.graphics.Color

import android.graphics.Paint

import android.graphics.Typeface

import android.graphics.pdf.PdfDocument

import android.os.Build

import android.text.Layout

import android.text.StaticLayout

import android.text.TextPaint

import com.pa.pdfreader.features.reader.PresentationSlide

import com.tom_roush.pdfbox.pdmodel.PDDocument

import com.tom_roush.pdfbox.text.PDFTextStripper

import org.xmlpull.v1.XmlPullParser

import org.xmlpull.v1.XmlPullParserFactory

import java.io.File

import java.io.FileOutputStream

import java.io.InputStream

import java.nio.ByteBuffer

import java.nio.ByteOrder

import java.util.zip.ZipEntry

import java.util.zip.ZipInputStream

import java.util.zip.ZipOutputStream



/**

 * 100% On-Device Local Document Converter & Parser.

 * Converts Word (.docx, .doc) and PowerPoint (.pptx, .ppt) directly to PDF on the phone processor.

 * Completely offline, zero servers, zero external network calls, $0 cost.

 */

object LocalDocConverter {



    // ───────────────────────── High-Fidelity Word (.docx) & PowerPoint (.pptx) HTML Converters ─────────────────────────

    fun convertDocxToHtml(bytes: ByteArray, title: String): String {
        val visual = OpenXmlVisualConverter.convertDocxToHtml(bytes, title)
        if (visual.isNotBlank()) return visual
        return generateFallbackDocHtml(title, fallbackScanPrintableParagraphs(bytes))
    }

    fun convertLegacyDocToHtml(bytes: ByteArray, title: String): String {
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            val visual = OpenXmlVisualConverter.convertDocxToHtml(bytes, title)
            if (visual.isNotBlank()) return visual
        }
        val paragraphs = parseLegacyDocToParagraphs(bytes)
        val safe = if (paragraphs.isNotEmpty()) paragraphs else fallbackScanPrintableParagraphs(bytes)
        return generateFallbackDocHtml(title, safe)
    }

    fun convertPptxToHtml(bytes: ByteArray, title: String): String {
        val visual = OpenXmlVisualConverter.convertPptxToHtml(bytes, title)
        if (visual.isNotBlank()) return visual
        val slides = parsePptxSlidesFromBytes(bytes)
        return generateFallbackSlidesHtml(title, slides)
    }

    fun convertLegacyPptToHtml(bytes: ByteArray, title: String): String {
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            val visual = OpenXmlVisualConverter.convertPptxToHtml(bytes, title)
            if (visual.isNotBlank()) return visual
        }
        val slides = parseLegacyPptSlidesFromBytes(bytes)
        return generateFallbackSlidesHtml(title, slides)
    }

    private fun wrapDocHtml(title: String, bodyHtml: String): String {

        return """<!DOCTYPE html>

<html>

<head>

<meta charset="utf-8">

<meta name="viewport" content="width=device-width, initial-scale=1.0, minimum-scale=0.5, maximum-scale=3.0, user-scalable=yes">

<style>

  html, body {

    margin: 0;

    padding: 0;

    background: #F1F5F9;

    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;

    color: #1E293B;

    line-height: 1.6;

    overflow-x: auto;

  }

  .doc-container {

    max-width: 820px;

    margin: 20px auto;

    background: #FFFFFF;

    padding: 40px 32px;

    box-shadow: 0 4px 16px rgba(0,0,0,0.08);

    border-radius: 4px;

    min-height: 90vh;

    box-sizing: border-box;

  }

  p {

    margin: 0 0 10px 0;

    word-wrap: break-word;

  }

  .doc-table {

    width: 100%;

    border-collapse: collapse;

    margin: 16px 0;

    border: 1px solid #CBD5E1;

  }

  .doc-table td, .doc-table th {

    border: 1px solid #CBD5E1;

    padding: 8px 12px;

    vertical-align: top;

  }

  .doc-img {

    max-width: 100%;

    height: auto;

    margin: 12px auto;

    display: block;

    border-radius: 4px;

  }

  body.night-mode {

    background: #121212 !important;

    color: #E2E8F0 !important;

  }

  body.night-mode .doc-container {

    background: #1E293B !important;

    color: #F8FAFC !important;

    box-shadow: 0 4px 16px rgba(0,0,0,0.5) !important;

  }

  body.night-mode p, body.night-mode td, body.night-mode th, body.night-mode span, body.night-mode div {

    color: #E2E8F0 !important;

  }

  body.night-mode .doc-table {

    border-color: #334155 !important;

  }

  body.night-mode .doc-table th, body.night-mode .doc-table td {

    border-color: #334155 !important;

  }

  @media print {
    @page {
      size: A4 portrait;
      margin: 15mm 15mm 15mm 15mm;
    }
    html, body {
      background: #FFFFFF !important;
      margin: 0 !important;
      padding: 0 !important;
    }
    .doc-container {
      max-width: 100% !important;
      margin: 0 !important;
      padding: 0 !important;
      box-shadow: none !important;
      border-radius: 0 !important;
      min-height: auto !important;
    }
    p, tr, img {
      page-break-inside: avoid;
      break-inside: avoid;
    }
  }

</style>

</head>

<body>

<div class="doc-container">

$bodyHtml

</div>

</body>

</html>"""

    }



    fun generateFallbackDocHtml(title: String, paragraphs: List<String>): String {

        val sb = StringBuilder()

        for (p in paragraphs) {

            val esc = escapeHtml(p)

            sb.append("<p style=\"margin:0 0 10px 0;\">$esc</p>")

        }

        return wrapDocHtml(title, sb.toString())

    }



    private fun wrapPresentationHtml(title: String, slidesHtml: String): String {

        return """<!DOCTYPE html>

<html>

<head>

<meta charset="utf-8">

<meta name="viewport" content="width=device-width, initial-scale=1.0, minimum-scale=0.5, maximum-scale=3.0, user-scalable=yes">

<style>
  @page {
    size: 1280px 720px;
    margin: 0;
  }
  * {
    box-sizing: border-box;
    -webkit-print-color-adjust: exact !important;
    print-color-adjust: exact !important;
  }
  html, body {
    margin: 0;
    padding: 0;
    background: #0F172A;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;
    color: #FFFFFF;
    display: flex;
    flex-direction: column;
    align-items: center;
  }
  .slide-card {
    width: 1280px;
    height: 720px;
    min-height: 720px;
    max-height: 720px;
    aspect-ratio: 16 / 9;
    margin: 0 auto;
    background: #FFFFFF;
    color: #1E293B;
    padding: 32px 36px;
    box-sizing: border-box;
    display: flex;
    flex-direction: column;
    justify-content: flex-start;
    position: relative;
    overflow: hidden;
    page-break-after: always;
    break-after: page;
    page-break-inside: avoid;
    break-inside: avoid;
  }

  }

  .slide-number {

    position: absolute;

    bottom: 12px;

    right: 18px;

    font-size: 11px;

    color: #94A3B8;

    font-weight: 600;

  }

  .slide-title {

    font-size: 20px;

    font-weight: 700;

    color: #0F172A;

    margin-bottom: 14px;

    line-height: 1.3;

  }

  @page {
    size: 297mm 210mm;
    margin: 0;
  }

  @media print {
    html, body {
      margin: 0 !important;
      padding: 0 !important;
      background: #FFFFFF !important;
    }
    .slide-card {
      page-break-after: always !important;
      break-after: page !important;
      page-break-inside: avoid !important;
      break-inside: avoid !important;
      width: 297mm !important;
      height: 210mm !important;
      max-width: none !important;
      margin: 0 !important;
      border-radius: 0 !important;
      box-shadow: none !important;
      box-sizing: border-box !important;
      padding: 24mm 28mm !important;
      background: #FFFFFF !important;
    }
  }

</style>

</head>

<body>

$slidesHtml

</body>

</html>"""

    }



    fun generateFallbackSlidesHtml(title: String, slides: List<PresentationSlide>): String {

        val sb = StringBuilder()

        slides.forEachIndexed { index, slide ->

            sb.append("<div class=\"slide-card\">")

            sb.append("<div class=\"slide-number\">Slide ${index + 1} of ${slides.size}</div>")

            sb.append("<div class=\"slide-title\">${escapeHtml(slide.title)}</div>")

            for (pt in slide.points) {

                sb.append("<p style=\"margin:6px 0; color:#334155;\">• ${escapeHtml(pt)}</p>")

            }

            sb.append("</div>")

        }

        return wrapPresentationHtml(title, sb.toString())

    }



    private fun escapeHtml(text: String): String {

        return text.replace("&", "&amp;")

            .replace("<", "&lt;")

            .replace(">", "&gt;")

            .replace("\"", "&quot;")

            .replace("'", "&#39;")

    }



    // ───────────────────────── Word (.docx) OpenXML Parser ─────────────────────────



    fun parseDocxToParagraphs(stream: InputStream): List<String> {

        val paragraphs = mutableListOf<String>()

        try {

            val zip = ZipInputStream(stream)

            var entry = zip.nextEntry

            var docXmlBytes: ByteArray? = null



            while (entry != null) {

                if (entry.name == "word/document.xml") {

                    docXmlBytes = zip.readBytes()

                    break

                }

                entry = zip.nextEntry

            }

            zip.close()



            if (docXmlBytes == null) return emptyList()



            val factory = XmlPullParserFactory.newInstance()

            factory.isNamespaceAware = false

            val parser = factory.newPullParser()

            parser.setInput(docXmlBytes.inputStream(), "UTF-8")



            var eventType = parser.eventType

            var currentP = StringBuilder()

            var isInsideT = false



            while (eventType != XmlPullParser.END_DOCUMENT) {

                val tag = parser.name?.substringAfter(':') ?: ""

                when (eventType) {

                    XmlPullParser.START_TAG -> {

                        if (tag == "p") {

                            currentP = StringBuilder()

                        } else if (tag == "t") {

                            isInsideT = true

                        } else if (tag == "tab") {

                            currentP.append("    ")

                        } else if (tag == "br") {

                            currentP.append("\n")

                        }

                    }

                    XmlPullParser.TEXT -> {

                        if (isInsideT) {

                            currentP.append(parser.text)

                        }

                    }

                    XmlPullParser.END_TAG -> {

                        if (tag == "t") {

                            isInsideT = false

                        } else if (tag == "p") {

                            val line = currentP.toString().trim()

                            if (line.isNotEmpty()) {

                                paragraphs.add(line)

                            }

                        }

                    }

                }

                eventType = parser.next()

            }

        } catch (e: Exception) {

            e.printStackTrace()

        }

        return paragraphs

    }



    // ───────────────────────── Legacy Word (.doc) Binary Parser ─────────────────────────



    fun parseLegacyDocToParagraphs(data: ByteArray): List<String> {

        if (data.size < 512) return emptyList()



        // Verify OLE2 Compound File Binary Signature (D0 CF 11 E0 A1 B1 1A E1)

        val isOle = data[0] == 0xD0.toByte() && data[1] == 0xCF.toByte() &&

                data[2] == 0x11.toByte() && data[3] == 0xE0.toByte() &&

                data[4] == 0xA1.toByte() && data[5] == 0xB1.toByte() &&

                data[6] == 0x1A.toByte() && data[7] == 0xE1.toByte()



        if (!isOle) {

            return fallbackScanPrintableParagraphs(data)

        }



        return try {

            val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)



            val sectorShift = buffer.getShort(30).toInt() and 0xFFFF

            val sectorSize = 1 shl sectorShift

            val firstDirSector = buffer.getInt(48) and 0x7FFFFFFF



            // Read MSAT sector numbers from header (offset 76, 109 entries)

            val fatSectors = mutableListOf<Int>()

            for (i in 0 until 109) {

                val sec = buffer.getInt(76 + i * 4)

                if (sec in 0..0x7FFFFFFC) {

                    fatSectors.add(sec)

                }

            }



            // Read FAT table

            val fat = mutableListOf<Int>()

            for (sec in fatSectors) {

                val offset = 512 + sec * sectorSize

                if (offset + sectorSize <= data.size) {

                    val count = sectorSize / 4

                    for (c in 0 until count) {

                        fat.add(buffer.getInt(offset + c * 4))

                    }

                }

            }



            // Helper to assemble a stream across FAT sector chains

            fun readStream(startSector: Int, streamLen: Long): ByteArray {

                val out = ByteArray(streamLen.toInt())

                var sec = startSector

                var written = 0

                val total = streamLen.toInt()



                while (sec in 0 until fat.size && sec < 0x7FFFFFFD && written < total) {

                    val offset = 512 + sec * sectorSize

                    val toRead = minOf(sectorSize, total - written)

                    if (offset + toRead <= data.size) {

                        System.arraycopy(data, offset, out, written, toRead)

                        written += toRead

                    } else break

                    sec = fat[sec]

                }

                return out

            }



            // Read Directory sectors

            val dirBytesList = mutableListOf<Byte>()

            var dirSec = firstDirSector

            while (dirSec in 0 until fat.size && dirSec < 0x7FFFFFFD) {

                val offset = 512 + dirSec * sectorSize

                if (offset + sectorSize <= data.size) {

                    for (b in 0 until sectorSize) {

                        dirBytesList.add(data[offset + b])

                    }

                }

                dirSec = fat[dirSec]

            }

            val dirBytes = dirBytesList.toByteArray()

            val dirBuffer = ByteBuffer.wrap(dirBytes).order(ByteOrder.LITTLE_ENDIAN)



            // Parse directory entries (128 bytes each)

            var wordDocStart = -1

            var wordDocLen = 0L

            var zeroTableStart = -1

            var zeroTableLen = 0L

            var oneTableStart = -1

            var oneTableLen = 0L



            var entryOffset = 0

            while (entryOffset + 128 <= dirBytes.size) {

                val nameLen = dirBuffer.getShort(entryOffset + 64).toInt() and 0xFFFF

                if (nameLen > 2) {

                    val charCount = (nameLen - 2) / 2

                    val nameChars = CharArray(charCount)

                    for (c in 0 until charCount) {

                        nameChars[c] = dirBuffer.getChar(entryOffset + c * 2)

                    }

                    val name = String(nameChars)

                    val startSec = dirBuffer.getInt(entryOffset + 116)

                    val len = dirBuffer.getLong(entryOffset + 120)



                    when (name) {

                        "WordDocument" -> {

                            wordDocStart = startSec

                            wordDocLen = len

                        }

                        "0Table" -> {

                            zeroTableStart = startSec

                            zeroTableLen = len

                        }

                        "1Table" -> {

                            oneTableStart = startSec

                            oneTableLen = len

                        }

                    }

                }

                entryOffset += 128

            }



            if (wordDocStart < 0 || wordDocLen < 512) {

                return fallbackScanPrintableParagraphs(data)

            }



            val wordDoc = readStream(wordDocStart, wordDocLen)

            val wordDocBuf = ByteBuffer.wrap(wordDoc).order(ByteOrder.LITTLE_ENDIAN)



            // Check flags at offset 10 to see if 0Table or 1Table is used (bit 9: 0x0200)

            val flags = wordDocBuf.getShort(10).toInt() and 0xFFFF

            val isOneTable = (flags and 0x0200) != 0



            val tableBytes = if (isOneTable && oneTableStart >= 0) {

                readStream(oneTableStart, oneTableLen)

            } else if (zeroTableStart >= 0) {

                readStream(zeroTableStart, zeroTableLen)

            } else {

                return fallbackScanPrintableParagraphs(data)

            }



            if (tableBytes.isEmpty()) return fallbackScanPrintableParagraphs(data)

            val tableBuf = ByteBuffer.wrap(tableBytes).order(ByteOrder.LITTLE_ENDIAN)



            // FIB offset 418: fcClx (4 bytes), offset 422: lcbClx (4 bytes)

            if (wordDoc.size < 426) return fallbackScanPrintableParagraphs(data)

            val fcClx = wordDocBuf.getInt(418)

            val lcbClx = wordDocBuf.getInt(422)



            if (fcClx < 0 || fcClx + lcbClx > tableBytes.size || lcbClx <= 0) {

                return fallbackScanPrintableParagraphs(data)

            }



            // Parse Clx piece table in table stream

            var pos = fcClx

            val endPos = fcClx + lcbClx

            var fullText = ""



            while (pos < endPos) {

                val b = tableBytes[pos].toInt() and 0xFF

                if (b == 2) { // Pcdt (Piece Descriptor Table)

                    val lcb = tableBuf.getInt(pos + 1)

                    pos += 5

                    val plcPcdStart = pos

                    val n = (lcb - 4) / 12 // (n+1)*4 CP entries + n*8 PCD entries = lcb

                    if (n <= 0) break



                    val cps = IntArray(n + 1)

                    for (c in 0..n) {

                        cps[c] = tableBuf.getInt(plcPcdStart + c * 4)

                    }



                    val pcdsOffset = plcPcdStart + (n + 1) * 4

                    val textBuilder = StringBuilder()



                    for (p in 0 until n) {

                        val fcVal = tableBuf.getInt(pcdsOffset + p * 8 + 2)

                        val isCompressed = (fcVal and 0x40000000) != 0

                        val rawFc = fcVal and 0x3FFFFFFF

                        val cpLen = cps[p + 1] - cps[p]



                        if (isCompressed) {

                            val actualOffset = rawFc / 2

                            if (actualOffset >= 0 && actualOffset + cpLen <= wordDoc.size) {

                                for (k in 0 until cpLen) {

                                    textBuilder.append((wordDoc[actualOffset + k].toInt() and 0xFF).toChar())

                                }

                            }

                        } else {

                            val actualOffset = rawFc

                            if (actualOffset >= 0 && actualOffset + cpLen * 2 <= wordDoc.size) {

                                for (k in 0 until cpLen) {

                                    val c = wordDocBuf.getChar(actualOffset + k * 2)

                                    textBuilder.append(c)

                                }

                            }

                        }

                    }

                    fullText = textBuilder.toString()

                    break

                } else if (b == 1) { // Prc

                    val cb = tableBuf.getShort(pos + 1).toInt() and 0xFFFF

                    pos += 3 + cb

                } else {

                    break

                }

            }



            if (fullText.isNotBlank()) {

                // Clean up Word control characters:

                // 0x07 = table cell separator (convert to spacing)

                // 0x0B = line break

                // 0x0C = page break

                // 0x0D = paragraph break (\r)

                val cleaned = fullText

                    .replace('\u0007', ' ')

                    .replace('\u000B', '\n')

                    .replace('\u000C', '\n')



                val paragraphs = cleaned.split('\r')

                    .map { it.trim() }

                    .filter { it.isNotBlank() }



                if (paragraphs.isNotEmpty()) {

                    return paragraphs

                }

            }



            fallbackScanPrintableParagraphs(data)

        } catch (e: Exception) {

            e.printStackTrace()

            fallbackScanPrintableParagraphs(data)

        }

    }



    fun fallbackScanPrintableParagraphs(bytes: ByteArray): List<String> {

        val lines = mutableListOf<String>()

        val sb = StringBuilder()



        for (b in bytes) {

            val c = (b.toInt() and 0xFF).toChar()

            if (c in ' '..'~' || c.code > 127) {

                sb.append(c)

            } else if (c == '\n' || c == '\r') {

                if (sb.length >= 8) {

                    val s = sb.toString().trim()

                    // Filter out binary signatures

                    if (s.isNotBlank() && !s.contains("WordDocument") && !s.contains("CompObj") && !s.contains("SummaryInformation")) {

                        lines.add(s)

                    }

                }

                sb.setLength(0)

            }

        }

        if (sb.length >= 8) {

            val s = sb.toString().trim()

            if (s.isNotBlank() && !s.contains("WordDocument") && !s.contains("CompObj")) {

                lines.add(s)

            }

        }

        return lines

    }



    // ───────────────────────── PowerPoint (.pptx / .ppt) Slide Parser ─────────────────────────



    fun parsePptxSlidesFromBytes(bytes: ByteArray): List<PresentationSlide> {

        val slides = mutableListOf<PresentationSlide>()

        try {

            val slideEntries = mutableListOf<String>()

            val zip1 = ZipInputStream(bytes.inputStream())

            var entry = zip1.nextEntry

            while (entry != null) {

                if (entry.name.startsWith("ppt/slides/slide") && entry.name.endsWith(".xml")) {

                    slideEntries.add(entry.name)

                }

                entry = zip1.nextEntry

            }

            zip1.close()



            slideEntries.sortBy { name ->

                name.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: 999

            }



            slideEntries.forEach { slidePath ->

                val zip = ZipInputStream(bytes.inputStream())

                var e = zip.nextEntry

                while (e != null) {

                    if (e.name == slidePath) {

                        val slide = parseSingleSlideXml(zip)

                        if (slide != null) slides.add(slide)

                        break

                    }

                    e = zip.nextEntry

                }

                zip.close()

            }

        } catch (e: Exception) {

            e.printStackTrace()

        }

        return slides

    }



    fun parseSingleSlideXml(stream: InputStream): PresentationSlide? {

        return try {

            val factory = XmlPullParserFactory.newInstance()

            factory.isNamespaceAware = false

            val parser = factory.newPullParser()

            parser.setInput(stream, "UTF-8")



            var ev = parser.eventType

            val lines = mutableListOf<String>()

            var currentP = StringBuilder()

            var isInsideT = false



            while (ev != XmlPullParser.END_DOCUMENT) {

                val tag = parser.name?.substringAfter(':') ?: ""

                when (ev) {

                    XmlPullParser.START_TAG -> {

                        if (tag == "p") {

                            currentP = StringBuilder()

                        } else if (tag == "t") {

                            isInsideT = true

                        }

                    }

                    XmlPullParser.TEXT -> {

                        if (isInsideT) currentP.append(parser.text)

                    }

                    XmlPullParser.END_TAG -> {

                        if (tag == "t") {

                            isInsideT = false

                        } else if (tag == "p") {

                            val line = currentP.toString().trim()

                            if (line.isNotEmpty()) lines.add(line)

                        }

                    }

                }

                ev = parser.next()

            }



            if (lines.isEmpty()) return null

            val title = lines.firstOrNull() ?: "Slide"

            val points = if (lines.size > 1) lines.subList(1, lines.size) else emptyList()

            PresentationSlide(title, points)

        } catch (e: Exception) {

            e.printStackTrace()

            null

        }

    }



    fun parseLegacyPptSlidesFromBytes(bytes: ByteArray): List<PresentationSlide> {

        val slides = mutableListOf<PresentationSlide>()

        try {

            val lines = fallbackScanPrintableParagraphs(bytes)

            val chunkSize = 5

            for (i in lines.indices step chunkSize) {

                val chunk = lines.subList(i, minOf(i + chunkSize, lines.size))

                if (chunk.isNotEmpty()) {

                    slides.add(PresentationSlide(chunk.first(), chunk.drop(1)))

                }

            }

        } catch (e: Exception) {

            e.printStackTrace()

        }

        return slides

    }



    // ───────────────────────── 100% On-Device High-Fidelity PDF Generator ─────────────────────────



    /**

     * Converts Word paragraphs to a clean, authentic, multi-page PDF directly on the phone processor.

     * Uses Android's native android.graphics.pdf.PdfDocument engine.

     */

    fun convertWordToPdf(title: String, paragraphs: List<String>, outputFile: File): Boolean {

        if (paragraphs.isEmpty()) return false

        var pdfDocument: PdfDocument? = null

        return try {

            pdfDocument = PdfDocument()



            val pageWidth = 595 // Standard A4 width in points

            val pageHeight = 842 // Standard A4 height in points

            val marginLeft = 48f

            val marginRight = 48f

            val marginTop = 50f

            val marginBottom = 50f

            val contentWidth = (pageWidth - marginLeft - marginRight).toInt()



            val headerTitlePaint = TextPaint().apply {

                color = Color.parseColor("#185ABD") // Authentic Word Blue

                textSize = 17f

                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

                isAntiAlias = true

            }



            val headingPaint = TextPaint().apply {

                color = Color.parseColor("#0F172A")

                textSize = 13.5f

                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

                isAntiAlias = true

            }



            val bodyPaint = TextPaint().apply {

                color = Color.parseColor("#334155")

                textSize = 11.5f

                typeface = Typeface.DEFAULT

                isAntiAlias = true

            }



            val linePaint = Paint().apply {

                color = Color.parseColor("#CBD5E1")

                strokeWidth = 1f

            }



            val footerPaint = TextPaint().apply {

                color = Color.parseColor("#94A3B8")

                textSize = 9f

                isAntiAlias = true

            }



            var currentPageNumber = 1

            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNumber).create()

            var page = pdfDocument.startPage(pageInfo)

            var canvas = page.canvas



            var currentY = marginTop



// Content begins directly at top of page



            // Draw Paragraphs with dynamic heading detection & indentation
            val subItemRegex = Regex("^(?:[•\\-\\*▪▸►–—○■✓]|\\(?[a-zA-Z][\\.\\)]|\\(?[0-9]+[\\)]|\\(?[0-9]+\\)|\\(?[ivxlcdmIVXLCDM]+[\\.\\)]).*")
            val questionRegex = Regex("^(?:\\d+[\\.\\)]|(?:Q|Que|Question)\\s*\\d*)[\\s\\:].*", RegexOption.IGNORE_CASE)

            for (p in paragraphs) {
                if (p.isBlank()) continue

                val isSubItem = subItemRegex.matches(p)
                val isQuestion = !isSubItem && questionRegex.matches(p) && p.length < 120
                val isLabel = !isSubItem && !isQuestion && (p.endsWith(":") || p.matches(Regex("^(?:Statements?|Conclusions?|Notes?|Hints?|Solutions?|Answers?|Directions?|Given)\\b.*", RegexOption.IGNORE_CASE)))
                val isHeading = !isSubItem && !isQuestion && !isLabel && p.length < 90 && (
                        p.startsWith("SET", ignoreCase = true) ||
                                p.startsWith("Unit", ignoreCase = true) ||
                                p.startsWith("Chapter", ignoreCase = true) ||
                                p.startsWith("Section", ignoreCase = true) ||
                                p.startsWith("Directions", ignoreCase = true) ||
                                p.startsWith("Syllogisms", ignoreCase = true) ||
                                (p.uppercase(java.util.Locale.ROOT) == p && p.length in 4..60 && p.any { it.isLetter() })
                        )

                val paintToUse = when {
                    isHeading -> headerTitlePaint
                    isQuestion -> headingPaint
                    isLabel -> headingPaint
                    else -> bodyPaint
                }

                val indent = if (isSubItem) 20f else 0f
                val layout = createStaticLayout(p, paintToUse, (contentWidth - indent).toInt())

                if (currentY + layout.height + 12f > pageHeight - marginBottom) {
                    pdfDocument.finishPage(page)
                    currentPageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNumber).create()
                    page = pdfDocument.startPage(pageInfo)
                    canvas = page.canvas
                    currentY = marginTop
                }

                canvas.save()
                canvas.translate(marginLeft + indent, currentY)
                layout.draw(canvas)
                canvas.restore()

                currentY += layout.height + when {
                    isHeading -> 10f
                    isQuestion -> 8f
                    isLabel -> 6f
                    else -> 4f
                }
            }



            // Draw Footer on Last Page

            // No footer

            pdfDocument.finishPage(page)



            outputFile.parentFile?.mkdirs()

            FileOutputStream(outputFile).use { out ->

                pdfDocument.writeTo(out)

            }

            outputFile.exists() && outputFile.length() > 0

        } catch (e: Exception) {

            e.printStackTrace()

            false

        } finally {

            try {

                pdfDocument?.close()

            } catch (_: Exception) {}

        }

    }



    /**

     * Converts PowerPoint slides to a widescreen 16:9 PDF directly on the phone processor.

     */

    fun convertPptToPdf(title: String, slides: List<PresentationSlide>, outputFile: File): Boolean {

        if (slides.isEmpty()) return false

        var pdfDocument: PdfDocument? = null

        return try {

            pdfDocument = PdfDocument()



            val pageWidth = 960  // 16:9 Widescreen slide width

            val pageHeight = 540 // 16:9 Widescreen slide height



            val bgPaint = Paint().apply { color = Color.WHITE }

            val bannerPaint = Paint().apply { color = Color.parseColor("#D24726") }



            val slideTitlePaint = TextPaint().apply {

                color = Color.parseColor("#18181B")

                textSize = 24f

                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

                isAntiAlias = true

            }



            val bulletPaint = Paint().apply {

                color = Color.parseColor("#D24726")

                style = Paint.Style.FILL

                isAntiAlias = true

            }



            val bulletTextPaint = TextPaint().apply {

                color = Color.parseColor("#334155")

                textSize = 15f

                isAntiAlias = true

            }



            val dividerPaint = Paint().apply {

                color = Color.parseColor("#E2E8F0")

                strokeWidth = 1.5f

            }



            val footerPaint = TextPaint().apply {

                color = Color.parseColor("#A1A1AA")

                textSize = 10f

                isAntiAlias = true

            }



            for ((index, slide) in slides.withIndex()) {

                val pageNumber = index + 1

                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()

                val page = pdfDocument.startPage(pageInfo)

                val canvas = page.canvas



                // Background

                canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)



                // Top Orange Accent Bar

                canvas.drawRect(0f, 0f, pageWidth.toFloat(), 6f, bannerPaint)



                // Slide Title

                val slideTitle = slide.title.ifBlank { "Slide $pageNumber" }

                val titleLayout = createStaticLayout(slideTitle, slideTitlePaint, pageWidth - 100)

                canvas.save()

                canvas.translate(50f, 40f)

                titleLayout.draw(canvas)

                canvas.restore()



                val lineY = 40f + titleLayout.height + 16f

                canvas.drawLine(50f, lineY, (pageWidth - 50).toFloat(), lineY, dividerPaint)



                // Slide Bullet Points

                var currentY = lineY + 24f

                for (point in slide.points) {

                    if (point.isBlank()) continue

                    if (currentY + 30f > pageHeight - 50f) break



                    canvas.drawCircle(60f, currentY + 9f, 4f, bulletPaint)

                    val pointLayout = createStaticLayout(point, bulletTextPaint, pageWidth - 140)

                    canvas.save()

                    canvas.translate(76f, currentY)

                    pointLayout.draw(canvas)

                    canvas.restore()



                    currentY += pointLayout.height + 14f

                }



// No slide footer



                pdfDocument.finishPage(page)

            }



            outputFile.parentFile?.mkdirs()

            FileOutputStream(outputFile).use { out ->

                pdfDocument.writeTo(out)

            }

            outputFile.exists() && outputFile.length() > 0

        } catch (e: Exception) {

            e.printStackTrace()

            false

        } finally {

            try {

                pdfDocument?.close()

            } catch (_: Exception) {}

        }

    }



    private fun createStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout {

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {

            StaticLayout.Builder.obtain(text, 0, text.length, paint, width)

                .setAlignment(Layout.Alignment.ALIGN_NORMAL)

                .setLineSpacing(0f, 1.15f)

                .setIncludePad(true)

                .build()

        } else {

            @Suppress("DEPRECATION")

            StaticLayout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, 1.15f, 0f, true)

        }

    }



    private fun drawPageFooter(

        canvas: Canvas,

        docTitle: String,

        pageNumber: Int,

        pageWidth: Int,

        pageHeight: Int,

        marginLeft: Float,

        marginRight: Float,

        paint: TextPaint

    ) {

        val footerY = pageHeight - 24f

        canvas.drawText(docTitle, marginLeft, footerY, paint)

        val pageText = "Page $pageNumber"

        val textWidth = paint.measureText(pageText)

        canvas.drawText(pageText, pageWidth - marginRight - textWidth, footerY, paint)

    }



    // ───────────────────────── Word (.docx) Generator & Exporter ─────────────────────────



    fun writeDocx(paragraphs: List<String>, outputFile: File, docTitle: String = "Document"): Boolean {

        return try {

            outputFile.parentFile?.mkdirs()

            val zos = ZipOutputStream(FileOutputStream(outputFile))



            // 1. [Content_Types].xml

            val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +

                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n" +

                    "  <Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>\n" +

                    "  <Default Extension=\"xml\" ContentType=\"application/xml\"/>\n" +

                    "  <Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>\n" +

                    "</Types>"

            zos.putNextEntry(ZipEntry("[Content_Types].xml"))

            zos.write(contentTypes.toByteArray(Charsets.UTF_8))

            zos.closeEntry()



            // 2. _rels/.rels

            val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +

                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n" +

                    "  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>\n" +

                    "</Relationships>"

            zos.putNextEntry(ZipEntry("_rels/.rels"))

            zos.write(rels.toByteArray(Charsets.UTF_8))

            zos.closeEntry()



            // 3. word/document.xml

            val docXml = StringBuilder()

            docXml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")

            docXml.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">\n")

            docXml.append("<w:body>\n")



// Structured paragraphs with authentic hierarchy and indentation
            val subItemRegex = Regex("^(?:[•\\-\\*▪▸►–—○■✓]|\\(?[a-zA-Z][\\.\\)]|\\(?[0-9]+[\\)]|\\(?[0-9]+\\)|\\(?[ivxlcdmIVXLCDM]+[\\.\\)]).*")
            val questionRegex = Regex("^(?:\\d+[\\.\\)]|(?:Q|Que|Question)\\s*\\d*)[\\s\\:].*", RegexOption.IGNORE_CASE)

            for (p in paragraphs) {
                if (p.isBlank()) continue

                val isSubItem = subItemRegex.matches(p)
                val isQuestion = !isSubItem && questionRegex.matches(p) && p.length < 120
                val isLabel = !isSubItem && !isQuestion && (p.endsWith(":") || p.matches(Regex("^(?:Statements?|Conclusions?|Notes?|Hints?|Solutions?|Answers?|Directions?|Given)\\b.*", RegexOption.IGNORE_CASE)))
                val isTitleHeader = !isSubItem && !isQuestion && !isLabel && p.length <= 80 && (
                        (p.uppercase(java.util.Locale.ROOT) == p && p.length in 4..60 && p.any { it.isLetter() }) ||
                                p.startsWith("Chapter", ignoreCase = true) ||
                                p.startsWith("Section", ignoreCase = true) ||
                                p.startsWith("Unit", ignoreCase = true) ||
                                p.startsWith("SET", ignoreCase = true) ||
                                p.startsWith("Syllogisms", ignoreCase = true)
                        )

                when {
                    isTitleHeader -> {
                        docXml.append("<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:before=\"240\" w:after=\"120\"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val=\"28\"/><w:color w:val=\"1E3A8A\"/></w:rPr><w:t xml:space=\"preserve\">")
                        docXml.append(escapeXml(p))
                        docXml.append("</w:t></w:r></w:p>\n")
                    }
                    isQuestion -> {
                        docXml.append("<w:p><w:pPr><w:spacing w:before=\"180\" w:after=\"60\"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val=\"24\"/><w:color w:val=\"0F172A\"/></w:rPr><w:t xml:space=\"preserve\">")
                        docXml.append(escapeXml(p))
                        docXml.append("</w:t></w:r></w:p>\n")
                    }
                    isLabel -> {
                        docXml.append("<w:p><w:pPr><w:spacing w:before=\"120\" w:after=\"40\"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val=\"22\"/><w:color w:val=\"1E293B\"/></w:rPr><w:t xml:space=\"preserve\">")
                        docXml.append(escapeXml(p))
                        docXml.append("</w:t></w:r></w:p>\n")
                    }
                    isSubItem -> {
                        docXml.append("<w:p><w:pPr><w:ind w:left=\"360\"/><w:spacing w:after=\"40\" w:line=\"260\" w:lineRule=\"auto\"/></w:pPr><w:r><w:rPr><w:sz w:val=\"22\"/><w:color w:val=\"1E293B\"/></w:rPr><w:t xml:space=\"preserve\">")
                        docXml.append(escapeXml(p))
                        docXml.append("</w:t></w:r></w:p>\n")
                    }
                    else -> {
                        docXml.append("<w:p><w:pPr><w:spacing w:after=\"100\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr><w:r><w:rPr><w:sz w:val=\"22\"/><w:color w:val=\"334155\"/></w:rPr><w:t xml:space=\"preserve\">")
                        docXml.append(escapeXml(p))
                        docXml.append("</w:t></w:r></w:p>\n")
                    }
                }
            }



            docXml.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/></w:sectPr>\n")

            docXml.append("</w:body></w:document>")



            zos.putNextEntry(ZipEntry("word/document.xml"))

            zos.write(docXml.toString().toByteArray(Charsets.UTF_8))

            zos.closeEntry()



            zos.finish()

            zos.close()

            outputFile.exists() && outputFile.length() > 0

        } catch (e: Exception) {

            e.printStackTrace()

            false

        }

    }



    private fun escapeXml(text: String): String {

        val clean = text.filter { c ->

            c == '\t' || c == '\n' || c == '\r' || (c.code in 0x20..0xD7FF) || (c.code in 0xE000..0xFFFD)

        }

        return clean.replace("&", "&amp;")

            .replace("<", "&lt;")

            .replace(">", "&gt;")

            .replace("\"", "&quot;")

            .replace("'", "&apos;")

    }



    /**

     * Reconstructs natural, coherent paragraphs from raw line-wrapped PDF text.

     * Joins multi-line sentences while preserving section headings, lists, and numbers.

     */

    private val pdfListItemRegex = Regex(
        "^(?:[•\\-\\*▪▸►–—○■✓]|\\(?[0-9]+[\\.\\)\\:]|\\(?[a-zA-Z][\\.\\)\\:]|\\(?[ivxlcdmIVXLCDM]+[\\.\\)\\:]|(?:Q|Que|Question|Ans|Answer|Option|Choice)\\s*\\d*[\\.\\:\\-]?)\\s*",
        RegexOption.IGNORE_CASE
    )

    private val pdfLabelRegex = Regex(
        "^(?:(?:Statements?|Conclusions?|Notes?|Hints?|Solutions?|Answers?|Given)\\s*[\\:\\-]|Directions\\b|Questions?\\s+\\d+[\\s\\:\\-]|(?:Section|Chapter|Unit|Part|SET|Syllogisms?|Handout)\\b)",
        RegexOption.IGNORE_CASE
    )

    private val inlineSplitPattern = Regex(
        "(?<=\\S)\\s{2,}(?=(?:[a-eA-E][\\.\\)]|\\([a-eA-E0-9ivxlcdmIVXLCDM]+\\)|\\d+[\\.\\)]|I{1,3}\\)|IV\\)|V\\)|Statements?:|Conclusions?:|Questions?:|Answers?:))|(?<=[a-zA-Z0-9\\.\\?\\!\\)])\\s+(?=(?:[a-eA-E]\\)|\\([a-eA-E0-9ivxlcdmIVXLCDM]+\\)|\\d+\\)|I{1,3}\\)|IV\\)|V\\)|Conclusions?:))"
    )

    fun reconstructPdfParagraphs(rawText: String): List<String> {
        val initialLines = rawText.split("\n").map { it.trim() }
        val rawLines = mutableListOf<String>()
        for (rawLine in initialLines) {
            if (rawLine.isEmpty()) {
                rawLines.add("")
                continue
            }
            val parts = rawLine.split(inlineSplitPattern)
            for (p in parts) {
                val cleaned = p.trim()
                if (cleaned.isNotEmpty()) {
                    rawLines.add(cleaned)
                }
            }
        }
        val paragraphs = mutableListOf<String>()
        val currentP = StringBuilder()

        for (line in rawLines) {
            if (line.isEmpty()) {
                if (currentP.isNotEmpty()) {
                    paragraphs.add(currentP.toString())
                    currentP.setLength(0)
                }
                continue
            }

            val isListItem = pdfListItemRegex.containsMatchIn(line)
            val isLabel = pdfLabelRegex.containsMatchIn(line) ||
                    line.endsWith(":") ||
                    (line.length in 4..65 && line.uppercase(java.util.Locale.ROOT) == line && line.any { it.isLetter() })

            if (isListItem || isLabel) {
                if (currentP.isNotEmpty()) {
                    paragraphs.add(currentP.toString())
                    currentP.setLength(0)
                }
                paragraphs.add(line)
            } else {
                if (currentP.isNotEmpty()) {
                    val prev = currentP.toString().trimEnd()
                    val endsWithPunctuation = prev.endsWith(".") || prev.endsWith(":") ||
                            prev.endsWith("?") || prev.endsWith("!") || prev.endsWith(";")
                    val startsCapital = line.firstOrNull()?.isUpperCase() == true

                    if (endsWithPunctuation && startsCapital) {
                        paragraphs.add(currentP.toString())
                        currentP.setLength(0)
                        currentP.append(line)
                    } else if (currentP.endsWith("-")) {
                        currentP.deleteCharAt(currentP.length - 1)
                        currentP.append(line)
                    } else {
                        currentP.append(" ").append(line)
                    }
                } else {
                    currentP.append(line)
                }
            }
        }
        if (currentP.isNotEmpty()) {
            paragraphs.add(currentP.toString())
        }
        return paragraphs
    }



    /**

     * Converts a PDF document into an editable Word (.docx) document offline on-device.

     */

    fun convertPdfToWord(pdfFile: File, outputFile: File): Boolean {

        if (!pdfFile.exists()) return false

        var doc: PDDocument? = null

        return try {

            doc = PDDocument.load(pdfFile)

            val stripper = PDFTextStripper().apply { sortByPosition = true }

            val text = stripper.getText(doc) ?: ""

            doc.close()

            doc = null



            val paragraphs = if (text.isNotBlank()) {

                reconstructPdfParagraphs(text)

            } else {

                listOf("[Notice: This PDF contains scanned images or graphical pages without selectable text.]")

            }



            writeDocx(paragraphs, outputFile, pdfFile.nameWithoutExtension)

        } catch (e: Exception) {

            e.printStackTrace()

            false

        } finally {

            try { doc?.close() } catch (_: Exception) {}

        }

    }



    /**

     * Extracts PowerPoint (.pptx or .ppt) presentation slides into an editable Word (.docx) document offline on-device.

     */

    fun convertPptToWord(pptFile: File, outputFile: File): Boolean {

        if (!pptFile.exists()) return false

        return try {

            val bytes = pptFile.readBytes()

            val slides = if (pptFile.name.endsWith(".pptx", ignoreCase = true)) {

                parsePptxSlidesFromBytes(bytes)

            } else {

                parseLegacyPptSlidesFromBytes(bytes)

            }

            if (slides.isEmpty()) return false



            val paragraphs = mutableListOf<String>()

            for ((index, slide) in slides.withIndex()) {

                val slideTitle = slide.title.ifBlank { "Slide ${index + 1}" }

                paragraphs.add("Slide ${index + 1}: $slideTitle")

                for (pt in slide.points) {

                    if (pt.isNotBlank()) paragraphs.add("\u2022 $pt")

                }

                paragraphs.add("")

            }

            writeDocx(paragraphs, outputFile, pptFile.nameWithoutExtension)

        } catch (e: Exception) {

            e.printStackTrace()

            false

        }

    }



    /**
     * Converts a spreadsheet grid into an HTML table with Excel-style styling and print rules.
     */
    fun convertExcelToHtml(title: String, grid: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">")
        sb.append("<style>")
        sb.append("@page { size: landscape; margin: 10mm; }")
        sb.append("html, body { margin:0; padding:16px; font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif; color:#1E293B; background:#FFFFFF; }")
        sb.append("h2 { color:#107C41; margin:0 0 12px 0; font-size:18px; }")
        sb.append("table { border-collapse:collapse; width:100%; font-size:11px; margin-bottom:24px; }")
        sb.append("th, td { border:1px solid #CBD5E1; padding:6px 10px; text-align:left; vertical-align:top; }")
        sb.append("th { background:#F1F5F9; color:#0F172A; font-weight:600; }")
        sb.append("tr:nth-child(even) td { background:#F8FAFC; }")
        sb.append("@media print { body { padding:0; } table { page-break-inside:auto; } tr { page-break-inside:avoid; break-inside:avoid; } }")
        sb.append("</style></head><body>")
        sb.append("<h2>").append(escapeHtml(title)).append("</h2>")
        sb.append("<table>")
        for ((rowIndex, row) in grid.withIndex()) {
            sb.append("<tr>")
            for (cell in row) {
                if (rowIndex == 0) {
                    sb.append("<th>").append(escapeHtml(cell)).append("</th>")
                } else {
                    sb.append("<td>").append(escapeHtml(cell)).append("</td>")
                }
            }
            sb.append("</tr>")
        }
        sb.append("</table></body></html>")
        return sb.toString()
    }

    /**

     * Converts a spreadsheet grid into an offline paginated PDF document with table borders and headers.

     */

    fun convertExcelToPdf(title: String, grid: List<List<String>>, outputFile: File): Boolean {

        if (grid.isEmpty()) return false

        val doc = PdfDocument()

        try {

            val pageWidth = 842  // Landscape A4 width

            val pageHeight = 595 // Landscape A4 height

            val margin = 36f



            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {

                color = Color.parseColor("#107C41")

                textSize = 14f

                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

            }

            val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {

                color = Color.parseColor("#333333")

                textSize = 10f

                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

            }

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {

                color = Color.parseColor("#18181B")

                textSize = 9f

                typeface = Typeface.DEFAULT

            }

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {

                color = Color.parseColor("#D4D4D4")

                style = Paint.Style.STROKE

                strokeWidth = 1f

            }

            val thBgPaint = Paint().apply {

                color = Color.parseColor("#F3F2F1")

                style = Paint.Style.FILL

            }



            val maxCols = grid.maxOfOrNull { it.size } ?: 1

            val effectiveCols = maxCols.coerceIn(1, 12)

            val availableWidth = pageWidth - (margin * 2)

            val colWidth = availableWidth / effectiveCols

            val rowHeight = 22f



            val rowsPerPage = ((pageHeight - (margin * 2) - 40f) / rowHeight).toInt().coerceAtLeast(5)

            val totalPages = (grid.size + rowsPerPage - 1) / rowsPerPage



            var currentRow = 0

            for (pageNum in 1..totalPages) {

                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()

                val page = doc.startPage(pageInfo)

                val canvas = page.canvas



                // Title

                canvas.drawText("$title - Page $pageNum of $totalPages", margin, margin + 14f, headerPaint)



                var y = margin + 30f



                // Draw Table Rows

                val endRow = minOf(currentRow + rowsPerPage, grid.size)

                for (r in currentRow until endRow) {

                    val row = grid[r]

                    val isFirstRow = (r == 0 && pageNum == 1)



                    if (isFirstRow) {

                        canvas.drawRect(margin, y, margin + availableWidth, y + rowHeight, thBgPaint)

                    }



                    for (c in 0 until effectiveCols) {

                        val x = margin + (c * colWidth)

                        canvas.drawRect(x, y, x + colWidth, y + rowHeight, borderPaint)



                        val cellText = if (c < row.size) row[c] else ""

                        if (cellText.isNotEmpty()) {

                            val paint = if (isFirstRow) thPaint else textPaint

                            val clipped = if (cellText.length > 25) cellText.take(22) + "..." else cellText

                            canvas.drawText(clipped, x + 4f, y + 15f, paint)

                        }

                    }

                    y += rowHeight

                }

                currentRow = endRow



                doc.finishPage(page)

            }



            FileOutputStream(outputFile).use { fos ->

                doc.writeTo(fos)

            }

            return outputFile.exists() && outputFile.length() > 0

        } catch (e: Exception) {

            e.printStackTrace()

            return false

        } finally {

            doc.close()

        }

    }



    fun parseXlsxToGrid(bytes: ByteArray): List<List<String>> {
        return try {
            val entries = LinkedHashMap<String, ByteArray>()
            ZipInputStream(bytes.inputStream()).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    if (!e.isDirectory) entries[e.name] = zip.readBytes()
                    e = zip.nextEntry
                }
            }
            val sharedStrings = mutableListOf<String>()
            entries["xl/sharedStrings.xml"]?.let { ssBytes ->
                val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
                val p = factory.newPullParser()
                p.setInput(ssBytes.inputStream(), "UTF-8")
                var ev = p.eventType
                var inSi = false
                var inT = false
                val cur = StringBuilder()
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = p.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "si" -> { inSi = true; cur.setLength(0) }
                            "t" -> if (inSi) inT = true
                        }
                        XmlPullParser.TEXT -> if (inT) cur.append(p.text ?: "")
                        XmlPullParser.END_TAG -> when (tag) {
                            "t" -> inT = false
                            "si" -> { sharedStrings.add(cur.toString()); inSi = false }
                        }
                    }
                    ev = p.next()
                }
            }
            val sheetBytes = entries["xl/worksheets/sheet1.xml"]
                ?: entries.entries.firstOrNull { it.key.startsWith("xl/worksheets/sheet") && it.key.endsWith(".xml") }?.value
                ?: return emptyList()

            val grid = mutableListOf<List<String>>()
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val p = factory.newPullParser()
            p.setInput(sheetBytes.inputStream(), "UTF-8")
            var ev = p.eventType
            var curRow = mutableListOf<String>()
            var curType = ""
            var curColIdx = 0
            var inVal = false
            var inInline = false
            val valBuf = StringBuilder()
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = p.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "row" -> curRow = mutableListOf()
                        "c" -> {
                            curType = p.getAttributeValue(null, "t") ?: ""
                            val ref = p.getAttributeValue(null, "r") ?: ""
                            val colLetters = ref.takeWhile { it.isLetter() }
                            curColIdx = colLetters.fold(0) { acc, ch -> acc * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1
                            while (curColIdx > curRow.size) curRow.add("")
                            valBuf.setLength(0)
                        }
                        "v" -> { inVal = true; valBuf.setLength(0) }
                        "t" -> if (inInline || curType == "inlineStr") { inVal = true }
                        "is" -> inInline = true
                    }
                    XmlPullParser.TEXT -> if (inVal) valBuf.append(p.text ?: "")
                    XmlPullParser.END_TAG -> when (tag) {
                        "v", "t" -> inVal = false
                        "is" -> inInline = false
                        "c" -> {
                            val raw = valBuf.toString()
                            val cellVal = if (curType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            } else raw
                            curRow.add(cellVal)
                        }
                        "row" -> if (curRow.any { it.isNotBlank() }) grid.add(curRow)
                    }
                }
                ev = p.next()
            }
            grid
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun parseCsvToGrid(bytes: ByteArray): List<List<String>> {

        val lines = bytes.toString(Charsets.UTF_8).lines()

        val grid = mutableListOf<List<String>>()

        for (line in lines) {

            if (line.isNotBlank()) {

                grid.add(line.split(",").map { it.trim().trim('"') })

            }

        }

        return grid

    }

}



