package io.github.ichiro786.nodandroid.data

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class VaultCardsTest {
    private val now = Instant.parse("2026-12-29T12:00:00Z")
    private fun card(month: Int?, year: Int?) = vaultWarning("card", month, year, null, now, ZoneOffset.UTC)

    @Test fun aCardWarnsBeforeAndAfterItExpires() {
        assertEquals(VaultWarning.Expired, card(11, 2026))
        assertEquals("good through its last month", VaultWarning.ExpiresSoon, card(12, 2026))
        assertEquals(VaultWarning.ExpiresSoon, card(1, 2027))
        assertNull(card(2, 2027))
        assertNull(card(null, 2027))
        assertNull(card(13, 2027))
    }

    @Test fun anOldLoginSuggestsAChange() {
        fun login(at: String?) = vaultWarning("login", null, null, at, now, ZoneOffset.UTC)
        assertEquals(VaultWarning.Old, login("2025-12-29T12:00:00Z"))
        assertNull(login("2026-06-01T00:00:00Z"))
        assertNull(login(null))
        assertNull(login("not a date"))
    }

    @Test fun secretsNeverPrint() {
        assertFalse(VaultSecret("hunter2").toString().contains("hunter2"))
        val details = VaultDetails("login", "id", "Shop", username = "owner@example.com", cardholder = "A Person")
        assertFalse(details.toString().contains("owner"))
        assertFalse(details.toString().contains("Person"))
    }

    @Test fun cardsAreCheckedBeforeTheyAreSent() {
        val today = YearMonth.of(2026, 12)
        fun pay(number: String = "4242 4242 4242 4242", expiry: String = "01/27", existing: Boolean = false) =
            cardPayload(" Visa ", " A Person ", number, expiry, existing, today)
        val body = pay()!!
        assertEquals(setOf("kind", "label", "cardholder", "expiryMonth", "expiryYear", "cardNumber"), body.keys)
        assertEquals("4242424242424242", body.text("cardNumber"))
        assertEquals(2027, body["expiryYear"]!!.jsonPrimitive.int)
        assertNull("wrong check digit", pay("4242 4242 4242 4241"))
        assertNull("all same digit", pay("0000 0000 0000 0000"))
        assertNull("already expired", pay(expiry = "11/26"))
        assertNull("too far in future", pay(expiry = "01/57"))
        assertNull(pay(expiry = "13/27"))
        assertNull("a new card needs a number", pay(""))
        assertFalse("a saved one keeps its number", "cardNumber" in pay("", existing = true)!!)
        assertEquals("3782 822463 10005", groupedCard("378282246310005"))
        assertEquals("4242 4242 4242 4242", groupedCard("4242424242424242"))
    }

    @Test fun blankSecretsKeepWhatIsSaved() {
        val body = loginUpdate("Shop", "owner", "", "")!!
        assertEquals(setOf("kind", "label", "username"), body.keys)
        assertEquals("new", loginUpdate("Shop", "owner", "new", "")!!.text("password"))
        assertNull(loginUpdate(" ", "owner", "", ""))
        assertEquals(
            "JBSWY3DPEHPK3PXP",
            loginUpdate("Shop", "owner", "", "JBSWY3DPEHPK3PXP")!!.text("authenticatorKey"),
        )
        assertNull(loginUpdate("Shop", "owner", "", "bad-key"))
        assertEquals(
            "",
            loginUpdate("Shop", "owner", "", "", clearAuthenticator = true)!!.text("authenticatorKey"),
        )
    }

    @Test fun loginDetailsKeepIdentifierLabelAndHideSecrets() {
        val details = wire.decodeFromString<VaultDetails>(
            """{"kind":"login","id":"id","label":"Shop","identifierLabel":"Email","username":"owner@example.com","hasPassword":true,"hasAuthenticator":true}""",
        )
        assertEquals("Email", details.identifierLabel)
        assertTrue(details.hasAuthenticator)
        assertFalse(details.toString().contains("owner"))
    }
}
