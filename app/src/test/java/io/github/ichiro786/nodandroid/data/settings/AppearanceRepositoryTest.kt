package io.github.ichiro786.nodandroid.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppearanceRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun defaultsToPinkSystemThemeAndPersistsAllChoicesAcrossReopen() = runBlocking {
        val file = folder.root.resolve("appearance.preferences_pb")
        fun open(scope: CoroutineScope) = AppearanceRepository(
            PreferenceDataStoreFactory.create(scope = scope) { file },
        )

        val firstScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val expected = Appearance(themeMode = ThemeMode.Dark, amoled = true, dynamicColor = true, showMessageInfo = true)
        try {
            val repository = open(firstScope)
            assertEquals(Appearance(ThemeMode.System, false, false, false), repository.appearance.first())
            repository.setThemeMode(expected.themeMode)
            repository.setAmoled(expected.amoled)
            repository.setDynamicColor(expected.dynamicColor)
            repository.setShowMessageInfo(expected.showMessageInfo)
            assertEquals(expected, repository.appearance.first())
        } finally {
            firstScope.coroutineContext[Job]!!.cancelAndJoin()
        }

        val reopenedScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            assertEquals(expected, open(reopenedScope).appearance.first())
        } finally {
            reopenedScope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }
}
