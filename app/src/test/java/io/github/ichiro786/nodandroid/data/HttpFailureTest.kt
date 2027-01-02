package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class HttpFailureTest {
    @Test fun plainErrorStringIsTheMessage() {
        val failure = httpFailure(400, """{"error":"Schedule time is in the past."}""")
        assertEquals(400, failure.code)
        assertEquals("Schedule time is in the past.", failure.message)
        assertNull(failure.field)
        assertEquals("Schedule time is in the past.", failure.serverMessage())
    }

    @Test fun zodIssueNamesTheField() {
        val failure = httpFailure(400,
            """{"error":"Invalid request","issues":[{"code":"too_small","path":["name"],"message":"Required"}]}""")
        assertEquals("name", failure.field)
        assertEquals("Name: Required", failure.serverMessage())
    }

    @Test fun nestedZodErrorAndFlattenedFieldErrorsAreRead() {
        assertEquals("Time zone: Invalid time zone", httpFailure(422,
            """{"error":{"name":"ZodError","issues":[{"path":["schedule","timeZone"],"message":"Invalid time zone"}]}}""",
        ).serverMessage())
        assertEquals("Instructions: Too long", httpFailure(400,
            """{"error":"Invalid","details":{"formErrors":[],"fieldErrors":{"instructions":["Too long"]}}}""",
        ).serverMessage())
        assertEquals("Pick a model first", httpFailure(400, """{"formErrors":["Pick a model first"],"fieldErrors":{}}""").serverMessage())
    }

    @Test fun messageAlreadyNamingTheFieldIsNotPrefixedTwice() {
        assertEquals("Name is required", httpFailure(400,
            """{"issues":[{"path":["name"],"message":"Name is required"}]}""").serverMessage())
    }

    @Test fun formLevelIssueHasNoPrefix() {
        assertEquals("Choose a model", httpFailure(400, """{"issues":[{"path":[],"message":"Choose a model"}]}""").serverMessage())
    }

    @Test fun unreadableBodiesFallBackToCodeOnly() {
        listOf(null, "", "not json", "[]", """{"ok":false}""", """{"error":42}""").forEach { body ->
            val failure = httpFailure(500, body)
            assertEquals(500, failure.code)
            assertNull(body, failure.message)
            assertNull(body, failure.serverMessage())
        }
    }

    @Test fun authFailuresKeepTheAppsOwnGuidance() {
        assertNull(httpFailure(401, """{"error":"Unauthorized"}""").serverMessage())
        assertNull(httpFailure(403, """{"error":"Forbidden host"}""").serverMessage())
    }

    @Test fun secretsAreRedactedAndTextIsBounded() {
        val token = "nod_secret_token_1234"
        val key = "sk-ant-abcdef123456"
        val body = buildJsonObject { put("provider", "anthropic"); put("key", key); put("label", "work") }
        val secrets = listOf(token) + secretValues(body)
        assertEquals(listOf(key), secretValues(body))
        val failure = httpFailure(400, """{"error":"Key $key rejected for $token"}""", secrets)
        val shown = failure.serverMessage()!!
        assertFalse(shown.contains(key))
        assertFalse(shown.contains(token))
        assertTrue(shown.contains("[redacted]"))
        val long = httpFailure(400, """{"error":"${"x".repeat(5000)}"}""")
        assertTrue(long.message!!.length <= 300)
    }

    @Test fun fieldLabelsAreReadable() {
        assertEquals("Name", fieldLabel("name"))
        assertEquals("Time zone", fieldLabel("schedule.timeZone"))
        assertEquals("Api key", fieldLabel("api_key"))
    }

    @Test fun localFailuresWithoutMessageKeepOldExplanations() {
        val failure = HttpFailure(413)
        assertNull(failure.serverMessage())
        assertEquals("That file is too large. Choose a smaller file.", failure.explanation())
        // The computer answered, so never claim it can't be reached.
        for (code in listOf(404, 429, 500, 502)) assertFalse("reach" in HttpFailure(code).explanation())
        assertTrue("reach" in java.io.IOException().explanation())
    }
}
