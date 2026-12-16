package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class PairLinkTest {
    private val key = "a".repeat(43)
    private val other = "b".repeat(43)
    private fun link(host: String = "home.example", token: String = key) = "nodpair://v1?u=https%3A%2F%2F$host&t=$token"

    @Test fun unpairedPhonePrefillsTheFormFromTheLink() {
        val offer = pairLinkOffer(link(), current = null)
        assertTrue(offer is PairLinkOffer.New)
        offer as PairLinkOffer.New
        assertEquals("https://home.example", offer.pair.origin)
        assertEquals(key, offer.pair.token)
    }

    @Test fun pairedPhoneMustConfirmBeforeReplacingItsServer() {
        val current = Pairing.create("https://work.example", other)
        val offer = pairLinkOffer(link(), current)
        assertTrue(offer is PairLinkOffer.Replace)
        offer as PairLinkOffer.Replace
        assertEquals("https://work.example", offer.current)
        assertEquals("https://home.example", offer.pair.origin)
    }

    @Test fun sameServerWithANewTokenIsStillAReplacement() {
        val offer = pairLinkOffer(link(), Pairing.create("https://home.example", other))
        assertTrue(offer is PairLinkOffer.Replace)
    }

    @Test fun theCurrentPairingIsRecognised() {
        val offer = pairLinkOffer(link(), Pairing.create("https://home.example", key))
        assertTrue(offer is PairLinkOffer.Same)
    }

    @Test fun badLinksAreRefusedWhetherPairedOrNot() {
        val current = Pairing.create("https://home.example", key)
        for (bad in listOf(null, "", "nodpair://v2?u=https%3A%2F%2Fhome.example&t=$key", link(token = "short"),
            "nodpair://v1?u=http%3A%2F%2Fhome.example&t=$key", "${link()}#x", "https://home.example")) {
            assertSame(PairLinkOffer.Invalid, pairLinkOffer(bad, null))
            assertSame(PairLinkOffer.Invalid, pairLinkOffer(bad, current))
        }
    }

    @Test fun offersNeverPrintTheToken() {
        val offers = listOf(pairLinkOffer(link(), null), pairLinkOffer(link(), Pairing.create("https://work.example", other)))
        for (offer in offers) assertFalse(offer.toString().contains(key))
    }

    @Test fun onlyFreshViewsOfPairingLinksAreHandled() {
        val view = "android.intent.action.VIEW"
        assertTrue(isPairLinkIntent(view, "nodpair", fromHistory = false))
        assertFalse(isPairLinkIntent(view, "nodpair", fromHistory = true))
        assertFalse(isPairLinkIntent("android.intent.action.MAIN", "nodpair", fromHistory = false))
        assertFalse(isPairLinkIntent(view, "https", fromHistory = false))
        assertFalse(isPairLinkIntent(null, null, fromHistory = false))
    }
}
