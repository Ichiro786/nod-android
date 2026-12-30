package io.github.ichiro786.nodandroid.data

import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class UploadTrayTest {
    private fun item(n: Int) = MediaItem(Uri.parse("content://m/$n"), "$n.jpg", "image/jpeg")
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    @Test fun oneFailureLeavesTheOthersAlone() {
        var broken = true
        val tray = UploadTray(scope) { item, _, progress ->
            progress(.5f)
            if (item.name == "2.jpg" && broken) throw HttpFailure(413) else Attachment(item.name, item.name)
        }
        tray.add(listOf(item(1), item(2), item(3)), smaller = false)
        assertEquals(listOf(null, "Too large. Nod takes files up to 90 MB.", null), tray.files.value.map { it.error })
        assertEquals(listOf(true, false, true), tray.files.value.map { it.done != null })
        broken = false
        tray.retry(tray.files.value[1].id)
        assertTrue(tray.files.value.all { it.done != null })
        assertEquals("the order they were chosen in", listOf("1.jpg", "2.jpg", "3.jpg"), tray.files.value.map { it.name })
    }

    @Test fun aRemovedFileCannotComeBack() {
        val gate = CompletableDeferred<Unit>()
        val tray = UploadTray(scope) { item, _, _ -> gate.await(); Attachment(item.name, item.name) }
        tray.add(listOf(item(1)), smaller = false)
        assertTrue(tray.files.value.single().running)
        tray.remove(tray.files.value.single().id)
        gate.complete(Unit)
        assertTrue(tray.files.value.isEmpty())
    }

    @Test fun aMessageHoldsOnlySoManyAndNoneTwice() {
        val tray = UploadTray(scope) { item, _, _ -> Attachment(item.name, item.name) }
        tray.add(List(8, ::item), smaller = false); tray.add(List(14, ::item), smaller = false)
        assertEquals(MaxFiles, tray.files.value.size)
        assertEquals(MaxFiles, tray.files.value.map { it.name }.toSet().size)
    }

    @Test fun reasonsAreInWords() {
        assertEquals("Upload stopped. Check your connection.", uploadProblem(IOException("socket closed")))
        assertEquals("This file can’t be read any more. Choose it again.", uploadProblem(SecurityException("uri grant")))
        assertEquals("Your Nod couldn’t save this file.", uploadProblem(HttpFailure(500)))
    }
}
