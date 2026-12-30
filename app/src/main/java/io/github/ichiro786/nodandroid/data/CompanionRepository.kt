package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*

internal class CompanionRepository(private val api: NodApi) {
    fun safeInput(value: String) = api.pair.safeInput(value)
    suspend fun preferences() = api.get<PhonePreferences>("preferences")
    suspend fun updatePreferences(fields: JsonObject): PhonePreferences {
        require(safeInput(fields.toString()))
        return wire.decodeFromString(api.request("preferences", fields, "PATCH"))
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
