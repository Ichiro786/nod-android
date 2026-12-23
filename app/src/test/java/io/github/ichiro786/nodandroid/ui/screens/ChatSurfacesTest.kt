package io.github.ichiro786.nodandroid.ui.screens

import org.junit.Assert.*
import org.junit.Test
import io.github.ichiro786.nodandroid.data.*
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
        assertFalse(approvalReceipt("expired", null, "Service unavailable")!!.label.contains("Service unavailable"))
        assertFalse(approvalReceipt("uncertain", null, "Bearer abc")!!.label.contains("abc"))
        // Unknown states are finished on the computer, never approved from the phone.
        assertEquals(ApprovalReceipt(desktop, ReceiptKind.Computer), approvalReceipt("needs_code", null))
    }

    @Test fun aPendingApprovalNotYetAnsweredShowsTheCardNotAReceipt() {
        assertNull(approvalReceipt("pending", null))
    }

    @Test fun noticesSayWhatToDoAndWhy() {
        assertEquals("This approval needs your computer", approvalNotice("Pay invoice").title)
        assertEquals("Pay invoice", approvalNotice("Pay invoice").reason)
        assertEquals("An action Nod can’t confirm here.", approvalNotice(" ").reason)
        assertEquals("This payment needs your computer", paymentNotice.title)
        assertEquals("Open this on your computer", unsupportedNotice.title)
    }

    @Test fun failedTurnsOnlyUseLocalGuidance() {
        val issue = replyIssue("Model request failed with an invalid API key")
        assertEquals(ReplyIssue.Account, issue)
        assertTrue(issue.models)
        assertEquals(ReplyIssue.Other, replyIssue(null))
        assertEquals(ReplyIssue.Limit, replyIssue("Usage limit reached"))
    }

    @Test fun messageTimeShowsTheTimeTodayAndTheDayOtherwise() {
        val today = LocalDate.of(2026, 12, 16)
        fun time(at: String) = messageTime(at, ZoneOffset.UTC, today, Locale.UK)
        assertEquals("09:41", time("2026-12-16T09:41:00Z"))
        assertEquals("Yesterday, 18:05", time("2026-12-15T18:05:00Z"))
        val older = time("2026-12-03T07:30:00Z")!!
        assertTrue(older, older.endsWith(", 07:30") && "2026" in older && "Dec" in older)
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
