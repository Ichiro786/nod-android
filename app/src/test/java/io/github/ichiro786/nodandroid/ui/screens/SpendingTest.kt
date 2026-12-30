package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.*
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class SpendingTest {
    private fun view(json: String) = wire.decodeFromString<TrustView>(json)
    private fun task(at: String) = Task("t$at", "T", "done", at, at)
    private fun spendOf(json: String, tasks: List<Task> = emptyList()) = spend(view(json), tasks, emptyList(), ZoneOffset.UTC)

    @Test fun theFigureComesWithItsLimitResetAndCounts() {
        val spend = spendOf("""{"month":{"start":"2026-12-01T00:00:00Z","timeZone":"UTC","spentUsd":18.4},"limit":{"monthlyUsd":40}}""",
            listOf(task("2026-12-02T00:00:00Z"), task("2026-12-20T00:00:00Z"), task("2026-11-20T00:00:00Z")))!!
        assertEquals("$18.40", spend.amount)
        assertEquals("of your $40 monthly limit", spend.under)
        assertEquals("Resets Jan 1 · 2 tasks", spend.counts)
        assertEquals(.46f, spend.part!!, .001f)
    }

    @Test fun theMonthTurnsWhereTheComputerIs() {
        val spend = spendOf("""{"month":{"start":"2026-11-30T18:30:00Z","timeZone":"Asia/Kolkata","spentUsd":1}}""")!!
        assertEquals("Resets Jan 1", spend.counts)
        assertNull("no limit, no share of one", spend.part)
    }

    @Test fun zeroIsNeverShownForWorkWithoutAPrice() {
        assertNull(spendOf("""{"month":{"spentUsd":0,"planUsage":true},"limit":{"monthlyUsd":40}}""")!!.amount)
        assertNull(spendOf("""{"month":{"spentUsd":0,"unpriced":true}}""")!!.amount)
        assertEquals("a real zero is a real zero", "$0.00", spendOf("""{"month":{"spentUsd":0}}""")!!.amount)
    }

    @Test fun aHostWithoutARecordSaysNothingItDoesNotKnow() {
        assertNull(spendOf("""{"entries":[]}"""))
        assertEquals("Spend unavailable from your Nod", spendSummary(view("""{"entries":[]}""")))
    }

    @Test fun receiptsHoldOnlyWhatWasReported() {
        fun entry(json: String) = wire.decodeFromString<LedgerEntry>("""{"id":"a","at":"2026-12-01T00:00:00Z","title":"T","source":"chat"$json}""")
        assertEquals("claude-sonnet · $0.42 · 14 steps", entry(""","costUsd":0.42,"models":[{"model":"claude-sonnet"}]""").receipt(14))
        assertEquals("", entry("").receipt())
        assertEquals("on plan", entry(""","costUsd":0,"pricing":"plan"""").cost())
        assertEquals("no price", entry(""","costUsd":null,"pricing":"unpriced"""").cost())
        assertEquals("<$0.01", entry(""","costUsd":0.0004""").cost())
    }

    @Test fun spendNotesShowDayProgressPlanEstimateReservedBudgetAndWeek() {
        val full = view("""{
            "week":{"things":4,"actions":2,"spentUsd":0,"planUsd":1.25},
            "month":{
                "start":"2026-12-01T00:00:00Z","timeZone":"UTC","days":31,"elapsedDays":10.4,
                "spentUsd":12.0,"forecastUsd":36.0,"planUsd":5.5,"proactiveUsd":2.0,"planUsage":true
            },
            "limit":{"monthlyUsd":40,"reached":false},
            "preparation":{"monthlyUsd":5,"spentUsd":2.0,"reservedUsd":0.5,"reached":true,"exhausted":false}
        }""")
        val notes = spendNotes(full)
        assertTrue(notes.any { it == "Day 10 of 31" })
        assertTrue(notes.any { it == "Plan usage covered about $5.50 at API prices." })
        assertTrue(notes.any { it == "Proactive budget: $2.00 spent · $0.50 reserved of $5" })
        assertTrue(notes.any { it.contains("Some proactive work is paused") })
        assertTrue(notes.any { it == "Last 7 days: 4 things · 2 app actions · ~$1.25 on plan" })
        assertFalse(notes.any { it.contains("$0.00") })
    }

    @Test fun workUsageFormattingNeverShowsZeroForUnpricedTokens() {
        assertEquals("0", formatTokens(0.0))
        assertEquals("0", formatTokens(-10.0))
        assertEquals("450", formatTokens(450.0))
        assertEquals("1.5k", formatTokens(1500.0))
        assertEquals("2k", formatTokens(2000.0))
        assertEquals("2.4M", formatTokens(2_400_000.0))

        val unpriced = WorkCost(input = 1000.0, output = 200.0, pricingSignatures = listOf(null))
        assertTrue(unpriced.unpriced)
        assertEquals("no price · 1k in · 200 out", workUsageLine(unpriced))

        val priced = WorkCost(agentUsd = 0.004, input = 1000.0, output = 250.0,
            cacheRead = 500.0, cacheWrite = 100.0, cacheWrite1h = 50.0, pricingSignatures = listOf("sig"))
        assertFalse(priced.unpriced)
        assertEquals("<$0.01 · 1.6k in · 250 out · 500 cached · 100 write · 50 1h write", workUsageLine(priced))
    }

    @Test fun vaultWeekChannelAndReasonLabelsMatchHostContracts() {
        assertNull(vaultWeekSummary(VaultWeek(0, 0, 0)))
        assertEquals("Vault this week: 1 sign-in · 2 card uses · 1 held", vaultWeekSummary(VaultWeek(1, 2, 1)))
        assertEquals("Telegram", LedgerEntry("a", "2026-12-01T00:00:00Z", "T", "chat", channel = "telegram").channelLabel())
        assertEquals("API", LedgerEntry("a", "2026-12-01T00:00:00Z", "T", "chat", channel = "api").channelLabel())
        assertEquals("You asked for it", reasonText(LedgerReason("message", "do it", whole = true), ""))
        assertEquals("You said “send it”", reasonText(LedgerReason("message", "send it"), ""))
        assertEquals("Your schedule says “every morning”", reasonText(LedgerReason("schedule", "every morning"), ""))
        assertEquals("Your rule says “ask first”", reasonText(LedgerReason("rule", "ask first"), ""))
        assertEquals("The check failed", reasonText(null, "check_failed"))
        assertEquals("The check gave no usable answer", reasonText(null, "answer_rejected"))
        assertEquals("A page had instructions", reasonText(null, "injection"))
        assertEquals("Read-only work", reasonText(null, "readonly"))
    }
}
