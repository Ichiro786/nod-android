package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SnapshotTimeoutTest {
    // Inspect actual request budgets without sleeping for a production timeout.
    private fun checkSnapshots(inspect: (Interceptor.Chain) -> Unit) = runBlocking {
        val pair = checkNotNull(Pairing.create("https://nod.example.com", "x".repeat(48)))
        val api = NodApi(pair, Interceptor { chain ->
            inspect(chain)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("{}".toResponseBody("application/json".toMediaType())).build()
        })
        for (path in listOf("state", "tasks", "bots/example/messages", "schedules", "schedule-runs?id=1")) {
            assertEquals("{}", api.request(path))
        }
    }

    @Test fun progressingSnapshotsHaveNoTotalTimeLimit() = checkSnapshots { chain ->
        val timeout = chain.call().timeout()
        assertEquals(0L, timeout.timeoutNanos())
        assertFalse(timeout.hasDeadline())
    }

    @Test fun stalledSnapshotsStillHaveShortConnectAndReadLimits() = checkSnapshots { chain ->
        assertEquals(6_000, chain.connectTimeoutMillis())
        assertEquals(12_000, chain.readTimeoutMillis())
    }
}
