package io.github.ichiro786.nodandroid.data

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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

    @Test fun parsesFullLedgerStepsCommandsUsageAndVaultWeekFields() {
        val trust = wire.decodeFromString<TrustView>("""{
            "week":{"things":12,"actions":3,"spentUsd":2.5,"planUsd":4.25},
            "month":{
                "start":"2026-12-01T00:00:00Z","timeZone":"America/New_York","days":31,"elapsedDays":15.5,
                "spentUsd":18.4,"forecastUsd":36.8,"planUsd":9.1,"daily":[1.2,0,3.4],
                "unpriced":true,"planUsage":true,"proactiveUsd":2.1
            },
            "limit":{"monthlyUsd":40,"reached":false},
            "taskUsd":5,
            "preparation":{"monthlyUsd":5,"spentUsd":2.1,"reservedUsd":0.75,"reached":true,"exhausted":false},
            "entries":[{
                "id":"11111111-1111-1111-1111-111111111111","messageId":"22222222-2222-2222-2222-222222222222",
                "at":"2026-12-15T10:00:00Z","title":"Check mail","source":"chat","channel":"telegram",
                "error":null,"costUsd":0.42,
                "models":[{"provider":"anthropic","model":"claude-sonnet","billing":"api"}],
                "actions":[{"label":"Gmail: list messages","read":true,"because":{"kind":"message","text":"check mail","whole":true}}]
            }],
            "next":{"at":"2026-12-15T09:00:00Z","id":"33333333-3333-3333-3333-333333333333"}
        }""")
        assertEquals(12, trust.week!!.things)
        assertEquals(3, trust.week!!.actions)
        assertEquals(4.25, trust.week!!.planUsd, 0.0)
        assertEquals(31, trust.month!!.days)
        assertEquals(15.5, trust.month!!.elapsedDays!!, 0.0)
        assertEquals(9.1, trust.month!!.planUsd!!, 0.0)
        assertEquals(listOf(1.2, 0.0, 3.4), trust.month!!.daily)
        assertEquals(0.75, trust.preparation!!.reservedUsd!!, 0.0)
        val entry = trust.entries.single()
        assertEquals("telegram", entry.channel)
        assertTrue(entry.actions.single().read)
        assertTrue(entry.actions.single().because!!.whole)

        val steps = wire.decodeFromString<LedgerSteps>("""{
            "total":1,
            "steps":[{
                "at":"2026-12-15T10:00:01Z","kind":"tool","title":"Workspace command","helper":true,"failed":true,
                "command":{"id":"44444444-4444-4444-4444-444444444444","command":"ls","state":"failed","exitCode":2}
            }]
        }""")
        assertTrue(steps.steps.single().helper)
        assertTrue(steps.steps.single().failed)
        assertEquals(2, steps.steps.single().command!!.exitCode)

        val fullCommand = wire.decodeFromString<LedgerCommand>("""{
            "command":{
                "id":"44444444-4444-4444-4444-444444444444","command":"ls","state":"finished","exitCode":0,
                "output":"ok","helper":true,"startedAt":"2026-12-15T10:00:01Z","finishedAt":"2026-12-15T10:00:02Z"
            }
        }""").command
        assertTrue(fullCommand.helper)
        assertEquals("2026-12-15T10:00:01Z", fullCommand.startedAt)
        assertEquals("2026-12-15T10:00:02Z", fullCommand.finishedAt)
        assertEquals("ok", fullCommand.output)

        val usage = wire.decodeFromString<WorkUsage>("""{
            "lanes":{
                "chat":{"input":1000,"output":250,"cacheRead":500,"cacheWrite":100,"cacheWrite1h":50,
                    "agentUsd":0.12,"otherUsd":0.03,"models":["claude-sonnet"],"pricingSignatures":["sig1"],
                    "tokensAbove":[[100000,120000,400,0,0,0]]},
                "schedule":{"input":800,"output":100,"cacheRead":0,"cacheWrite":0,"agentUsd":0,"otherUsd":0,
                    "models":["local-model"],"pricingSignatures":[null],"tokensAbove":[]}
            },
            "schedules":{},
            "tasks":{},
            "own":[{
                "kind":"schedule","task":null,
                "schedule":{"connectionId":"conn1","modelId":"gpt-5","effort":"low"},
                "input":2000,"output":500,"cacheRead":0,"cacheWrite":0,"agentUsd":0.2,"otherUsd":0,"models":["gpt-5"]
            }]
        }""")
        val chat = usage.lanes.getValue("chat")
        assertEquals(0.15, chat.total, 0.0001)
        assertEquals(1600.0, chat.totalInputTokens, 0.0)
        assertEquals(1850.0, chat.totalTokens, 0.0)
        assertFalse(chat.unpriced)
        assertEquals(100000.0, chat.tokenBands.single().threshold, 0.0)
        assertEquals(120000.0, chat.tokenBands.single().input, 0.0)
        assertTrue(usage.lanes.getValue("schedule").unpriced)
        assertEquals("gpt-5", usage.own.single().schedule!!.modelId)

        val vault = wire.decodeFromString<VaultPage>("""{
            "week":{"signIns":4,"payments":1,"held":2},
            "entries":[{"id":"v","at":"2026-12-15T10:00:00Z","action":"sign_in","origin":"https://shop.example",
                "itemId":"55555555-5555-5555-5555-555555555555","itemKind":"login","task":"Check order","reason":"owner"}]
        }""")
        assertEquals(4, vault.week!!.signIns)
        assertEquals(1, vault.week!!.payments)
        assertEquals(2, vault.week!!.held)
        assertEquals("55555555-5555-5555-5555-555555555555", vault.entries.single().itemId)
    }

    @Test fun exportRangeValidatesDatesModesAndSessionUuid() {
        val today = LocalDate.of(2026, 12, 15)
        val session = "11111111-2222-3333-4444-555555555555"
        assertEquals(ActivityExportRequest(session = session), exportRange(ExportRangeMode.All, today, session = session.uppercase()))
        assertEquals(ActivityExportRequest("2026-12-01", "2026-12-15"), exportRange(ExportRangeMode.ThisMonth, today, LocalDate.of(2026, 12, 1)))
        assertEquals(ActivityExportRequest("2026-12-09", "2026-12-15"), exportRange(ExportRangeMode.Last7Days, today))
        assertEquals(ActivityExportRequest("2026-11-16", "2026-12-15"), exportRange(ExportRangeMode.Last30Days, today))
        assertEquals(ActivityExportRequest("2026-12-10", "2026-12-12", session),
            exportRange(ExportRangeMode.Custom, today, customFrom = "2026-12-10", customTo = "2026-12-12", session = session))
        assertNull(exportRange(ExportRangeMode.Custom, today, customFrom = "2026-12-12", customTo = "2026-12-10"))
        assertNull(exportRange(ExportRangeMode.Custom, today, customFrom = "not-a-date", customTo = "2026-12-10"))
        assertNull(exportRange(ExportRangeMode.All, today, session = "1-2-3-4-5"))
        assertNull(exportRange(ExportRangeMode.ThisMonth, today, monthStart = LocalDate.of(2026, 12, 20)))
    }

    @Test fun ledgerRepositorySendsOptionalFiltersAndRedactsExportToken() = runBlocking {
        val seen = mutableListOf<String>()
        val token = "syntheticTokenForUnitTestsOnly0123456789abc"
        val pair = Pairing.create("https://nod.example", token)!!
        val api = NodApi(pair, Interceptor { chain ->
            val url = chain.request().url
            seen += url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")
            val isExport = url.encodedPath.endsWith("/trust/export")
            val body = if (isExport) "Time,Request\r\n2026-12-15,leaked $token\r\n" else """{"entries":[]}"""
            val media = (if (isExport) "text/csv; charset=utf-8" else "application/json").toMediaType()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody(media))
                .build()
        })
        val repo = WorkRepository(api, onChanged = {}, onRunStarted = {})
        val cursor = LedgerCursor("2026-12-15T10:00:00Z", "11111111-1111-1111-1111-111111111111")
        val session = "22222222-2222-2222-2222-222222222222"
        val item = "33333333-3333-3333-3333-333333333333"
        repo.statements(cursor, session)
        repo.vault(cursor, "https://shop.example", item)
        val file = File.createTempFile("nod-ledger-test-", ".csv")
        try {
            repo.export(file, "2026-12-01", "2026-12-15", session)
            val csv = file.readText()
            assertFalse(csv.contains(token))
            assertTrue(csv.contains("[redacted]"))
        } finally {
            file.delete()
        }
        assertTrue(seen[0].contains("session=$session"))
        assertTrue(seen[0].contains("id=${cursor.id}"))
        assertTrue(seen[1].contains("item=$item"))
        assertTrue(seen[1].contains("origin=https%3A%2F%2Fshop.example"))
        assertTrue(seen[2].contains("from=2026-12-01"))
        assertTrue(seen[2].contains("to=2026-12-15"))
        assertTrue(seen[2].contains("session=$session"))
    }

    @Test fun parsesScheduleObservationsActiveRunDetailsAndQuietRuns() {
        val schedule = wire.decodeFromString<Schedule>("""{
            "id":"s1","title":"Check fare","prompt":"Check train fare","enabled":true,
            "revision":3,"timeZone":"UTC","cron":"0 8 * * *",
            "baselineObservation":{"status":"verified","sourceUrl":"https://rail.example/fare","summary":"Base fare","checkedAt":"2026-12-14T08:00:00Z","value":"$42"},
            "activeRun":{"runId":"run-1","turnId":"turn-1","status":"waiting","questionMessageId":"11111111-1111-4111-8111-111111111111"}
        }""")
        assertEquals("verified", schedule.baselineObservation?.status)
        assertEquals("$42", schedule.baselineObservation?.value)
        assertEquals("run-1", schedule.activeRun?.runId)
        assertEquals("11111111-1111-4111-8111-111111111111", schedule.activeRun?.questionMessageId)

        val history = wire.decodeFromString<Runs>("""{
            "runs":[
                {"id":"r1","scheduleId":"s1","turnId":"t1","scheduledFor":"2026-12-15T07:55:00Z","timeZone":"UTC","status":"succeeded","createdAt":"2026-12-15T08:00:00Z","quiet":true,"attachmentMessageId":"22222222-2222-4222-8222-222222222222","observation":{"status":"unavailable","sourceUrl":"https://rail.example/fare","summary":"Timed out","checkedAt":"2026-12-15T08:00:00Z","value":null}},
                {"id":"r2","scheduleId":"s1","status":"succeeded","createdAt":"2026-12-14T08:00:00Z"}
            ],
            "nextCursor":null
        }""")
        val first = history.runs[0]
        assertEquals("t1", first.turnId)
        assertEquals("2026-12-15T07:55:00Z", first.scheduledFor)
        assertTrue(first.quiet)
        assertEquals("22222222-2222-4222-8222-222222222222", first.attachmentMessageId)
        assertEquals("unavailable", first.observation?.status)
        assertNull(first.observation?.value)

        val legacy = history.runs[1]
        assertNull(legacy.turnId)
        assertNull(legacy.scheduledFor)
        assertFalse(legacy.quiet)
        assertNull(legacy.observation)
        assertNull(legacy.attachmentMessageId)
    }
}
