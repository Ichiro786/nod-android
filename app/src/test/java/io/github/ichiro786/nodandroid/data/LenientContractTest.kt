package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.decodeFromString
import io.github.ichiro786.nodandroid.ui.screens.statusLabel
import org.junit.Assert.*
import org.junit.Test

/** Host answers the phone wasn't built for: extra fields, nulls where it has a default, states it has never heard of. */
class LenientContractTest {
    @Test fun nullsAndNewFieldsKeepTheList() {
        val tasks = wire.decodeFromString<List<Task>>("""[{"id":"a","title":"Book","status":"paused_by_weather","createdAt":"","updatedAt":"","now":null,"steps":null,"waitingFor":null,"mood":"sunny"},
            {"id":"b","title":"Call","status":"running","createdAt":"","updatedAt":""}]""")
        assertEquals(listOf("a", "b"), tasks.map { it.id })
        assertEquals("Paused by weather", tasks[0].status.statusLabel())
        assertTrue(tasks[0].steps.isEmpty())
    }

    @Test fun aSnapshotSurvivesNullCollections() {
        val state = wire.decodeFromString<Snapshot>("""{"threadId":"t","messages":[{"id":"m","role":"assistant","text":"Hi","attachments":null}],"turns":[],"activity":null,"bots":null,"hiddenMessageIds":null,"weather":{}}""")
        assertEquals("Hi", state.messages.single().text); assertTrue(state.bots.isEmpty())
    }

    @Test fun spendAbsentIsAbsentNotZero() {
        assertNull(wire.decodeFromString<TrustView>("""{"entries":null}""").month)
        assertNull(wire.decodeFromString<TrustView>("""{"month":null,"limit":null,"taskUsd":null}""").month)
        assertEquals(1.5, wire.decodeFromString<TrustView>("""{"month":{"spentUsd":1.5,"planUsage":null}}""").month!!.spentUsd, 0.0)
    }

    @Test fun anOlderMemoryAnswerStillOpens() {
        assertTrue(wire.decodeFromString<MemoryView>("""{"saving":true,"sensitive":false,"notes":[]}""").skills.isEmpty())
    }
}
