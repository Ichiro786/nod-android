package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class WorkWireTest {
    @Test fun parsesScheduleRunStateAndHistoryCursor() {
        val schedule = wire.decodeFromString<Schedule>("""{
            "id":"s","title":"Read the brief","prompt":"Summarize","enabled":true,
            "revision":7,"timeZone":"UTC","cron":"0 8 * * *","monthlyUsd":2.3,
            "activeRun":{"runId":"run","turnId":"turn","status":"waiting","questionMessageId":null},
            "unknown":"future field"
        }""")
        assertEquals(7, schedule.revision)
        assertEquals("turn", schedule.activeRun?.turnId)
        assertEquals(2.3, schedule.monthlyUsd!!, 0.0)
        val history = wire.decodeFromString<Runs>("""{
            "runs":[{"id":"run","scheduleId":"s","status":"succeeded","createdAt":"2026-12-15T08:00:00Z","costUsd":0.1}],
            "nextCursor":"opaque"
        }""")
        assertEquals("opaque", history.nextCursor)
        assertEquals(0.1, history.runs.single().costUsd!!, 0.0)
    }

    @Test fun parsesLedgerNullsAndVaultPaymentMetadata() {
        val trust = wire.decodeFromString<TrustView>("""{
            "month":{"spentUsd":18.4,"forecastUsd":38.0,"planUsage":false},
            "limit":{"monthlyUsd":40,"reached":false},"taskUsd":null,
            "entries":[{"id":"e","at":"2026-12-15T10:00:00Z","title":"Check","source":"chat",
                "costUsd":null,"actions":[{"label":"Read calendar","because":{"kind":"approved"}}]}]
        }""")
        assertEquals(40.0, trust.limit!!.monthlyUsd, 0.0)
        assertNull(trust.taskUsd)
        assertEquals("approved", trust.entries.single().actions.single().because?.kind)
        val vault = wire.decodeFromString<VaultPage>("""{
            "entries":[{"id":"v","at":"2026-12-15T10:00:00Z","action":"card","origin":"shop",
                "task":"Buy lamp","reason":"payment","amount":{"minor":8640,"currency":"USD"}}]
        }""")
        assertEquals(ActivityFilter.Cards, vault.entries.single().filter)
        assertEquals(8640L, vault.entries.single().amount!!.minor)
    }
}
