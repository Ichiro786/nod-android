package io.github.ichiro786.nodandroid.data

import io.github.ichiro786.nodandroid.screens.Fixtures
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class RunFailureTest {
    private val models = parseModels(wire.decodeFromString<JsonObject>(Fixtures.models))
    private val openai = models.connections[0]
    private fun message(text: String, stream: String? = "model-failure:t", at: String = "2026-12-29T10:00:00Z", id: String = "f") =
        Message(id, "assistant", text, createdAt = at, turnId = "t", streamId = stream)
    private fun kind(text: String, stream: String? = "model-failure:t") = message("I couldn't finish this. $text", stream).failure()?.kind

    @Test fun theRecordedAccessErrorIsUnderstood() {
        val failure = checkNotNull(message(Fixtures.accessDenied).failure())
        assertEquals(FailureKind.AccessDenied, failure.kind)
        assertEquals("openai", failure.provider)
        assertEquals("gpt-6-luna", failure.model)
        assertEquals("Anthropic · Work", failure.suggestion)
        assertEquals("OpenAI refused GPT-6 Luna for your account. Trying again won’t change that.", failure.cause("GPT-6 Luna"))
        assertFalse(failure.kind.retryHelps)
        for (internals in listOf("HTTP", "phase", "403", "access_denied")) {
            assertFalse(internals, internals in failure.title + failure.cause("GPT-6 Luna"))
            assertTrue(internals, internals in failure.details)
        }
        assertFalse("Settings >" in failure.details)
        assertFalse("no raw JSON", "{" in failure.details)
    }

    @Test fun theRecordedUsageLimitIsUnderstood() {
        val failure = checkNotNull(message(Fixtures.usageLimit).failure())
        assertEquals(FailureKind.UsageLimit, failure.kind)
        assertEquals("Your OpenAI plan has no usage left until its limit resets.", failure.cause())
        assertTrue(failure.kind.blocks)
    }

    @Test fun aSuggestionKeepsItsVersionNumber() {
        assertEquals("OpenAI · GPT-6.2 Sol", parseFailure("x Your OpenAI · GPT-6.2 Sol connection is also set up: you can switch to it in Settings > Models.").suggestion)
    }

    @Test fun everyKindIsReached() {
        val prefix = "The model request failed: openai / gpt-main: "
        assertEquals(FailureKind.SignIn, kind(prefix + "Incorrect key (HTTP 401) [request phase: response]"))
        assertEquals(FailureKind.RateLimited, kind(prefix + "Rate limit reached for requests (HTTP 429)"))
        assertEquals(FailureKind.RateLimited, kind(prefix + "slow down (HTTP 429)"))
        assertEquals(FailureKind.UsageLimit, kind(prefix + "insufficient_quota (HTTP 429)"))
        assertEquals(FailureKind.UsageLimit, kind(prefix + "Insufficient credits (HTTP 402)"))
        assertEquals(FailureKind.ModelUnavailable, kind(prefix + "The server is overloaded (HTTP 529)"))
        assertEquals(FailureKind.ModelUnavailable, kind(prefix + "The model does not exist (HTTP 404)"))
        assertEquals(FailureKind.TooLong, kind(prefix + "whatever", "context-failure:t"))
        assertEquals(FailureKind.Offline, kind("Nod couldn't reach OpenAI because this computer had no internet connection (ENOTFOUND).", "offline-failure:t"))
        assertEquals(FailureKind.SpendLimit, kind("This month’s \$40 spending limit is reached.", "failure:t"))
        assertEquals(FailureKind.HostError, kind("ECONNRESET", "failure:t"))
        assertEquals(FailureKind.Unknown, kind(prefix + "something new", "model-failure:t"))
        FailureKind.entries.forEach { kind ->
            val failure = RunFailure(kind, "openai", "gpt-main", null, "")
            assertTrue(failure.title.isNotBlank() && failure.cause().endsWith("."))
        }
    }

    @Test fun ordinaryRepliesStayReplies() {
        assertNull(message("I couldn't finish this puzzle, can you help?", stream = "s1").failure())
        assertNull("words Nod chose itself", message("I stopped because the shop closed.", stream = "failure:t").failure())
        assertNull(Message("u", "user", Fixtures.accessDenied).failure())
        assertNotNull("an older host without the stream id", message(Fixtures.accessDenied, stream = null).failure())
    }

    @Test fun detailsCarryNoSecrets() {
        val clean = redactDetails("key sk-ant-abcdef123456 Bearer abcdefgh12345 {\"token\":\"hunter2hunter2\"} owner@example.com eyJhbGciOiJ.eyJzdWIi.abc org-1")
        for (secret in listOf("sk-ant", "abcdefgh12345", "hunter2", "owner@", "eyJ")) assertFalse(secret, secret in clean)
        assertTrue("org-1" in clean)
    }

    @Test fun healthRemembersTheLatestWord() {
        val chosen = ModelSelection(openai.id, "gpt-main", "medium")
        val failed = message(Fixtures.accessDenied.replace("gpt-6-luna", "gpt-main"))
        var health = ModelHealth().learn(listOf(failed), chosen, models.connections)
        assertTrue(health.blocked(openai, "gpt-main"))
        assertFalse(health.blocked(openai, "gpt-mini"))
        assertEquals("reading again changes nothing", health, health.learn(listOf(failed), chosen, models.connections))
        val warning = checkNotNull(models.warning(chosen, health))
        assertEquals("GPT main", warning.model)
        assertEquals("Claude Sonnet", warning.insteadName)
        assertNull("a different model isn't tainted", models.warning(models.selection, health))
        health = health.learn(listOf(failed, message("Hi!", "s2", "2026-12-29T10:05:00Z", "ok")), chosen, models.connections)
        assertNull("an answer clears it", models.warning(chosen, health))
    }

    @Test fun anOldAnswerDoesNotVouchForAFailingModel() {
        val chosen = ModelSelection(openai.id, "gpt-main", "medium")
        val failing = ModelHealth(listOf(ModelRecord("openai", "gpt-main", failedAt = java.time.Instant.parse("2026-12-29T12:00:00Z").toEpochMilli(), kind = FailureKind.UsageLimit)))
        val health = failing.learn(listOf(message("Hi!", "s2", "2026-12-29T10:05:00Z", "ok")), chosen, models.connections)
        val failed = checkNotNull(failing.records.single().failedAt)
        assertEquals(failing, health)
        assertTrue(health.blocked(openai, "gpt-main", failed + 60_000))
        assertFalse("a limit resets", health.blocked(openai, "gpt-main", failed + 25 * 3_600_000L))
    }

    @Test fun aTimeoutDoesNotBrandAModelFailedForever() {
        val slow = ModelRecord("openai", "gpt-main", failedAt = 1_000, kind = FailureKind.ModelUnavailable)
        assertTrue(slow.failing(61_000))
        assertFalse(slow.failing(1_000 + 15 * 60_000L))
        assertTrue(slow.copy(kind = FailureKind.SignIn).failing(Long.MAX_VALUE / 2))
        assertTrue(ModelHealth(listOf(slow)).refreshed(openai).records.isEmpty())
        val limit = ModelHealth(listOf(slow.copy(kind = FailureKind.UsageLimit)))
        assertEquals("a refresh says nothing about usage", limit.records, limit.refreshed(openai).records)
    }

    /** Opus review, P1-3. The failed message stays in the chat and is read again on every snapshot. */
    @Test fun aRefreshedSignInStaysClearedWhenTheOldFailureIsReadAgain() {
        fun ms(at: String) = java.time.Instant.parse(at).toEpochMilli()
        val chosen = ModelSelection(openai.id, "gpt-main", "medium")
        fun failed(reason: String, at: String = "2026-12-29T10:00:00Z") =
            listOf(message("I couldn't finish this. The model request failed: openai / gpt-main: $reason", at = at))
        val signIn = failed("Incorrect key (HTTP 401)")
        val broken = ModelHealth().learn(signIn, chosen, models.connections)
        assertTrue(broken.blocked(openai, "gpt-main"))
        val fixed = broken.refreshed(openai, ms("2026-12-29T11:00:00Z"))
        assertEquals("the old message teaches nothing new", fixed, fixed.learn(signIn, chosen, models.connections))
        assertEquals("nor with another model chosen", fixed, fixed.learn(signIn, null, models.connections))
        val saved = wire.decodeFromString<ModelHealth>(wire.encodeToString(ModelHealth.serializer(), fixed))
        assertFalse("nor after a restart", saved.learn(signIn, chosen, models.connections).blocked(openai, "gpt-main"))
        assertTrue("a failure after the refresh counts",
            fixed.learn(failed("Incorrect key (HTTP 401)", "2026-12-29T12:00:00Z"), chosen, models.connections).blocked(openai, "gpt-main"))
        assertTrue("a usage limit isn't settled by a refresh",
            fixed.learn(failed("insufficient_quota (HTTP 429)"), chosen, models.connections).records.single().kind == FailureKind.UsageLimit)
        val behind = broken.refreshed(openai, ms("2026-12-29T09:00:00Z"))
        assertTrue("a phone clock behind the host", behind.learn(signIn, chosen, models.connections).records.isEmpty())
        val other = ModelHealth().refreshed(models.connections.first { it.provider != "openai" }, ms("2026-12-29T11:00:00Z"))
        assertTrue("another provider's refresh", other.learn(signIn, chosen, models.connections).blocked(openai, "gpt-main"))
        assertTrue("records saved by an older version", wire.decodeFromString<ModelHealth>("""{"records":[]}""").refreshes.isEmpty())
    }

    @Test fun anAnswerBeforeTheModelWasChosenProvesNothing() {
        val chosen = ModelSelection(openai.id, "gpt-main", "medium")
        val reply = listOf(message("Hi!", "s2", "2026-12-29T10:05:00Z", "ok"))
        val at = java.time.Instant.parse("2026-12-29T10:05:00Z").toEpochMilli()
        assertTrue(ModelHealth().learn(reply, chosen, models.connections, at + 1).records.isEmpty())
        assertEquals(at, ModelHealth().learn(reply, chosen, models.connections, at).records.single().okAt)
    }

    @Test fun providerJsonReadsAsPlainLines() {
        val raw = "{\"error\":{\"message\":\"Model is overloaded\",\"code\":503}}"
        assertEquals("message: Model is overloaded\ncode: 503", parseFailure(raw).details)
        assertFalse("{" in plainFailure(raw))
    }

    @Test fun theHostsSuggestionWins() {
        val chosen = ModelSelection(openai.id, "gpt-main", "medium")
        assertEquals("claude-sonnet", models.alternative(chosen, "Anthropic · Claude Sonnet", ModelHealth())?.modelId)
        assertEquals("gpt-mini", models.alternative(chosen, "OpenAI · GPT mini", ModelHealth())?.modelId)
        assertEquals("claude-sonnet", models.alternative(chosen, null, ModelHealth())?.modelId)
        val broken = ModelHealth(listOf(ModelRecord("anthropic", "claude-sonnet", failedAt = 5, kind = FailureKind.SignIn)))
        assertEquals("gpt-mini", models.alternative(chosen, "Anthropic · Claude Sonnet", broken)?.modelId)
    }

    @Test fun aFailureFindsItsRequest() {
        val home = Home(messages = listOf(Message("1", "user", "First", turnId = "a"), Message("2", "user", "Hi", turnId = "t"), message(Fixtures.accessDenied)))
        assertEquals("Hi", home.requestOf(home.messages.last())?.text)
    }
}
