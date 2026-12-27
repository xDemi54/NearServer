package com.nearserver.app.server

import com.nearserver.app.core.util.Lang
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.util.Base64
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Converts Office documents to a simple, self-contained HTML page for the browser
 * preview — no external libraries: docx/xlsx/pptx and odt/ods/odp are ZIP archives of
 * XML parts, read with the platform DOM parser (port of the Linux `office.py`).
 *
 * Output is meant to be shown in a sandboxed iframe (no scripts); embedded pictures are
 * inlined as `data:` URIs with size caps. Memory is bounded by [MAX_PART_BYTES] per XML
 * part and row/cell limits for spreadsheets.
 */
object OfficeConverter {

    val EXTENSIONS = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")

    class PreviewException(message: String) : Exception(message)

    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val SS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val ODF_TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
    private const val ODF_TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"
    private const val ODF_DRAW = "urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"
    private const val XLINK = "http://www.w3.org/1999/xlink"

    private const val MAX_PART_BYTES = 25L * 1024 * 1024
    private const val MAX_ROWS = 2000
    private const val MAX_CELLS = 30_000
    private const val MAX_COLS = 200
    private const val MAX_IMAGE_BYTES = 3L * 1024 * 1024
    private const val MAX_IMAGES_TOTAL = 12L * 1024 * 1024

    fun isSupported(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /** Full HTML page for [file] (named [title]). Throws [PreviewException] on failure. */
    fun toHtmlPage(file: File, title: String): String {
        val body = try {
            ZipFile(file).use { zip -> Doc(zip).convert(file.name.substringAfterLast('.', "").lowercase()) }
        } catch (e: PreviewException) {
            throw e
        } catch (e: Exception) {
            throw PreviewException(Lang.tr("Nie udało się odczytać dokumentu.", "Could not read the document."))
        }
        return page(title, body)
    }

    /** One conversion: holds the archive and the inlined-image budget. */
    private class Doc(val zip: ZipFile) {
        var imageBudget = MAX_IMAGES_TOTAL

        fun convert(ext: String): String = when (ext) {
            "docx" -> docx()
            "xlsx" -> xlsx()
            "pptx" -> pptx()
            "odt", "ods", "odp" -> odf()
            else -> throw PreviewException(Lang.tr("Nieobsługiwany format.", "Unsupported format."))
        }

        // ---- shared helpers -----------------------------------------------------

        fun xml(name: String): Element? {
            val entry = zip.getEntry(name) ?: return null
            if (entry.size > MAX_PART_BYTES) {
                throw PreviewException(Lang.tr("Dokument jest zbyt duży do podglądu.", "Document is too large to preview."))
            }
            return zip.getInputStream(entry).use { parser().parse(it).documentElement }
        }

        /** Relationship id → target path (resolved against [part]'s folder). */
        fun rels(part: String): Map<String, String> {
            val dir = part.substringBeforeLast('/', "")
            val relsName = (if (dir.isEmpty()) "" else "$dir/") + "_rels/" + part.substringAfterLast('/') + ".rels"
            val root = xml(relsName) ?: return emptyMap()
            return children(root, PKG_REL, "Relationship").associate { r ->
                r.getAttribute("Id") to resolve(dir, r.getAttribute("Target"))
            }
        }

        /** Inline a picture from the archive as a data URI, within the size budgets. */
        fun imageTag(path: String?): String {
            if (path == null) return ""
            val entry = zip.getEntry(path) ?: return ""
            val mime = when (path.substringAfterLast('.').lowercase()) {
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "gif" -> "image/gif"
                "bmp" -> "image/bmp"
                "webp" -> "image/webp"
                else -> return ""
            }
            if (entry.size <= 0 || entry.size > MAX_IMAGE_BYTES || entry.size > imageBudget) return ""
            imageBudget -= entry.size
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            return """<img alt="" src="data:$mime;base64,${Base64.getEncoder().encodeToString(bytes)}">"""
        }

        /** All `a:blip` pictures under [el], as <img> tags. */
        fun blips(el: Element, rels: Map<String, String>): String = buildString {
            descendants(el, A, "blip").forEach { b -> append(imageTag(rels[b.getAttributeNS(R, "embed")])) }
        }

        // ---- DOCX ---------------------------------------------------------------

        fun docx(): String {
            val root = xml("word/document.xml")
                ?: throw PreviewException(Lang.tr("Uszkodzony dokument Word.", "Corrupted Word document."))
            val rels = rels("word/document.xml")
            val body = children(root, W, "body").firstOrNull()
                ?: return "<p>${Lang.tr("(pusty dokument)", "(empty document)")}</p>"
            val out = StringBuilder()
            var inList = false
            for (el in childElements(body)) {
                val isItem = el.localName == "p" && isListItem(el)
                if (inList && !isItem) { out.append("</ul>"); inList = false }
                when (el.localName) {
                    "p" -> {
                        if (isItem) {
                            if (!inList) { out.append("<ul>"); inList = true }
                            out.append("<li>").append(runs(el, rels)).append("</li>")
                        } else {
                            out.append(paragraph(el, rels))
                        }
                    }
                    "tbl" -> out.append(table(el, rels))
                }
            }
            if (inList) out.append("</ul>")
            return out.toString().ifBlank { "<p>${Lang.tr("(brak tekstu)", "(no text)")}</p>" }
        }

        /** Numbered/bulleted paragraph: direct numbering or a list style ("List Bullet", "Akapit z listą"…). */
        fun isListItem(p: Element): Boolean {
            val ppr = children(p, W, "pPr").firstOrNull() ?: return false
            if (children(ppr, W, "numPr").isNotEmpty()) return true
            val style = children(ppr, W, "pStyle").firstOrNull()?.getAttributeNS(W, "val")?.lowercase().orEmpty()
            return style.startsWith("list") || style.startsWith("akapitzlist")
        }

        fun runs(p: Element, rels: Map<String, String>): String = buildString {
            for (r in descendants(p, W, "r")) {
                val rpr = children(r, W, "rPr").firstOrNull()
                val text = StringBuilder()
                for (c in childElements(r)) {
                    when (c.localName) {
                        "t" -> text.append(c.textContent)
                        "tab" -> text.append('\t')
                        "br", "cr" -> { flush(text, rpr); append("<br>") }
                        "drawing", "pict" -> { flush(text, rpr); append(blips(c, rels)) }
                    }
                }
                flush(text, rpr)
            }
        }

        private fun StringBuilder.flush(text: StringBuilder, rpr: Element?) {
            if (text.isEmpty()) return
            var s = esc(text.toString())
            if (rpr != null) {
                if (on(rpr, "b")) s = "<strong>$s</strong>"
                if (on(rpr, "i")) s = "<em>$s</em>"
                if (on(rpr, "u")) s = "<u>$s</u>"
            }
            append(s)
            text.setLength(0)
        }

        /** `<w:b/>` = on; `<w:b w:val="0|false|none"/>` = off. */
        fun on(rpr: Element, name: String): Boolean {
            val e = children(rpr, W, name).firstOrNull() ?: return false
            val v = e.getAttributeNS(W, "val")
            return v.isEmpty() || v !in setOf("0", "false", "none")
        }

        fun paragraph(p: Element, rels: Map<String, String>): String {
            val inner = runs(p, rels)
            if (inner.isBlank()) return "<p class=\"sp\"></p>"
            val style = children(p, W, "pPr").firstOrNull()
                ?.let { children(it, W, "pStyle").firstOrNull() }
                ?.getAttributeNS(W, "val")?.lowercase().orEmpty()
            val align = children(p, W, "pPr").firstOrNull()
                ?.let { children(it, W, "jc").firstOrNull() }
                ?.getAttributeNS(W, "val").orEmpty()
            val cls = when (align) { "center" -> " class=\"c\""; "right", "end" -> " class=\"r\""; else -> "" }
            return when {
                style.startsWith("title") || style.startsWith("tytu") -> "<h1$cls>$inner</h1>"
                style.contains("heading") || style.startsWith("nag") -> {
                    val lvl = (style.filter { it.isDigit() }.toIntOrNull() ?: 2).coerceIn(1, 5) + 1
                    "<h$lvl$cls>$inner</h$lvl>"
                }
                else -> "<p$cls>$inner</p>"
            }
        }

        fun table(tbl: Element, rels: Map<String, String>): String {
            val rows = children(tbl, W, "tr").joinToString("") { tr ->
                "<tr>" + children(tr, W, "tc").joinToString("") { tc ->
                    "<td>" + children(tc, W, "p").joinToString("<br>") { runs(it, rels) } + "</td>"
                } + "</tr>"
            }
            return if (rows.isEmpty()) "" else "<div class=\"tw\"><table>$rows</table></div>"
        }

        // ---- XLSX ---------------------------------------------------------------

        fun xlsx(): String {
            val shared = xml("xl/sharedStrings.xml")?.let { sst ->
                children(sst, SS, "si").map { si -> descendants(si, SS, "t").joinToString("") { it.textContent } }
            } ?: emptyList()

            val sheets = mutableListOf<Pair<String, String>>()
            val wb = xml("xl/workbook.xml")
            if (wb != null) {
                val rels = rels("xl/workbook.xml")
                descendants(wb, SS, "sheet").forEach { sh ->
                    val target = rels[sh.getAttributeNS(R, "id")] ?: return@forEach
                    sheets.add(sh.getAttribute("name").ifBlank { Lang.tr("Arkusz", "Sheet") } to target)
                }
            }
            if (sheets.isEmpty()) {
                zip.entries().toList().map { it.name }
                    .filter { SHEET_FILE.matches(it) }
                    .sortedBy { SHEET_FILE.find(it)!!.groupValues[1].toInt() }
                    .forEach { sheets.add(it.substringAfterLast('/') to it) }
            }

            var cellsTotal = 0
            val out = StringBuilder()
            if (sheets.size > 1) {
                out.append("<nav class=\"tabs\">")
                sheets.forEachIndexed { i, (n, _) -> out.append("<a href=\"#s$i\">").append(esc(n)).append("</a>") }
                out.append("</nav>")
            }
            sheets.forEachIndexed { i, (name, target) ->
                val ws = xml(target) ?: return@forEachIndexed
                val rows = StringBuilder()
                var maxCol = 0
                val parsed = mutableListOf<Pair<Int, Map<Int, String>>>()
                var truncated = false
                for (row in descendants(ws, SS, "row")) {
                    if (parsed.size >= MAX_ROWS || cellsTotal >= MAX_CELLS) { truncated = true; break }
                    val cells = HashMap<Int, String>()
                    var nextCol = 1
                    for (c in children(row, SS, "c")) {
                        val col = colNum(c.getAttribute("r")).takeIf { it > 0 } ?: nextCol
                        nextCol = col + 1
                        if (col > MAX_COLS) continue
                        val v = children(c, SS, "v").firstOrNull()?.textContent
                        val value = when (c.getAttribute("t")) {
                            "s" -> v?.trim()?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                            "inlineStr" -> descendants(c, SS, "t").joinToString("") { it.textContent }
                            "b" -> if (v == "1") Lang.tr("PRAWDA", "TRUE") else Lang.tr("FAŁSZ", "FALSE")
                            else -> v.orEmpty()
                        }
                        if (value.isNotEmpty()) {
                            cells[col] = value
                            if (col > maxCol) maxCol = col
                        }
                        cellsTotal++
                    }
                    val rowNum = row.getAttribute("r").toIntOrNull() ?: (parsed.size + 1)
                    parsed.add(rowNum to cells)
                }
                // Drop trailing empty rows.
                while (parsed.isNotEmpty() && parsed.last().second.isEmpty()) parsed.removeAt(parsed.size - 1)
                if (maxCol == 0) {
                    out.append("<h3 id=\"s$i\">").append(esc(name)).append("</h3><p class=\"muted\">${Lang.tr("(pusty arkusz)", "(empty sheet)")}</p>")
                    return@forEachIndexed
                }
                rows.append("<tr><th></th>")
                for (k in 1..maxCol) rows.append("<th>").append(colName(k)).append("</th>")
                rows.append("</tr>")
                for ((num, cells) in parsed) {
                    rows.append("<tr><th>").append(num).append("</th>")
                    for (k in 1..maxCol) {
                        val v = cells[k].orEmpty()
                        val numeric = v.toDoubleOrNull() != null
                        rows.append(if (numeric) "<td class=\"n\">" else "<td>").append(esc(v)).append("</td>")
                    }
                    rows.append("</tr>")
                }
                if (truncated) rows.append("<tr><td colspan=\"${maxCol + 1}\" class=\"muted\">${Lang.tr("… (dalsza część pominięta)", "… (rest omitted)")}</td></tr>")
                out.append("<h3 id=\"s$i\">").append(esc(name)).append("</h3>")
                out.append("<div class=\"tw\"><table class=\"sheet\">").append(rows).append("</table></div>")
            }
            return out.toString().ifBlank { "<p>${Lang.tr("(pusty skoroszyt)", "(empty workbook)")}</p>" }
        }

        // ---- PPTX ---------------------------------------------------------------

        fun pptx(): String {
            val slides = zip.entries().toList().map { it.name }
                .filter { SLIDE_FILE.matches(it) }
                .sortedBy { SLIDE_FILE.find(it)!!.groupValues[1].toInt() }
            if (slides.isEmpty()) return "<p>${Lang.tr("(brak slajdów)", "(no slides)")}</p>"
            val out = StringBuilder()
            slides.forEachIndexed { i, name ->
                val root = xml(name) ?: return@forEachIndexed
                val rels = rels(name)
                out.append("<section class=\"slide\"><div class=\"sn\">${Lang.tr("Slajd", "Slide")} ${i + 1}</div>")
                var first = true
                for (p in descendants(root, A, "p")) {
                    val txt = descendants(p, A, "t").joinToString("") { it.textContent }
                    if (txt.isBlank()) continue
                    if (first) { out.append("<h2>").append(esc(txt)).append("</h2>"); first = false }
                    else out.append("<p>").append(esc(txt)).append("</p>")
                }
                out.append(blips(root, rels))
                out.append("</section>")
            }
            return out.toString()
        }

        // ---- ODF (odt / ods / odp) ----------------------------------------------

        fun odf(): String {
            val root = xml("content.xml")
                ?: throw PreviewException(Lang.tr("Uszkodzony dokument OpenDocument.", "Corrupted OpenDocument file."))
            val out = StringBuilder()
            odfBlock(root, out, intArrayOf(0))
            return out.toString().ifBlank { "<p>${Lang.tr("(brak tekstu)", "(no text)")}</p>" }
        }

        /** Walk ODF content: headings, paragraphs, lists, tables, slides, pictures. */
        fun odfBlock(el: Element, out: StringBuilder, slideNo: IntArray) {
            for (c in childElements(el)) {
                val ns = c.namespaceURI
                when {
                    ns == ODF_TEXT && c.localName == "h" -> out.append("<h3>").append(odfInline(c)).append("</h3>")
                    ns == ODF_TEXT && c.localName == "p" -> {
                        val t = odfInline(c)
                        out.append(if (t.isBlank()) "<p class=\"sp\"></p>" else "<p>$t</p>")
                        odfImages(c, out)
                    }
                    ns == ODF_TEXT && c.localName == "list" -> {
                        out.append("<ul>")
                        for (item in children(c, ODF_TEXT, "list-item")) {
                            out.append("<li>")
                            val sb = StringBuilder()
                            odfBlock(item, sb, slideNo)
                            out.append(sb.toString().replace("<p>", "").replace("</p>", " "))
                            out.append("</li>")
                        }
                        out.append("</ul>")
                    }
                    ns == ODF_TABLE && c.localName == "table" -> out.append(odfTable(c))
                    ns == ODF_DRAW && c.localName == "page" -> {
                        slideNo[0]++
                        out.append("<section class=\"slide\"><div class=\"sn\">${Lang.tr("Slajd", "Slide")} ${slideNo[0]}</div>")
                        odfBlock(c, out, slideNo)
                        out.append("</section>")
                    }
                    ns == ODF_DRAW && c.localName == "image" -> out.append(imageTag(c.getAttributeNS(XLINK, "href")))
                    else -> odfBlock(c, out, slideNo)
                }
            }
        }

        fun odfImages(p: Element, out: StringBuilder) {
            descendants(p, ODF_DRAW, "image").forEach { out.append(imageTag(it.getAttributeNS(XLINK, "href"))) }
        }

        fun odfInline(el: Element): String = buildString {
            fun walk(n: Node) {
                for (i in 0 until n.childNodes.length) {
                    val c = n.childNodes.item(i)
                    when {
                        c.nodeType == Node.TEXT_NODE -> append(esc(c.nodeValue))
                        c is Element && c.namespaceURI == ODF_TEXT && c.localName == "s" ->
                            append(" ".repeat((c.getAttributeNS(ODF_TEXT, "c").toIntOrNull() ?: 1).coerceIn(1, 50)))
                        c is Element && c.namespaceURI == ODF_TEXT && c.localName == "tab" -> append('\t')
                        c is Element && c.namespaceURI == ODF_TEXT && c.localName == "line-break" -> append("<br>")
                        c is Element && c.namespaceURI == ODF_DRAW -> Unit // pictures handled separately
                        c is Element -> walk(c)
                    }
                }
            }
            walk(el)
        }

        fun odfTable(t: Element): String {
            val name = t.getAttributeNS(ODF_TABLE, "name")
            val rows = mutableListOf<List<String>>()
            var cells = 0
            loop@ for (row in descendants(t, ODF_TABLE, "table-row")) {
                val rowRepeat = (row.getAttributeNS(ODF_TABLE, "number-rows-repeated").toIntOrNull() ?: 1).coerceIn(1, 50)
                val values = mutableListOf<String>()
                for (cell in childElements(row)) {
                    if (cell.localName != "table-cell" && cell.localName != "covered-table-cell") continue
                    val rep = (cell.getAttributeNS(ODF_TABLE, "number-columns-repeated").toIntOrNull() ?: 1).coerceIn(1, MAX_COLS)
                    val txt = children(cell, ODF_TEXT, "p").joinToString("<br>") { odfInline(it) }
                    repeat(rep) { if (values.size < MAX_COLS) values.add(txt) }
                }
                while (values.isNotEmpty() && values.last().isBlank()) values.removeAt(values.size - 1)
                repeat(rowRepeat) {
                    if (rows.size >= MAX_ROWS || cells >= MAX_CELLS) return@repeat
                    rows.add(values); cells += values.size
                }
                if (rows.size >= MAX_ROWS || cells >= MAX_CELLS) break@loop
            }
            while (rows.isNotEmpty() && rows.last().isEmpty()) rows.removeAt(rows.size - 1)
            if (rows.isEmpty()) return ""
            val width = rows.maxOf { it.size }
            val sb = StringBuilder()
            if (name.isNotBlank() && t.parentNode?.localName == "spreadsheet") sb.append("<h3>").append(esc(name)).append("</h3>")
            sb.append("<div class=\"tw\"><table class=\"sheet\">")
            for (r in rows) {
                sb.append("<tr>")
                for (k in 0 until width) {
                    val v = r.getOrElse(k) { "" }
                    sb.append(if (v.isNotEmpty() && v.toDoubleOrNull() != null) "<td class=\"n\">" else "<td>").append(v).append("</td>")
                }
                sb.append("</tr>")
            }
            return sb.append("</table></div>").toString()
        }
    }

    // ---- DOM helpers ----------------------------------------------------------------

    private fun parser() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        // No DTDs / external entities (XXE). Not every platform parser knows every flag.
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }.newDocumentBuilder()

    private fun childElements(el: Element): List<Element> {
        val out = ArrayList<Element>()
        val nodes = el.childNodes
        for (i in 0 until nodes.length) (nodes.item(i) as? Element)?.let(out::add)
        return out
    }

    private fun children(el: Element, ns: String, local: String): List<Element> =
        childElements(el).filter { it.namespaceURI == ns && it.localName == local }

    private fun descendants(el: Element, ns: String, local: String): List<Element> {
        val list = el.getElementsByTagNameNS(ns, local)
        return (0 until list.length).map { list.item(it) as Element }
    }

    private fun resolve(dir: String, target: String): String {
        if (target.startsWith("/")) return target.removePrefix("/")
        val parts = (if (dir.isEmpty()) emptyList() else dir.split('/')).toMutableList()
        for (seg in target.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    private val SHEET_FILE = Regex("""xl/worksheets/sheet(\d+)\.xml""")
    private val SLIDE_FILE = Regex("""ppt/slides/slide(\d+)\.xml""")

    private fun colNum(ref: String): Int {
        var n = 0
        for (c in ref) { if (c in 'A'..'Z') n = n * 26 + (c - 'A' + 1) else break }
        return n
    }

    private fun colName(n: Int): String {
        var x = n
        val sb = StringBuilder()
        while (x > 0) { val r = (x - 1) % 26; sb.insert(0, ('A' + r)); x = (x - 1) / 26 }
        return sb.toString()
    }

    private fun esc(s: String?): String = (s ?: "")
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun page(title: String, body: String): String = """<!doctype html>
<html lang="${Lang.code}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)}</title><style>
body{margin:0;background:#fff;color:#1d2327;font:15px/1.55 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
.doc{max-width:860px;margin:0 auto;padding:22px 18px 60px;overflow-wrap:anywhere}
h1{font-size:1.7em}h2{font-size:1.4em}h3{font-size:1.18em}h1,h2,h3,h4,h5,h6{line-height:1.3;margin:1.1em 0 .45em}
p{margin:.35em 0}p.sp{height:.6em}.c{text-align:center}.r{text-align:right}.muted{color:#6b7780}
img{max-width:100%;height:auto;display:block;margin:10px auto;border-radius:4px}
.tw{overflow:auto;margin:12px 0;max-width:100%}
table{border-collapse:collapse;font-size:14px}
td,th{border:1px solid #d5dbe0;padding:4px 8px;vertical-align:top;text-align:left}
table.sheet td{white-space:nowrap}table.sheet th{background:#eef1f3;color:#5f6d75;font-weight:600;position:sticky;top:0}
table.sheet tr th:first-child{position:sticky;left:0}td.n{text-align:right;font-variant-numeric:tabular-nums}
.tabs{display:flex;flex-wrap:wrap;gap:6px;margin:0 0 6px}.tabs a{padding:4px 10px;border:1px solid #d5dbe0;border-radius:99px;color:#0e8f75;text-decoration:none;font-size:13px}
.slide{border:1px solid #d5dbe0;border-radius:12px;padding:14px 18px;margin:0 0 16px;box-shadow:0 2px 10px rgba(0,0,0,.05)}
.slide .sn{font-size:12px;color:#6b7780;text-transform:uppercase;letter-spacing:.05em}
.slide h2{margin:.3em 0 .5em}
</style></head><body><div class="doc">$body</div></body></html>"""
}
