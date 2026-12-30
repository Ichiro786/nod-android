package io.github.ichiro786.nodandroid.data

/** One emoji on a message and who put it there: `user` is the owner, anything else is Nod. */
internal data class ReactionGroup(val emoji: String, val actors: List<String>, val waiting: Boolean = false) {
    val mine get() = OwnerActor in actors
    val nod get() = actors.any { it != OwnerActor }
    val who get() = listOfNotNull("You".takeIf { mine }, "Nod".takeIf { nod }).joinToString(" and ")
}

internal const val OwnerActor = "user"

/** The owner's reaction as they last left it: a tap shows at once, before the server confirms it. */
internal fun Home.ownReaction(message: Message): String? {
    val wanted = reacting[message.id] ?: return message.reaction
    return wanted.ifEmpty { null }
}

/** Reactions to draw under [message]. The owner's is the pending one while it is being saved. */
internal fun Home.reactionGroups(message: Message): List<ReactionGroup> {
    val own = ownReaction(message)
    val others = message.reactions.filter { it.actor != OwnerActor }
    val waiting = message.id in reacting
    val shown = others.map { it.reaction to it.actor } + listOfNotNull(own?.let { it to OwnerActor })
    return shown.groupBy({ it.first }, { it.second }).map { (emoji, actors) ->
        ReactionGroup(emoji, actors.distinct(), waiting && OwnerActor in actors)
    }
}

/**
 * Whether the owner may react. The host turns a reaction into a reply, which would answer an open question or land in
 * a payment check, so it waits until those are settled.
 */
internal fun Home.canReact(message: Message) = online && message.botId == botId && message.row == ChatRow.Reply &&
    !message.pending && verification.isEmpty() && message.id !in hidden && !sending &&
    messages.none { it.pending && it.id !in answered && it.id !in hidden }

/** [message] with the owner's reaction saved as [emoji]. */
internal fun Message.reacted(emoji: String?) = copy(reaction = emoji,
    reactions = reactions.filter { it.actor != OwnerActor } + listOfNotNull(emoji?.let { Reaction(OwnerActor, it) }))

/** Drops pending reactions the server already shows. */
internal fun Home.settleReactions(): Home {
    val settled = reacting.filter { (id, wanted) -> messages.any { it.id == id && it.reaction.orEmpty() == wanted } }.keys
    return if (settled.isEmpty()) this
    else copy(reacting = reacting - settled, failures = failures - settled.map { "react:$it" }.toSet())
}
