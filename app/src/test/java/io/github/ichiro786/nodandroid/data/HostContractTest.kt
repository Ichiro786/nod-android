package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

/** Reduced fixtures from nod-v0.11.2 src/shared/contracts.ts and src/server/app.ts. */
class HostContractTest {
    @Test fun delegatedSpeakerIsDistinctFromTheConversation() {
        val state = wire.decodeFromString<Snapshot>("""{
            "threadId":"main","messages":[{"id":"m","role":"assistant","speakerBotId":"a",
              "speakerName":"Maps","botId":null,"reactions":[{"actor":"assistant","reaction":"👍"}]}],
            "turns":[{"id":"u","status":"waiting","handoffMessageId":"m"}],
            "verificationRequests":[{"id":"p","kind":"payment","turnId":"u"}],
            "phoneOffer":{"trigger":"first_answer","channels":["telegram"]}
        }""")
        val message = state.messages.single()
        assertNull(message.botId)
        assertEquals("Maps", message.speakerName)
        assertEquals("assistant", message.reactions.single().actor)
        assertEquals("m", state.turns.single().handoffMessageId)
        assertEquals("p", state.verificationRequests.single().id)
        assertEquals("first_answer", state.phoneOffer?.trigger)
    }

    @Test fun lateActivityCannotReviveACompletedTurnOrWaitingCard() {
        val home = Home(connection = Connection.Connected, inactiveTurns = setOf("done", "waiting"), recent = true)
            .withActivity(listOf(Step("done", "now"), Step("waiting", "now")))
        assertFalse(home.working)
        assertEquals(NodState.Idle, home.state)
        assertEquals("new", home.withActivity(listOf(Step("new", "now"))).current.single().turnId)
    }
}
