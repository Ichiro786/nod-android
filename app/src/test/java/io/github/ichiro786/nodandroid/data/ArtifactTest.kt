package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class ArtifactTest {
    @Test fun markdownLinksResolveOnlyOnThePairedOrigin() {
        val origin = "https://nod.example"
        val id = "1503a815-e942-4fcd-9502-82d4daa1447f"
        val path = "/api/artifacts/$id"
        assertEquals(id, artifactLinkId(path, origin))
        assertEquals(id, artifactLinkId("$origin$path", origin))
        for (bad in listOf("//evil.example$path", "https://user@nod.example$path", "$origin:8443$path",
            "$path/metadata", "/api/artifacts/not-an-id", "/$id")) assertNull(artifactLinkId(bad, origin))
    }

    @Test fun fileMetadataKeepsGroupAndRecognizesMarkdownEvenWithGenericMime() {
        val file = wire.decodeFromString<ArtifactFile>(
            """{"id":"file","name":"README.MD","mimeType":"application/octet-stream","size":20,"url":"/api/artifacts/file","version":{"id":"group","type":"docs","title":"Notes","version":2}}"""
        )
        assertEquals("group", file.version?.id)
        assertEquals(2, file.version?.version)
        assertTrue(file.markdown)
        assertTrue(file.copy(name = "notes", mimeType = "text/markdown; charset=utf-8").markdown)
        assertFalse(file.copy(name = "notes.bin").markdown)
    }

    @Test fun editingOneCellPreservesEveryOtherByteAndEscapesQuotes() {
        val source = "\uFEFFkey;value;extra\r\n\"é\";\"a\n\"\"b\";\r\nlast;c"
        val sheet = csvSheet(source.toByteArray(), false)
        assertEquals("a\n\"b", sheet.rows[1][1].value)
        assertEquals("", sheet.rows[1][2].value)
        assertEquals("\uFEFFkey;value;extra\r\n\"é\";\"1;\"\"2\";\r\nlast;c",
            sheet.rows[1][1].edit!!("1;\"2").decodeToString())
    }

    @Test fun rejectsInvalidEncodingBrokenQuotesAndExcessiveColumns() {
        for (bad in listOf(byteArrayOf(-1), "\"no end".toByteArray(), "\"bad\"suffix".toByteArray(),
            ",".repeat(5000).toByteArray(), byteArrayOf(0))) {
            assertTrue(runCatching { csvSheet(bad, false) }.isFailure)
        }
    }

    @Test fun tsvDoesNotSplitCommasOrLoseTrailingEmptyCells() {
        val sheet = csvSheet("a,b\t".toByteArray(), true)
        assertEquals(listOf("a,b", ""), sheet.rows.single().map { it.value })
        assertEquals("a,b\t\"x\ty\"", sheet.rows.single().last().edit!!("x\ty").decodeToString())
    }

    @Test fun xlsxEditsOnlyOneCellAndKeepsUntouchedParts() {
        val sheet = workbookSheet(book("<c r=\"A1\"><v>42</v></c><c r=\"C1\" t=\"inlineStr\"><is><t>Test</t></is></c>"))
        assertEquals(listOf("42", "", "Test"), sheet.rows.single().map { it.value })
        val updated = sheet.rows.single().last().edit!!("X & <Y>")
        assertEquals(listOf("42", "", "X & <Y>"), workbookSheet(updated).rows.single().map { it.value })
        assertEquals("17", workbookSheet(sheet.rows.single().first().edit!!("17")).rows.single().first().value)
    }

    @Test fun unsupportedWorkbookDoesNotOfferEdits() {
        val sheet = workbookSheet(book("<c r=\"A1\"><f>1+1</f><v>2</v></c><c r=\"B1\"><v>3</v></c>"))
        assertTrue(sheet.rows.single().all { it.edit == null })
        assertTrue(runCatching { workbookSheet(book("<!DOCTYPE a>")) }.isFailure)
    }

    @Test fun namespacedFormulasAreReadOnly() {
        val sheet = workbookSheet(book("""<c r="A1"><x:f xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main">1+1</x:f><v>2</v></c>"""))
        assertNull(sheet.rows.single().single().edit)
    }

    @Test fun oversizedCellCannotExhaustPreviewMemory() {
        val huge = "a".repeat(32768)
        val bytes = book("""<c r="A1" t="inlineStr"><is><t>$huge</t></is></c>""")
        assertTrue(runCatching { workbookSheet(bytes) }.isFailure)
    }

    @Test fun prefixedWorksheetsOpenAndKeepTheirValuesAfterAnEdit() {
        val cell = workbookSheet(book("""<x:c r="A1"><x:v>1</x:v></x:c>""", "x:")).rows.single().single()
        assertEquals("1", cell.value)
        assertEquals("2", workbookSheet(cell.edit!!("2")).rows.single().single().value)
    }

    private fun book(cells: String, prefix: String = ""): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write("""<${prefix}worksheet xmlns${if (prefix.isEmpty()) "" else ":x"}="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData><row r="1">$cells</row></sheetData></${prefix}worksheet>""".toByteArray())
            zip.closeEntry()
        }
        return bytes.toByteArray()
    }
}
