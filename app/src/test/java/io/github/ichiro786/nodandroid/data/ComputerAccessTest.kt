package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class ComputerAccessTest {
    @Test fun permissionPromptsRequireAnEnabledMacAndAMissingGrant() {
        val status = wire.decodeFromString<ComputerAccess>("""{
          "available":true,"enabled":true,"platform":"darwin","keptOut":["com.example.mail"],
          "permissions":{"accessibility":"granted","screen":"denied","ready":true,"sandboxed":false}
        }""")
        assertTrue(status.canRequest("screen"))
        assertFalse(status.canRequest("accessibility"))
        assertFalse(status.canRequest("other"))
        assertFalse(status.copy(enabled = false).canRequest("screen"))
        assertFalse(status.copy(available = false).canRequest("screen"))
        assertFalse(status.copy(platform = "linux").canRequest("screen"))
        assertEquals(listOf("com.example.mail"), status.keptOut)
    }

    @Test fun chromeKeepsTemporaryAndPersistentGrantsDistinct() {
        val chrome = wire.decodeFromString<ChromeAccess>("""{
          "available":true,"enabled":true,"allowAllSites":false,"chromeInstalled":true,
          "connected":true,"activeTab":{"host":"test.example","url":"https://test.example/private"},
          "allowedHosts":["app.example"],"onceHosts":["test.example"],"bridgeError":null
        }""")
        assertEquals("test.example", chrome.activeTab?.host)
        assertEquals(listOf("app.example"), chrome.allowedHosts)
        assertEquals(listOf("test.example"), chrome.onceHosts)
        assertFalse(chrome.toString().contains("private"))
    }

    @Test fun onlyBarePublicDomainsCanBeSubmitted() {
        val pair = Pairing.create("https://nod.example", "A".repeat(48))!!
        assertEquals("app.example.com", pair.chromeDomain(" App.Example.com "))
        listOf("https://a.com", "a.com/?secret", "a.com@b.com", "*.example.com",
            "a.com:443", "a.com#path", "127.0.0.1", "localhost", "nod.local", "sub.home.arpa",
            "x.internal", "x.lan", "x.localhost", "a".repeat(64) + ".com", pair.token + ".com"
        ).forEach { assertNull(it, pair.chromeDomain(it)) }
    }
}
