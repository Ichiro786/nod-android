package io.github.ichiro786.nodandroid.data

import org.junit.Assert.*
import org.junit.Test

/** Fixtures from nod-v0.11.4 src/server/local-files.ts registerRoutes and preferences.ts localFilesEnabled. */
class LocalFilesTest {
    @Test fun keepOutDecodesAvailablePathsAndToleratesNewFields() {
        val state = wire.decodeFromString<LocalKeepOut>(
            """{"available":true,"paths":["/Users/me/Taxes","/Volumes/Backup"],"addedLater":{"x":1}}""")
        assertTrue(state.available)
        assertEquals(listOf("/Users/me/Taxes", "/Volumes/Backup"), state.paths)
    }

    @Test fun aNodWithoutLocalFilesReportsUnavailableAndNoPaths() {
        val state = wire.decodeFromString<LocalKeepOut>("""{"available":false,"paths":[]}""")
        assertFalse(state.available)
        assertTrue(state.paths.isEmpty())
    }

    @Test fun missingPathsDefaultToEmptyList() {
        val state = wire.decodeFromString<LocalKeepOut>("""{"available":true}""")
        assertTrue(state.available)
        assertTrue(state.paths.isEmpty())
    }

    @Test fun preferencesCarryOnlyTheLocalFilesToggleAndIgnoreTheRest() {
        val setting = wire.decodeFromString<LocalFilesSetting>("""{
          "speechVoice":null,"speechReply":"auto","notificationRule":"","rules":"","timeZone":null,
          "locale":null,"hourCycle":"auto","quietHoursEnabled":true,"quietStart":"22:00","quietEnd":"08:00",
          "proactivePaused":true,"localFilesEnabled":true,"addedLater":true
        }""")
        assertTrue(setting.localFilesEnabled)
        assertFalse(wire.decodeFromString<LocalFilesSetting>("""{"localFilesEnabled":false}""").localFilesEnabled)
        assertFalse(wire.decodeFromString<LocalFilesSetting>("""{}""").localFilesEnabled)
    }

    @Test fun requestsMatchTheHostSchemas() {
        assertEquals("""{"path":"/Users/me/Taxes"}""", keepOutPayload("/Users/me/Taxes").toString())
        assertEquals("""{"localFilesEnabled":true}""", localFilesEnabledPayload(true).toString())
        assertEquals("""{"localFilesEnabled":false}""", localFilesEnabledPayload(false).toString())
    }
}
