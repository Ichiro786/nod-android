package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class OfflineReasonTest {
    @Test fun aDeadTunnelSaysSo() {
        for (code in listOf(502, 504, 522, 530)) assertTrue(offlineReason(HttpFailure(code)).contains("tunnel address changed"))
        assertTrue(offlineReason(java.net.UnknownHostException("nod.example.com")).startsWith("This address no longer exists"))
    }

    @Test fun nothingRawReachesTheBanner() {
        val all = (400..530).map { HttpFailure(it) } + listOf(java.io.IOException("x"), IllegalStateException("json"), java.net.UnknownHostException("secret.example"))
        for (cause in all) offlineReason(cause).let { assertFalse(it, it.contains("HTTP") || Regex("\\d{3}").containsMatchIn(it) || "secret" in it) }
    }
}
