package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [pausedReported] is false when the host left the switch out and [value] only holds what this phone remembers. */
internal data class PreferenceReading(val value: PhonePreferences, val pausedReported: Boolean)

internal class CompanionRepository(private val api: NodApi, private val store: PairingStore? = null) {
    fun safeInput(value: String) = api.pair.safeInput(value)
    private val preferenceLock = Mutex()
    private var lastPreferences = PhonePreferences()

    private var knownPaused: Boolean? = null

    // A partial preferences GET after process death must not undo a successful PATCH.
    // This fallback is never sent to the host. Explicit host values always win.
    private suspend fun rememberPaused(value: Boolean) {
        if (knownPaused == value) return
        knownPaused = value
        try {
            store?.saveSignIn(value.toString(), proactiveKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A local cache failure is not a rejected host write.
        }
    }

    private fun mergePreferences(base: PhonePreferences, fields: JsonObject): PhonePreferences {
        val previous = wire.encodeToJsonElement(PhonePreferences.serializer(), base).jsonObject
        return wire.decodeFromJsonElement(JsonObject(previous + fields))
    }

    suspend fun preferences() = readPreferences().value

    suspend fun readPreferences(): PreferenceReading = preferenceLock.withLock {
        val fields = api.get<JsonObject>("preferences")
        if ("proactivePaused" !in fields && knownPaused == null) {
            knownPaused = store?.signIn(proactiveKey)?.toBooleanStrictOrNull()
        }
        val base = knownPaused?.let { lastPreferences.copy(proactivePaused = it) } ?: lastPreferences
        lastPreferences = mergePreferences(base, fields)
        val reported = "proactivePaused" in fields
        if (reported) rememberPaused(lastPreferences.proactivePaused)
        PreferenceReading(lastPreferences, reported)
    }

    suspend fun updatePreferences(fields: JsonObject): PhonePreferences = preferenceLock.withLock {
        require(safeInput(fields.toString()))
        val response = wire.parseToJsonElement(api.request("preferences", fields, "PATCH").ifBlank { "{}" }).jsonObject
        val accepted = mergePreferences(lastPreferences, JsonObject(fields + response))
        lastPreferences = accepted
        var hasPaused = "proactivePaused" in response || "proactivePaused" in fields
        if (!response.keys.containsAll(fields.keys)) {
            // A successful write may return only an acknowledgement. Never turn an
            // unavailable verification read into a rollback of an accepted write.
            try {
                val verified = api.get<JsonObject>("preferences")
                lastPreferences = mergePreferences(accepted, verified)
                hasPaused = hasPaused || "proactivePaused" in verified
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep accepted fields until the next successful refresh.
            }
        }
        if (hasPaused) rememberPaused(lastPreferences.proactivePaused)
        lastPreferences
    }

    suspend fun configuration() = api.get<HostConfiguration>("configuration")

    suspend fun privacy() = api.get<PrivacyNotice>("privacy")
    suspend fun completeModelSetup() {
        if (account().settings.onboardingCompleted) return
        try { api.request("account/model-setup", kotlinx.serialization.json.buildJsonObject {}) }
        catch (e: HttpFailure) {
            if (e.code != 409 || !account().settings.onboardingCompleted) throw e
        }
    }

    suspend fun account() = api.get<OwnerSession>("session")
    suspend fun updateAccount(field: String, value: JsonPrimitive) =
        wire.decodeFromString<OwnerSession>(api.request("account", buildJsonObject { put(field, value) }, "PATCH"))

    suspend fun patchAccount(patch: JsonObject): OwnerSession {
        require(safeInput(patch.toString()))
        return wire.decodeFromString(api.request("account", patch, "PATCH"))
    }

    suspend fun speech(refresh: Boolean = false) = if (refresh) {
        wire.decodeFromString<SpeechSettings>(api.request("speech/voices/refresh", buildJsonObject {}))
    } else api.get<SpeechSettings>("speech")

    suspend fun chooseSpeech(field: String, value: String?) =
        wire.decodeFromString<SpeechSettingsPatch>(api.request("preferences", buildJsonObject { put(field, value) }, "PATCH"))

    suspend fun prepareSpeech(inputOnly: Boolean): SpeechSettings {
        val result = wire.decodeFromString<SpeechSettings>(api.request("speech/prepare", speechRequest(inputOnly)))
        check(result.transcription)
        return speech()
    }
    suspend fun preview(voice: String?) = api.speechPreview(speechRequest(voice = voice))
    suspend fun audio(id: String) = api.artifactBytes(id, range = false)
    suspend fun prepared(id: String): PreparedWork {
        require(wireUuid.matches(id))
        return api.get("prepared/$id")
    }

    suspend fun feedback() = api.get<FeedbackContext>("feedback/context")
    suspend fun report() = wire.decodeFromString<FeedbackReport>(api.request("feedback/report", buildJsonObject {
        put("errorsAvailable", false)
    }))
    suspend fun feedbackStatus(id: String): FeedbackReceipt {
        require(wireUuid.matches(id))
        return api.get("feedback/$id")
    }
    suspend fun sendFeedback(payload: JsonObject) =
        wire.decodeFromString<FeedbackReceipt>(api.request("feedback", payload))
}

@kotlinx.serialization.Serializable
internal data class SpeechSettingsPatch(val speechVoice: String? = null, val speechReply: String = "auto")
