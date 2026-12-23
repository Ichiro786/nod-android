package io.github.ichiro786.nodandroid.data

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Element
import org.xml.sax.InputSource

internal class SheetCell(val value: String, val edit: ((String) -> ByteArray)? = null)
internal class ArtifactSheet(val rows: List<List<SheetCell>>)

internal fun csvSheet(bytes: ByteArray, tabSeparated: Boolean): ArtifactSheet {
    val text = bytes.decodeToString(throwOnInvalidSequence = true)
    require('\u0000' !in text)
    var quoted = false
    val counts = linkedMapOf(',' to 0, ';' to 0, '\t' to 0)
    for (c in text) {
        if (c == '"') quoted = !quoted
        if (quoted) continue
        if (c == '\r' || c == '\n') break
        if (c in counts) counts[c] = counts.getValue(c) + 1
    }
    val delimiter = if (tabSeparated) '\t' else counts.maxBy { it.value }.key
    val rows = mutableListOf<List<SheetCell>>()
    var index = if (text.startsWith('\uFEFF')) 1 else 0
    var count = 0
    while (index < text.length) {
        val row = mutableListOf<SheetCell>()
        while (true) {
            require(row.size < 128 && ++count <= 20_000)
            val start = index
            val value = if (text.getOrNull(index) == '"') {
                index++
                while (true) {
                    index = text.indexOf('"', index) + 1
                    require(index > 0)
                    if (text.getOrNull(index) != '"') break
                    index++
                }
                text.substring(start + 1, index - 1).replace("\"\"", "\"")
            } else {
                while (index < text.length && text[index] != delimiter && text[index] !in "\r\n") {
                    require(text[index++] != '"')
                }
                text.substring(start, index)
            }
            val end = index
            // Patch only this field. Keep BOM, untouched quoting, mixed line endings and ragged rows.
            row.add(SheetCell(value) { input ->
                val field = "\"" + input.replace("\"", "\"\"") + "\""
                text.replaceRange(start, end, field).encodeToByteArray(throwOnInvalidSequence = true)
            })
            if (text.getOrNull(index) != delimiter) break
            index++
        }
        rows.add(row)
        if (index < text.length) {
            require(text[index] in "\r\n")
            index += if (text.startsWith("\r\n", index)) 2 else 1
        }
    }
    return ArtifactSheet(rows)
}

private fun Element.elements(tag: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", tag)
    return List(nodes.length) { nodes.item(it) as Element }
}

private fun xmlRoot(data: ByteArray): Element {
    val xml = data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    // Parse characters only, rejecting every DTD and entity declaration before XML processing.
    require("<!" !in xml && '\u0000' !in xml)
    val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(InputSource(xml.reader()))
    var node: org.w3c.dom.Node? = doc.documentElement
    var depth = 0
    var count = 0
    while (node != null) {
        require(++count < 60_000 && depth < 32)
        if (node.firstChild != null) {
            node = node.firstChild
            depth++
        } else {
            while (node != null && node.nextSibling == null) {
                node = node.parentNode
                depth--
            }
            node = node?.nextSibling
        }
    }
    return doc.documentElement
}

// Bound both compressed input (in the preview) and total inflated bytes before parsing any XML.
internal fun workbookSheet(bytes: ByteArray): ArtifactSheet {
    val parts = linkedMapOf<String, ByteArray>()
    ZipInputStream(bytes.inputStream()).use { zip ->
        var remaining = 2 * 1024 * 1024
        val buffer = ByteArray(8192)
        while (true) {
            val entry = zip.nextEntry ?: break
            require(parts.size < 128 && entry.name !in parts && ".." !in entry.name && !entry.name.startsWith('/'))
            val out = ByteArrayOutputStream()
            while (true) {
                val n = zip.read(buffer)
                if (n < 0) break
                remaining -= n
                require(remaining >= 0)
                out.write(buffer, 0, n)
            }
            parts[entry.name] = out.toByteArray()
        }
    }
    val path = parts.keys.single { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
    val root = xmlRoot(parts.getValue(path))
    require(root.localName == "worksheet" && root.namespaceURI in setOf(null,
        "http://schemas.openxmlformats.org/spreadsheetml/2006/main", "http://purl.oclc.org/ooxml/spreadsheetml/main"))
    val shared = parts["xl/sharedStrings.xml"]?.let { xmlRoot(it).elements("si") }.orEmpty()
    // Many cells can reference one large string. Decode it only once per workbook.
    val strings = mutableMapOf<Int, Pair<String, Boolean>>()
    val editable = parts.keys.all { it in setOf(path, "[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
        "xl/styles.xml", "xl/sharedStrings.xml", "xl/_rels/workbook.xml.rels") ||
        it.startsWith("docProps/") || it.startsWith("xl/theme/") } &&
        listOf("f", "conditionalFormatting", "dataValidations", "sheetProtection", "extLst", "mergeCells")
            .none { root.getElementsByTagNameNS("*", it).length > 0 }
    val rows = mutableListOf<MutableList<SheetCell>>()
    val address = Regex("([A-Z]{1,2})([1-9][0-9]{0,3})")
    var count = 0
    for (cell in root.elements("c")) {
        val (letters, number) = requireNotNull(address.matchEntire(cell.getAttribute("r"))).destructured
        val col = letters.fold(0) { acc, c -> acc * 26 + (c - 'A') + 1 }
        val index = number.toInt()
        require(col <= 128 && index <= 5000)
        while (rows.size < index) rows.add(mutableListOf())
        val row = rows[index - 1]
        require(row.size < col)
        count += col - row.size
        require(count <= 20_000)
        while (row.size < col - 1) row.add(SheetCell(""))
        val type = cell.getAttribute("t")
        val raw = cell.elements("v").singleOrNull()?.textContent.orEmpty()
        fun Element.stringValue() = elements("t").joinToString("") { it.textContent } to elements("r").isEmpty()
        val (value, plain) = when (type) {
            "s" -> raw.toInt().let { i -> strings.getOrPut(i) { shared[i].stringValue() } }
            "inlineStr" -> cell.stringValue()
            else -> raw to false
        }
        require(value.length <= 32767)
        val numeric = type in listOf("", "n") && raw.toDoubleOrNull()?.isFinite() == true
        row.add(if (!editable || (!plain && !numeric)) SheetCell(value) else SheetCell(value) { input ->
            require(input.length <= 32767 && input.none { it < ' ' && it !in "\t\n\r" })
            val replacement = cell.cloneNode(false) as Element
            val doc = cell.ownerDocument
            if (numeric) {
                require(Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?").matches(input) && input.toDouble().isFinite())
                replacement.appendChild(doc.createElementNS(root.namespaceURI, "v")).textContent = input
            } else {
                replacement.setAttribute("t", "inlineStr")
                val inline = replacement.appendChild(doc.createElementNS(root.namespaceURI, "is"))
                val text = doc.createElementNS(root.namespaceURI, "t")
                text.setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve")
                inline.appendChild(text).textContent = input
            }
            val output = ByteArrayOutputStream()
            val parent = cell.parentNode
            parent.replaceChild(replacement, cell)
            try {
                ZipOutputStream(output).use { zip ->
                    for ((name, data) in parts) {
                        zip.putNextEntry(ZipEntry(name))
                        if (name == path) TransformerFactory.newInstance().newTransformer()
                            .transform(DOMSource(doc), StreamResult(zip)) else zip.write(data)
                        zip.closeEntry()
                    }
                }
            } finally {
                parent.replaceChild(cell, replacement)
            }
            output.toByteArray()
        })
    }
    return ArtifactSheet(rows)
}
