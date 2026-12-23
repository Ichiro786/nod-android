package io.github.ichiro786.nodandroid.data

import java.net.URI
import java.net.URLDecoder
import kotlinx.serialization.json.*

internal data class ModelNamedItem(val id: String, val name: String)
@kotlinx.serialization.Serializable
internal data class ModelSelection(val connectionId: String, val modelId: String, val effort: String) {
    fun payload() = buildJsonObject {
        put("connectionId", connectionId)
        put("modelId", modelId)
        put("effort", effort)
    }
}

private val efforts = setOf("off", "minimal", "low", "medium", "high", "xhigh", "max")

internal data class ModelChoice(
    val id: String,
    val name: String,
    val efforts: List<String>,
    val audio: Boolean,
    val textModelName: String?,
    val pricing: JsonElement?,
) {
    val defaultEffort get() = listOf("medium", "high").firstOrNull { it in efforts } ?: efforts.first()
}

internal data class ModelConnection(
    val id: String,
    val provider: String,
    val method: String,
    val label: String,
    val status: String,
    val models: List<ModelChoice>,
    val managed: Boolean,
    val keyEnding: String?,
) {
    val name get() = modelProviders.firstOrNull { it.id == provider }?.name
        ?: if (provider == "elevenlabs") "ElevenLabs" else provider
    val detail get() = listOfNotNull(
        label.takeUnless { it.isBlank() || it == name },
        keyEnding?.let { "Key ending $it" },
        when (status) {
            "connected" -> "Connected"
            "loading" -> "Models need refreshing"
            "reconnect" -> "Needs reconnection"
            else -> "Unavailable"
        },
        "Managed on server".takeIf { managed },
    ).joinToString(" · ")

    fun pickable(textOnly: Boolean): List<ModelChoice> {
        if (status != "connected" || provider == "elevenlabs") return emptyList()
        return models.filter { model ->
            model.efforts.isNotEmpty() && (!model.audio || (!textOnly && model.textModelName != null))
        }
    }
}

internal data class ModelsSnapshot(
    val connections: List<ModelConnection>,
    val selection: ModelSelection?,
    val routes: Map<String, JsonElement>,
    val backups: List<ModelSelection>,
    val light: ModelSelection?,
    val selectionChecking: Boolean,
    val selectionIssue: Boolean,
) {
    val scheduleRoute get() = routes["schedule"]
    val scheduledSelection get() = scheduleRoute.selection()
    val chatConfigured get() = selection?.let { choice ->
        connections.firstOrNull { it.id == choice.connectionId }?.pickable(false)
            ?.any { it.id == choice.modelId && choice.effort in it.efforts } == true
    } == true
    fun describe(choice: ModelSelection?, includeAccount: Boolean = true): String? = choice?.let {
        val connection = connections.firstOrNull { row -> row.id == it.connectionId }
        val model = connection?.models?.firstOrNull { model -> model.id == it.modelId }?.name ?: it.modelId
        listOfNotNull(model, connection?.name, connection?.label?.takeIf { includeAccount && it.isNotBlank() && it != connection.name }, effortName(it.effort)).joinToString(" · ")
    }
}

internal fun effortName(effort: String) = if (effort == "xhigh") "Extra high" else effort.replaceFirstChar { it.uppercase() }

internal fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.flag(key: String) = (get(key) as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.objects(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

internal fun JsonElement?.selection(): ModelSelection? {
    val value = this as? JsonObject ?: return null
    return ModelSelection(value.text("connectionId") ?: return null, value.text("modelId") ?: return null,
        value.text("effort") ?: return null)
}

internal fun parseModels(source: JsonObject): ModelsSnapshot {
    require(source["connections"] is JsonArray && "selection" in source)
    require(source["selection"] == JsonNull || source["selection"].selection() != null)
    return ModelsSnapshot(
        connections = source.objects("connections").mapNotNull { row ->
            ModelConnection(
                id = row.text("id") ?: return@mapNotNull null,
                provider = row.text("provider") ?: return@mapNotNull null,
                method = row.text("method").orEmpty(),
                label = row.text("label").orEmpty(),
                status = row.text("status").orEmpty(),
                models = row.objects("models").mapNotNull model@{ model ->
                    val id = model.text("id") ?: return@model null
                    ModelChoice(
                        id, model.text("name") ?: id,
                        (model["efforts"] as? JsonArray).orEmpty().mapNotNull {
                            (it as? JsonPrimitive)?.content?.takeIf(efforts::contains)
                        },
                        model.flag("audio") == true,
                        model.text("textModelName"),
                        model["pricing"],
                    )
                },
                // Unknown ownership is read-only.
                managed = row.flag("managed") != false,
                keyEnding = row.text("keyEnding")?.takeIf { it.length in 1..4 && it.none(Char::isISOControl) },
            )
        },
        selection = source["selection"].selection(),
        routes = source["routes"] as? JsonObject ?: emptyMap(),
        backups = source.objects("backups").mapNotNull { it.selection() },
        light = source["light"].selection(),
        selectionChecking = source.flag("selectionChecking") == true,
        selectionIssue = source["selectionIssue"] is JsonObject,
    )
}

internal fun parseNamedModels(source: JsonObject, field: String): List<ModelNamedItem> =
    source.objects(field).mapNotNull {
        val id = it.text("id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        ModelNamedItem(id, it.text("name")?.takeIf(String::isNotBlank) ?: id)
    }

internal fun parseModelWorkspaces(raw: String) = runCatching {
    parseNamedModels(wire.decodeFromString<JsonObject>(raw), "workspaces")
}.getOrDefault(emptyList())

internal fun ModelProvider.keyPayload(key: String, settings: Map<String, String>) = buildJsonObject {
    put("provider", id)
    val supplied = key.trim()
    if (supplied.isNotEmpty() || !endpoint) put("key", supplied)
    val names = when (id) {
        "compatible", "bifrost" -> listOf("url")
        "openai", "amazon-bedrock" -> listOf("region")
        "anthropic" -> listOf("workspaceId")
        "azure" -> listOf("url", "model", "deployment")
        "cloudflare-workers-ai" -> listOf("accountId")
        "cloudflare-ai-gateway" -> listOf("accountId", "gatewayId")
        else -> emptyList()
    }
    for (name in names) {
        val value = settings[name]?.trim().orEmpty()
        if (value.isNotEmpty() && !(id == "openai" && value == "global")) put(name, value)
    }
}

internal fun editBackups(choices: List<ModelSelection>, index: Int, choice: ModelSelection?): List<ModelSelection>? {
    if (index !in 0..choices.size || index >= 3) return null
    if (choice == null && index == choices.size) return null
    if (choice != null && choices.withIndex().any { (position, previous) ->
        position != index && previous.connectionId == choice.connectionId && previous.modelId == choice.modelId
    }) return null
    return choices.toMutableList().apply {
        when {
            choice == null -> removeAt(index)
            index == size -> add(choice)
            else -> set(index, choice)
        }
    }
}

internal val oauthAttemptPattern = Regex("[A-Za-z0-9_-]{32,128}")
private const val routerCallback = "/api/models/oauth/callback"
private const val chatGptCallback = "/auth/callback"

internal class ModelAuthorization(val attempt: String, val url: String) {
    fun validated(provider: String, pairedOrigin: String): ModelSignIn? = runCatching {
        require(oauthAttemptPattern.matches(attempt))
        val auth = URI(url)
        require(auth.scheme == "https" && auth.port in listOf(-1, 443) && auth.clean)
        val parameters = auth.parameters()
        require(parameters["state"] == listOf(attempt))
        val callback = when (provider) {
            "openai" -> {
                require(auth.host == "auth.openai.com" && auth.rawPath == "/api/accounts/authorize")
                URI(parameters.getValue("redirect_uri").single()).also {
                    require(it.scheme == "http" && it.host == "127.0.0.1" &&
                        it.port in 1..65535 && it.rawPath == chatGptCallback)
                }
            }
            "openrouter" -> {
                require(auth.host == "openrouter.ai" && auth.rawPath == "/auth")
                URI(parameters.getValue("callback_url").single()).also {
                    require(URI(pairedOrigin).sameOrigin(it) && it.rawPath == routerCallback)
                }
            }
            else -> error("Unsupported sign-in provider")
        }
        require(callback.clean && callback.rawQuery == null)
        ModelSignIn(provider, attempt, url, callback)
    }.getOrNull()
}

internal class ModelSignIn(val provider: String, val attempt: String, val url: String, private val destination: URI) {
    fun accepts(value: String): Boolean = runCatching {
        require(value.length in 1..64000)
        val callback = URI(value)
        require(callback.clean && callback.sameOrigin(destination) && callback.rawPath == destination.rawPath)
        val params = callback.parameters()
        params["state"] == listOf(attempt) && params["code"]?.singleOrNull()?.isNotBlank() == true && "error" !in params
    }.getOrDefault(false)
}

private val URI.clean get() = rawUserInfo == null && rawFragment == null && host != null && !rawAuthority.endsWith(':')
private val URI.effectivePort get() = if (port != -1) port else if (scheme == "https") 443 else 80
private fun URI.sameOrigin(other: URI) = scheme == other.scheme && host.equals(other.host, ignoreCase = true) &&
    effectivePort == other.effectivePort
private fun URI.parameters() = rawQuery.orEmpty().split('&').filter(String::isNotEmpty).groupBy(
    keySelector = { URLDecoder.decode(it.substringBefore('='), "UTF-8") },
    valueTransform = { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") },
)

internal fun validateModelKeyForm(provider: ModelProvider, key: String, settings: Map<String, String>): String? {
    val size = key.trim().length
    fun value(name: String) = settings[name]?.trim().orEmpty()
    fun address(azure: Boolean): Boolean {
        val entered = value("url")
        if (entered.isEmpty() || entered.length > 2000) return false
        val prefix = if (azure) "https://" else "http://"
        val url = runCatching { URI(if (entered.contains("://")) entered else prefix + entered) }.getOrNull()
        return url != null && url.clean && url.rawQuery == null &&
            (url.scheme == "https" || (url.scheme == "http" && (!azure ||
                url.host in listOf("localhost", "127.0.0.1", "[::1]"))))
    }
    return when {
        size > 32000 || (!provider.endpoint && size < 8) -> "Enter a valid key or token."
        provider.endpoint && !address(azure = false) -> "Enter an HTTP or HTTPS server address without credentials or query parameters."
        provider.id == "amazon-bedrock" && !value("region").matches(Regex("[a-z]{2}(?:-[a-z]+)+-\\d{1,2}")) ->
            "Enter an AWS region such as us-east-1."
        provider.id == "azure" && !address(azure = true) -> "Enter your Azure OpenAI HTTPS endpoint."
        provider.id == "azure" && (!value("deployment").matches(Regex("[\\w.-]{1,64}")) || value("model").isBlank()) ->
            "Enter the deployment name and choose its model."
        provider.id.startsWith("cloudflare-") && !value("accountId").matches(Regex("[a-fA-F0-9]{32}")) ->
            "Enter the 32-character hexadecimal Cloudflare account ID."
        provider.id == "cloudflare-ai-gateway" && !value("gatewayId").matches(Regex("[a-z0-9][a-z0-9-]{0,63}")) ->
            "Enter the Cloudflare gateway ID."
        provider.id == "anthropic" && (value("workspaceId").length > 100 ||
            value("workspaceId").any { it !in '!'..'~' }) -> "Enter a Workspace ID from the Claude Console."
        else -> null
    }
}

// src/server/models.ts pricingInput. Zero cost requires an explicit "free" selection.
internal val rateFields = listOf("input", "output", "cacheRead", "cacheWrite")
internal fun modelRates(values: List<String>): JsonObject? {
    if (values.size != rateFields.size) return null
    val rates = values.map { it.toDoubleOrNull()?.takeIf { value -> value in 0.0..1_000_000.0 } ?: return null }
    if (rates.none { it > 0 }) return null
    return buildJsonObject { rateFields.forEachIndexed { index, key -> put(key, rates[index]) } }
}
