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
}
