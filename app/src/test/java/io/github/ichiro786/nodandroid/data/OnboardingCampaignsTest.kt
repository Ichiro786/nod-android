package io.github.ichiro786.nodandroid.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingCampaignsTest {
    private val pair = Pairing.create("https://nod.example", "T".repeat(48))!!

    private data class RecordedRequest(val method: String, val path: String, val body: String?)

    private fun fakeApi(
        respond: (RecordedRequest) -> Pair<Int, String>,
    ): Pair<NodApi, MutableList<RecordedRequest>> {
        val recorded = mutableListOf<RecordedRequest>()
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val body = req.body?.let { requestBody ->
                Buffer().also { requestBody.writeTo(it) }.readUtf8()
            }
            val entry = RecordedRequest(req.method, req.url.encodedPath, body)
            recorded.add(entry)
            val (code, json) = respond(entry)
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(json.toResponseBody("application/json".toMediaType()))
                .build()
        }
        return NodApi(pair, interceptor) to recorded
    }

    @Test fun decodesSessionFlagsAndIgnoresAnalyticsId() {
        val raw = """{
            "analyticsId":"secret-id-ignored",
            "user":{"id":"u1","name":"Alex","email":"alex@example.com"},
            "settings":{
                "theme":"dark","onboardingCompleted":true,"usageData":true,
                "usageDataRevision":"2","traces":false,"teamBotsNotified":false,
                "teamBotsDismissed":true,"botsIntroSeen":true,"toolOutputRetentionDays":30
            },
            "capabilities":{"developer":false,"turnTraces":true,"traces":true,"updatesEmail":true},
            "analytics":{
                "enabled":true,"distinctId":"ignored","environment":"production",
                "appVersion":"0.11.4","surveys":true,
                "seenSurveys":["c9e55531-4ccb-423e-a861-e92dbef388a9_2"]
            }
        }"""
        val session = wire.decodeFromString<CampaignSession>(raw)
        assertEquals("u1", session.user?.id)
        assertTrue(session.settings!!.onboardingCompleted)
        assertTrue(session.settings!!.usageData)
        assertTrue(session.settings!!.teamBotsDismissed)
        assertTrue(session.settings!!.botsIntroSeen)
        assertTrue(session.capabilities.traces)
        assertTrue(session.capabilities.updatesEmail)
        assertTrue(session.analytics!!.enabled)
        assertTrue(session.analytics!!.surveys)
        assertEquals(listOf("c9e55531-4ccb-423e-a861-e92dbef388a9_2"), session.analytics!!.seenSurveys)
        assertFalse(session.toString().contains("secret-id-ignored"))
    }

    @Test fun profileEnforcesHostApplicableAndSuperRefineRules() {
        val business = OnboardingProfileDraft(
            scope = "work",
            roles = listOf("owner", "student", "owner"),
            roleText = "  Founder  ",
            whoFor = "clients",
            companySize = "2_10",
            jobs = listOf("email", "email"),
            jobsText = "   ",
        )
        val payload = business.toPayload()!!
        assertEquals(JsonPrimitive("work"), payload["scope"])
        assertEquals(JsonArray(listOf(JsonPrimitive("owner"))), payload["roles"])
        assertEquals(JsonPrimitive("Founder"), payload["roleText"])
        assertEquals(JsonPrimitive("clients"), payload["whoFor"])
        assertEquals(JsonPrimitive("2_10"), payload["companySize"])
        assertEquals(JsonArray(listOf(JsonPrimitive("email"))), payload["jobs"])
        assertNull(payload["jobsText"])

        val personal = business.copy(scope = "personal", roles = listOf("student", "owner")).trimmed()
        assertEquals(listOf("student", "owner"), personal.roles)
        assertNull(personal.whoFor)
        assertNull(personal.companySize)
        assertEquals(listOf(CampaignProfileQuestion.Scope, CampaignProfileQuestion.Roles, CampaignProfileQuestion.Jobs), personal.applicableQuestions())

        val fixedPersonal = personal.toFixedProfile()!!
        assertEquals("not_asked", fixedPersonal.whoFor)
        assertEquals("not_asked", fixedPersonal.companySize)
        assertEquals(listOf("owner", "student", "other"), fixedPersonal.roles)
        assertEquals(listOf("email"), fixedPersonal.jobs)
        assertTrue(campaignValidFixedProfile(fixedPersonal))

        val empty = OnboardingProfileDraft().toFixedProfile()!!
        assertEquals("skipped", empty.scope)
        assertEquals(listOf("skipped"), empty.roles)
        assertEquals("not_asked", empty.whoFor)
        assertEquals("skipped", empty.companySize)
        assertEquals(listOf("skipped"), empty.jobs)
        assertTrue(campaignValidFixedProfile(empty))

        assertNotNull(OnboardingProfileDraft(roleText = "a".repeat(campaignProfileTextChars + 1)).validationError())
        assertNotNull(OnboardingProfileDraft(jobsText = "b".repeat(campaignProfileTextChars + 1)).validationError())
        assertFalse(campaignValidFixedProfile(fixedPersonal.copy(whoFor = "skipped")))
        assertFalse(campaignValidFixedProfile(fixedPersonal.copy(companySize = "solo")))
        assertFalse(campaignValidFixedProfile(empty.copy(roles = listOf("owner", "skipped"))))
    }

    @Test fun updatesEmailRequiresExplicitConsentAndValidAddress() {
        assertNull(campaignUpdatesEmailPayload("person@example.com", consent = false))
        assertNull(campaignUpdatesEmailPayload("", consent = true))
        assertNull(campaignUpdatesEmailPayload("not-an-email", consent = true))
        assertNull(campaignUpdatesEmailPayload("bad@localhost", consent = true))
        assertNull(campaignUpdatesEmailPayload(".bad@example.com", consent = true))
        assertNull(campaignUpdatesEmailPayload("bad..a@example.com", consent = true))
        assertNull(campaignUpdatesEmailPayload("a".repeat(250) + "@example.com", consent = true))
        assertNull(campaignUpdatesEmailPayload("person@example.com\n", consent = true))
        assertNull(campaignUpdatesEmailPayload("person@-bad.com", consent = true))
        assertNull(campaignUpdatesEmailPayload("person@bad-.com", consent = true))
        assertNull(campaignUpdatesEmailPayload("usér@example.com", consent = true))

        val valid = campaignUpdatesEmailPayload("  person@example.com ", consent = true)!!
        assertEquals(setOf("email", "consent"), valid.keys)
        assertEquals(JsonPrimitive("person@example.com"), valid["email"])
        assertEquals(JsonPrimitive(true), valid["consent"])

        val profile = OnboardingProfileDraft(scope = "both", roles = listOf("engineering"), companySize = "11_100").toFixedProfile()!!
        val withProfile = campaignUpdatesEmailPayload("person@example.com", consent = true, profile = profile)!!
        assertEquals(profile.toJson(), withProfile["profile"]!!.jsonObject)
    }

    @Test fun surveyKeysMatchHostUuidRegex() {
        val uuid = "c9e55531-4ccb-423e-a861-e92dbef388a9"
        assertTrue(campaignValidSurveyKey(uuid))
        assertTrue(campaignValidSurveyKey("${uuid}_1"))
        assertTrue(campaignValidSurveyKey("${uuid.uppercase()}_123456789"))
        assertEquals("${uuid}_3", campaignFormatSurveyKey(uuid, 3))
        assertEquals(uuid, campaignFormatSurveyKey(uuid, null))
        assertFalse(campaignValidSurveyKey("-".repeat(36)))
        assertFalse(campaignValidSurveyKey("${uuid}_1234567890"))
        assertFalse(campaignValidSurveyKey("${uuid}_abc"))
        assertFalse(campaignValidSurveyKey("$uuid?next=/vault"))
        assertFalse(campaignValidSurveyKey("not-a-survey"))
    }

    @Test fun externalLinksAllowOnlyHttpsWithoutCredentialsOrFragments() {
        assertEquals(campaignPrivacyUrl, campaignSafeHttpsUrl(campaignPrivacyUrl))
        assertEquals(campaignDiscordUrl, campaignSafeHttpsUrl(campaignDiscordUrl))
        assertNull(campaignSafeHttpsUrl("http://n8n.io/legal/privacy/"))
        assertNull(campaignSafeHttpsUrl("https://user:pass@n8n.io/legal/privacy/"))
        assertNull(campaignSafeHttpsUrl("https://n8n.io/legal/privacy/#frag"))
        assertNull(campaignSafeHttpsUrl("nodpair://v1?u=https://nod.example&t=${pair.token}"))
    }

    @Test fun repositoryCallsExpectedHostRoutesAndGuardsConsentAndSecrets() = runBlocking {
        val (api, recorded) = fakeApi { req ->
            when {
                req.method == "POST" && req.path == "/api/onboarding/suggestions" -> 202 to """{"ok":true}"""
                req.method == "POST" && req.path == "/api/account/welcome" -> 200 to """{"ok":true}"""
                req.method == "GET" && req.path == "/api/session" -> 200 to """{"settings":{"usageData":true},"analytics":{"enabled":true,"surveys":true}}"""
                req.method == "POST" && req.path == "/api/account/survey-seen" -> 200 to """{"ok":true}"""
                req.method == "POST" && req.path == "/api/onboarding/profile" -> 200 to """{"ok":true,"shared":true}"""
                req.method == "POST" && req.path == "/api/onboarding/updates-email" -> 200 to """{"ok":true}"""
                req.method == "PATCH" && req.path == "/api/account" -> 200 to """{"settings":{"usageData":true,"traces":false}}"""
                else -> 404 to """{"error":"unexpected"}"""
            }
        }
        val repo = OnboardingCampaignRepository(api)

        val refusedConsent = runCatching { repo.subscribeUpdatesEmail("person@example.com", consent = false) }
        assertTrue(refusedConsent.isFailure)
        assertTrue(recorded.isEmpty())

        val refusedToken = runCatching {
            repo.saveProfile(OnboardingProfileDraft(roleText = "token ${pair.token}"))
        }
        assertTrue(refusedToken.isFailure)
        assertTrue(recorded.isEmpty())

        assertTrue(repo.requestSuggestions().ok)
        assertTrue(repo.welcome().ok)
        assertTrue(repo.markSurveySeen("c9e55531-4ccb-423e-a861-e92dbef388a9_2").ok)
        assertTrue(repo.saveProfile(OnboardingProfileDraft(scope = "work", roles = listOf("engineering"))).shared)
        assertTrue(repo.subscribeUpdatesEmail("person@example.com", consent = true).ok)
        assertTrue(repo.updateUsageData(true).settings!!.usageData)

        assertEquals(7, recorded.size)
        assertEquals("/api/session", recorded.get(2).path)
        assertEquals(RecordedRequest("POST", "/api/onboarding/suggestions", "{}"), recorded[0])
        assertEquals(RecordedRequest("POST", "/api/account/welcome", "{}"), recorded[1])
        assertEquals("""{"survey":"c9e55531-4ccb-423e-a861-e92dbef388a9_2"}""", recorded[3].body)
        assertEquals("/api/onboarding/profile", recorded[4].path)
        assertEquals("""{"scope":"work","roles":["engineering"],"jobs":[]}""", recorded[4].body)
        assertEquals("""{"email":"person@example.com","consent":true}""", recorded[5].body)
        assertEquals(buildJsonObject { put("usageData", true) }.toString(), recorded[6].body)
    }

    @Test fun repositoryPreservesHostSpecificErrorsForWelcomeProfileAndUpdatesEmail() = runBlocking {
        val (api, _) = fakeApi { req ->
            when (req.path) {
                "/api/account/welcome" -> 409 to """{"error":"Finish setup first."}"""
                "/api/onboarding/profile" -> 502 to """{"error":"Nod couldn’t confirm your choices reached analytics."}"""
                "/api/onboarding/updates-email" -> 403 to """{"error":"Turn on Share usage data before signing up for updates."}"""
                else -> 404 to """{"error":"unexpected"}"""
            }
        }
        val repo = OnboardingCampaignRepository(api)

        val welcomeError = runCatching { repo.welcome() }.exceptionOrNull() as HttpFailure
        assertEquals(409, welcomeError.code)
        assertEquals("Finish setup first.", welcomeError.message)

        val profileError = runCatching { repo.saveProfile(OnboardingProfileDraft(scope = "work")) }.exceptionOrNull() as HttpFailure
        assertEquals(502, profileError.code)
        assertEquals("Nod couldn’t confirm your choices reached analytics.", profileError.message)

        val emailError = runCatching { repo.subscribeUpdatesEmail("person@example.com", consent = true) }.exceptionOrNull() as HttpFailure
        assertEquals(403, emailError.code)
        assertEquals("Turn on Share usage data before signing up for updates.", emailError.message)
    }

    @Test fun updatesEmailErrorRedactsSubmittedAddressAndKeepsServerMessage() = runBlocking {
        val (api, _) = fakeApi {
            502 to """{"error":"Service rejected person@example.com while confirming signup."}"""
        }
        val repo = OnboardingCampaignRepository(api)
        val failure = runCatching {
            repo.subscribeUpdatesEmail("person@example.com", consent = true)
        }.exceptionOrNull() as HttpFailure
        assertEquals(502, failure.code)
        assertFalse(failure.message!!.contains("person@example.com"))
        assertTrue(failure.message!!.contains("[redacted]"))
    }
}
