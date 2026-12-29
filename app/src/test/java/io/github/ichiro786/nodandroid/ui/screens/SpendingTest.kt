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
}
