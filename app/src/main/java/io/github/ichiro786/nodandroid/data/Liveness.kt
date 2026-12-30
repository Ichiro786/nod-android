package io.github.ichiro786.nodandroid.data

/** How long a dropped link may stay Connected while it reconnects before the offline banner shows. */
internal const val LinkGraceMs = 4_000L

/** A snapshot this recent still counts as Connected when the app comes back to the foreground. */
internal const val FreshSnapshotMs = 60_000L

/**
 * Decides when a lost link is shown. A closed event stream or an unanswered request while Connected is usually a
 * blip (a proxy idle close, a network handover, airplane mode for a second), so the app keeps showing Connected
 * for [graceMs] while it reconnects. A server that answered with an error is shown at once. Times are elapsed
 * realtime in ms, including deep sleep, so a phone asleep in a pocket never counts as fresh.
 */
internal class Liveness(private val graceMs: Long = LinkGraceMs, private val freshMs: Long = FreshSnapshotMs) {
    private var snapshotAt: Long? = null
    private var lostAt: Long? = null

    /** A /state snapshot applied at [now]. */
    fun snapshot(now: Long) {
        snapshotAt = now
        lostAt = null
    }

    /** The event stream opened again: the link is back, even before the next snapshot lands. */
    fun reached() {
        lostAt = null
    }

    /** Backgrounded: time away isn't a failure, so the next one starts a new grace period. */
    fun paused() {
        lostAt = null
    }

    /** A different server or no server: nothing seen so far applies. */
    fun reset() {
        snapshotAt = null
        lostAt = null
    }

    /** The last good snapshot is under [freshMs] old, so coming back needn't show Checking. */
    fun fresh(now: Long) = snapshotAt?.let { now - it in 0L until freshMs } == true

    /**
     * A failure at [now]. Returns how many ms to keep showing Connected; 0 means show it now.
     * Only a network failure ([network]) while [connected] is held, and only until the first one's grace runs out.
     */
    fun hold(now: Long, connected: Boolean, network: Boolean): Long {
        if (!connected || !network) {
            lostAt = null
            return 0
        }
        val since = lostAt ?: now.also { lostAt = it }
        return (graceMs - (now - since)).coerceAtLeast(0)
    }
}

/** No answer from the server at all (no route, timeout, a closed stream), as opposed to an HTTP error status. */
internal fun Exception.isNetworkFailure() = this is java.io.IOException && (this !is HttpFailure || code == 0)

/** An HTTP 200 followed by immediate EOF is not a recovery. Only a stable stream resets backoff. */
internal class LinkBackoff(private val jitter: () -> Long = { kotlin.random.Random.nextLong(250) }) {
    private var base = 500L

    fun next(openMs: Long = 0): Long {
        if (openMs >= 15_000) base = 500L
        val wait = (base + jitter()).coerceAtMost(20_000L)
        base = (base * 2).coerceAtMost(20_000L)
        return wait
    }
}
