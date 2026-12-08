package app.crate.scanner.data.outbox

import app.crate.scanner.data.local.CopyEditEntity
import app.crate.scanner.data.outbox.OutboxLogic.Replay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxLogicTest {
    private val inst = 500L
    private val rel = 42L
    private val a = 10L
    private val b = 20L
    private val c = 30L

    private fun merge(existing: CopyEditEntity?, change: CopyChange, now: Long = 1) =
        OutboxLogic.merge(existing, inst, rel, a, change, now)

    // --- Merging edits into one row ---

    @Test fun firstEditRemembersWhereTheCopyIsOnDiscogs() {
        val row = merge(null, CopyChange.Rate(4))
        assertEquals(a, row.remoteFolderId)
        assertEquals(4, row.rating)
        assertNull(row.folderId)
    }

    @Test fun laterEditsFoldIntoTheSameRow() {
        var row = merge(null, CopyChange.Move(b))
        row = merge(row, CopyChange.Rate(3), now = 2)
        row = merge(row, CopyChange.Field(1, "Mint (M)"), now = 3)
        row = merge(row, CopyChange.Move(c), now = 4)
        row = merge(row, CopyChange.Rate(5), now = 5)
        assertEquals(a, row.remoteFolderId)
        assertEquals(c, row.folderId)
        assertEquals(5, row.rating)
        assertEquals(mapOf(1L to "Mint (M)"), row.fields)
        assertEquals("keeps its place in the queue", 1L, row.createdAt)
    }

    @Test fun movingBackHomeLeavesNothingToMove() {
        val row = merge(merge(null, CopyChange.Move(b)), CopyChange.Move(a))
        assertNull("no move request when it's already there", OutboxLogic.plan(row).moveTo)
        assertTrue(OutboxLogic.isDone(row))
    }

    @Test fun removeWipesOtherPendingEditsButKeepsTheRealFolder() {
        var row = merge(null, CopyChange.Move(b))
        row = merge(row, CopyChange.Field(3, "note"))
        row = merge(row, CopyChange.Remove)
        val plan = OutboxLogic.plan(row)
        assertTrue(plan.delete)
        assertEquals("DELETE goes to the folder Discogs has it in", a, row.remoteFolderId)
        assertTrue(row.fields.isEmpty())
    }

    @Test fun ratingIsClampedAndZeroClears() {
        assertEquals(5, merge(null, CopyChange.Rate(9)).rating)
        assertEquals(0, merge(null, CopyChange.Rate(0)).rating)
    }

    @Test fun newEditClearsAnEarlierRefusal() {
        val refused = merge(null, CopyChange.Field(1, "x")).copy(error = "not a valid option")
        assertNull(merge(refused, CopyChange.Field(1, "Mint (M)")).error)
    }

    // --- What's left after a send ---

    @Test fun confirmedMoveAndRatingFinishTheRow() {
        val row = merge(merge(null, CopyChange.Move(b)), CopyChange.Rate(4))
        assertNull(OutboxLogic.afterInstancePost(row, sentFolder = b, sentRating = 4))
    }

    @Test fun moveConfirmedThenFieldsStillPendingInTheNewFolder() {
        val row = merge(merge(null, CopyChange.Move(b)), CopyChange.Field(1, "Mint (M)"))
        val left = OutboxLogic.afterInstancePost(row, sentFolder = b, sentRating = null)!!
        assertEquals("field requests now use the new folder", b, left.remoteFolderId)
        assertNull(left.folderId)
        assertEquals(mapOf(1L to "Mint (M)"), left.fields)
        assertNull(OutboxLogic.afterField(left, 1, "Mint (M)"))
    }

    @Test fun editMadeWhileAMoveWasInFlightIsKept() {
        // Move to B is being sent; meanwhile the user moves it to C.
        val sent = merge(null, CopyChange.Move(b))
        val changed = merge(sent, CopyChange.Move(c))
        val left = OutboxLogic.afterInstancePost(changed, sentFolder = b, sentRating = null)!!
        assertEquals(b, left.remoteFolderId)
        assertEquals(c, OutboxLogic.plan(left).moveTo)
    }

    @Test fun movingBackWhileAMoveWasInFlightStillMovesItBack() {
        // Move to B in flight; the user moves it back to A before Discogs answers.
        val sent = merge(null, CopyChange.Move(b))
        val back = merge(sent, CopyChange.Move(a))
        val left = OutboxLogic.afterInstancePost(back, sentFolder = b, sentRating = null)!!
        assertEquals(a, OutboxLogic.plan(left).moveTo)
    }

    @Test fun ratingChangedWhileSendingIsSentAgain() {
        val sent = merge(null, CopyChange.Rate(4))
        val changed = merge(sent, CopyChange.Rate(2))
        assertEquals(2, OutboxLogic.afterInstancePost(changed, null, 4)!!.rating)
    }

    @Test fun fieldChangedWhileSendingIsSentAgain() {
        val sent = merge(null, CopyChange.Field(3, "first"))
        val changed = merge(sent, CopyChange.Field(3, "second"))
        assertEquals("second", OutboxLogic.afterField(changed, 3, "first")!!.fields[3])
    }

    @Test fun removeAfterAnInFlightMoveDeletesFromTheNewFolder() {
        val sent = merge(null, CopyChange.Move(b))
        val removed = merge(sent, CopyChange.Remove)
        val left = OutboxLogic.afterInstancePost(removed, sentFolder = b, sentRating = null)!!
        assertTrue(OutboxLogic.plan(left).delete)
        assertEquals(b, left.remoteFolderId)
    }

    // --- Replay after a full pull (brief 5.4) ---

    @Test fun replayKeepsPendingEditsAndTakesTheFolderFromDiscogs() {
        val row = merge(null, CopyChange.Rate(5))
        val r = OutboxLogic.replay(row, remoteFolderNow = c)
        assertTrue(r is Replay.Keep)
        assertEquals(c, (r as Replay.Keep).row.remoteFolderId)
        assertEquals(5, r.row.rating)
    }

    @Test fun replayDropsEditsToACopyRemovedOnDiscogs() {
        assertEquals(Replay.Gone, OutboxLogic.replay(merge(null, CopyChange.Rate(5)), remoteFolderNow = null))
    }

    @Test fun replayQuietlyDropsARemovalDiscogsAlreadyHas() {
        assertEquals(Replay.Drop, OutboxLogic.replay(merge(null, CopyChange.Remove), remoteFolderNow = null))
    }

    @Test fun replayDropsAMoveThatAlreadyLanded() {
        assertEquals(Replay.Drop, OutboxLogic.replay(merge(null, CopyChange.Move(b)), remoteFolderNow = b))
    }

    // --- Errors and the test-folder switch ---

    @Test fun httpFailuresAreSortedIntoRetryGoneOrRefused() {
        assertEquals(Failure.Gone, classifyHttp(404))
        listOf(401, 408, 429, 500, 503).forEach { assertEquals(Failure.Retry, classifyHttp(it)) }
        listOf(400, 403, 409, 422).forEach { assertEquals(Failure.Refused, classifyHttp(it)) }
    }

    @Test fun testFoldersAreTheScannerTestOnes() {
        assertTrue(isTestFolder("Scanner Test"))
        assertTrue(isTestFolder("Scanner Test B"))
        assertFalse(isTestFolder("Jazz"))
        assertFalse(isTestFolder("Uncategorized"))
        assertFalse(isTestFolder(null))
    }
}
