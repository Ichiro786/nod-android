package io.github.ichiro786.nodandroid.ui.screens

import io.github.ichiro786.nodandroid.data.MemoryView
import io.github.ichiro786.nodandroid.data.NodIntegration
import io.github.ichiro786.nodandroid.data.PhonePreferences
import io.github.ichiro786.nodandroid.data.SpeechSettings
import io.github.ichiro786.nodandroid.data.TrustView
import io.github.ichiro786.nodandroid.data.VaultStatus

/**
 * Settings, top to bottom. Each block is exactly one LazyColumn item, so a block's [ordinal] is its item index.
 * The More blocks follow the desktop app's order.
 */
internal enum class SettingsBlock { Header, Nod, Trust, Phone, More, General, Voice, Skills, ComputerUse, Privacy, Server, Feedback }

/** Settings groups a server link such as `/settings/privacy` can scroll to. */
internal enum class SettingsSection(val block: SettingsBlock, private vararg val slugs: String) {
    Nod(SettingsBlock.Nod, "nod"),
    Phone(SettingsBlock.Phone, "phone", "appearance", "theme", "display", "dynamic-color", "amoled"),
    Notifications(SettingsBlock.Phone, "notifications", "alerts", "quiet-hours"),
    General(SettingsBlock.General, "general", "preferences", "regional", "region", "language", "locale", "timezone", "time-zone"),
    ComputerUse(SettingsBlock.ComputerUse, "computer", "computer-use", "permissions"),
    Privacy(SettingsBlock.Privacy, "privacy", "account", "data"),
    Server(SettingsBlock.Server, "server", "connection", "pairing", "disconnect"),
    Feedback(SettingsBlock.Feedback, "feedback");

    /** LazyColumn index of this section's group. */
    val item: Int get() = block.ordinal

    companion object {
        fun forSlug(slug: String): SettingsSection? = entries.firstOrNull { slug.lowercase() in it.slugs }
    }
}

/** Header title when a Trust page is pushed from Settings. */
internal fun TrustSegment.title() = when (this) {
    TrustSegment.Memory -> "Memory"
    TrustSegment.Vault -> "Vault"
    TrustSegment.Rules -> "Approval rules"
}

internal fun counted(count: Int, one: String, many: String = "${one}s") = "$count ${if (count == 1) one else many}"

internal fun spendSummary(view: TrustView): String {
    val month = view.month ?: return "Spend unavailable from your Nod"
    val spent = dollars(month.spentUsd)
    val limit = view.limit?.monthlyUsd?.takeIf { it > 0 }
    val line = when {
        month.spentUsd <= 0 && month.planUsage -> "On your model plan · no dollar figure"
        view.limit?.reached == true -> "Monthly limit reached · $spent"
        limit != null -> "$spent of ${dollars(limit).removeSuffix(".00")} this month"
        else -> "$spent this month · no limit"
    }
    return listOfNotNull(line, view.taskUsd?.takeIf { it > 0 }?.let { "check in over ${dollars(it).removeSuffix(".00")}" }).joinToString(" · ")
}

internal fun appsSummary(apps: List<NodIntegration>): String {
    val connected = apps.count { it.connected }
    return if (connected == 0) "No apps connected" else "${counted(connected, "app")} connected"
}

internal fun rulesSummary(rules: String): String {
    val first = rules.lineSequence().map { it.trim().trimStart('-', '*', '•', '#', ' ') }.firstOrNull { it.isNotEmpty() }
        ?: return "No custom rules"
    return if (first.length <= 48) first else first.take(47).trimEnd() + "…"
}

internal fun memorySummary(view: MemoryView) =
    "${counted(view.notes.size, "note")} · ${if (view.saving) "saving on" else "saving paused"}"

internal fun vaultSummary(entries: List<VaultStatus>) =
    "${counted(entries.count { it.kind == "login" }, "login")} · ${counted(entries.count { it.kind == "card" }, "card")}"

internal fun skillsSummary(view: MemoryView) =
    "${view.skills.size} learned · ${view.addedSkills.size} added"

internal fun quietSummary(preferences: PhonePreferences) =
    if (!preferences.quietHoursEnabled) "Off" else "${preferences.quietStart}–${preferences.quietEnd} · ${preferences.timeZone ?: "UTC"}"

internal fun notificationSummary(preferences: PhonePreferences, unconfirmed: Boolean = false) = listOf(
    if (preferences.notificationRule.isBlank()) "Default check-ins" else "Custom instructions",
    when {
        unconfirmed -> "Proactive work unconfirmed"
        preferences.proactivePaused -> "Proactive work paused"
        else -> "Proactive work on"
    },
).joinToString(" · ")

internal fun voiceSummary(settings: SpeechSettings): String = when {
    !settings.synthesis && !settings.transcription -> "No voice provider on your server"
    !settings.synthesis -> "Voice messages on · no spoken replies"
    else -> settings.voices.find { it.id == settings.speechVoice }?.name
        ?: if (settings.speechVoice == null) "Automatic voice" else "Saved voice is unavailable"
}
