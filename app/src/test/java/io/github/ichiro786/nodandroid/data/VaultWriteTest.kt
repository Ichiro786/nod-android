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

    @Test fun acceptOptionalValidAuthenticatorKeyOnCreate() {
        val base32 = "JBSWY3DPEHPK3PXP"
        val withKey = loginPayload("Site", "https://site.example", "owner", "value", base32)!!
        assertEquals(base32, withKey.text("authenticatorKey"))
        val otpauth = "otpauth://totp/Site:owner?secret=$base32&algorithm=SHA256&digits=6&period=30"
        assertEquals(otpauth, loginPayload("Site", "https://site.example", "owner", "value", otpauth)!!.text("authenticatorKey"))
        assertNull(loginPayload("Site", "https://site.example", "owner", "value", "invalid"))
        assertNull(loginPayload("Site", "https://site.example", "owner", "value", "otpauth://hotp/?secret=$base32"))
    }

    @Test fun rejectUnknownOrMixedImportRowsBeforeSending() {
        val row = """{"label":"Site","origin":"https://site.example","username":"owner","password":"test"}"""
        val withTotp = """{"label":"Site","origin":"https://site.example","username":"owner","password":"test","authenticatorKey":"JBSWY3DPEHPK3PXP"}"""
        assertEquals(1, loginImport("""{"logins":[$row]}""")!!.objects("logins").size)
        assertEquals(1, loginImport("""{"logins":[$withTotp]}""")!!.objects("logins").size)
        val badTotp = """{"label":"Site","origin":"https://site.example","username":"owner","password":"test","authenticatorKey":"bad"}"""
        val nullTotp = """{"label":"Site","origin":"https://site.example","username":"owner","password":"test","authenticatorKey":null}"""
        listOf("{}", """{"logins":[$row,{"kind":"card"}]}""", """{"logins":[$row],"extra":1}""",
            """{"logins":[]}""", """{"logins":[$badTotp]}""", """{"logins":[$nullTotp]}""", "invalid")
            .forEach { assertNull(loginImport(it)) }
        val result = wire.decodeFromString<VaultImportResult>("""{"imported":2,"existing":1,"skipped":0,"authenticatorKeys":1}""")
        assertEquals(1, result.authenticatorKeys)
        assertEquals(0, wire.decodeFromString<VaultImportResult>("""{"imported":1,"existing":0,"skipped":0}""").authenticatorKeys)
    }
}
