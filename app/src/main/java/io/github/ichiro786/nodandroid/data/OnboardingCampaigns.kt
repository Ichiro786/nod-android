package io.github.ichiro786.nodandroid.data

import java.net.URI
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val campaignProfileTextChars = 200
internal const val campaignEmailMaxChars = 254
internal const val campaignSurveyActiveDays = 3
internal const val campaignUpdatesEmailConsentVersion = 2
internal const val campaignUpdatesEmailConsentText =
    "I agree that n8n GmbH links my email to my Nod usage data and emails me about Nod and other n8n products."
internal const val campaignPrivacyUrl = "https://n8n.io/legal/privacy/"
internal const val campaignTermsUrl = "https://n8n.io/legal/nod-terms-of-use/"
internal const val campaignDiscordUrl = "https://discord.gg/n8n"
internal const val campaignForumUrl = "https://community.n8n.io/c/n8n-labs/48"
internal const val campaignUnlinkEmail = "privacy@n8n.io"

internal data class CampaignOption(
    val id: String,
    val label: String,
    val personalOnly: Boolean = false,
)

internal val campaignProfileScopes = listOf(
    CampaignOption("work", "Mostly work"),
    CampaignOption("personal", "Mostly personal life"),
    CampaignOption("both", "Both"),
)

internal val campaignProfileRoles = listOf(
    CampaignOption("owner", "I run my own business"),
    CampaignOption("freelance", "Freelance or consulting"),
    CampaignOption("agency", "Agency"),
    CampaignOption("engineering", "Engineering"),
    CampaignOption("product", "Product or design"),
    CampaignOption("gtm", "Sales, marketing or ops"),
    CampaignOption("manager", "Manager or executive"),
    CampaignOption("student", "Student", personalOnly = true),
    CampaignOption("not_working", "Not working right now", personalOnly = true),
)

internal val campaignProfileWhoFor = listOf(
    CampaignOption("me", "For me"),
    CampaignOption("clients", "For my clients"),
    CampaignOption("both", "Both"),
)

internal val campaignProfileCompanySizes = listOf(
    CampaignOption("solo", "Just me"),
    CampaignOption("2_10", "2–10"),
    CampaignOption("11_100", "11–100"),
    CampaignOption("101_1000", "101–1,000"),
    CampaignOption("1000_plus", "More than 1,000"),
)

internal val campaignProfileJobs = listOf(
    CampaignOption("email", "Stay on top of email and Slack"),
    CampaignOption("calendar", "Manage my calendar"),
    CampaignOption("meetings", "Prep my meetings and day"),
    CampaignOption("errands", "Handle bookings and errands online"),
    CampaignOption("research", "Research things for me"),
    CampaignOption("routines", "Take care of recurring tasks"),
)

private val campaignBusinessRoles = setOf("owner", "freelance", "agency")
private val campaignScopeIds = campaignProfileScopes.mapTo(linkedSetOf()) { it.id }
private val campaignRoleIds = campaignProfileRoles.mapTo(linkedSetOf()) { it.id }
private val campaignWhoForIds = campaignProfileWhoFor.mapTo(linkedSetOf()) { it.id }
private val campaignCompanySizeIds = campaignProfileCompanySizes.mapTo(linkedSetOf()) { it.id }
private val campaignJobIds = campaignProfileJobs.mapTo(linkedSetOf()) { it.id }
private val campaignPersonalOnlyRoles = campaignProfileRoles.filter { it.personalOnly }.map { it.id }.toSet()

internal fun campaignProfileAsksWhoFor(scope: String?, roles: Collection<String>): Boolean =
    scope != "personal" && roles.any { it in campaignBusinessRoles }

internal enum class CampaignProfileQuestion(val prompt: String, val multi: Boolean = false) {
    Scope("Where would you like my help?"),
    Roles("What do you do?", multi = true),
    WhoFor("Who is it for?"),
    Size("How big is your company?"),
    Jobs("What would you like to take off your plate?", multi = true),
}

@Serializable
internal data class CampaignSession(
    val user: CampaignUser? = null,
    val settings: CampaignSettings? = null,
    val capabilities: CampaignCapabilities = CampaignCapabilities(),
    val analytics: CampaignAnalytics? = null,
)

@Serializable
internal data class CampaignUser(
    val id: String = "",
    val name: String = "",
    val email: String? = null,
)

@Serializable
internal data class CampaignSettings(
    val theme: String = "system",
    val onboardingCompleted: Boolean = false,
    val usageData: Boolean = false,
    val usageDataRevision: String? = null,
    val traces: Boolean = false,
    val teamBotsNotified: Boolean = false,
    val teamBotsDismissed: Boolean = false,
    val botsIntroSeen: Boolean = false,
    val toolOutputRetentionDays: Int? = null,
)

@Serializable
internal data class CampaignCapabilities(
    val developer: Boolean = false,
    val turnTraces: Boolean = false,
    val traces: Boolean = false,
    val updatesEmail: Boolean = false,
)

@Serializable
internal data class CampaignAnalytics(
    val enabled: Boolean = false,
    val environment: String? = null,
    val appVersion: String? = null,
    val surveys: Boolean = false,
    val seenSurveys: List<String> = emptyList(),
)

@Serializable
internal data class CampaignOk(val ok: Boolean) { init { require(ok) } }

@Serializable
internal data class ProfileSaveResult(val ok: Boolean, val shared: Boolean) { init { require(ok) } }

@Serializable
internal data class FixedOnboardingProfile(
    @SerialName("onboarding_profile_completed")
    val completed: Boolean = true,
    @SerialName("onboarding_scope")
    val scope: String,
    @SerialName("onboarding_roles")
    val roles: List<String>,
    @SerialName("onboarding_who_for")
    val whoFor: String,
    @SerialName("onboarding_company_size")
    val companySize: String,
    @SerialName("onboarding_jobs")
    val jobs: List<String>,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("onboarding_profile_completed", true)
        put("onboarding_scope", scope)
        put("onboarding_roles", JsonArray(roles.map(::JsonPrimitive)))
        put("onboarding_who_for", whoFor)
        put("onboarding_company_size", companySize)
        put("onboarding_jobs", JsonArray(jobs.map(::JsonPrimitive)))
    }
}

internal data class OnboardingProfileDraft(
    val scope: String? = null,
    val roles: List<String> = emptyList(),
    val roleText: String? = null,
    val whoFor: String? = null,
    val companySize: String? = null,
    val jobs: List<String> = emptyList(),
    val jobsText: String? = null,
) {
    fun asksWhoFor(): Boolean = campaignProfileAsksWhoFor(scope, roles)

    fun applicableQuestions(): List<CampaignProfileQuestion> = buildList {
        add(CampaignProfileQuestion.Scope)
        add(CampaignProfileQuestion.Roles)
        if (asksWhoFor()) add(CampaignProfileQuestion.WhoFor)
        if (scope != "personal") add(CampaignProfileQuestion.Size)
        add(CampaignProfileQuestion.Jobs)
    }

    fun applicable(): OnboardingProfileDraft {
        val allowedRoles = if (scope == "personal") roles else roles.filterNot { it in campaignPersonalOnlyRoles }
        val cleanRoles = allowedRoles.distinct()
        return copy(
            roles = cleanRoles,
            whoFor = whoFor.takeIf { campaignProfileAsksWhoFor(scope, cleanRoles) },
            companySize = companySize.takeIf { scope != "personal" },
            jobs = jobs.distinct(),
        )
    }

    fun trimmed(): OnboardingProfileDraft = applicable().let { clean ->
        clean.copy(
            roleText = clean.roleText?.trim()?.takeIf { it.isNotEmpty() },
            jobsText = clean.jobsText?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    fun answerLabel(question: CampaignProfileQuestion): String? = when (question) {
        CampaignProfileQuestion.Scope -> campaignProfileScopes.find { it.id == scope }?.label
        CampaignProfileQuestion.Roles -> (
            roles.mapNotNull { id -> campaignProfileRoles.find { it.id == id }?.label } +
                listOfNotNull(roleText?.trim()?.takeIf { it.isNotEmpty() })
            ).joinToString(", ").ifEmpty { null }
        CampaignProfileQuestion.WhoFor -> campaignProfileWhoFor.find { it.id == whoFor }?.label
        CampaignProfileQuestion.Size -> campaignProfileCompanySizes.find { it.id == companySize }?.label
        CampaignProfileQuestion.Jobs -> (
            jobs.mapNotNull { id -> campaignProfileJobs.find { it.id == id }?.label } +
                listOfNotNull(jobsText?.trim()?.takeIf { it.isNotEmpty() })
            ).joinToString(", ").ifEmpty { null }
    }

    fun validationError(): String? {
        if (scope != null && scope !in campaignScopeIds) return "Choose a valid option for where Nod can help."
        if (roles.size != roles.distinct().size) return "Choose each role once."
        if (roles.size > campaignProfileRoles.size || roles.any { it !in campaignRoleIds }) return "Choose a valid role."
        if (scope != "personal" && roles.any { it in campaignPersonalOnlyRoles }) {
            return "Student and Not working right now apply only to personal use."
        }
        if (whoFor != null && (whoFor !in campaignWhoForIds || !asksWhoFor())) {
            return "Who this is for doesn’t apply to your current selection."
        }
        if (companySize != null && (companySize !in campaignCompanySizeIds || scope == "personal")) {
            return "Company size doesn’t apply to personal use."
        }
        if (jobs.size != jobs.distinct().size) return "Choose each task once."
        if (jobs.size > campaignProfileJobs.size || jobs.any { it !in campaignJobIds }) return "Choose a valid task."
        val trimmedRole = roleText?.trim().orEmpty()
        if (trimmedRole.length > campaignProfileTextChars) {
            return "Role description must be $campaignProfileTextChars characters or fewer."
        }
        val trimmedJobs = jobsText?.trim().orEmpty()
        if (trimmedJobs.length > campaignProfileTextChars) {
            return "Task description must be $campaignProfileTextChars characters or fewer."
        }
        return null
    }

    fun toPayload(): JsonObject? {
        val clean = trimmed()
        if (clean.validationError() != null) return null
        return buildJsonObject {
            clean.scope?.let { put("scope", it) }
            put("roles", JsonArray(clean.roles.map(::JsonPrimitive)))
            clean.roleText?.let { put("roleText", it) }
            clean.whoFor?.let { put("whoFor", it) }
            clean.companySize?.let { put("companySize", it) }
            put("jobs", JsonArray(clean.jobs.map(::JsonPrimitive)))
            clean.jobsText?.let { put("jobsText", it) }
        }
    }

    fun toFixedProfile(): FixedOnboardingProfile? {
        val clean = trimmed()
        if (clean.validationError() != null) return null
        val selectedRoles = buildList {
            campaignProfileRoles.forEach { if (it.id in clean.roles) add(it.id) }
            if (clean.roleText != null) add("other")
        }.ifEmpty { listOf("skipped") }
        val selectedJobs = buildList {
            campaignProfileJobs.forEach { if (it.id in clean.jobs) add(it.id) }
            if (clean.jobsText != null) add("other")
        }.ifEmpty { listOf("skipped") }
        return FixedOnboardingProfile(
            completed = true,
            scope = clean.scope ?: "skipped",
            roles = selectedRoles,
            whoFor = if (clean.asksWhoFor()) clean.whoFor ?: "skipped" else "not_asked",
            companySize = if (clean.scope == "personal") "not_asked" else clean.companySize ?: "skipped",
            jobs = selectedJobs,
        )
    }
}

private val campaignUuidPattern = Regex(
    """^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(?:_\d{1,9})?$""",
    RegexOption.IGNORE_CASE,
)

internal fun campaignValidSurveyKey(value: String): Boolean =
    campaignUuidPattern.matches(value.trim())

internal fun campaignFormatSurveyKey(id: String, iteration: Int? = null): String? {
    val clean = id.trim()
    val candidate = if (iteration != null && iteration > 0) "${clean}_$iteration" else clean
    return candidate.takeIf(::campaignValidSurveyKey)
}

private fun Char.isAsciiAlpha(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
private fun Char.isAsciiAlphaNum(): Boolean = isAsciiAlpha() || this in '0'..'9'

internal fun campaignValidEmail(raw: String): Boolean {
    if (raw.any { it == '\n' || it == '\r' || it.isISOControl() }) return false
    val email = raw.trim()
    if (email.isEmpty() || email.length > campaignEmailMaxChars) return false
    val at = email.indexOf('@')
    if (at <= 0 || at != email.lastIndexOf('@') || at > 64) return false
    val local = email.substring(0, at)
    val domain = email.substring(at + 1)
    if (local.startsWith('.') || local.endsWith('.') || local.contains("..")) return false
    if (!local.all { it.isAsciiAlphaNum() || it in "_'+-." }) return false
    if (domain.isEmpty() || domain.length > 253 || !domain.contains('.')) return false
    val labels = domain.split('.')
    if (labels.any { label ->
            label.isEmpty() || label.length > 63 || label.startsWith('-') || label.endsWith('-') ||
                !label.all { it.isAsciiAlphaNum() || it == '-' }
        }
    ) return false
    val tld = labels.last()
    return tld.length >= 2 && tld.all { it.isAsciiAlpha() }
}

internal fun campaignSafeHttpsUrl(raw: String): String? = runCatching {
    val uri = URI(raw.trim())
    require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank())
    require(uri.rawUserInfo == null && uri.rawFragment == null)
    uri.toASCIIString()
}.getOrNull()

internal fun campaignSurveySeenPayload(survey: String): JsonObject? {
    val clean = survey.trim()
    if (!campaignValidSurveyKey(clean)) return null
    return buildJsonObject { put("survey", clean) }
}

internal fun campaignUpdatesEmailPayload(
    email: String,
    consent: Boolean,
    profile: FixedOnboardingProfile? = null,
): JsonObject? {
    if (!consent || !campaignValidEmail(email)) return null
    if (profile != null && !campaignValidFixedProfile(profile)) return null
    return buildJsonObject {
        put("email", email.trim())
        put("consent", true)
        profile?.let { put("profile", it.toJson()) }
    }
}

internal fun campaignValidFixedProfile(profile: FixedOnboardingProfile): Boolean {
    if (!profile.completed) return false
    if (profile.scope !in campaignScopeIds && profile.scope != "skipped") return false
    val allowedRoleValues = campaignRoleIds + setOf("other", "skipped")
    if (profile.roles.isEmpty() || profile.roles.size != profile.roles.distinct().size) return false
    if (profile.roles.any { it !in allowedRoleValues }) return false
    if (profile.roles.size > 1 && "skipped" in profile.roles) return false
    if (profile.scope != "personal" && profile.roles.any { it in campaignPersonalOnlyRoles }) return false
    val asksWhoFor = campaignProfileAsksWhoFor(profile.scope, profile.roles)
    if ((profile.whoFor == "not_asked") == asksWhoFor) return false
    if (profile.whoFor !in campaignWhoForIds && profile.whoFor != "skipped" && profile.whoFor != "not_asked") return false
    if ((profile.companySize == "not_asked") != (profile.scope == "personal")) return false
    if (profile.companySize !in campaignCompanySizeIds && profile.companySize != "skipped" && profile.companySize != "not_asked") {
        return false
    }
    val allowedJobValues = campaignJobIds + setOf("other", "skipped")
    if (profile.jobs.isEmpty() || profile.jobs.size != profile.jobs.distinct().size) return false
    if (profile.jobs.any { it !in allowedJobValues }) return false
    if (profile.jobs.size > 1 && "skipped" in profile.jobs) return false
    return true
}

internal fun campaignAccountPatch(field: String, value: Boolean): JsonObject {
    require(field in setOf("usageData", "traces", "onboardingCompleted", "teamBotsNotified", "teamBotsDismissed", "botsIntroSeen"))
    if (field in setOf("onboardingCompleted", "teamBotsNotified", "teamBotsDismissed", "botsIntroSeen")) {
        require(value)
    }
    return buildJsonObject { put(field, value) }
}

internal class OnboardingCampaignRepository(private val api: NodApi) {
    suspend fun session(): CampaignSession = api.get("session")

    suspend fun updateUsageData(enabled: Boolean): CampaignSession = patchAccount("usageData", enabled)

    suspend fun updateTraces(enabled: Boolean): CampaignSession = patchAccount("traces", enabled)

    suspend fun completeOnboarding(): CampaignSession = patchAccount("onboardingCompleted", true)

    suspend fun setTeamBotsNotified(): CampaignSession = patchAccount("teamBotsNotified", true)

    suspend fun dismissTeamBots(): CampaignSession = patchAccount("teamBotsDismissed", true)

    suspend fun markBotsIntroSeen(): CampaignSession = patchAccount("botsIntroSeen", true)

    private suspend fun patchAccount(field: String, value: Boolean): CampaignSession =
        wire.decodeFromString(api.request("account", campaignAccountPatch(field, value), "PATCH"))

    suspend fun welcome(): CampaignOk =
        wire.decodeFromString(api.request("account/welcome", buildJsonObject {}))

    suspend fun requestSuggestions(): CampaignOk =
        wire.decodeFromString(api.request("onboarding/suggestions", buildJsonObject {}))

    suspend fun saveProfile(draft: OnboardingProfileDraft): ProfileSaveResult {
        val clean = draft.trimmed()
        clean.validationError()?.let { throw IllegalArgumentException(it) }
        val payload = requireNotNull(clean.toPayload()) { "Check your profile answers and try again." }
        if (!api.pair.safeInput(payload.toString())) {
            throw IllegalArgumentException("Remove your pairing token from your profile answers.")
        }
        return wire.decodeFromString(api.request("onboarding/profile", payload))
    }

    suspend fun subscribeUpdatesEmail(
        email: String,
        consent: Boolean,
        profile: FixedOnboardingProfile? = null,
    ): CampaignOk {
        if (!consent) throw IllegalArgumentException("Tick the consent box before signing up for updates.")
        val cleanEmail = email.trim()
        if (!campaignValidEmail(cleanEmail)) throw IllegalArgumentException("Enter a valid email address.")
        if (!api.pair.safeInput(cleanEmail)) {
            throw IllegalArgumentException("Enter your email address without a pairing token.")
        }
        val payload = requireNotNull(campaignUpdatesEmailPayload(cleanEmail, consent = true, profile = profile)) {
            "Check your email address and profile answers, then try again."
        }
        try {
            return wire.decodeFromString(api.request("onboarding/updates-email", payload))
        } catch (e: HttpFailure) {
            val redacted = e.message?.replace(cleanEmail, "[redacted]", ignoreCase = true)
            throw HttpFailure(e.code, redacted, e.field)
        }
    }

    suspend fun markSurveySeen(survey: String): CampaignOk {
        val clean = survey.trim()
        if (!api.pair.safeInput(clean)) throw IllegalArgumentException("Remove your pairing token from the survey ID.")
        val payload = requireNotNull(campaignSurveySeenPayload(clean)) {
            "Enter a valid survey ID (UUID, optionally followed by _number)."
        }
        val current = session()
        check(current.settings?.usageData == true && current.analytics?.enabled == true && current.analytics.surveys)
        return wire.decodeFromString(api.request("account/survey-seen", payload))
    }
}
