package io.github.ichiro786.nodandroid

import io.github.ichiro786.nodandroid.data.*
import org.junit.Assert.*
import org.junit.Test

class ChatWireTest {
    @Test fun botStateAndHistoryIgnoreFuturePresentationTypes() {
        val state = wire.decodeFromString<Snapshot>("""{
            "threadId":"t","messages":[],"turns":[],
            "bots":[{"id":"b","name":"Scout","model":{"connectionId":"c","modelId":"m","effort":"low"}}],
            "verificationRequests":[{"id":"v","turnId":"turn","kind":"payment","botId":"b"}]
        }""")
        val history = wire.decodeFromString<Page>("""{
            "hasMore":true,"messages":[
                {"id":"item","role":"assistant","botId":"b","text":"Plan","reaction":"👍",
                 "suggestions":{"intro":"Try this","tasks":[{"title":"Draft","request":"Draft a plan","source":"chat"}]},
                 "presentation":{"type":"future","version":2,"items":false,"title":"Preview"}},
                {"id":"file","role":"user","botId":"b","attachments":[{"id":"a","name":"note.txt","size":12}]}
            ]
        }""")
        assertEquals("m", state.bots.single().model.selection()?.modelId)
        assertEquals(state.bots.single().id, state.verificationRequests.single().botId)
        assertTrue(history.messages.all { it.botId == "b" })
        val first = history.messages.first()
        assertEquals("Draft a plan", first.suggestions?.tasks?.single()?.request)
        // A future type or version renders what text it has (here, only its title) and ignores fields it can't read.
        assertEquals("Preview", first.card()?.title)
        assertTrue(first.card()!!.columns.isEmpty())
        assertEquals("Plan", first.text)
        assertEquals("👍", first.reaction)
        assertEquals("note.txt", history.messages.last().attachments.single().name)
    }
}
