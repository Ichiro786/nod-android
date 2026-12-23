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
