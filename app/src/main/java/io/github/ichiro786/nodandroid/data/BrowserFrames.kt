package io.github.ichiro786.nodandroid.data

import java.io.DataInputStream
import java.io.IOException
import kotlinx.serialization.json.*

// src/server/app.ts browser-handoff/stream uses unsigned big-endian lengths, zero for nudges.
internal fun DataInputStream.nextBrowserImage(): ByteArray {
    while (true) {
        val length = readInt()
        if (length == 0) continue
        if (length !in 1..8_388_608) throw IOException("Invalid browser frame")
        return ByteArray(length).also { readFully(it) }
    }
}

// src/shared/browser-handoff.ts. Pointer coordinates are fractions of the image, excluding letterboxing.
internal fun browserTap(x: Float, y: Float) = buildJsonArray {
    require(x in 0f..1f && y in 0f..1f)
    for (event in listOf("down", "up")) addJsonObject {
        put("type", "mouse")
        put("event", event)
        put("button", "left")
        put("x", x)
        put("y", y)
    }
}

internal data class BrowserFrameAck(
    val origin: String?,
    val originMalformed: Boolean,
    val revision: Long?,
    val privacy: BrowserPrivacy?,
    val cursor: BrowserCursor?,
)

internal fun parseFrameAck(raw: String): BrowserFrameAck? {
    val obj = runCatching { wire.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val rawOrigin = obj.text("origin")
    val cleanOrigin = rawOrigin?.let(::strictOrigin)
    val originMalformed = rawOrigin != null && cleanOrigin == null
    val revision = (obj["revision"] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0L }
    val privacy = when (obj.text("privacy")) {
        "private" -> BrowserPrivacy.Private
        "visible" -> BrowserPrivacy.Visible
        else -> null
    }
    val cursor = if (privacy == BrowserPrivacy.Private) null else (obj["cursor"] as? JsonObject)?.let { cur ->
        val x = (cur["x"] as? JsonPrimitive)?.doubleOrNull
        val y = (cur["y"] as? JsonPrimitive)?.doubleOrNull
        val visible = (cur["visible"] as? JsonPrimitive)?.booleanOrNull ?: true
        if (!visible) BrowserCursor(visible = false)
        else if (x != null && y != null && x.isFinite() && y.isFinite() && x in 0.0..1.0 && y in 0.0..1.0)
            BrowserCursor(x, y, visible = true)
        else null
    }
    return BrowserFrameAck(cleanOrigin, originMalformed, revision, privacy, cursor)
}

/** A successful transport status cannot confirm that host input reached the intended revision. */
internal fun confirmedBrowserRevision(raw: String, previous: Long?): Long {
    val obj = wire.parseToJsonElement(raw) as JsonObject
    check(obj["ok"] == JsonPrimitive(true))
    val revision = (obj["revision"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
    return checkNotNull(revision?.takeIf { previous != null && it > previous })
}
