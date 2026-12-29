package io.github.ichiro786.nodandroid.data

internal fun activityLabel(label: String?) = label?.trim()?.takeIf {
    it.length in 1..120 && it.none { char -> char in "{}<>[]`" || char.isISOControl() }
}

// The host's activity.ts mixes thought summaries into step. Use only public tool labels and titles.
internal val Step.displayLabel get() = when (doing) {
    "queued" -> "Queued"
    "model" -> "Thinking"
    "tool" -> activityLabel(tool) ?: "Using a tool"
    else -> activityLabel(title) ?: "Working"
}

// Home.current already excludes other chats, background work and turns closed by a snapshot.
// Activity.recent is newest first on the wire, with at most four completed actions per turn.
// A request the host turned into a task fills in only when this chat has no turn of its own.
internal fun Home.chatTimeline() = current.ifEmpty { delegated }.flatMap { item ->
    item.recent.asReversed().mapNotNull { activityLabel(it.summary) } + item.displayLabel
}
