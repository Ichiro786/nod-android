package io.github.ichiro786.nodandroid.data

import android.os.SystemClock
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

internal class ModelWorkspaceRequired(val workspaces: List<ModelNamedItem>) : IOException()

internal enum class ModelSetup { None, Checking, Offered }

internal data class ModelsState(
    val setup: ModelSetup,
    val snapshot: ModelsSnapshot? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val signIn: ModelSignIn? = null,
    val azure: List<ModelNamedItem> = emptyList(),
)

internal class ModelsRepository(
    private val api: NodApi,
    private val scope: CoroutineScope,
    newPairing: Boolean,
    private val store: PairingStore,
    private val refreshed: (ModelConnection) -> Unit = {},
) {
    private val mutable = MutableStateFlow(ModelsState(if (newPairing) ModelSetup.Checking else ModelSetup.None))
    val state = mutable.asStateFlow()
    private var data: ModelsState
        get() = mutable.value
        set(value) { mutable.value = value }
    private var expiresAt = 0L

    init {
        scope.launch {
            val saved = runCatching { store.signIn() }.getOrNull()?.lines() ?: return@launch
            if (data.signIn != null || saved.size != 4) return@launch
            val remaining = (saved[0].toLongOrNull() ?: 0L) - System.currentTimeMillis()
            val restored = ModelAuthorization(saved[2], saved[3]).validated(saved[1], api.pair.origin)
            if (remaining !in 1L..600_000L || restored == null) runCatching { store.saveSignIn(null) }
            else {
                expiresAt = SystemClock.elapsedRealtime() + remaining
                data = data.copy(signIn = restored)
            }
        }
    }

    // A local exit must remain available while the initial network check is in flight.
    fun deferSetup(advance: suspend () -> Unit) {
        scope.launch {
            try {
                advance()
                data = data.copy(setup = ModelSetup.None)
            } catch (_: Exception) {
                ensureActive()
                data = data.copy(error = "Couldn’t save setup progress on this phone. Try again.")
            }
        }
    }

    fun finishSetup(advance: suspend () -> Unit) = operate("Check your model connection and try again.") {
        advance()
        data = data.copy(setup = ModelSetup.None, error = null)
    }
    fun clearError() { data = data.copy(error = null) }

    fun load() = operate("Couldn’t load models. Check your Nod server and try again.") {
        val snapshot = request("models")
        val setup = if (data.setup != ModelSetup.Checking) data.setup
            else ModelSetup.Offered
        data = data.copy(snapshot = snapshot, setup = setup)
    }

    fun loadAzure() = operate("Couldn’t load the Azure model list. Try again.") {
        val list = parseNamedModels(api.get("models/azure"), "models")
        if (list.isEmpty()) throw IOException()
        data = data.copy(azure = list)
    }

    fun add(
        provider: ModelProvider,
        key: String,
        settings: Map<String, String>,
        onWorkspaces: (List<ModelNamedItem>) -> Unit,
        onSaved: () -> Unit,
    ) = operate("Nod couldn’t connect this provider. Check its access and the details you entered.") {
        try {
            val route = if (provider.endpoint) "endpoints" else "keys"
            save("models/$route", provider.keyPayload(key, settings), "POST")
            onSaved()
        } catch (selection: ModelWorkspaceRequired) {
            onWorkspaces(selection.workspaces)
        }
    }

    fun select(choice: ModelSelection, onSaved: () -> Unit) = operate("Nod couldn’t select this model. Refresh its connection and try again.") {
        save("models/selection", choice.payload(), "PUT")
        onSaved()
    }

    fun backup(index: Int, choice: ModelSelection?, onSaved: () -> Unit) {
        val next = editBackups(data.snapshot?.backups.orEmpty(), index, choice)
        if (next == null) {
            data = data.copy(error = "Choose a different backup model. You can save up to three.")
            return
        }
        operate("Nod couldn’t update the backup models. Refresh and try again.") {
            val body = buildJsonObject { put("backups", buildJsonArray { next.forEach { add(it.payload()) } }) }
            save("models/backups", body, "PUT")
            onSaved()
        }
    }

    fun scheduleRoute(route: JsonElement, onSaved: () -> Unit) = operate("Nod couldn’t update the schedule model. Refresh and try again.") {
        save("models/routes", buildJsonObject { put("lane", "schedule"); put("route", route) }, "PUT")
        onSaved()
    }

    fun price(connection: ModelConnection, model: ModelChoice, pricing: JsonElement) {
        if (connection.provider != "compatible" || connection.status != "connected" || model !in connection.models) return
        operate("Couldn’t update pricing. Refresh the connection and try again.") {
            save("models/connections/${connection.id.checkedId()}/pricing", buildJsonObject {
                put("modelId", model.id)
                put("pricing", pricing)
            }, "PUT")
        }
    }

    fun refresh(connection: ModelConnection) {
        if (connection.managed || connection.status == "reconnect") return
        operate("Nod couldn’t refresh this connection. Check your provider or try again.") {
            save("models/connections/${connection.id.checkedId()}/refresh", null, "POST")
            data.snapshot?.connections?.find { it.id == connection.id && it.status == "connected" }?.let(refreshed)
        }
    }

    fun remove(connection: ModelConnection, onSaved: () -> Unit) {
        if (connection.managed) return
        operate("Nod couldn’t remove this connection. Try again.") {
            save("models/connections/${connection.id.checkedId()}", null, "DELETE")
            onSaved()
        }
    }

    fun beginSignIn(provider: String, connection: ModelConnection? = null, onOpen: (String) -> Boolean) {
        if (provider !in listOf("openai", "openrouter") || data.signIn != null ||
            (connection != null && (connection.managed || connection.provider != provider ||
                connection.method != if (provider == "openai") "subscription" else "oauth"))
        ) return
        operate("Nod couldn’t start sign-in. Check your server connection and try again.") {
            val body = buildJsonObject {
                put("provider", provider)
                connection?.let { put("connectionId", it.id.checkedId()) }
            }
            val result = wire.decodeFromString<JsonObject>(api.request("models/oauth", body))
            val attempt = result["attempt"]?.jsonPrimitive?.content.orEmpty()
            val authorization = ModelAuthorization(attempt, result["url"]?.jsonPrimitive?.content.orEmpty())
            val signIn = authorization.validated(provider, api.pair.origin)
            if (signIn == null) {
                if (oauthAttemptPattern.matches(attempt)) {
                    api.request("models/oauth/$attempt", method = "DELETE")
                }
                data = data.copy(error = "Nod returned an unexpected sign-in address. Check that its public URL matches the paired HTTPS address.")
                return@operate
            }
            require(api.pair.safeInput(signIn.url))
            store.saveSignIn(listOf(System.currentTimeMillis() + 600_000, provider, attempt, signIn.url).joinToString("\n"))
            expiresAt = SystemClock.elapsedRealtime() + 600_000
            data = data.copy(signIn = signIn)
            if (!onOpen(signIn.url)) data = data.copy(error = "Couldn’t open a browser. Open the sign-in page again when a browser is available.")
        }
    }

    fun cancelSignIn() {
        val signIn = data.signIn ?: return
        operate("Couldn’t cancel on your server. Try again. The attempt also expires after ten minutes.") {
            save("models/oauth/${signIn.attempt}", null, "DELETE")
            store.saveSignIn(null)
            data = data.copy(signIn = null)
        }
    }

    fun completeSignIn(callback: String) {
        val signIn = data.signIn ?: return
        val value = callback.trim()
        if (!signIn.accepts(value)) {
            data = data.copy(error = "Paste the full callback address from this sign-in attempt.")
            return
        }
        operate("Nod couldn’t complete this sign-in. Check the callback or start again.") {
            save("models/oauth/complete", buildJsonObject { put("url", value) }, "POST")
            store.saveSignIn(null)
            data = data.copy(signIn = null)
        }
    }

    suspend fun pollSignIn(signIn: ModelSignIn) {
        if (data.signIn !== signIn || data.busy) return
        if (SystemClock.elapsedRealtime() >= expiresAt) {
            runCatching { store.saveSignIn(null) }
            currentCoroutineContext().ensureActive()
            if (data.signIn !== signIn) return
            data = data.copy(signIn = null, error = "Sign-in expired. Start a new connection.")
            return
        }
        try {
            val result = api.get<JsonObject>("models/oauth/status/${signIn.attempt}")
            if (data.signIn !== signIn || data.busy) return
            when (result["status"]?.jsonPrimitive?.content) {
                "connected", "failed" -> {
                    val connected = result["status"]?.jsonPrimitive?.content == "connected"
                    operate("Couldn’t reload your connections. Try refreshing Models.") {
                        val snapshot = request("models")
                        store.saveSignIn(null)
                        if (connected && "error" !in result) snapshot.connections.filter {
                            it.provider == signIn.provider && it.status == "connected" && it.method in setOf("subscription", "oauth")
                        }.forEach(refreshed)
                        data = data.copy(snapshot = snapshot, signIn = null, error = when {
                            !connected -> "Sign-in ended. Start a new connection."
                            "error" in result -> "Account connected. Refresh the connection to load its models."
                            else -> null
                        })
                    }
                }
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            // Keep the pasted-callback and retry controls available during a transient polling failure.
        }
    }

    private suspend fun request(path: String, body: JsonObject? = null, method: String = "GET") =
        parseModels(wire.decodeFromString<JsonObject>(api.request(path, body, method)))

    private suspend fun save(path: String, body: JsonObject?, method: String) {
        val snapshot = request(path, body, method)
        data = data.copy(snapshot = snapshot)
    }

    private fun operate(failure: String, action: suspend () -> Unit) {
        if (data.busy) return
        data = data.copy(busy = true, error = null)
        scope.launch {
            try {
                action()
            } catch (error: Exception) {
                ensureActive()
                val message = when ((error as? HttpFailure)?.code) {
                    401, 403 -> error.explanation()
                    else -> failure
                }
                data = data.copy(error = message)
            } finally {
                data = data.copy(busy = false)
            }
        }
    }
}

private val connectionIdPattern = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
private fun String.checkedId() = also { require(connectionIdPattern.matches(it)) }
