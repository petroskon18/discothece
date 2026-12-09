package app.crate.scanner.ui.scan

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.crate.scanner.data.local.ScanEntity
import app.crate.scanner.data.local.ScanMatchEntity
import app.crate.scanner.data.local.ScanState
import app.crate.scanner.data.scan.CrateWork
import app.crate.scanner.ui.theme.CrateTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Records what the crate asked for, instead of touching the database or Discogs. */
private class FakeActions : CrateActions {
    val calls = mutableListOf<String>()
    override fun addCopy(id: Long) { calls += "addCopy $id" }
    override fun removeCopy(id: Long) { calls += "removeCopy $id" }
    override fun remove(id: Long) { calls += "remove $id" }
    override fun clear() { calls += "clear" }
    override fun clearAdded() { calls += "clearAdded" }
    override fun choose(scanId: Long, releaseId: Long) { calls += "choose $scanId $releaseId" }
    override fun skip(scanId: Long) { calls += "skip $scanId" }
    override fun addAnotherCopy(scanId: Long) { calls += "addAnotherCopy $scanId" }
    override fun lookUpAgain(scanId: Long) { calls += "lookUpAgain $scanId" }
    override fun addAll() { calls += "addAll" }
    override fun retryFailed() { calls += "retryFailed" }
    override fun type(text: String, onSaved: () -> Unit) { calls += "type $text"; onSaved() }
    override fun openSearch(scanId: Long) { calls += "openSearch $scanId" }
    override fun closeSearch() { calls += "closeSearch" }
    override fun runSearch(artist: String, title: String, catno: String) { calls += "runSearch $artist|$title|$catno" }
    override fun chooseFromSearch(match: ScanMatchEntity) { calls += "chooseFromSearch ${match.releaseId}" }
}

private fun scan(id: Long, raw: String, state: ScanState, releaseId: Long? = null, copies: Int = 1, addOwned: Boolean = false) =
    ScanEntity(id = id, code = raw, raw = raw, symbology = "EAN13", copies = copies, scannedAt = id, source = "Debug",
        state = state.name, releaseId = releaseId, addOwned = addOwned)

private fun match(scanId: Long, releaseId: Long, title: String, country: String, year: Int) =
    ScanMatchEntity(scanId, releaseId, 0, title, "Radiohead", "Parlophone", "NODATA 02", country, year, "CD, Album", "", "")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CrateScreenTest {
    @get:Rule val compose = createComposeRule()

    private val actions = FakeActions()

    private val ready = CrateItem(scan(1, "5099902987729", ScanState.Ready, releaseId = 11), listOf(match(1, 11, "Odelay", "Europe", 1996)), emptyList(), emptySet())
    private val choose = CrateItem(
        scan(2, "0724385522925", ScanState.Choose),
        listOf(match(2, 21, "OK Computer", "UK", 1997), match(2, 22, "OK Computer", "US", 1997)),
        emptyList(), setOf(22L),
    )
    private val noMatch = CrateItem(scan(3, "4006381333931", ScanState.NoMatch), emptyList(), emptyList(), emptySet())
    private val owned = CrateItem(scan(4, "0077774600125", ScanState.Ready, releaseId = 41), listOf(match(4, 41, "Kind Of Blue", "US", 1959)), listOf("Scanner Test"), emptySet())

    private fun show(ui: CrateUi) = compose.setContent {
        CrateTheme(dark = false) { CrateContent(ui, typedMessage = null, search = null, vm = actions, onBack = {}, onScan = {}) }
    }

    @Test fun emptyCrateExplainsWhatToDo() {
        show(CrateUi(loaded = true))
        compose.onNodeWithText("Nothing in the crate").assertExists()
        compose.onNodeWithText("Scan records").assertExists()
    }

    @Test fun groupsScansAndSummarisesTheBatch() {
        show(CrateUi(loaded = true, items = listOf(ready, choose, noMatch)))
        compose.onNodeWithText("3 records · 1 ready · 1 to choose · 1 not found").assertExists()
        compose.onNodeWithText("Choose a pressing").assertExists()
        compose.onNodeWithText("Not found").assertExists()
        compose.onNodeWithText("2 pressings share this barcode").assertExists()
        compose.onNodeWithText("Not on Discogs under this barcode").assertExists()
    }

    @Test fun plusOneAddsACopyOfAReadyRecord() {
        show(CrateUi(loaded = true, items = listOf(ready)))
        compose.onNodeWithText("+1").performClick()
        assertEquals(listOf("addCopy 1"), actions.calls)
    }

    @Test fun duplicateIsHeldBackUntilYouAskForAnotherCopy() {
        show(CrateUi(loaded = true, items = listOf(owned)))
        compose.onNodeWithText("You already own this · Scanner Test").assertExists()
        compose.onAllNodesWithText("+1").assertCountEquals(0)
        // Not counted in "Add all" while on hold, so there's no add button at all.
        compose.onAllNodesWithText("Add 1 to Scanner Test").assertCountEquals(0)
        compose.onNodeWithText("Add another copy").performClick()
        assertEquals(listOf("addAnotherCopy 4"), actions.calls)
    }

    @Test fun pickerListsOwnedPressingFirstAndChoosesOne() {
        show(CrateUi(loaded = true, items = listOf(choose)))
        compose.onNodeWithText("Choose pressing").performClick()
        compose.onNodeWithText("Which pressing?").assertExists()
        compose.onNodeWithText("IN YOUR COLLECTION").assertExists()
        compose.onNodeWithText("Parlophone · NODATA 02 · US · 1997").performClick()
        assertEquals(listOf("choose 2 22"), actions.calls)
    }

    @Test fun noMatchOffersSearchOrSkip() {
        show(CrateUi(loaded = true, items = listOf(noMatch)))
        compose.onNodeWithText("Search Discogs").performClick()
        compose.onNodeWithText("Skip").performClick()
        assertEquals(listOf("openSearch 3", "skip 3"), actions.calls)
    }

    @Test fun addAllCountsOnlyReadyRecords() {
        show(CrateUi(loaded = true, items = listOf(ready, choose, noMatch, owned)))
        compose.onNodeWithText("Add 1 to Scanner Test").performClick()
        assertEquals(listOf("addAll"), actions.calls)
    }

    @Test fun addButtonShowsProgressAndCantBePressedTwice() {
        show(CrateUi(loaded = true, items = listOf(ready), work = CrateWork.Adding(3, 7)))
        compose.onNodeWithText("Adding 3 of 7…").assertIsNotEnabled()
        compose.onNodeWithText("Adding 3 of 7 to Scanner Test…").assertExists()
    }

    @Test fun offlineSaysItIsWaiting() {
        val pending = CrateItem(scan(5, "5012345678900", ScanState.Pending), emptyList(), emptyList(), emptySet())
        show(CrateUi(loaded = true, items = listOf(pending), work = CrateWork.Offline))
        compose.onNodeWithText("Offline · waiting for a connection").assertExists()
        compose.onNodeWithText("Waiting for a connection").assertExists()
    }

    @Test fun emptyingTheCrateAsksFirst() {
        show(CrateUi(loaded = true, items = listOf(ready, noMatch)))
        compose.onNodeWithText("Empty the crate").performClick()
        compose.onNodeWithText("Empty the crate?").assertExists()
        assertEquals(emptyList<String>(), actions.calls)
        compose.onNodeWithText("Empty").performClick()
        assertEquals(listOf("clear"), actions.calls)
    }

    @Test fun typedBarcodeGoesToTheQueue() {
        show(CrateUi(loaded = true, items = listOf(ready)))
        compose.onNodeWithText("Type a barcode").performClick()
        compose.onNodeWithText("Barcode digits").performTextInput("5099902987729")
        compose.onNodeWithText("Add").performClick()
        assertEquals(listOf("type 5099902987729"), actions.calls)
    }

    @Test fun aPhotoItemAsksWhichRecordAndUndoKeepsItsMatches() {
        val photo = CrateItem(
            ScanEntity(id = 9, code = "photo:1", raw = "XLLP 520", symbology = "Photo", scannedAt = 9, source = "Photo", state = ScanState.Choose.name, matchCount = 2),
            listOf(match(9, 91, "21", "Europe", 2011), match(9, 92, "21", "US", 2011)),
            emptyList(), emptySet(),
        )
        show(CrateUi(loaded = true, items = listOf(photo)))
        compose.onNodeWithText("Photo · XLLP 520").assertExists()
        compose.onNodeWithText("Best of 2 matches from a photo").assertExists()
        compose.onNodeWithText("Choose the record").performClick()
        compose.onNodeWithText("Which record?").assertExists()
        compose.onNodeWithText("2 matches for the photo · XLLP 520").assertExists()
    }
}
