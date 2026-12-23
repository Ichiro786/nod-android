package io.github.ichiro786.nodandroid.data

// src/server/thread.ts L1990–1996 and L2093. Never interpolate provider or turn errors.
internal enum class ReplyIssue(val title: String, val detail: String, val models: Boolean = false) {
    Limit("This model reached its limit", "Choose another model or wait for usage to reset.", true),
    Account("This model needs attention", "Check the model’s sign-in or choose another connection.", true),
    Model("The model couldn’t reply", "Check your model connection or try a different model.", true),
    Offline("The model is unreachable", "Check the computer’s connection and model availability.", true),
    Context("This conversation is too long", "Start a fresh chat after saving anything you need."),
    Interrupted("Nod was interrupted", "Check any actions already started before continuing."),
    Other("Nod couldn’t finish this request", "Check for completed actions before trying again."),
}

internal fun replyIssue(error: String?, kind: String? = null): ReplyIssue {
    val reason = error.orEmpty().lowercase()
    return when {
        kind == "context-failure" -> ReplyIssue.Context
        kind == "offline-failure" -> ReplyIssue.Offline
        reason.startsWith("i was interrupted") -> ReplyIssue.Interrupted
        listOf("usage limit", "rate limit", "quota", "too many requests").any(reason::contains) -> ReplyIssue.Limit
        listOf("invalid api key", "incorrect api key", "unauthorized", "authentication").any(reason::contains) -> ReplyIssue.Account
        kind == "model-failure" || "model request failed" in reason -> ReplyIssue.Model
        else -> ReplyIssue.Other
    }
}

private val failureKinds = setOf("model-failure", "failure", "context-failure", "offline-failure")
internal val Message.issue: ReplyIssue?
    get() {
        if (role != "assistant") return null
        val kind = streamId?.substringBefore(':')
        if (kind in failureKinds && streamId?.contains(':') == true) return replyIssue(text, kind)
        return failureExcerpt(text)
    }

private val legacyFailure = Regex("""^I couldn['’]t finish (?:this\.|“|")""")

// Reply references and older search excerpts can lack a stream identifier.
internal fun failureExcerpt(text: String): ReplyIssue? =
    if (legacyFailure.containsMatchIn(text) ||
        text.startsWith("The model request failed:", ignoreCase = true)) replyIssue(text) else null
