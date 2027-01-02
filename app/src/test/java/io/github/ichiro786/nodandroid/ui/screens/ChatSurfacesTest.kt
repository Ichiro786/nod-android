package io.github.ichiro786.nodandroid.ui.screens

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

class ChatSurfacesTest {
    @Test fun approvalReceiptsNameTheOutcome() {
        assertEquals(ApprovalReceipt("Approved · Working", ReceiptKind.Approved), approvalReceipt("working", null))
        assertEquals(ApprovalReceipt("Approved · Done", ReceiptKind.Approved), approvalReceipt("done", null))
        assertEquals(ApprovalReceipt("Skipped", ReceiptKind.Skipped), approvalReceipt("declined", null))
        assertEquals(ApprovalReceipt("Expired", ReceiptKind.Expired), approvalReceipt("expired", null))
        assertEquals(ApprovalReceipt("Answered · Yes", ReceiptKind.Answered), approvalReceipt("pending", "Yes"))
        assertTrue(approvalReceipt("uncertain", "Send")!!.label.contains("Check"))
        assertTrue(approvalReceipt("expired", null, "Service unavailable")!!.label.contains("Service unavailable"))
        assertFalse(approvalReceipt("uncertain", null, "Bearer abc")!!.label.contains("abc"))
        // Unknown states are finished on the computer, never approved from the phone.
        assertEquals(ApprovalReceipt(desktop, ReceiptKind.Computer), approvalReceipt("needs_code", null))
    }

    @Test fun aPendingApprovalNotYetAnsweredShowsTheCardNotAReceipt() {
        assertNull(approvalReceipt("pending", null))
    }

    @Test fun noticesSayWhatToDoAndWhy() {
        assertEquals("Check Monid", approvalNotice("Check Monid").title)
        assertTrue(approvalNotice("Check Monid", io.github.ichiro786.nodandroid.data.ReviewBlock.Sensitive).reason!!.contains("sensitive"))
        assertEquals("Review this approval on your computer", approvalNotice(" ").title)
        assertEquals("This payment needs your computer", paymentNotice.title)
        assertEquals("Open this on your computer", unsupportedNotice.title)
    }

    @Test fun aFailedTurnIsPlainAndKeepsTheServersWordsInDetails() {
        val error = "Model request failed: invalid API key"
        val failure = io.github.ichiro786.nodandroid.data.parseFailure(error)
        assertEquals(error, failure.details)
        assertEquals(io.github.ichiro786.nodandroid.data.FailureKind.SignIn, failure.kind)
        assertFalse("key" in failure.title)
    }

    @Test fun messageTimeShowsTheTimeTodayAndTheDayOtherwise() {
        val today = LocalDate.of(2026, 12, 16)
        fun time(at: String) = messageTime(at, ZoneOffset.UTC, today, Locale.UK)
        assertEquals("09:41", time("2026-12-16T09:41:00Z"))
        assertEquals("Yesterday, 18:05", time("2026-12-15T18:05:00Z"))
        val older = time("2026-12-03T07:30:00Z")!!
        assertTrue(older, older.endsWith(", 07:30") && "2026" in older && "Dec" in older)
    }

    @Test fun agentInfoJoinsOnlyWhatIsKnown() {
        assertEquals("09:41 · GPT-6 · 3 steps", agentInfo("09:41", "GPT-6", 3))
        assertEquals("09:41 · 1 step", agentInfo("09:41", null, 1))
        assertEquals("GPT-6", agentInfo(null, "GPT-6", 0))
        assertEquals("", agentInfo(null, " ", null))
    }

    @Test fun aMessageWithoutAServerTimeHasNoTime() {
        assertNull(messageTime(""))
        assertNull(messageTime("not a time"))
    }

    @Test fun connectedGroupsKeepTightJoinsAndSquareOffWhenPressed() {
        assertEquals(ButtonRest to ConnectedInner, connectedCorners(2, pressed = false))
        assertEquals(ButtonPressed to ConnectedInner, connectedCorners(2, pressed = true))
        assertEquals(ButtonRest to ButtonRest, connectedCorners(1, pressed = false))
        assertEquals(ButtonPressed to ButtonPressed, connectedCorners(1, pressed = true))
    }
}
