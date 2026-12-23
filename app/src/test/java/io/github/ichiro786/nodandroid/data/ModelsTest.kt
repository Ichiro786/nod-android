package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ModelsTest {
    @Test fun catalogIncludesAllModelProvidersAndSearchMatchesIds() {
        assertEquals(42, modelProviders.size)
        assertEquals(42, modelProviders.map { it.id }.toSet().size)
        assertEquals(listOf("openai", "anthropic", "google", "openrouter", "hostinger"),
            modelProviders.filter { it.featured }.map { it.id })
        assertTrue(modelProviders.single { it.id == "baseten" }.bundled)
        assertFalse(modelProviders.single { it.id == "cloudflare-ai-gateway" }.bundled)
        assertEquals(listOf("moonshotai-cn"), modelProviders.filter { it.matches(" MOONSHOTAI-CN ") }.map { it.id })
        assertEquals(listOf("compatible", "bifrost").toSet(),
            modelProviders.filter { it.endpoint }.map { it.id }.toSet())
    }

    @Test fun keyPayloadSendsOnlyFieldsForTheSelectedProvider() {
        val fields = mapOf("region" to " in ", "workspaceId" to " wrkspc_test ", "url" to "https://azure.example",
            "model" to "gpt-5", "deployment" to "production", "accountId" to "a".repeat(32), "gatewayId" to "my-gateway")
        fun body(id: String) = modelProviders.single { it.id == id }.keyPayload(" example-key ", fields)
        assertEquals(setOf("provider", "key", "region"), body("openai").keys)
        assertEquals(JsonPrimitive("in"), body("openai")["region"])
        assertEquals(JsonPrimitive("wrkspc_test"), body("anthropic")["workspaceId"])
        assertEquals(setOf("provider", "key", "url", "model", "deployment"), body("azure").keys)
        assertEquals(setOf("provider", "key", "accountId"), body("cloudflare-workers-ai").keys)
        assertEquals(JsonPrimitive("my-gateway"), body("cloudflare-ai-gateway")["gatewayId"])
        assertEquals(setOf("provider", "key"), body("google").keys)
        val endpoint = modelProviders.single { it.id == "bifrost" }.keyPayload("", fields)
        assertEquals(setOf("provider", "url"), endpoint.keys)
    }

    @Test fun decodesRoutesManagedConnectionsAndNullableSelection() {
        val raw = """{
            "connections":[{"id":"c","provider":"openai","method":"api_key","label":"OpenAI",
            "managed":true,"status":"connected","models":[{"id":"m","name":"Model","efforts":["low","high"],
            "pricing":"variable","future":1},{"id":"audio","name":"Voice","efforts":["off"],"audio":true},
            {"id":"with-companion","name":"Voice with text","efforts":["off"],"audio":true,"textModelName":"Model"}]}],
            "selection":null,"routes":{"schedule":"light"},"backups":[],"light":null,"future":true
        }"""
        val snapshot = parseModels(wire.decodeFromString<JsonObject>(raw))
        assertNull(snapshot.selection)
        assertEquals(JsonPrimitive("light"), snapshot.scheduleRoute)
        assertTrue(snapshot.connections.single().managed)
        assertEquals("high", snapshot.connections.single().models.first().defaultEffort)
        assertEquals(listOf("m"), snapshot.connections.single().pickable(textOnly = true).map { it.id })
        assertEquals(listOf("m", "with-companion"), snapshot.connections.single().pickable(textOnly = false).map { it.id })
        val selected = ModelSelection("c", "m", "high")
        assertEquals(selected, snapshot.copy(routes = mapOf("schedule" to selected.payload())).scheduledSelection)
        assertFalse(snapshot.chatConfigured)
        assertTrue(snapshot.copy(selection = selected).chatConfigured)
        assertFalse(snapshot.copy(selection = selected.copy(effort = "off")).chatConfigured)
        assertFalse(snapshot.copy(selection = selected, connections = listOf(
            snapshot.connections.single().copy(status = "reconnect"),
        )).chatConfigured)
    }

    @Test fun backupsKeepOrderAndRejectDuplicatesEvenAtDifferentEffort() {
        val first = ModelSelection("a", "model", "low")
        val second = ModelSelection("b", "model", "medium")
        val third = ModelSelection("a", "other", "high")
        val backups = listOf(first, second)
        assertEquals(listOf(first, second, third), editBackups(backups, 2, third))
        assertEquals(listOf(second), editBackups(backups, 0, null))
        assertEquals(listOf(third, second), editBackups(backups, 0, third))
        assertNull(editBackups(backups, 1, first.copy(effort = "high")))
        assertNull(editBackups(listOf(first, second, third), 3, third))
        assertNull(editBackups(backups, 2, null))
    }

    @Test fun chatGptCallbackUsesTheExactIssuedLoopbackPortAndState() {
        val state = "a".repeat(43)
        val auth = ModelAuthorization(state, "https://auth.openai.com/api/accounts/authorize?state=$state&redirect_uri=http%3A%2F%2F127.0.0.1%3A4567%2Fauth%2Fcallback")
        val attempt = auth.validated("openai", "https://nod.example")!!
        val good = "http://127.0.0.1:4567/auth/callback?state=$state&code=example"
        assertTrue(attempt.accepts(good))
        for (bad in listOf(good.replace("4567", "1455"), good.replace("127.0.0.1", "127.0.0.2"),
            "$good&state=$state", "$good&code=duplicate", "$good#fragment", "$good&error=denied", good.replace(state, "other"),
            good.replace("127.0.0.1", "user@127.0.0.1"))) assertFalse(attempt.accepts(bad))
        assertNull(auth.validated("anthropic", "https://nod.example"))
    }

    @Test fun openRouterUsesThePairedHttpsOrigin() {
        val state = "b".repeat(43)
        val url = "https://openrouter.ai/auth?state=$state&callback_url=https%3A%2F%2Fnod.example%2Fapi%2Fmodels%2Foauth%2Fcallback"
        val issued = ModelAuthorization(state, url)
        val attempt = issued.validated("openrouter", "https://nod.example")!!
        val callback = "https://nod.example/api/models/oauth/callback?code=code&state=$state"
        assertTrue(attempt.accepts(callback))
        assertFalse(attempt.accepts(callback.replace("nod.example", "wrong.example")))
        assertNull(issued.validated("openrouter", "https://new-tunnel.example"))
        assertNull(ModelAuthorization(state, url.replace("openrouter.ai", "openrouter.ai.example")).validated("openrouter", "https://nod.example"))
    }

    @Test fun workspaceResponseIgnoresErrorTextAndUnknownFields() {
        val body = """{"error":"provider details","workspaces":[{"id":"wrkspc_1","name":"Personal","future":true}]}"""
        assertEquals(listOf(ModelNamedItem("wrkspc_1", "Personal")), parseModelWorkspaces(body))
        assertEquals(emptyList<ModelNamedItem>(), parseModelWorkspaces("<html>"))
    }

    @Test fun validatesProviderSpecificInputWithoutPuttingTheSecretInErrors() {
        val key = "example-apikey"
        fun check(id: String, fields: Map<String, String>) =
            validateModelKeyForm(modelProviders.single { it.id == id }, key, fields)
        assertNull(check("amazon-bedrock", mapOf("region" to "us-gov-west-1")))
        assertNotNull(check("amazon-bedrock", mapOf("region" to "world")))
        assertNull(check("cloudflare-ai-gateway", mapOf("accountId" to "A".repeat(32), "gatewayId" to "my-gateway")))
        assertNotNull(check("cloudflare-ai-gateway", mapOf("accountId" to "A".repeat(31), "gatewayId" to "my-gateway")))
        assertNull(check("compatible", mapOf("url" to "localhost:11434/v1")))
        assertFalse(check("compatible", mapOf("url" to "https://$key@nod.example")).orEmpty().contains(key))
        assertNotNull(check("compatible", mapOf("url" to "https://nod.example/v1?key=$key")))
        assertNotNull(check("azure", mapOf("url" to "http://azure.example", "deployment" to "my-model", "model" to "gpt-5")))
    }

    @Test fun sameModelOnTwoAccountsShowsSelectedAccount() {
        val snapshot = parseModels(wire.decodeFromString<JsonObject>("""{
          "connections":[{"id":"a","provider":"openai","label":"Home"},
                         {"id":"b","provider":"openai","label":"Work"}],
          "selection":{"connectionId":"b","modelId":"m","effort":"high"}
        }"""))
        assertTrue(snapshot.describe(snapshot.selection)!!.contains("Work"))
        assertFalse(snapshot.describe(snapshot.selection)!!.contains("Home"))
    }

    @Test fun customPricingRequiresAllFourBoundedRatesAndAnExplicitFreeChoice() {
        assertNull(modelRates(listOf("1", "2", "0")))
        assertNull(modelRates(List(4) { "0" }))
        assertNull(modelRates(listOf("NaN", "2", "0", "0")))
        assertNull(modelRates(listOf("1000001", "2", "0", "0")))
        assertEquals(wire.parseToJsonElement("""{"input":1.0,"output":2.0,"cacheRead":0.0,"cacheWrite":0.5}"""),
            modelRates(listOf("1", "2", "0", "0.5")))
    }
}
