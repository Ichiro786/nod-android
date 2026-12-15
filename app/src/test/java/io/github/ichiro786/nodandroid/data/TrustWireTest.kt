package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class TrustWireTest {
    @Test fun importsAreaHeadingsAndBulletNotes() {
        val notes = parseNoteImport("""
            ```markdown
            Introductory text
            ## About you
            - No calls before 10 AM
            ## Preferences:
            1. Aisle seats
            ### People
            • Dana handles pricing
            ```
        """.trimIndent())
        assertEquals(listOf("about", "preferences", "people"), notes.map { it.area })
        assertEquals(listOf("No calls before 10 AM", "Aisle seats", "Dana handles pricing"), notes.map { it.text })
    }

    @Test fun acceptsPlainNotesAndSkipsOversizeLines() {
        assertEquals(listOf(ImportedNote("about", "No calls")),
            parseNoteImport("  No   calls\r\n" + "x".repeat(4001)))
    }

    @Test fun restoresOnlyTopLevelActiveNotesFromNodExport() {
        val notes = parseNoteImport("""
            # What Nod remembers about you
            - **Confirmed**: Explanation
            ## Confirmed
            ### Preferences
            - Choose \*aisle\* seats (until 2027-01-31)
              - “Source message” (Nod web, 2026-12-01)
            ## Mentioned once
            ### Routines
            - Keep a weekly log with \#tags and \[links\]
            ## Let go
            - ~~Old note~~ Archived by you.
            ## Skills Nod learned
            - Skill instructions
        """.trimIndent())
        assertEquals(listOf(
            ImportedNote("preferences", "Choose *aisle* seats"),
            ImportedNote("routines", "Keep a weekly log with #tags and [links]"),
        ), notes)
    }

    @Test fun checksStageAndAreaAndSearchesWithoutCaseSensitivity() {
        val view = wire.decodeFromString<MemoryView>("""{
          "saving":true,"sensitive":false,
          "notes":[{"path":"about/one","area":"about","text":"No Calls","status":"stated","updated":"2026-12-01"},
                   {"path":"about/two","area":"about","text":"Call Dana","status":"tentative","updated":"2026-12-01"},
                   {"path":"people/dana","area":"people","text":"Dana calls","status":"stated","updated":"2026-12-01"}],
          "archive":[],"skills":[],"addedSkills":[],"skillArchive":[]
        }""")
        assertEquals(listOf("about/one"), view.matchingNotes("CALL", "about", "stated").map { it.path })
    }

    @Test fun vaultOnlyKeepsDisplayMetadata() {
        val entries = wire.decodeFromString<List<VaultStatus>>("""[
          {"kind":"login","id":"a","label":"Dental","origin":"https://example.com","unreadable":true,
           "username":"private","usernameHint":"private","password":"private"},
          {"kind":"card","id":"b","label":"Visa","brand":"Visa","last4":"4242","cardNumber":"private"},
          {"kind":"card","id":"c","label":"Another card","brand":"Visa","last4":"private"}
        ]""")
        assertEquals("https://example.com", entries[0].origin)
        assertTrue(entries[0].unreadable)
        assertEquals("Visa ending 4242", entries[1].displayTitle)
        assertEquals("Another card", entries[2].displayTitle)
        assertFalse(entries.toString().contains("private"))
        assertEquals(VaultStatus("login", "a", "Dental", "https://example.com", unreadable = true), entries[0])
    }

    @Test fun rulesPatchCanClearRulesAndOnlyWritesItsOwnField() {
        assertEquals("""{"rules":""}""", rulesPatch("").toString())
        assertThrows(IllegalArgumentException::class.java) { rulesPatch("x".repeat(4001)) }
    }

    @Test fun skillImportBindsExactReviewedSourceToHash() {
        val source = SkillSource("text", "  # Skill\nKeep indentation.")
        assertEquals(setOf("text"), source.payload().keys)
        assertEquals("""{"text":"  # Skill\nKeep indentation.","hash":"reviewed"}""", source.payload("reviewed").toString())
    }
}
