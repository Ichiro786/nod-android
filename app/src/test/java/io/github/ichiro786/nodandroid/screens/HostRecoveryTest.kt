package io.github.ichiro786.nodandroid.screens

import io.github.ichiro786.nodandroid.data.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import org.junit.Assert.*
import org.junit.Test

class HostRecoveryTest : ScreenRig() {
    @Test fun failedSnapshotRetriesEvenWhenTheStreamNeverClosesOrEmits() {
        launch()
        val streams = host.requests.count { it.first == "GET events" }
        host.failing["state"] = 503
        rule.runOnUiThread { repository.refresh() }
        pump { repository.home.value.connection == Connection.Offline }
        assertTrue(repository.home.value.messages.any { it.text.startsWith("On it.") })
        host.failing.clear()
        pump { repository.home.value.online }
        assertEquals(streams, host.requests.count { it.first == "GET events" })
    }

    @Test fun blockedTasksDoNotHoldUpTheNextChatSnapshot() {
        val pair = checkNotNull(Pairing.create("https://nod.example.com", "t".repeat(48)))
        runBlocking { store.save(pair, newPairing = false) }
        val release = CountDownLatch(1)
        val waiting = CountDownLatch(1)
        repository = NodRepository(store) { saved ->
            NodApi(saved, Interceptor { chain ->
                if (chain.request().url.encodedPath == "/api/tasks") {
                    waiting.countDown()
                    release.await(20, TimeUnit.SECONDS)
                }
                host.intercept(chain)
            })
        }
        try {
            rule.runOnUiThread { repository.visible(true) }
            pump { repository.home.value.online && waiting.count == 0L }
            assertTrue(repository.home.value.messages.isNotEmpty())
            host.messages = emptyList()
            host.emit("""{"type":"refresh","eventRevision":"42"}""")
            pump { repository.home.value.messages.isEmpty() }
            assertTrue(repository.home.value.online)
            assertEquals(0, repository.home.value.refreshCount)
        } finally {
            release.countDown()
        }
        pump { repository.home.value.refreshCount > 0 }
    }
}
