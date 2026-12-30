package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

class ProfilePreferencesTest {
    @Test fun sameMachineIgnoresSecretsAndDefaultPort() {
        val key = profileScope("https://owner:key@LAB.example:443/path?token=private#secret")
        assertEquals("https://lab.example:443", key)
        assertEquals(key, profileScope("https://lab.example"))
        assertNotEquals(key, profileScope("https://lab.example:444"))
        assertNotEquals(key, profileScope("https://another.example"))
        assertNotEquals(key, profileScope("http://lab.example:443"))
        assertNull(profileScope(null))
        assertNull(profileScope("not a URL"))
    }

    @Test fun labelsAreTrimmedBoundedAndSingleLine() {
        assertEquals("Home studio", profileLabel("  Home studio  "))
        assertNull(profileLabel("   "))
        assertNull(profileLabel("Studio\nMac"))
        assertNotNull(profileLabel("a".repeat(64)))
        assertNull(profileLabel("a".repeat(65)))
    }
}
