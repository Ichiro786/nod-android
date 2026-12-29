package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable

/** The end of the main chat, kept encrypted on this phone so reopening Nod shows it at once. */
@Serializable
internal data class ChatCache(
    val thread: String,
    val cleared: String?,
    val messages: List<Message>,
    val bots: List<Bot>,
)

private const val CachedMessages = 40

/**
 * What to keep of this chat, or null when it is not the main chat's settled state. Nothing waiting on the owner is
 * saved: an approval or question must come from the server, never from this phone.
 */
internal fun Home.chatCache(): ChatCache? {
    if (botId != null || !online || thread.isBlank() || verification.isNotEmpty()) return null
    return ChatCache(thread, cleared, messages.filterNot { it.pending || it.id in hidden }.takeLast(CachedMessages), bots)
}

/** Shows [cache] until the server answers. It never replaces anything already loaded. */
internal fun Home.restore(cache: ChatCache): Home =
    if (botId != null || thread.isNotBlank() || messages.isNotEmpty() || refreshCount > 0) this
    else copy(thread = cache.thread, cleared = cache.cleared, messages = cache.messages, bots = cache.bots)
