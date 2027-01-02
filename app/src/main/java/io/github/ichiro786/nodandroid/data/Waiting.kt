package io.github.ichiro786.nodandroid.data

/** What waits on the owner in this chat, each item once. The pill, badges, inbox and avatar all read this. */
internal data class Waiting(val cards: List<Message>, val tasks: List<Task>, val payments: Int) {
    val count get() = cards.size + tasks.size + payments
}

/** What the owner would see. Two requests may differ only in details the host withheld, so each keeps its own ID. */
private fun Message.sameRequest(): Any? = approval?.takeIf { text.isNotBlank() }
    ?.let { listOf(botId, speakerBotId, it.copy(id = ""), text, displayText, work) }

/** Newest copy of each waiting card. An older copy returns once the newer one is settled, and is never answered with it. */
internal fun List<Message>.newestRequests(): List<Message> {
    val seen = mutableSetOf<Any>()
    return asReversed().filter { card ->
        val keys = listOfNotNull(card.approval?.id?.takeIf { it.isNotBlank() }?.let { "approval:$it" },
            card.interaction?.id?.let { "interaction:$it" }, card.sameRequest())
        keys.none { it in seen }.also { seen.addAll(keys) }
    }.asReversed()
}

/** Every copy on screen must read the same, and only the newest may be answered. */
internal fun List<Message>.soleRequest(reviewed: Message): Boolean {
    val copies = filter { it.approval != null && it.approval.id == reviewed.approval?.id }
    return copies.lastOrNull() == reviewed && copies.all { it == reviewed || it.sameRequest() != null && it.sameRequest() == reviewed.sameRequest() }
}

private fun Home.openCards() = messages.filter {
    it.pending && it.interaction?.open != false && it.id !in answered && it.id !in hidden && it.turnId !in verification
}

internal fun Home.waiting(): Waiting {
    val open = openCards()
    val cards = messages.filter { it.approval != null || it.answerChoices != null }.associateBy { it.id }
    val linked = open.mapNotNull { card -> card.work?.takeIf { it.kind == "task" }?.id }.toSet()
    val waiting = tasks.filter { task ->
        // The host points a waiting task at the very card that asked, so the two are one item.
        val card = cards[task.questionMessageId]
        task.status == "needs_you" && task.id !in linked && (card == null ||
            (!card.pending || card.interaction?.open == false) && card.choiceAnswer == null && card.approval?.state !in setOf("working", "done", "declined"))
    }.distinctBy { it.id }
    return Waiting(open.newestRequests(), waiting, verification.size)
}

/** Older copies of a request that is asked again further down. */
internal fun Home.askedAgain(): Set<String> {
    val open = openCards()
    return if (open.size < 2) emptySet() else open.map { it.id }.toSet() - open.newestRequests().map { it.id }.toSet()
}
