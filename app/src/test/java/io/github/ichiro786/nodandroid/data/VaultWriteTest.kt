package io.github.ichiro786.nodandroid.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class VaultWriteTest {
    @Test fun onlySendALoginToAnExplicitHttpsOrigin() {
        val body = loginPayload(" Site ", "https://site.example/", "owner", " value ")!!
        assertEquals(setOf("label", "origin", "username", "password"), body.keys)
        assertEquals(" value ", body.text("password"))
        assertEquals("https://site.example", body.text("origin"))
        listOf("http://site.example", "https://local", "https://user@site.example",
            "https://site.example/path", "https://site.example/?secret", "nodpair://v1").forEach {
            assertNull(it, loginPayload("Site", it, "", "value"))
        }
        assertNull(loginPayload("Site", "https://site.example", "", ""))
    }

    @Test fun rejectUnknownOrMixedImportRowsBeforeSending() {
        val row = """{"label":"Site","origin":"https://site.example","username":"owner","password":"test"}"""
        assertEquals(1, loginImport("""{"logins":[$row]}""")!!.objects("logins").size)
        listOf("{}", """{"logins":[$row,{"kind":"card"}]}""", """{"logins":[$row],"extra":1}""",
            """{"logins":[]}""", "invalid").forEach { assertNull(loginImport(it)) }
    }
}
