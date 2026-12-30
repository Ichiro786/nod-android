package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.Serializable

/** Chats as the owner arranged them on this phone. Ids only; an empty id is Nod's main chat, which starts pinned. */
@Serializable
internal data class DrawerMemory(
    val recent: List<String> = emptyList(),
    val pinned: List<String> = listOf(""),
    // Independent of recent visits. Main chat always anchors the swipe cycle.
    val botOrder: List<String> = emptyList(),
) {
    fun visit(id: String?) = copy(recent = (listOf(id.orEmpty()) + (recent - id.orEmpty())).take(30))
    fun pin(id: String?) = copy(pinned = if (id.orEmpty() in pinned) pinned - id.orEmpty() else pinned + id.orEmpty())
}
