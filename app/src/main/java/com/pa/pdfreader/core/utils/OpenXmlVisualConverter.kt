package com.pa.pdfreader.core.utils

import android.util.Base64
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

/**
 * High-Fidelity On-Device OpenXML (.docx & .pptx) Visual HTML Renderer.
 * Parses OpenXML theme colors, styles, numbering, page geometry, tables,
 * positioned shapes, backgrounds, and embedded media into faithful HTML/CSS
 * ready for pixel-accurate PDF printing via AndroidHtmlToPdf.
 */
object OpenXmlVisualConverter {

    // ───────────────────────── Lightweight Namespace-Agnostic XML Tree ─────────────────────────

    private class XmlNode(
        val fullName: String,
        val localName: String,
        val attrs: Map<String, String>
    ) {
        val children = mutableListOf<XmlNode>()
        val text = StringBuilder()

        fun attr(vararg names: String): String? {
            for (n in names) {
                attrs[n]?.let { return it }
                for ((k, v) in attrs) {
                    if (k.substringAfter(':') == n) return v
                }
            }
            return null
        }

        fun child(local: String): XmlNode? = children.firstOrNull { it.localName == local }
        fun children(local: String): List<XmlNode> = children.filter { it.localName == local }

        fun findFirst(local: String): XmlNode? {
            if (localName == local) return this
            for (c in children) {
                val found = c.findFirst(local)
                if (found != null) return found
            }
            return null
        }

        fun collectAll(local: String, out: MutableList<XmlNode> = mutableListOf()): List<XmlNode> {
            if (localName == local) out.add(this)
            for (c in children) c.collectAll(local, out)
            return out
        }
    }

    private fun parseXml(bytes: ByteArray?): XmlNode? {
        if (bytes == null || bytes.isEmpty()) return null
        return try {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(ByteArrayInputStream(bytes), "UTF-8")

            val stack = ArrayDeque<XmlNode>()
            var root: XmlNode? = null
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        val rawName = parser.name ?: ""
                        val local = rawName.substringAfter(':')
                        val attrCount = parser.attributeCount
                        val attrMap: Map<String, String> = if (attrCount > 0) {
                            LinkedHashMap<String, String>(attrCount).apply {
                                for (i in 0 until attrCount) {
                                    put(parser.getAttributeName(i), parser.getAttributeValue(i) ?: "")
                                }
                            }
                        } else {
                            emptyMap()
                        }
                        val node = XmlNode(rawName, local, attrMap)
                        if (stack.isNotEmpty()) {
                            stack.last().children.add(node)
                        } else {
                            root = node
                        }
                        stack.addLast(node)
                    }

                    XmlPullParser.TEXT -> {
                        if (stack.isNotEmpty()) {
                            val t = parser.text
                            if (!t.isNullOrEmpty()) stack.last().text.append(t)
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (stack.isNotEmpty()) stack.removeLast()
                    }
                }
                ev = parser.next()
            }
            root
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    // ───────────────────────── ZIP & Relationship Helpers ─────────────────────────

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        map[entry.name] = zip.readBytes()
                    }
                    entry = zip.nextEntry
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return map
    }

    private fun parseRels(bytes: ByteArray?): Map<String, Pair<String, String>> {
        val out = LinkedHashMap<String, Pair<String, String>>()
        val root = parseXml(bytes) ?: return out
        for (rel in root.children("Relationship")) {
            val id = rel.attr("Id") ?: continue
            val target = rel.attr("Target") ?: continue
            val type = rel.attr("Type") ?: ""
            out[id] = Pair(target, type)
        }
        return out
    }

    private fun resolveZipTarget(baseFolder: String, rawTarget: String): String {
        val clean = rawTarget.replace('\\', '/')
        if (clean.startsWith("/")) return clean.removePrefix("/")
        val parts = if (baseFolder.isEmpty()) mutableListOf() else baseFolder.trim('/').split('/').toMutableList()
        for (seg in clean.split('/')) {
            when (seg) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    private fun buildMediaDataUriMap(entries: Map<String, ByteArray>, prefix: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for ((name, data) in entries) {
            if (name.startsWith(prefix, ignoreCase = true) && data.size <= 8 * 1024 * 1024) {
                val ext = name.substringAfterLast('.', "png").lowercase(Locale.ROOT)
                val mime = when (ext) {
                    "jpg", "jpeg" -> "image/jpeg"
                    "gif" -> "image/gif"
                    "webp" -> "image/webp"
                    "svg" -> "image/svg+xml"
                    "bmp" -> "image/bmp"
                    else -> "image/png"
                }
                val b64 = Base64.encodeToString(data, Base64.NO_WRAP)
                val dataUri = "data:$mime;base64,$b64"
                map[name] = dataUri
                map[name.lowercase(Locale.ROOT)] = dataUri
            }
        }
        return map
    }

    // ───────────────────────── Theme & Color Resolution ─────────────────────────

    private fun parseThemeColors(themeBytes: ByteArray?): Map<String, String> {
        val colors = LinkedHashMap<String, String>()
        val root = parseXml(themeBytes) ?: return colors
        val scheme = root.findFirst("clrScheme") ?: return colors
        for (c in scheme.children) {
            val srgb = c.findFirst("srgbClr")?.attr("val")
            val sys = c.findFirst("sysClr")?.attr("lastClr")
            val hex = (srgb ?: sys)?.takeIf { it.length == 6 }
            if (hex != null) {
                colors[c.localName] = "#${hex.uppercase(Locale.ROOT)}"
            }
        }
        // Standard OpenXML theme aliases
        colors["dk1"]?.let { colors.putIfAbsent("tx1", it) }
        colors["lt1"]?.let { colors.putIfAbsent("bg1", it) }
        colors["dk2"]?.let { colors.putIfAbsent("tx2", it) }
        colors["lt2"]?.let { colors.putIfAbsent("bg2", it) }
        return colors
    }

    private fun resolveDrawingColor(colorParent: XmlNode?, theme: Map<String, String>): String? {
        if (colorParent == null) return null
        val srgb = colorParent.child("srgbClr")
        val scheme = colorParent.child("schemeClr")
        val sys = colorParent.child("sysClr")
        val prst = colorParent.child("prstClr")

        val colorNode = srgb ?: scheme ?: sys ?: prst ?: return null
        val hex: String = when (colorNode.localName) {
            "srgbClr" -> colorNode.attr("val")?.let { "#$it" }
            "schemeClr" -> {
                val key = colorNode.attr("val") ?: ""
                theme[key] ?: when (key) {
                    "tx1", "dk1" -> "#1E293B"
                    "bg1", "lt1" -> "#FFFFFF"
                    "tx2", "dk2" -> "#334155"
                    "bg2", "lt2" -> "#F1F5F9"
                    "accent1" -> "#2563EB"
                    "accent2" -> "#EA580C"
                    "accent3" -> "#64748B"
                    "accent4" -> "#EAB308"
                    "accent5" -> "#0EA5E9"
                    "accent6" -> "#16A34A"
                    "hlink" -> "#2563EB"
                    else -> null
                }
            }
            "sysClr" -> (colorNode.attr("lastClr") ?: colorNode.attr("val"))?.takeIf { it.length == 6 }?.let { "#$it" }
            "prstClr" -> when (colorNode.attr("val")?.lowercase(Locale.ROOT)) {
                "black" -> "#000000"
                "white" -> "#FFFFFF"
                "red" -> "#DC2626"
                "blue" -> "#2563EB"
                "green" -> "#16A34A"
                "gray", "grey" -> "#64748B"
                else -> null
            }
            else -> null
        } ?: return null

        // Parse RGB & apply OpenXML tint/shade/lumMod/lumOff/alpha modifiers
        val cleanHex = hex.removePrefix("#")
        if (cleanHex.length != 6) return hex
        var r = cleanHex.substring(0, 2).toIntOrNull(16) ?: return hex
        var g = cleanHex.substring(2, 4).toIntOrNull(16) ?: return hex
        var b = cleanHex.substring(4, 6).toIntOrNull(16) ?: return hex
        var alpha = 1.0

        for (mod in colorNode.children) {
            val pct = (mod.attr("val")?.toDoubleOrNull() ?: continue) / 100000.0
            when (mod.localName) {
                "alpha" -> alpha = pct.coerceIn(0.0, 1.0)
                "tint" -> {
                    r = (r * pct + 255.0 * (1.0 - pct)).roundToInt().coerceIn(0, 255)
                    g = (g * pct + 255.0 * (1.0 - pct)).roundToInt().coerceIn(0, 255)
                    b = (b * pct + 255.0 * (1.0 - pct)).roundToInt().coerceIn(0, 255)
                }
                "shade" -> {
                    r = (r * pct).roundToInt().coerceIn(0, 255)
                    g = (g * pct).roundToInt().coerceIn(0, 255)
                    b = (b * pct).roundToInt().coerceIn(0, 255)
                }
                "lumMod" -> {
                    r = (r * pct).roundToInt().coerceIn(0, 255)
                    g = (g * pct).roundToInt().coerceIn(0, 255)
                    b = (b * pct).roundToInt().coerceIn(0, 255)
                }
                "lumOff" -> {
                    val delta = (255.0 * pct).roundToInt()
                    r = (r + delta).coerceIn(0, 255)
                    g = (g + delta).coerceIn(0, 255)
                    b = (b + delta).coerceIn(0, 255)
                }
            }
        }

        return if (alpha < 0.995) {
            String.format(Locale.US, "rgba(%d,%d,%d,%.2f)", r, g, b, alpha)
        } else {
            String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        }
    }

    private fun resolveWordThemeColor(themeColor: String?, theme: Map<String, String>): String? {
        if (themeColor.isNullOrBlank()) return null
        val mapped = when (themeColor) {
            "dark1", "text1" -> theme["dk1"] ?: "#0F172A"
            "light1", "background1" -> theme["lt1"] ?: "#FFFFFF"
            "dark2", "text2" -> theme["dk2"] ?: "#334155"
            "light2", "background2" -> theme["lt2"] ?: "#F1F5F9"
            else -> theme[themeColor]
        }
        return mapped
    }

    private fun resolveFillCss(
        container: XmlNode?,
        theme: Map<String, String>,
        rels: Map<String, Pair<String, String>>,
        baseFolder: String,
        mediaMap: Map<String, String>
    ): Pair<String?, String?> {
        // Returns Pair(backgroundCssStyle, backgroundImgDataUri)
        if (container == null) return Pair(null, null)
        if (container.child("noFill") != null) return Pair("background:transparent;", null)

        val solid = container.child("solidFill")
        if (solid != null) {
            val col = resolveDrawingColor(solid, theme)
            if (col != null) return Pair("background:$col;", null)
        }

        val grad = container.child("gradFill")
        if (grad != null) {
            val stops = grad.child("gsLst")?.children("gs").orEmpty()
                .sortedBy { it.attr("pos")?.toIntOrNull() ?: 0 }
                .mapNotNull { gs ->
                    val col = resolveDrawingColor(gs, theme) ?: return@mapNotNull null
                    val pos = ((gs.attr("pos")?.toIntOrNull() ?: 0) / 1000).coerceIn(0, 100)
                    "$col $pos%"
                }
            if (stops.size >= 2) {
                val lin = grad.child("lin")
                val ang = (((lin?.attr("ang")?.toDoubleOrNull() ?: 5400000.0) / 60000.0) + 90.0).roundToInt() % 360
                return Pair("background:linear-gradient(${ang}deg, ${stops.joinToString(", ")});", null)
            } else if (stops.size == 1) {
                val singleCol = stops.first().substringBeforeLast(' ')
                return Pair("background:$singleCol;", null)
            }
        }

        val blip = container.child("blipFill")?.findFirst("blip")
        val rId = blip?.attr("embed", "link")
        if (rId != null) {
            val target = rels[rId]?.first
            if (target != null) {
                val full = resolveZipTarget(baseFolder, target)
                val uri = mediaMap[full] ?: mediaMap[full.lowercase(Locale.ROOT)]
                if (uri != null) return Pair(null, uri)
            }
        }

        return Pair(null, null)
    }

    private fun escapeHtml(text: String): String {
        return text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // PART 1: HIGH-FIDELITY POWERPOINT (.pptx) VISUAL SLIDE ENGINE
    // ═══════════════════════════════════════════════════════════════════════════

    private data class RectEmu(
        val x: Double,
        val y: Double,
        val w: Double,
        val h: Double,
        val rotDeg: Double = 0.0
    )

    private data class PlaceholderDefaults(
        val rect: RectEmu?,
        val defFontSizePt: Double?,
        val defColor: String?,
        val defBold: Boolean?,
        val defAlign: String?,
        val defAnchor: String?
    )

    fun convertPptxToHtml(bytes: ByteArray, title: String): String {
        val entries = readZipEntries(bytes)
        if (entries.isEmpty()) return ""

        val mediaMap = buildMediaDataUriMap(entries, "ppt/media/")

        // Parse primary presentation theme
        val themeEntry = entries.keys.firstOrNull { it.startsWith("ppt/theme/theme") && it.endsWith(".xml") }
        val themeColors = parseThemeColors(themeEntry?.let { entries[it] })

        // Read presentation.xml for exact slide size & true slide order
        val presXml = parseXml(entries["ppt/presentation.xml"])
        val presRels = parseRels(entries["ppt/_rels/presentation.xml.rels"])
        val sldSz = presXml?.findFirst("sldSz")
        val slideCx = sldSz?.attr("cx")?.toDoubleOrNull()?.takeIf { it > 0 } ?: 12192000.0
        val slideCy = sldSz?.attr("cy")?.toDoubleOrNull()?.takeIf { it > 0 } ?: 6858000.0

        val slideW = 1280.0
        val slideH = (slideW * (slideCy / slideCx)).roundToInt().toDouble()
        val emuToPx = slideW / slideCx
        // 1 pt = 12700 EMUs -> exactly 1.3333 px at 96 DPI
        val ptToPx = 12700.0 * emuToPx

        val orderedSlidePaths = mutableListOf<String>()
        val sldIdLst = presXml?.findFirst("sldIdLst")
        if (sldIdLst != null) {
            for (sldId in sldIdLst.children("sldId")) {
                val rId = sldId.attr("id") ?: continue
                val target = presRels[rId]?.first ?: continue
                val resolved = resolveZipTarget("ppt", target)
                if (entries.containsKey(resolved)) {
                    orderedSlidePaths.add(resolved)
                }
            }
        }
        if (orderedSlidePaths.isEmpty()) {
            orderedSlidePaths.addAll(
                entries.keys.filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
                    .sortedBy { it.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: 999 }
            )
        }
        if (orderedSlidePaths.isEmpty()) return ""

        val slidesHtml = StringBuilder()
        orderedSlidePaths.forEachIndexed { idx, slidePath ->
            val slideNode = parseXml(entries[slidePath]) ?: return@forEachIndexed
            val slideFileName = slidePath.substringAfterLast('/')
            val slideFolder = slidePath.substringBeforeLast('/')
            val slideRels = parseRels(entries["$slideFolder/_rels/$slideFileName.rels"])

            // Find linked slideLayout & slideMaster
            val layoutTarget = slideRels.values.firstOrNull { it.second.contains("slideLayout") }?.first
            val layoutPath = layoutTarget?.let { resolveZipTarget(slideFolder, it) }
            val layoutNode = layoutPath?.let { parseXml(entries[it]) }
            val layoutFolder = layoutPath?.substringBeforeLast('/') ?: "ppt/slideLayouts"
            val layoutRels = layoutPath?.let {
                parseRels(entries["$layoutFolder/_rels/${it.substringAfterLast('/')}.rels"])
            } ?: emptyMap()

            val masterTarget = layoutRels.values.firstOrNull { it.second.contains("slideMaster") }?.first
            val masterPath = masterTarget?.let { resolveZipTarget(layoutFolder, it) }
            val masterNode = masterPath?.let { parseXml(entries[it]) }
            val masterFolder = masterPath?.substringBeforeLast('/') ?: "ppt/slideMasters"
            val masterRels = masterPath?.let {
                parseRels(entries["$masterFolder/_rels/${it.substringAfterLast('/')}.rels"])
            } ?: emptyMap()

            val placeholders = LinkedHashMap<String, PlaceholderDefaults>()
            // Apply master clrMap & txStyles (handles dark-background themes cleanly)
            val effectiveTheme = LinkedHashMap(themeColors)
            masterNode?.child("clrMap")?.let { applyClrMap(it, effectiveTheme) }
            layoutNode?.child("clrMapOvr")?.child("overrideClrMapping")?.let { applyClrMap(it, effectiveTheme) }
            slideNode.child("clrMapOvr")?.child("overrideClrMapping")?.let { applyClrMap(it, effectiveTheme) }

            masterNode?.let {
                collectTxStyles(it, effectiveTheme, placeholders)
                collectPlaceholders(it, effectiveTheme, placeholders)
            }
            layoutNode?.let { collectPlaceholders(it, effectiveTheme, placeholders) }

            // Resolve slide background (slide -> layout -> master)
            val bgHtmlAndStyle = resolveSlideBackground(
                slideNode, slideRels, slideFolder,
                layoutNode, layoutRels, layoutFolder,
                masterNode, masterRels, masterFolder,
                effectiveTheme, mediaMap
            )

            slidesHtml.append("<div class=\"slide-card\" style=\"${bgHtmlAndStyle.first}\">\n")
            bgHtmlAndStyle.second?.let { bgImg ->
                slidesHtml.append("<img src=\"$bgImg\" style=\"position:absolute;left:0;top:0;width:100%;height:100%;object-fit:cover;z-index:0;\" />\n")
            }

            // Render non-placeholder background shapes from master & layout first
            val showMasterSp = slideNode.attr("showMasterSp") != "0" && layoutNode?.attr("showMasterSp") != "0"
            if (showMasterSp && masterNode != null) {
                masterNode.findFirst("spTree")?.let { tree ->
                    renderSlideTree(
                        tree, null, masterRels, masterFolder, mediaMap, effectiveTheme,
                        placeholders, emptyMap(), emuToPx, ptToPx, slideW, slideH,
                        skipPlaceholders = true, zBase = 1, out = slidesHtml
                    )
                }
            }
            if (layoutNode != null) {
                layoutNode.findFirst("spTree")?.let { tree ->
                    renderSlideTree(
                        tree, null, layoutRels, layoutFolder, mediaMap, effectiveTheme,
                        placeholders, emptyMap(), emuToPx, ptToPx, slideW, slideH,
                        skipPlaceholders = true, zBase = 2, out = slidesHtml
                    )
                }
            }

            // Render all shapes/images/tables on the actual slide
            slideNode.findFirst("spTree")?.let { tree ->
                renderSlideTree(
                    tree, null, slideRels, slideFolder, mediaMap, effectiveTheme,
                    placeholders, entries, emuToPx, ptToPx, slideW, slideH,
                    skipPlaceholders = false, zBase = 10, out = slidesHtml
                )
            }

            slidesHtml.append("<div class=\"slide-number\">${idx + 1} / ${orderedSlidePaths.size}</div>\n")
            slidesHtml.append("</div>\n")
        }

        return wrapVisualPresentationHtml(title, slidesHtml.toString(), slideW.roundToInt(), slideH.roundToInt())
    }

    private fun resolveSlideBackground(
        slideNode: XmlNode, slideRels: Map<String, Pair<String, String>>, slideFolder: String,
        layoutNode: XmlNode?, layoutRels: Map<String, Pair<String, String>>, layoutFolder: String,
        masterNode: XmlNode?, masterRels: Map<String, Pair<String, String>>, masterFolder: String,
        theme: Map<String, String>, mediaMap: Map<String, String>
    ): Pair<String, String?> {
        val candidates = listOf(
            Triple(slideNode.findFirst("bg"), slideRels, slideFolder),
            Triple(layoutNode?.findFirst("bg"), layoutRels, layoutFolder),
            Triple(masterNode?.findFirst("bg"), masterRels, masterFolder)
        )
        for ((bgNode, rels, folder) in candidates) {
            if (bgNode == null) continue
            val bgPr = bgNode.child("bgPr")
            if (bgPr != null) {
                val (style, img) = resolveFillCss(bgPr, theme, rels, folder, mediaMap)
                if (style != null || img != null) return Pair(style ?: "background:#FFFFFF;", img)
            }
            val bgRef = bgNode.child("bgRef")
            if (bgRef != null) {
                val col = resolveDrawingColor(bgRef, theme)
                if (col != null) return Pair("background:$col;", null)
            }
        }
        return Pair("background:#FFFFFF;", null)
    }

    private fun applyClrMap(clrMapNode: XmlNode, theme: MutableMap<String, String>) {
        val base = LinkedHashMap(theme)
        for ((attrName, targetKey) in clrMapNode.attrs) {
            val cleanAttr = attrName.substringAfter(':')
            base[targetKey]?.let { resolvedHex ->
                theme[cleanAttr] = resolvedHex
            }
        }
    }

    private fun collectTxStyles(
        masterNode: XmlNode,
        theme: Map<String, String>,
        out: MutableMap<String, PlaceholderDefaults>
    ) {
        val txStyles = masterNode.child("txStyles") ?: return
        fun parseLvl1(styleNode: XmlNode?, phType: String) {
            val lvl1 = styleNode?.child("lvl1pPr") ?: return
            val defRPr = lvl1.child("defRPr")
            val algn = lvl1.attr("algn")
            val szPt = defRPr?.attr("sz")?.toDoubleOrNull()?.let { it / 100.0 }
            val bold = defRPr?.attr("b")?.let { it == "1" || it == "true" }
            val col = resolveDrawingColor(defRPr?.child("solidFill"), theme)
            out["type:$phType"] = PlaceholderDefaults(null, szPt, col, bold, algn, null)
        }
        parseLvl1(txStyles.child("titleStyle"), "title")
        parseLvl1(txStyles.child("titleStyle"), "ctrTitle")
        parseLvl1(txStyles.child("bodyStyle"), "body")
        parseLvl1(txStyles.child("otherStyle"), "subTitle")
    }

    private fun collectPlaceholders(
        container: XmlNode,
        theme: Map<String, String>,
        out: MutableMap<String, PlaceholderDefaults>
    ) {
        val tree = container.findFirst("spTree") ?: return
        for (sp in tree.children("sp")) {
            val ph = sp.child("nvSpPr")?.child("nvPr")?.child("ph") ?: continue
            val type = ph.attr("type") ?: "body"
            val idx = ph.attr("idx") ?: ""
            val prev = (if (idx.isNotEmpty()) out["idx:$idx"] else null) ?: out["type:$type"]
            val rect = parseXfrm(sp.child("spPr")?.child("xfrm")) ?: prev?.rect
            val txBody = sp.child("txBody")
            val anchor = txBody?.child("bodyPr")?.attr("anchor") ?: prev?.defAnchor
            val defRPr = txBody?.child("lstStyle")?.child("lvl1pPr")?.child("defRPr")
                ?: txBody?.findFirst("defRPr")
            val algn = txBody?.child("lstStyle")?.child("lvl1pPr")?.attr("algn") ?: prev?.defAlign
            val szPt = defRPr?.attr("sz")?.toDoubleOrNull()?.let { it / 100.0 } ?: prev?.defFontSizePt
            val bold = defRPr?.attr("b")?.let { it == "1" || it == "true" } ?: prev?.defBold
            val col = resolveDrawingColor(defRPr?.child("solidFill"), theme) ?: prev?.defColor
            val def = PlaceholderDefaults(rect, szPt, col, bold, algn, anchor)
            if (idx.isNotEmpty()) out["idx:$idx"] = def
            out["type:$type"] = def
        }
    }

    private fun parseXfrm(xfrm: XmlNode?): RectEmu? {
        if (xfrm == null) return null
        val off = xfrm.child("off") ?: return null
        val ext = xfrm.child("ext") ?: return null
        val x = off.attr("x")?.toDoubleOrNull() ?: return null
        val y = off.attr("y")?.toDoubleOrNull() ?: return null
        val w = ext.attr("cx")?.toDoubleOrNull() ?: return null
        val h = ext.attr("cy")?.toDoubleOrNull() ?: return null
        val rot = (xfrm.attr("rot")?.toDoubleOrNull() ?: 0.0) / 60000.0
        return RectEmu(x, y, w, h, rot)
    }

    private fun transformRect(rect: RectEmu, groupTransform: ((RectEmu) -> RectEmu)?): RectEmu {
        return if (groupTransform != null) groupTransform(rect) else rect
    }

    private fun renderSlideTree(
        tree: XmlNode,
        groupTransform: ((RectEmu) -> RectEmu)?,
        rels: Map<String, Pair<String, String>>,
        baseFolder: String,
        mediaMap: Map<String, String>,
        theme: Map<String, String>,
        placeholders: Map<String, PlaceholderDefaults>,
        allEntries: Map<String, ByteArray>,
        emuToPx: Double,
        ptToPx: Double,
        slideW: Double,
        slideH: Double,
        skipPlaceholders: Boolean,
        zBase: Int,
        out: StringBuilder
    ) {
        var zCounter = zBase
        for (child in tree.children) {
            when (child.localName) {
                "grpSp" -> {
                    val xfrm = child.child("grpSpPr")?.child("xfrm")
                    val off = xfrm?.child("off")
                    val ext = xfrm?.child("ext")
                    val chOff = xfrm?.child("chOff")
                    val chExt = xfrm?.child("chExt")

                    val gx = off?.attr("x")?.toDoubleOrNull() ?: 0.0
                    val gy = off?.attr("y")?.toDoubleOrNull() ?: 0.0
                    val gw = ext?.attr("cx")?.toDoubleOrNull() ?: 1.0
                    val gh = ext?.attr("cy")?.toDoubleOrNull() ?: 1.0
                    val cx0 = chOff?.attr("x")?.toDoubleOrNull() ?: gx
                    val cy0 = chOff?.attr("y")?.toDoubleOrNull() ?: gy
                    val cw = chExt?.attr("cx")?.toDoubleOrNull()?.takeIf { it > 0 } ?: gw
                    val ch = chExt?.attr("cy")?.toDoubleOrNull()?.takeIf { it > 0 } ?: gh

                    val sx = gw / cw
                    val sy = gh / ch
                    val nextTransform: (RectEmu) -> RectEmu = { r ->
                        val local = RectEmu(
                            gx + (r.x - cx0) * sx,
                            gy + (r.y - cy0) * sy,
                            r.w * sx,
                            r.h * sy,
                            r.rotDeg
                        )
                        transformRect(local, groupTransform)
                    }
                    renderSlideTree(
                        child, nextTransform, rels, baseFolder, mediaMap, theme,
                        placeholders, allEntries, emuToPx, ptToPx, slideW, slideH,
                        skipPlaceholders, zCounter++, out
                    )
                }

                "pic" -> {
                    val isPh = child.child("nvPicPr")?.child("nvPr")?.child("ph") != null
                    if (skipPlaceholders && isPh) continue
                    val rectRaw = parseXfrm(child.child("spPr")?.child("xfrm")) ?: continue
                    val rect = transformRect(rectRaw, groupTransform)
                    val rId = child.child("blipFill")?.findFirst("blip")?.attr("embed", "link") ?: continue
                    val target = rels[rId]?.first ?: continue
                    val fullPath = resolveZipTarget(baseFolder, target)
                    val uri = mediaMap[fullPath] ?: mediaMap[fullPath.lowercase(Locale.ROOT)] ?: continue

                    val l = (rect.x * emuToPx).coerceIn(-slideW, slideW * 2)
                    val t = (rect.y * emuToPx).coerceIn(-slideH, slideH * 2)
                    val w = (rect.w * emuToPx).coerceAtLeast(2.0)
                    val h = (rect.h * emuToPx).coerceAtLeast(2.0)
                    val rot = if (rect.rotDeg != 0.0) "transform:rotate(${String.format(Locale.US, "%.1f", rect.rotDeg)}deg);" else ""
                    out.append(
                        String.format(
                            Locale.US,
                            "<img src=\"%s\" style=\"position:absolute;left:%.1fpx;top:%.1fpx;width:%.1fpx;height:%.1fpx;object-fit:fill;%sz-index:%d;\" />\n",
                            uri, l, t, w, h, rot, zCounter++
                        )
                    )
                }

                "sp" -> {
                    val ph = child.child("nvSpPr")?.child("nvPr")?.child("ph")
                    if (skipPlaceholders && ph != null) continue

                    val phType = ph?.attr("type") ?: ""
                    val phIdx = ph?.attr("idx") ?: ""
                    val phDef = (if (phIdx.isNotEmpty()) placeholders["idx:$phIdx"] else null)
                        ?: (if (phType.isNotEmpty()) placeholders["type:$phType"] else null)

                    val spPr = child.child("spPr")
                    val rectRaw = parseXfrm(spPr?.child("xfrm")) ?: phDef?.rect ?: continue
                    val rect = transformRect(rectRaw, groupTransform)
                    if (rect.w <= 0 || rect.h <= 0) continue

                    val l = rect.x * emuToPx
                    val t = rect.y * emuToPx
                    val w = rect.w * emuToPx
                    val h = rect.h * emuToPx

                    // Shape fill + fallback <p:style><a:fillRef>
                    val (explicitFill, fillImg) = resolveFillCss(spPr, theme, rels, baseFolder, mediaMap)
                    val styleFill = if (explicitFill == null && fillImg == null) {
                        val ref = child.child("style")?.child("fillRef")
                        val refIdx = ref?.attr("idx")?.toIntOrNull() ?: 0
                        if (refIdx > 0) resolveDrawingColor(ref, theme)?.let { "background:$it;" } else null
                    } else explicitFill

                    // Shape border
                    val ln = spPr?.child("ln")
                    val borderCss = if (ln != null && ln.child("noFill") == null) {
                        val bCol = resolveDrawingColor(ln.child("solidFill"), theme)
                        val bW = ((ln.attr("w")?.toDoubleOrNull() ?: 12700.0) * emuToPx).coerceIn(0.75, 8.0)
                        if (bCol != null) String.format(Locale.US, "border:%.1fpx solid %s;", bW, bCol) else ""
                    } else ""

                    val geom = spPr?.child("prstGeom")?.attr("prst") ?: "rect"
                    val radiusCss = when (geom) {
                        "ellipse" -> "border-radius:50%;"
                        "roundRect", "snip1Rect", "round1Rect", "round2SameRect" -> "border-radius:8px;"
                        else -> ""
                    }
                    val rotCss = if (rect.rotDeg != 0.0) String.format(Locale.US, "transform:rotate(%.1fdeg);", rect.rotDeg) else ""

                    // Text body properties
                    val txBody = child.child("txBody")
                    val bodyPr = txBody?.child("bodyPr")
                    val anchor = bodyPr?.attr("anchor") ?: phDef?.defAnchor ?: "t"
                    val justify = when (anchor) {
                        "ctr" -> "center"
                        "b" -> "flex-end"
                        else -> "flex-start"
                    }
                    val padL = ((bodyPr?.attr("lIns")?.toDoubleOrNull() ?: 91440.0) * emuToPx).coerceIn(2.0, 28.0)
                    val padR = ((bodyPr?.attr("rIns")?.toDoubleOrNull() ?: 91440.0) * emuToPx).coerceIn(2.0, 28.0)
                    val padT = ((bodyPr?.attr("tIns")?.toDoubleOrNull() ?: 45720.0) * emuToPx).coerceIn(1.0, 24.0)
                    val padB = ((bodyPr?.attr("bIns")?.toDoubleOrNull() ?: 45720.0) * emuToPx).coerceIn(1.0, 24.0)

                    val defaultPt = when {
                        phDef?.defFontSizePt != null -> phDef.defFontSizePt
                        phType == "title" || phType == "ctrTitle" -> 32.0
                        phType == "subTitle" -> 20.0
                        else -> 14.0
                    }
                    val isTitlePh = phType == "title" || phType == "ctrTitle" || phType == "subTitle"
                    val isBodyPh = ph != null && !isTitlePh

                    val innerHtml = renderSlideTxBody(
                        txBody, theme, ptToPx, defaultPt,
                        phDef?.defColor, phDef?.defBold ?: (phType == "title" || phType == "ctrTitle"),
                        phDef?.defAlign, allowDefaultBullets = isBodyPh
                    )

                    if (styleFill != null || fillImg != null || borderCss.isNotEmpty() || innerHtml.isNotBlank()) {
                        out.append(
                            String.format(
                                Locale.US,
                                "<div style=\"position:absolute;left:%.1fpx;top:%.1fpx;width:%.1fpx;height:%.1fpx;box-sizing:border-box;display:flex;flex-direction:column;justify-content:%s;padding:%.1fpx %.1fpx %.1fpx %.1fpx;%s%s%s%sz-index:%d;overflow:visible;\">\n",
                                l, t, w, h, justify, padT, padR, padB, padL,
                                styleFill ?: "", borderCss, radiusCss, rotCss, zCounter++
                            )
                        )
                        fillImg?.let { imgUri ->
                            out.append("<img src=\"$imgUri\" style=\"position:absolute;inset:0;width:100%;height:100%;object-fit:cover;z-index:-1;\" />")
                        }
                        out.append(innerHtml)
                        out.append("</div>\n")
                    }
                }

                "graphicFrame" -> {
                    val rectRaw = parseXfrm(child.child("xfrm")) ?: continue
                    val rect = transformRect(rectRaw, groupTransform)
                    val l = rect.x * emuToPx
                    val t = rect.y * emuToPx
                    val w = rect.w * emuToPx
                    val h = rect.h * emuToPx

                    val tbl = child.findFirst("tbl")
                    if (tbl != null) {
                        out.append(
                            String.format(
                                Locale.US,
                                "<div style=\"position:absolute;left:%.1fpx;top:%.1fpx;width:%.1fpx;height:%.1fpx;z-index:%d;overflow:visible;\">\n",
                                l, t, w, h, zCounter++
                            )
                        )
                        out.append(renderSlideTable(tbl, theme, emuToPx, ptToPx))
                        out.append("</div>\n")
                    } else {
                        // Chart / SmartArt diagram fallback within exact positioned frame
                        val relIds = child.findFirst("relIds")
                        val dataRid = relIds?.attr("dm") ?: child.findFirst("chart")?.attr("id")
                        val target = dataRid?.let { rels[it]?.first }
                        val resolved = target?.let { resolveZipTarget(baseFolder, it) }
                        val relXml = resolved?.let { parseXml(allEntries[it]) }
                        if (relXml != null) {
                            val labels = relXml.collectAll("t")
                                .map { it.text.toString().trim() }
                                .filter { it.isNotEmpty() }
                                .distinct()
                                .take(24)
                            if (labels.isNotEmpty()) {
                                out.append(
                                    String.format(
                                        Locale.US,
                                        "<div style=\"position:absolute;left:%.1fpx;top:%.1fpx;width:%.1fpx;height:%.1fpx;background:rgba(248,250,252,0.92);border:1px solid #CBD5E1;border-radius:8px;padding:12px;box-sizing:border-box;z-index:%d;overflow:hidden;display:flex;flex-wrap:wrap;gap:6px;align-content:flex-start;\">\n",
                                        l, t, w, h, zCounter++
                                    )
                                )
                                for (lbl in labels) {
                                    out.append("<span style=\"background:#EFF6FF;border:1px solid #BFDBFE;color:#1E3A8A;padding:4px 8px;border-radius:4px;font-size:11px;font-weight:600;\">${escapeHtml(lbl)}</span>")
                                }
                                out.append("</div>\n")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun renderSlideTxBody(
        txBody: XmlNode?,
        theme: Map<String, String>,
        ptToPx: Double,
        defaultPt: Double,
        defaultColor: String?,
        defaultBold: Boolean,
        defaultAlign: String?,
        allowDefaultBullets: Boolean
    ): String {
        if (txBody == null) return ""
        val sb = StringBuilder()
        var autoNumCounter = 1
        for (p in txBody.children("p")) {
            val pPr = p.child("pPr")
            val algn = when (pPr?.attr("algn")?.lowercase(Locale.ROOT) ?: defaultAlign ?: "l") {
                "ctr" -> "center"
                "r" -> "right"
                "just" -> "justify"
                else -> "left"
            }
            val lvl = pPr?.attr("lvl")?.toIntOrNull() ?: 0
            val indentPx = (lvl * 16)

            val buNone = pPr?.child("buNone") != null
            val buChar = pPr?.child("buChar")?.attr("char")
            val buAutoNum = pPr?.child("buAutoNum") != null

            val pDefRPr = pPr?.child("defRPr")
            val pDefSz = pDefRPr?.attr("sz")?.toDoubleOrNull()?.let { it / 100.0 } ?: defaultPt
            val pDefColor = resolveDrawingColor(pDefRPr?.child("solidFill"), theme) ?: defaultColor ?: "#0F172A"
            val pDefBold = pDefRPr?.attr("b")?.let { it == "1" || it == "true" } ?: defaultBold

            val runsHtml = StringBuilder()
            var hasVisibleRun = false
            for (elem in p.children) {
                when (elem.localName) {
                    "r", "fld" -> {
                        val txt = elem.child("t")?.text?.toString() ?: continue
                        if (txt.isEmpty()) continue
                        hasVisibleRun = true
                        val rPr = elem.child("rPr")
                        val rBold = rPr?.attr("b")?.let { it == "1" || it == "true" } ?: pDefBold
                        val rItalic = rPr?.attr("i")?.let { it == "1" || it == "true" } ?: false
                        val rUnderline = rPr?.attr("u")?.let { it.isNotEmpty() && it != "none" } ?: false
                        val rSzPt = rPr?.attr("sz")?.toDoubleOrNull()?.let { it / 100.0 } ?: pDefSz
                        val rSzPx = (rSzPt * ptToPx).coerceIn(8.0, 96.0)
                        val rCol = resolveDrawingColor(rPr?.child("solidFill"), theme) ?: pDefColor
                        val rFont = rPr?.child("latin")?.attr("typeface")?.takeIf { !it.startsWith("+") }

                        val css = StringBuilder()
                        css.append(String.format(Locale.US, "font-size:%.1fpx;color:%s;", rSzPx, rCol))
                        if (rBold) css.append("font-weight:700;")
                        if (rItalic) css.append("font-style:italic;")
                        if (rUnderline) css.append("text-decoration:underline;")
                        if (rFont != null) css.append("font-family:'${escapeHtml(rFont)}',sans-serif;")

                        runsHtml.append("<span style=\"$css\">${escapeHtml(txt)}</span>")
                    }

                    "br" -> {
                        hasVisibleRun = true
                        runsHtml.append("<br/>")
                    }
                }
            }

            if (!hasVisibleRun) {
                sb.append("<div style=\"height:6px;\"></div>")
                continue
            }

            val bulletPrefix = when {
                buNone -> ""
                buAutoNum -> "<span style=\"font-weight:600;margin-right:5px;\">${autoNumCounter++}.</span>"
                buChar != null -> "<span style=\"margin-right:6px;\">${escapeHtml(buChar)}</span>"
                allowDefaultBullets -> "<span style=\"margin-right:6px;\">•</span>"
                else -> ""
            }
            val pFontPx = (pDefSz * ptToPx).coerceIn(8.0, 96.0)
            sb.append(
                String.format(
                    Locale.US,
                    "<p style=\"margin:2px 0;padding-left:%dpx;text-align:%s;line-height:1.25;font-size:%.1fpx;color:%s;word-wrap:break-word;\">%s%s</p>",
                    indentPx, algn, pFontPx, pDefColor, bulletPrefix, runsHtml.toString()
                )
            )
        }
        return sb.toString()
    }

    private fun renderSlideTable(
        tbl: XmlNode,
        theme: Map<String, String>,
        emuToPx: Double,
        ptToPx: Double
    ): String {
        val sb = StringBuilder()
        sb.append("<table style=\"width:100%;height:100%;border-collapse:collapse;table-layout:fixed;\">")

        val cols = tbl.child("tblGrid")?.children("gridCol").orEmpty()
        val totalColW = cols.sumOf { it.attr("w")?.toDoubleOrNull() ?: 0.0 }
        if (cols.isNotEmpty() && totalColW > 0) {
            sb.append("<colgroup>")
            for (c in cols) {
                val cw = c.attr("w")?.toDoubleOrNull() ?: 0.0
                val pct = (cw * 100.0 / totalColW).coerceIn(2.0, 100.0)
                sb.append(String.format(Locale.US, "<col style=\"width:%.1f%%;\"/>", pct))
            }
            sb.append("</colgroup>")
        }

        for ((rIdx, tr) in tbl.children("tr").withIndex()) {
            val rowH = ((tr.attr("h")?.toDoubleOrNull() ?: 0.0) * emuToPx).coerceAtLeast(18.0)
            sb.append(String.format(Locale.US, "<tr style=\"height:%.1fpx;\">", rowH))
            for (tc in tr.children("tc")) {
                if (tc.attr("hMerge") == "1" || tc.attr("vMerge") == "1") continue
                val colSpan = tc.attr("gridSpan")?.toIntOrNull() ?: 1
                val rowSpan = tc.attr("rowSpan")?.toIntOrNull() ?: 1
                val tcPr = tc.child("tcPr")
                val fill = resolveDrawingColor(tcPr?.child("solidFill"), theme)
                    ?: if (rIdx == 0) "#E2E8F0" else if (rIdx % 2 == 1) "#FFFFFF" else "#F8FAFC"

                val anchor = when (tcPr?.attr("anchor")) {
                    "ctr" -> "middle"
                    "b" -> "bottom"
                    else -> "top"
                }

                val attrs = StringBuilder()
                if (colSpan > 1) attrs.append(" colspan=\"$colSpan\"")
                if (rowSpan > 1) attrs.append(" rowspan=\"$rowSpan\"")

                val cellHtml = renderSlideTxBody(
                    tc.child("txBody"), theme, ptToPx,
                    defaultPt = 11.0, defaultColor = "#0F172A",
                    defaultBold = (rIdx == 0), defaultAlign = "l",
                    allowDefaultBullets = false
                )
                sb.append("<td$attrs style=\"border:1px solid #CBD5E1;background:$fill;padding:4px 6px;vertical-align:$anchor;\">$cellHtml</td>")
            }
            sb.append("</tr>")
        }
        sb.append("</table>")
        return sb.toString()
    }

    private fun wrapVisualPresentationHtml(title: String, slidesHtml: String, slideW: Int, slideH: Int): String {
        return """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=${slideW}, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>${escapeHtml(title)}</title>
<style>
  @page {
    size: ${slideW}px ${slideH}px;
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
    background: #FFFFFF;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;
  }
  .slide-card {
    width: ${slideW}px;
    height: ${slideH}px;
    min-height: ${slideH}px;
    max-height: ${slideH}px;
    position: relative;
    overflow: hidden;
    page-break-after: always;
    break-after: page;
    page-break-inside: avoid;
    break-inside: avoid;
    box-sizing: border-box;
  }
  .slide-number {
    position: absolute;
    bottom: 8px;
    right: 12px;
    font-size: 11px;
    color: rgba(100, 116, 139, 0.85);
    font-weight: 600;
    z-index: 999;
  }
</style>
</head>
<body>
$slidesHtml
</body>
</html>"""
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // PART 2: HIGH-FIDELITY WORD (.docx) VISUAL ENGINE
    // ═══════════════════════════════════════════════════════════════════════════

    private data class WordRunStyle(
        var fontFamily: String? = null,
        var fontSizePt: Double? = null,
        var bold: Boolean? = null,
        var italic: Boolean? = null,
        var underline: Boolean? = null,
        var strike: Boolean? = null,
        var color: String? = null,
        var highlight: String? = null,
        var vertAlign: String? = null
    )

    private data class WordParaStyle(
        var align: String? = null,
        var spaceBeforePt: Double? = null,
        var spaceAfterPt: Double? = null,
        var lineHeight: Double? = null,
        var indLeftPt: Double? = null,
        var indRightPt: Double? = null,
        var firstLinePt: Double? = null,
        var shdFill: String? = null,
        var bottomBorder: String? = null,
        var run: WordRunStyle = WordRunStyle()
    )

    private data class WordListLevel(
        val numFmt: String,
        val lvlText: String,
        val indLeftPt: Double,
        val hangingPt: Double
    )

    private data class ParsedTableCell(
        val html: String,
        val colSpan: Int,
        val vMergeVal: String?,
        val vMergePresent: Boolean,
        val styleAttr: String
    )

    fun convertDocxToHtml(bytes: ByteArray, title: String): String {
        val entries = readZipEntries(bytes)
        val docBytes = entries["word/document.xml"] ?: return ""

        val docNode = parseXml(docBytes) ?: return ""
        val docRels = parseRels(entries["word/_rels/document.xml.rels"])
        val mediaMap = buildMediaDataUriMap(entries, "word/media/")

        val themeEntry = entries.keys.firstOrNull { it.startsWith("word/theme/theme") && it.endsWith(".xml") }
        val themeColors = parseThemeColors(themeEntry?.let { entries[it] })

        val (defaultParaStyle, stylesMap) = parseWordStyles(entries["word/styles.xml"], themeColors)
        val numberingMap = parseWordNumbering(entries["word/numbering.xml"])
        val listCounters = LinkedHashMap<Pair<String, Int>, Int>()

        val body = docNode.child("body") ?: return ""

        // Page geometry & margins from sectPr
        val sectPr = body.child("sectPr")
        val pgSz = sectPr?.child("pgSz")
        val pgWTwips = pgSz?.attr("w")?.toDoubleOrNull() ?: 11906.0
        val pgHTwips = pgSz?.attr("h")?.toDoubleOrNull() ?: 16838.0
        val pgMar = sectPr?.child("pgMar")
        val marTopPt = ((pgMar?.attr("top")?.toDoubleOrNull() ?: 1440.0) / 20.0).coerceIn(18.0, 120.0)
        val marRightPt = ((pgMar?.attr("right")?.toDoubleOrNull() ?: 1440.0) / 20.0).coerceIn(18.0, 120.0)
        val marBottomPt = ((pgMar?.attr("bottom")?.toDoubleOrNull() ?: 1440.0) / 20.0).coerceIn(18.0, 120.0)
        val marLeftPt = ((pgMar?.attr("left")?.toDoubleOrNull() ?: 1440.0) / 20.0).coerceIn(18.0, 120.0)
        val isDocLandscape = pgSz?.attr("orient") == "landscape" || pgWTwips > pgHTwips

        val bodyHtml = StringBuilder()
        fun emitBodyNode(node: XmlNode) {
            when (node.localName) {
                "p" -> bodyHtml.append(
                    renderWordParagraph(
                        node, docRels, mediaMap, themeColors, stylesMap, defaultParaStyle,
                        numberingMap, listCounters, inTableCell = false
                    )
                )

                "tbl" -> bodyHtml.append(
                    renderWordTable(
                        node, docRels, mediaMap, themeColors, stylesMap, defaultParaStyle,
                        numberingMap, listCounters
                    )
                )

                "sdt" -> node.child("sdtContent")?.children?.forEach { emitBodyNode(it) }
                "ins" -> node.children.forEach { emitBodyNode(it) }
            }
        }
        for (elem in body.children) {
            emitBodyNode(elem)
        }

        return wrapVisualWordHtml(title, bodyHtml.toString(), marTopPt, marRightPt, marBottomPt, marLeftPt, isDocLandscape)
    }

    private fun parseWordStyles(
        stylesBytes: ByteArray?,
        theme: Map<String, String>
    ): Pair<WordParaStyle, Map<String, WordParaStyle>> {
        val defStyle = WordParaStyle(
            align = "left",
            spaceBeforePt = 0.0,
            spaceAfterPt = 6.0,
            lineHeight = 1.35,
            run = WordRunStyle(fontSizePt = 11.0, color = "#1E293B")
        )
        val rawMap = LinkedHashMap<String, Pair<String?, WordParaStyle>>()
        val root = parseXml(stylesBytes) ?: return Pair(defStyle, emptyMap())

        // docDefaults
        root.child("docDefaults")?.let { dd ->
            dd.child("pPrDefault")?.child("pPr")?.let { applyPPr(it, defStyle, theme) }
            dd.child("rPrDefault")?.child("rPr")?.let { applyRPr(it, defStyle.run, theme) }
        }

        for (st in root.children("style")) {
            val id = st.attr("styleId") ?: continue
            val basedOn = st.child("basedOn")?.attr("val")
            val ps = WordParaStyle()
            st.child("pPr")?.let { applyPPr(it, ps, theme) }
            st.child("rPr")?.let { applyRPr(it, ps.run, theme) }
            rawMap[id] = Pair(basedOn, ps)
        }

        val resolved = LinkedHashMap<String, WordParaStyle>()
        fun resolveStyle(id: String, depth: Int): WordParaStyle {
            resolved[id]?.let { return it }
            val entry = rawMap[id] ?: return defStyle
            val parent = if (entry.first != null && depth < 8) resolveStyle(entry.first!!, depth + 1) else defStyle
            val merged = mergeParaStyles(parent, entry.second)
            resolved[id] = merged
            return merged
        }
        for (id in rawMap.keys) resolveStyle(id, 0)

        return Pair(defStyle, resolved)
    }

    private fun mergeParaStyles(base: WordParaStyle, over: WordParaStyle): WordParaStyle {
        return WordParaStyle(
            align = over.align ?: base.align,
            spaceBeforePt = over.spaceBeforePt ?: base.spaceBeforePt,
            spaceAfterPt = over.spaceAfterPt ?: base.spaceAfterPt,
            lineHeight = over.lineHeight ?: base.lineHeight,
            indLeftPt = over.indLeftPt ?: base.indLeftPt,
            indRightPt = over.indRightPt ?: base.indRightPt,
            firstLinePt = over.firstLinePt ?: base.firstLinePt,
            shdFill = over.shdFill ?: base.shdFill,
            bottomBorder = over.bottomBorder ?: base.bottomBorder,
            run = mergeRunStyles(base.run, over.run)
        )
    }

    private fun mergeRunStyles(base: WordRunStyle, over: WordRunStyle): WordRunStyle {
        return WordRunStyle(
            fontFamily = over.fontFamily ?: base.fontFamily,
            fontSizePt = over.fontSizePt ?: base.fontSizePt,
            bold = over.bold ?: base.bold,
            italic = over.italic ?: base.italic,
            underline = over.underline ?: base.underline,
            strike = over.strike ?: base.strike,
            color = over.color ?: base.color,
            highlight = over.highlight ?: base.highlight,
            vertAlign = over.vertAlign ?: base.vertAlign
        )
    }

    private fun applyPPr(pPr: XmlNode, target: WordParaStyle, theme: Map<String, String>) {
        pPr.child("jc")?.attr("val")?.let { v ->
            target.align = when (v.lowercase(Locale.ROOT)) {
                "center" -> "center"
                "right", "end" -> "right"
                "both", "justify" -> "justify"
                else -> "left"
            }
        }
        pPr.child("spacing")?.let { sp ->
            sp.attr("before")?.toDoubleOrNull()?.let { target.spaceBeforePt = (it / 20.0).coerceIn(0.0, 72.0) }
            sp.attr("after")?.toDoubleOrNull()?.let { target.spaceAfterPt = (it / 20.0).coerceIn(0.0, 72.0) }
            val lineRule = sp.attr("lineRule")
            sp.attr("line")?.toDoubleOrNull()?.let { l ->
                if (lineRule == null || lineRule == "auto") {
                    target.lineHeight = (l / 240.0).coerceIn(1.0, 2.5)
                }
            }
        }
        pPr.child("ind")?.let { ind ->
            (ind.attr("left") ?: ind.attr("start"))?.toDoubleOrNull()?.let { target.indLeftPt = it / 20.0 }
            (ind.attr("right") ?: ind.attr("end"))?.toDoubleOrNull()?.let { target.indRightPt = it / 20.0 }
            ind.attr("firstLine")?.toDoubleOrNull()?.let { target.firstLinePt = it / 20.0 }
            ind.attr("hanging")?.toDoubleOrNull()?.let { target.firstLinePt = -(it / 20.0) }
        }
        pPr.child("shd")?.let { shd ->
            val fill = shd.attr("fill")?.takeIf { it.length == 6 && !it.equals("auto", ignoreCase = true) }
                ?: resolveWordThemeColor(shd.attr("themeFill"), theme)?.removePrefix("#")
            if (fill != null) target.shdFill = "#$fill"
        }
        pPr.child("pBdr")?.child("bottom")?.let { b ->
            val bVal = b.attr("val")
            if (bVal != null && bVal != "none" && bVal != "nil") {
                val bCol = b.attr("color")?.takeIf { it.length == 6 && it != "auto" }?.let { "#$it" } ?: "#94A3B8"
                target.bottomBorder = "1px solid $bCol"
            }
        }
    }

    private fun parseToggle(node: XmlNode): Boolean {
        val v = node.attr("val") ?: return true
        return v != "0" && !v.equals("false", ignoreCase = true) && !v.equals("none", ignoreCase = true)
    }

    private fun applyRPr(rPr: XmlNode, target: WordRunStyle, theme: Map<String, String>) {
        rPr.child("rFonts")?.attr("ascii", "hAnsi")?.let { target.fontFamily = it }
        rPr.child("sz")?.attr("val")?.toDoubleOrNull()?.let { target.fontSizePt = (it / 2.0).coerceIn(6.0, 72.0) }
        rPr.child("b")?.let { target.bold = parseToggle(it) }
        rPr.child("i")?.let { target.italic = parseToggle(it) }
        rPr.child("u")?.let { target.underline = parseToggle(it) }
        rPr.child("strike")?.let { target.strike = parseToggle(it) }
        rPr.child("color")?.let { col ->
            val explicit = col.attr("val")?.takeIf { it.length == 6 && !it.equals("auto", ignoreCase = true) }?.let { "#$it" }
            target.color = explicit ?: resolveWordThemeColor(col.attr("themeColor"), theme)
        }
        rPr.child("highlight")?.attr("val")?.let { hl ->
            target.highlight = when (hl.lowercase(Locale.ROOT)) {
                "yellow" -> "#FEF08A"
                "green" -> "#BBF7D0"
                "cyan" -> "#A5F3FC"
                "magenta" -> "#F5D0FE"
                "blue" -> "#BFDBFE"
                "red" -> "#FECACA"
                "lightgray", "lightGray" -> "#E2E8F0"
                else -> null
            }
        }
        rPr.child("vertAlign")?.attr("val")?.let { target.vertAlign = it }
    }

    private fun parseWordNumbering(bytes: ByteArray?): Map<String, Map<Int, WordListLevel>> {
        val root = parseXml(bytes) ?: return emptyMap()
        val abstractMap = LinkedHashMap<String, Map<Int, WordListLevel>>()
        for (abs in root.children("abstractNum")) {
            val absId = abs.attr("abstractNumId") ?: continue
            val lvls = LinkedHashMap<Int, WordListLevel>()
            for (lvl in abs.children("lvl")) {
                val ilvl = lvl.attr("ilvl")?.toIntOrNull() ?: continue
                val numFmt = lvl.child("numFmt")?.attr("val") ?: "bullet"
                val lvlText = lvl.child("lvlText")?.attr("val") ?: "•"
                val ind = lvl.child("pPr")?.child("ind")
                val leftPt = (ind?.attr("left")?.toDoubleOrNull() ?: ((ilvl + 1) * 360.0)) / 20.0
                val hangingPt = (ind?.attr("hanging")?.toDoubleOrNull() ?: 360.0) / 20.0
                lvls[ilvl] = WordListLevel(numFmt, lvlText, leftPt, hangingPt)
            }
            abstractMap[absId] = lvls
        }

        val numMap = LinkedHashMap<String, Map<Int, WordListLevel>>()
        for (num in root.children("num")) {
            val numId = num.attr("numId") ?: continue
            val absId = num.child("abstractNumId")?.attr("val") ?: continue
            abstractMap[absId]?.let { numMap[numId] = it }
        }
        return numMap
    }

    private fun formatListMarker(level: WordListLevel, count: Int): String {
        return when (level.numFmt) {
            "bullet" -> when {
                level.lvlText.isBlank() || level.lvlText == "\uF0B7" || level.lvlText == "\uF0A7" -> "•"
                level.lvlText == "o" || level.lvlText == "\uF06F" -> "◦"
                else -> level.lvlText.first().toString()
            }
            "decimal" -> "$count."
            "lowerLetter" -> "${('a' + ((count - 1) % 26))})"
            "upperLetter" -> "${('A' + ((count - 1) % 26))}."
            "lowerRoman" -> "${toRoman(count).lowercase(Locale.ROOT)}."
            "upperRoman" -> "${toRoman(count)}."
            else -> "•"
        }
    }

    private fun toRoman(num: Int): String {
        val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val romans = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var n = num.coerceIn(1, 3999)
        val sb = StringBuilder()
        for (i in values.indices) {
            while (n >= values[i]) {
                sb.append(romans[i])
                n -= values[i]
            }
        }
        return sb.toString()
    }

    private fun renderWordParagraph(
        p: XmlNode,
        docRels: Map<String, Pair<String, String>>,
        mediaMap: Map<String, String>,
        theme: Map<String, String>,
        stylesMap: Map<String, WordParaStyle>,
        defStyle: WordParaStyle,
        numberingMap: Map<String, Map<Int, WordListLevel>>,
        listCounters: MutableMap<Pair<String, Int>, Int>,
        inTableCell: Boolean
    ): String {
        val pPr = p.child("pPr")
        val styleId = pPr?.child("pStyle")?.attr("val")
        val baseStyle = styleId?.let { id ->
            stylesMap[id] ?: stylesMap.entries.firstOrNull { it.key.equals(id, ignoreCase = true) }?.value
        } ?: defStyle
        val pStyle = WordParaStyle(
            align = baseStyle.align,
            spaceBeforePt = baseStyle.spaceBeforePt,
            spaceAfterPt = baseStyle.spaceAfterPt,
            lineHeight = baseStyle.lineHeight,
            indLeftPt = baseStyle.indLeftPt,
            indRightPt = baseStyle.indRightPt,
            firstLinePt = baseStyle.firstLinePt,
            shdFill = baseStyle.shdFill,
            bottomBorder = baseStyle.bottomBorder,
            run = baseStyle.run.copy()
        )
        if (pPr != null) {
            applyPPr(pPr, pStyle, theme)
            pPr.child("rPr")?.let { applyRPr(it, pStyle.run, theme) }
        }

        // Page break before
        val pageBreakBefore = pPr?.child("pageBreakBefore") != null
        val sb = StringBuilder()
        if (pageBreakBefore && !inTableCell) {
            sb.append("<div class=\"doc-block-break\" data-page-break=\"1\" style=\"page-break-before:always;break-before:page;height:1px;\"></div>\n")
        }

        // Numbering / bullets
        var listMarkerHtml = ""
        val numPr = pPr?.child("numPr")
        if (numPr != null) {
            val numId = numPr.child("numId")?.attr("val")
            val ilvl = numPr.child("ilvl")?.attr("val")?.toIntOrNull() ?: 0
            if (numId != null && numId != "0") {
                val lvlInfo = numberingMap[numId]?.get(ilvl)
                val key = Pair(numId, ilvl)
                val nextCount = (listCounters[key] ?: 0) + 1
                listCounters[key] = nextCount
                // Reset deeper sublevels
                for (sub in (ilvl + 1)..8) listCounters.remove(Pair(numId, sub))

                val marker = if (lvlInfo != null) formatListMarker(lvlInfo, nextCount) else "•"
                if (pStyle.indLeftPt == null) {
                    pStyle.indLeftPt = lvlInfo?.indLeftPt ?: ((ilvl + 1) * 18.0)
                }
                if (pStyle.firstLinePt == null) {
                    pStyle.firstLinePt = -(lvlInfo?.hangingPt ?: 14.0)
                }
                listMarkerHtml = "<span style=\"display:inline-block;min-width:16pt;font-weight:600;\">${escapeHtml(marker)}</span>"
            }
        }

        val runsHtml = StringBuilder()
        var hasContent = false
        fun emitRunNode(child: XmlNode) {
            when (child.localName) {
                "r" -> {
                    val rendered = renderWordRun(child, pStyle.run, theme, docRels, mediaMap, inTableCell, sb)
                    if (rendered.isNotEmpty()) {
                        hasContent = true
                        runsHtml.append(rendered)
                    }
                }

                "hyperlink" -> {
                    val inner = StringBuilder()
                    for (hr in child.children("r")) {
                        inner.append(renderWordRun(hr, pStyle.run, theme, docRels, mediaMap, inTableCell, sb))
                    }
                    if (inner.isNotEmpty()) {
                        hasContent = true
                        runsHtml.append("<span style=\"color:#2563EB;text-decoration:underline;\">$inner</span>")
                    }
                }

                "sdt" -> child.child("sdtContent")?.children?.forEach { emitRunNode(it) }
                "ins" -> child.children.forEach { emitRunNode(it) }
                "AlternateContent" -> child.child("Choice")?.children?.forEach { emitRunNode(it) }
            }
        }
        for (child in p.children) {
            emitRunNode(child)
        }

        if (!hasContent && listMarkerHtml.isEmpty()) {
            return if (!inTableCell) "<div style=\"height:8pt;\"></div>\n" else "<p style=\"margin:0;height:6pt;\"></p>"
        }

        val css = StringBuilder()
        css.append("text-align:${pStyle.align ?: "left"};")
        css.append(String.format(Locale.US, "margin:%.1fpt 0 %.1fpt 0;", pStyle.spaceBeforePt ?: 0.0, pStyle.spaceAfterPt ?: (if (inTableCell) 2.0 else 6.0)))
        pStyle.lineHeight?.let { css.append(String.format(Locale.US, "line-height:%.2f;", it)) }
        pStyle.indLeftPt?.takeIf { it > 0 }?.let { css.append(String.format(Locale.US, "margin-left:%.1fpt;", it)) }
        pStyle.indRightPt?.takeIf { it > 0 }?.let { css.append(String.format(Locale.US, "margin-right:%.1fpt;", it)) }
        pStyle.firstLinePt?.takeIf { it != 0.0 }?.let { css.append(String.format(Locale.US, "text-indent:%.1fpt;", it)) }
        pStyle.shdFill?.let { css.append("background:$it;padding:6pt 8pt;border-radius:3pt;") }
        pStyle.bottomBorder?.let { css.append("border-bottom:$it;padding-bottom:4pt;") }
        css.append("word-wrap:break-word;")

        sb.append("<p style=\"$css\">$listMarkerHtml$runsHtml</p>\n")
        return sb.toString()
    }

    private fun renderWordRun(
        r: XmlNode,
        paraDefaultRun: WordRunStyle,
        theme: Map<String, String>,
        docRels: Map<String, Pair<String, String>>,
        mediaMap: Map<String, String>,
        inTableCell: Boolean,
        pageBreakOut: StringBuilder
    ): String {
        val rStyle = paraDefaultRun.copy()
        r.child("rPr")?.let { applyRPr(it, rStyle, theme) }

        val out = StringBuilder()
        for (c in r.children) {
            when (c.localName) {
                "t" -> {
                    val txt = c.text.toString()
                    if (txt.isNotEmpty()) {
                        out.append(wrapStyledText(txt, rStyle))
                    }
                }
                "tab" -> out.append("&emsp;&emsp;")
                "br" -> {
                    if (c.attr("type") == "page" && !inTableCell) {
                        pageBreakOut.append("<div class=\"doc-block-break\" data-page-break=\"1\" style=\"page-break-before:always;break-before:page;height:1px;\"></div>\n")
                    } else {
                        out.append("<br/>")
                    }
                }
                "drawing" -> {
                    // Only inspect Choice (or direct) — NEVER Fallback!
                    val drawingRoot = c.child("AlternateContent")?.child("Choice") ?: c
                    val extent = drawingRoot.findFirst("extent")
                    val widthPt = extent?.attr("cx")?.toDoubleOrNull()?.let { (it / 12700.0).coerceIn(16.0, 520.0) }
                    for (blip in drawingRoot.collectAll("blip")) {
                        val rId = blip.attr("embed", "link") ?: continue
                        val target = docRels[rId]?.first ?: continue
                        val full = resolveZipTarget("word", target)
                        val uri = mediaMap[full] ?: mediaMap[full.lowercase(Locale.ROOT)] ?: continue
                        val wCss = if (widthPt != null) String.format(Locale.US, "width:%.1fpt;max-width:100%%;height:auto;", widthPt) else "max-width:100%;height:auto;"
                        out.append("<img src=\"$uri\" class=\"doc-img\" style=\"$wCss\" />")
                    }
                    // Also render text inside Word textbox frames cleanly without XML numbers
                    for (txbx in drawingRoot.collectAll("txbxContent")) {
                        for (tp in txbx.children("p")) {
                            val tStr = tp.collectAll("t").joinToString("") { it.text.toString() }.trim()
                            if (tStr.isNotEmpty()) {
                                out.append("<div style=\"border:1px solid #CBD5E1;background:#F8FAFC;padding:6pt 8pt;margin:4pt 0;border-radius:4pt;font-size:10.5pt;\">${escapeHtml(tStr)}</div>")
                            }
                        }
                    }
                }
                "pict" -> {
                    val imgData = c.findFirst("imagedata")
                    val rId = imgData?.attr("id", "embed")
                    val target = rId?.let { docRels[it]?.first }
                    val full = target?.let { resolveZipTarget("word", it) }
                    val uri = full?.let { mediaMap[it] ?: mediaMap[it.lowercase(Locale.ROOT)] }
                    if (uri != null) {
                        out.append("<img src=\"$uri\" class=\"doc-img\" style=\"max-width:100%;height:auto;\" />")
                    }
                }
            }
        }
        return out.toString()
    }

    private fun wrapStyledText(txt: String, style: WordRunStyle): String {
        val css = StringBuilder()
        style.fontSizePt?.let { css.append(String.format(Locale.US, "font-size:%.1fpt;", it)) }
        if (style.bold == true) css.append("font-weight:700;")
        if (style.italic == true) css.append("font-style:italic;")
        if (style.underline == true && style.strike == true) {
            css.append("text-decoration:underline line-through;")
        } else if (style.underline == true) {
            css.append("text-decoration:underline;")
        } else if (style.strike == true) {
            css.append("text-decoration:line-through;")
        }
        style.color?.let { css.append("color:$it;") }
        style.highlight?.let { css.append("background:$it;padding:0 2px;") }
        style.fontFamily?.let { css.append("font-family:'${escapeHtml(it)}',sans-serif;") }

        val esc = escapeHtml(txt)
        val spanned = if (css.isNotEmpty()) "<span style=\"$css\">$esc</span>" else esc
        return when (style.vertAlign) {
            "superscript" -> "<sup>$spanned</sup>"
            "subscript" -> "<sub>$spanned</sub>"
            else -> spanned
        }
    }

    private fun renderWordTable(
        tbl: XmlNode,
        docRels: Map<String, Pair<String, String>>,
        mediaMap: Map<String, String>,
        theme: Map<String, String>,
        stylesMap: Map<String, WordParaStyle>,
        defStyle: WordParaStyle,
        numberingMap: Map<String, Map<Int, WordListLevel>>,
        listCounters: MutableMap<Pair<String, Int>, Int>
    ): String {
        val tblPr = tbl.child("tblPr")
        val bordersNode = tblPr?.child("tblBorders")
        val isBorderless = bordersNode != null && bordersNode.children.isNotEmpty() &&
            bordersNode.children.all {
                val v = it.attr("val")
                v == "none" || v == "nil"
            }
        val defaultBorder = if (isBorderless) "none" else "1px solid #CBD5E1"

        val cols = tbl.child("tblGrid")?.children("gridCol").orEmpty()
        val totalW = cols.sumOf { it.attr("w")?.toDoubleOrNull() ?: 0.0 }

        val parsedRows = mutableListOf<MutableList<ParsedTableCell>>()
        for (tr in tbl.children("tr")) {
            val rowCells = mutableListOf<ParsedTableCell>()
            for (tc in tr.children("tc")) {
                val tcPr = tc.child("tcPr")
                val colSpan = tcPr?.child("gridSpan")?.attr("val")?.toIntOrNull() ?: 1
                val vMergeNode = tcPr?.child("vMerge")
                val vMergePresent = vMergeNode != null
                val vMergeVal = vMergeNode?.attr("val")

                val shd = tcPr?.child("shd")
                val fillHex = shd?.attr("fill")?.takeIf { it.length == 6 && !it.equals("auto", ignoreCase = true) }
                    ?: resolveWordThemeColor(shd?.attr("themeFill"), theme)?.removePrefix("#")
                val vAlign = when (tcPr?.child("vAlign")?.attr("val")) {
                    "center" -> "middle"
                    "bottom" -> "bottom"
                    else -> "top"
                }

                val cellInner = StringBuilder()
                for (child in tc.children) {
                    when (child.localName) {
                        "p" -> cellInner.append(
                            renderWordParagraph(
                                child, docRels, mediaMap, theme, stylesMap, defStyle,
                                numberingMap, listCounters, inTableCell = true
                            )
                        )
                        "tbl" -> cellInner.append(
                            renderWordTable(
                                child, docRels, mediaMap, theme, stylesMap, defStyle,
                                numberingMap, listCounters
                            )
                        )
                    }
                }

                val styleAttr = StringBuilder()
                styleAttr.append("border:$defaultBorder;padding:5pt 7pt;vertical-align:$vAlign;")
                if (fillHex != null) styleAttr.append("background:#$fillHex;")

                rowCells.add(ParsedTableCell(cellInner.toString(), colSpan, vMergeVal, vMergePresent, styleAttr.toString()))
            }
            parsedRows.add(rowCells)
        }

        val sb = StringBuilder()
        sb.append("<table class=\"doc-table\" style=\"width:100%;border-collapse:collapse;margin:10pt 0;border:$defaultBorder;\">")
        if (cols.isNotEmpty() && totalW > 0) {
            sb.append("<colgroup>")
            for (c in cols) {
                val cw = c.attr("w")?.toDoubleOrNull() ?: 0.0
                val pct = (cw * 100.0 / totalW).coerceIn(2.0, 100.0)
                sb.append(String.format(Locale.US, "<col style=\"width:%.1f%%;\"/>", pct))
            }
            sb.append("</colgroup>")
        }

        for (rIdx in parsedRows.indices) {
            sb.append("<tr>")
            val row = parsedRows[rIdx]
            for (cIdx in row.indices) {
                val cell = row[cIdx]
                // Skip vertically merged continuation cells
                if (cell.vMergePresent && cell.vMergeVal == null) continue

                var rowSpan = 1
                if (cell.vMergeVal == "restart") {
                    for (nextR in (rIdx + 1) until parsedRows.size) {
                        val nextCell = parsedRows[nextR].getOrNull(cIdx) ?: break
                        if (nextCell.vMergePresent && nextCell.vMergeVal == null) {
                            rowSpan++
                        } else break
                    }
                }

                val spanAttrs = StringBuilder()
                if (cell.colSpan > 1) spanAttrs.append(" colspan=\"${cell.colSpan}\"")
                if (rowSpan > 1) spanAttrs.append(" rowspan=\"$rowSpan\"")
                sb.append("<td$spanAttrs style=\"${cell.styleAttr}\">${cell.html}</td>")
            }
            sb.append("</tr>")
        }
        sb.append("</table>\n")
        return sb.toString()
    }

    private fun wrapVisualWordHtml(
        title: String,
        bodyHtml: String,
        marTopPt: Double,
        marRightPt: Double,
        marBottomPt: Double,
        marLeftPt: Double,
        isLandscape: Boolean
    ): String {
        val pageOrientation = if (isLandscape) "A4 landscape" else "A4 portrait"
        val containerMaxW = if (isLandscape) "1020px" else "794px"
        return """<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<title>${escapeHtml(title)}</title>
<style>
  @page {
    size: $pageOrientation;
    margin: ${String.format(Locale.US, "%.1fpt %.1fpt %.1fpt %.1fpt", marTopPt, marRightPt, marBottomPt, marLeftPt)};
  }
  * {
    box-sizing: border-box;
    -webkit-print-color-adjust: exact !important;
    print-color-adjust: exact !important;
  }
  html, body {
    margin: 0;
    padding: 0;
    background: #FFFFFF;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;
    color: #1E293B;
  }
  .doc-container {
    width: 100%;
    max-width: $containerMaxW;
    margin: 0 auto;
    background: #FFFFFF;
    padding: ${String.format(Locale.US, "%.1fpt %.1fpt %.1fpt %.1fpt", marTopPt * 0.75, marRightPt * 0.75, marBottomPt * 0.75, marLeftPt * 0.75)};
  }
  .doc-img {
    display: block;
    margin: 6pt auto;
    max-width: 100%;
    height: auto;
  }
  .doc-table {
    page-break-inside: auto;
  }
  .doc-table tr {
    page-break-inside: avoid;
    break-inside: avoid;
  }
  p, img {
    page-break-inside: avoid;
    break-inside: avoid;
  }
  @media print {
    .doc-container {
      max-width: 100% !important;
      padding: 0 !important;
      margin: 0 !important;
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
}
