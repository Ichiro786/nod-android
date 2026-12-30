package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val ICON_MISS_TTL_MS = 15_000L

/** Owned by one paired repository, never shared across hosts or credentials. */
internal class LibraryIconCache<T : Any>(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val fetch: suspend (String) -> T?,
) {
    private data class Cached<T>(val value: T?, val expires: Long)
    private val entries = object : LinkedHashMap<String, Cached<T>>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached<T>>) = size > 64
    }
    // Coalesce requests for a row and its sheet, and bound network fan-out.
    private val locks = Array(6) { Mutex() }

    private fun cached(path: String) = synchronized(entries) { entries[path]?.takeIf { it.expires > clock() } }

    fun peek(paths: List<String>): T? = paths.firstNotNullOfOrNull { cached(it)?.value }

    // After a failed load only transport errors have no entry. Retry those promptly,
    // otherwise wait until the most recent negative entry has expired.
    fun retryDelayMs(paths: List<String>): Long {
        var wait = 1_500L
        for (path in paths) {
            if (!isSafeAppIconPath(path) && providerLogoName(path) == null) continue
            val entry = cached(path) ?: return 1_500L
            wait = maxOf(wait, entry.expires - clock())
        }
        return wait
    }

    suspend fun load(paths: List<String>): T? {
        for (path in paths.distinct()) {
            if (!isSafeAppIconPath(path) && providerLogoName(path) == null) continue
            currentCoroutineContext().ensureActive()
            val result = locks[(path.hashCode() ushr 1) % locks.size].withLock {
                cached(path)?.let { return@withLock it.value }
                val value = try {
                    fetch(path)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Transport failures aren't authoritative misses. Allow an immediate retry.
                    return@withLock null
                }
                currentCoroutineContext().ensureActive()
                val ttl = if (value == null) ICON_MISS_TTL_MS else 300_000L
                synchronized(entries) { entries[path] = Cached(value, clock() + ttl) }
                value
            }
            if (result != null) return result
        }
        return null
    }
}
