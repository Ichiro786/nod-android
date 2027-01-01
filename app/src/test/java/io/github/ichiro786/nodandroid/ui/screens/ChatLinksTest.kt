package io.github.ichiro786.nodandroid.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatLinksTest {
    @Test fun inlineMarkdownLinkKeepsItsLabel() {
        val links = chatLinks("Sign in: [Sign in to Monid MCP to connect it to Nod.](https://monid.example/connect?x=1)")
        assertEquals(listOf(ChatLink("Sign in to Monid MCP to connect it to Nod.", "https://monid.example/connect?x=1")), links)
    }

    @Test fun hostRelativeAndDiscoveryLinksAreOpenable() {
        assertEquals("/apps?connect=abc", chatLinks("[Connect](/apps?connect=abc)").single().url)
        assertEquals("/oauth/start", openableChatUrl("oauth/start"))
        assertEquals("https://example.com/a", openableChatUrl("//example.com/a"))
        assertEquals("https://www.example.com/a", openableChatUrl("www.example.com/a"))
    }

    @Test fun bareAndReferenceLinksAreFoundOnce() {
        val text = "See https://example.com/docs, and [the guide][g].\n\n[g]: https://example.com/guide\nAgain https://example.com/docs"
        assertEquals(listOf("https://example.com/docs", "https://example.com/guide"), chatLinks(text).map { it.url }.sorted())
    }

    @Test fun unsafeSchemesAndCodeNeverBecomeLinks() {
        assertNull(openableChatUrl("javascript:alert(1)"))
        assertNull(openableChatUrl("data:text/html;base64,SGVsbG8="))
        assertNull(openableChatUrl("intent://scan#Intent;scheme=zxing;end"))
        assertNull(openableChatUrl("https://user:pass@example.com/"))
        assertEquals(emptyList<ChatLink>(), chatLinks("`[x](https://example.com)`\n\n```\nhttps://example.com\n```"))
        assertEquals(emptyList<ChatLink>(), chatLinks("![alt](https://example.com/i.png)"))
    }

    @Test fun mailAndPhoneLinksOpen() {
        assertEquals("mailto:a@example.com", openableChatUrl("mailto:a@example.com"))
        assertEquals("tel:+919999999999", openableChatUrl("tel:+919999999999"))
    }
}
