package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.CancellationException

internal data class PreparedHistory(val links: List<PreparedLink>, val failures: Int)

/** The search endpoint returns a bounded list, not a cursor. Scan once per chat on demand. */
internal suspend fun NodApi.preparedHistory(home: Home): PreparedHistory {
    require(home.online && home.origin == pair.origin)
    val links = mutableListOf<PreparedLink>()
    var failures = 0
    val bots = home.bots.map { it.id }.filter(wireUuid::matches).distinct()
    for (bot in listOf<String?>(null) + bots) {
        val suffix = bot?.let { "&botId=$it" }.orEmpty()
        val hits = try {
            get<List<Message>>("messages/search?q=prepared$suffix")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is HttpFailure && e.code in listOf(401, 403, 429)) throw e
            failures++
            continue
        }
        val chat = home.copy(botId = bot, messages = hits, schedules = emptyList(), runs = emptyList())
        links += chat.preparedLinks().map { if (bot == home.botId) it else it.copy(messageId = null) }
    }
    return PreparedHistory(links.sortedByDescending { it.at }.distinctBy { it.id }, failures)
}
