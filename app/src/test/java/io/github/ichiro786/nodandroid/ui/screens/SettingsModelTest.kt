package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.LearnedSkill
import io.github.ichiro786.nodandroid.data.MemoryNote
import io.github.ichiro786.nodandroid.data.MemoryView
import io.github.ichiro786.nodandroid.data.NodIntegration
import io.github.ichiro786.nodandroid.data.PhonePreferences
import io.github.ichiro786.nodandroid.data.SpeechSettings
import io.github.ichiro786.nodandroid.data.SpeechVoice
import io.github.ichiro786.nodandroid.data.SpendLimit
import io.github.ichiro786.nodandroid.data.SpendMonth
import io.github.ichiro786.nodandroid.data.TrustView
import io.github.ichiro786.nodandroid.data.VaultStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsModelTest {
    @Test fun blocksFollowConceptThenDesktopOrder() {
        assertEquals(
            listOf("Header", "Nod", "Trust", "Phone", "More", "General", "Voice", "Skills", "ComputerUse", "Privacy", "Server", "Feedback"),
            SettingsBlock.entries.map { it.name },
        )
    }

    @Test fun sectionsScrollToTheirOwnBlock() {
        SettingsSection.entries.forEach { assertEquals(it.name, it.block.ordinal, it.item) }
        // The header is never a scroll target, and every section lands inside the list.
        assertTrue(SettingsSection.entries.all { it.item in 1 until SettingsBlock.entries.size })
        assertEquals(SettingsBlock.Phone, SettingsSection.Notifications.block)
        assertEquals(SettingsSection.Server, SettingsSection.forSlug("server"))
        assertEquals(SettingsSection.Phone, SettingsSection.forSlug("Appearance"))
        assertEquals(SettingsSection.Notifications, SettingsSection.forSlug("quiet-hours"))
    }

    @Test fun trustPagesHaveSettingsTitles() {
        assertEquals("Memory", TrustSegment.Memory.title())
        assertEquals("Vault", TrustSegment.Vault.title())
        assertEquals("Approval rules", TrustSegment.Rules.title())
        // Route arguments are segment names; every name must round-trip.
        TrustSegment.entries.forEach { assertEquals(it, TrustSegment.valueOf(it.name)) }
    }

    @Test fun spendingShowsMonthAgainstLimit() {
        assertEquals("$12.40 of $50 this month", spendSummary(TrustView(SpendMonth(12.4), SpendLimit(50.0))))
        assertEquals("$3.00 this month · no limit", spendSummary(TrustView(SpendMonth(3.0))))
        assertEquals("$3.00 this month · no limit", spendSummary(TrustView(SpendMonth(3.0), SpendLimit(0.0))))
        assertEquals("Monthly limit reached · $51.00", spendSummary(TrustView(SpendMonth(51.0), SpendLimit(50.0, reached = true))))
    }

    @Test fun appsCountOnlyWorkingConnections() {
        val apps = listOf(
            NodIntegration("gmail", "Gmail", status = "connected"),
            NodIntegration("drive", "Drive", status = "connected", reconnectRequired = true),
            NodIntegration("slack", "Slack"),
        )
        assertEquals("1 app connected", appsSummary(apps))
        assertEquals("No apps connected", appsSummary(emptyList()))
        assertEquals("2 apps connected", appsSummary(apps + NodIntegration("x", "X", status = "connected")))
    }

    @Test fun rulesShowFirstLine() {
        assertEquals("No custom rules", rulesSummary("  \n "))
        assertEquals("Ask before spending over $20", rulesSummary("\n- Ask before spending over $20\nNever email my boss"))
        val long = "a".repeat(60)
        assertEquals("a".repeat(47) + "…", rulesSummary(long))
    }

    @Test fun memoryVaultAndSkillsCount() {
        val note = MemoryNote("about/a.md", "about", "Likes tea", "stated", "2026-12-01T00:00:00Z")
        val skill = LearnedSkill("brief", "Morning brief", "")
        val view = MemoryView(true, false, listOf(note), emptyList(), listOf(skill), emptyList(), emptyList())
        assertEquals("1 note · saving on", memorySummary(view))
        assertEquals("0 notes · saving paused", memorySummary(view.copy(saving = false, notes = emptyList())))
        assertEquals("1 learned · 0 added", skillsSummary(view))
        val vault = listOf(VaultStatus("login", "1", "Bank"), VaultStatus("login", "2", "Mail"), VaultStatus("card", "3", "Visa"))
        assertEquals("2 logins · 1 card", vaultSummary(vault))
        assertEquals("0 logins · 0 cards", vaultSummary(emptyList()))
    }

    @Test fun phonePreferenceSummaries() {
        val on = PhonePreferences(timeZone = "Europe/London")
        assertEquals("22:00–08:00 · Europe/London", quietSummary(on))
        assertEquals("22:00–08:00 · UTC", quietSummary(PhonePreferences()))
        assertEquals("Off", quietSummary(on.copy(quietHoursEnabled = false)))
        assertEquals("Default check-ins · Proactive work paused", notificationSummary(on))
        assertEquals("Custom instructions · Proactive work on",
            notificationSummary(on.copy(notificationRule = "Only urgent", proactivePaused = false)))
    }

    @Test fun voiceNamesTheChosenVoice() {
        val voice = SpeechVoice("v1", "Juniper", "openai")
        assertEquals("No voice provider on your server", voiceSummary(SpeechSettings()))
        assertEquals("Voice messages on · no spoken replies", voiceSummary(SpeechSettings(transcription = true)))
        assertEquals("Automatic voice", voiceSummary(SpeechSettings(synthesis = true, voices = listOf(voice))))
        assertEquals("Juniper", voiceSummary(SpeechSettings(synthesis = true, speechVoice = "v1", voices = listOf(voice))))
        assertEquals("Saved voice is unavailable", voiceSummary(SpeechSettings(synthesis = true, speechVoice = "gone")))
    }
}
