package io.github.ichiro786.nodandroid.screens

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

/** Counts which composables run while a reply streams in, so settled messages stay free. */
@OptIn(InternalComposeTracingApi::class)
class StreamCostTest : ScreenRig() {
    private val runs = HashMap<String, Int>()
    private var counting = false

    @After fun stopTracing() = Composer.setTracer(null)

    @Test fun onlyTheLiveReplyWorksWhileTokensArrive() {
        host.turns = """[{"id":"${uuid(95)}","status":"running","source":"user"}]"""
        launch()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = counting
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                if ("nodandroid" in info) runs.merge(info.substringBefore(" (").substringAfterLast("nodandroid."), 1, Int::plus)
            }
            override fun traceEventEnd() = Unit
        })
        val words = 40
        counting = true
        repeat(words) { n ->
            host.emit("""{"type":"delta","turnId":"${uuid(95)}","streamId":"live","text":"word$n "}""")
            pump({ "No token $n" }) { repository.home.value.streams.active.values.any { "word$n " in it.text } }
        }
        counting = false
        fun ran(name: String) = runs[name] ?: 0
        // Proof that the counter sees the live reply at all.
        assertTrue("$runs", ran("ui.screens.ReplyText") >= words / 2)
        // The shell and every settled message: a few passes when the reply appears, none per token.
        for (name in listOf("ui.NodApp", "ui.screens.ChatScreen", "ui.screens.ChatComposer", "ui.components.NodDrawer", "ui.screens.Bubble"))
            assertTrue("$name ran ${ran(name)} times for $words tokens", ran(name) <= 3)
        assertTrue("$runs", ran("ui.screens.MessageActions") < words / 2)
        assertTrue("$runs", ran("ui.components.NodAvatar") <= 3)
    }

    @Test fun scheduleHistoryIsFetchedWhenAScheduleMovesNotOnEveryEvent() {
        launch()
        fun fetched(path: String) = host.requests.count { it.first == "GET $path" }
        fun event() {
            val seen = repository.home.value.refreshCount
            host.emit("""{"type":"refresh"}""")
            pump({ "No refresh" }) { repository.home.value.refreshCount > seen }
        }
        val runs = fetched("schedule-runs")
        val tasks = fetched("tasks")
        repeat(3) { event() }
        assertEquals(runs, fetched("schedule-runs"))
        assertTrue(fetched("tasks") >= tasks + 3)
        val shown = repository.home.value.runs
        assertTrue(shown.isNotEmpty())
        // The snapshot shows a schedule at work, then finished.
        host.turns = """[{"id":"${uuid(96)}","status":"running","source":"schedule"}]"""
        event()
        assertEquals(runs + 1, fetched("schedule-runs"))
        // What the owner asks for is always fetched.
        rule.runOnUiThread { repository.refresh() }
        pump({ "No fetch" }) { fetched("schedule-runs") == runs + 2 }
    }
}
