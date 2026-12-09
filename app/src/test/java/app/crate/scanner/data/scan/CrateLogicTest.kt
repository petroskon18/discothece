package app.crate.scanner.data.scan

import app.crate.scanner.data.local.ScanState
import app.crate.scanner.data.remote.SearchPage
import app.crate.scanner.data.remote.SearchResultDto
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrateLogicTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    @Test fun parsesSearchResultsWithTextOrNumberYear() {
        val page = json.decodeFromString(
            SearchPage.serializer(),
            """{"pagination":{"page":1,"pages":1,"items":3,"per_page":50},"results":[
              {"id":1,"type":"release","title":"Nirvana (2) - Nevermind","year":"1991","country":"US","format":["Vinyl","LP","Album"],"label":["DGC","DGC (2)"],"catno":"DGC-24425","thumb":"t","cover_image":"c","barcode":["7 20642 44251 3"]},
              {"id":2,"type":"master","title":"Nirvana - Nevermind"},
              {"id":3,"type":"release","title":"Various - Mix","year":1999,"catno":"none","format":["CD","CD"],"label":["Label (3)"]}
            ]}""",
        )
        val hits = releasesOf(page)
        assertEquals(listOf(1L, 3L), hits.map { it.id })
        val m = hits[0].toMatch(scanId = 9, position = 0)
        assertEquals("Nirvana", m.artist)
        assertEquals("Nevermind", m.title)
        assertEquals("DGC", m.label)
        assertEquals("DGC-24425", m.catno)
        assertEquals(1991, m.year)
        assertEquals("Vinyl, LP, Album", m.format)
        val v = hits[1].toMatch(9, 1)
        assertEquals(1999, v.year)
        assertEquals("", v.catno)        // Discogs writes "none"
        assertEquals("Label", v.label)
        assertEquals("CD", v.format)
    }

    @Test fun splitsArtistAndTitle() {
        assertEquals("Simon & Garfunkel" to "Bookends", splitSearchTitle("Simon & Garfunkel - Bookends"))
        assertEquals("Prince" to "1999 - Remastered", splitSearchTitle("Prince* - 1999 - Remastered"))
        assertEquals("Foo, Bar" to "Split", splitSearchTitle("Foo (2), Bar (12) - Split"))
        assertEquals("" to "Untitled", splitSearchTitle("Untitled"))
    }

    private fun page(vararg ids: Long) =
        SearchPage(results = ids.map { SearchResultDto(id = it, title = "A - T$it", barcode = listOf("5 099902 987729", "077774600125")) })

    @Test fun keepsOnlyReleasesThatListTheExactBarcode() = runTest {
        val b = Barcode.normalize("724385522925")!!
        val out = lookUpBarcode(b) {
            SearchPage(
                results = listOf(
                    SearchResultDto(id = 1, title = "Radiohead - OK Computer", barcode = listOf("7 24385 52292 5", "CDNODATA 02")),
                    SearchResultDto(id = 2, title = "Radiohead - OK Computer", barcode = listOf("0724385522925")),   // EAN form of the same UPC
                    SearchResultDto(id = 3, title = "Radiohead - The Bends", barcode = listOf("7 24382 99632 3")), // loose hit
                    SearchResultDto(id = 4, title = "Someone - Else"),                                              // no barcode listed
                ),
            )
        }
        assertEquals(listOf(1L, 2L), out.matches.map { it.id })
        assertEquals(ScanState.Choose, out.state)
        assertEquals(4, out.loose)
    }

    @Test fun looseHitsAloneAreNoMatch() = runTest {
        val pen = Barcode.normalize("4006381333931")!!
        val out = lookUpBarcode(pen) { SearchPage(results = listOf(SearchResultDto(id = 9, title = "X - Y", barcode = listOf("4006381 2")))) }
        assertEquals(ScanState.NoMatch, out.state)
    }

    @Test fun oneHitIsReadySeveralIsChooseNoneIsNoMatch() = runTest {
        val b = Barcode.normalize("5099902987729")!!
        assertEquals(ScanState.Ready, lookUpBarcode(b) { page(7) }.state)
        assertEquals(7L, lookUpBarcode(b) { page(7) }.releaseId)
        val many = lookUpBarcode(b) { page(1, 2, 2, 3) }
        assertEquals(ScanState.Choose, many.state)
        assertNull(many.releaseId)
        assertEquals(3, many.matches.size)   // de-duplicated
        assertEquals(ScanState.NoMatch, lookUpBarcode(b) { page() }.state)
    }

    @Test fun fallsBackToOtherBarcodeFormsAndStopsAtFirstHit() = runTest {
        val asked = mutableListOf<String>()
        val b = Barcode.normalize("077774600125")!!  // UPC-A
        val out = lookUpBarcode(b) { q ->
            asked += q.getValue("barcode")
            assertEquals("release", q["type"])
            if (q["barcode"] == "0077774600125") page(42) else page()
        }
        assertEquals(listOf("077774600125", "0077774600125"), asked)
        assertEquals("0077774600125", out.variant)
        assertEquals(42L, out.releaseId)
    }

    @Test fun addsOnlyTheMissingCopiesAfterACrash() = runTest {
        var posts = 0
        val progress = mutableListOf<Int>()
        // Before the first try the user owned instance 10. One copy got added (11), then the app died.
        val added = addCopies(
            copies = 3,
            baseline = setOf(10L),
            currentInstanceIds = listOf(10L, 11L),
            post = { posts++ },
            onProgress = { progress += it },
        )
        assertEquals(3, added)
        assertEquals(2, posts)
        assertEquals(listOf(1, 2, 3), progress)
    }

    @Test fun doesNothingWhenEverythingWasAlreadyAdded() = runTest {
        var posts = 0
        addCopies(2, baseline = emptySet(), currentInstanceIds = listOf(5L, 6L), post = { posts++ }, onProgress = {})
        assertEquals(0, posts)
    }

    @Test fun baselineRoundTrip() {
        assertEquals(setOf(1L, 22L), parseBaseline("1,22"))
        assertEquals(emptySet<Long>(), parseBaseline(""))
        assertNull(parseBaseline(null))
    }

    @Test fun manualQueryLeavesBlankFieldsOut() {
        val q = manualQuery("  Can ", "", "SPOON 4")
        assertEquals("Can", q["artist"])
        assertEquals("SPOON 4", q["catno"])
        assertTrue("release_title" !in q)
        assertEquals("release", q["type"])
    }

    @Test fun aPhotoIsReadyOnlyWhenTheUserPickedTheMatch() {
        assertEquals(ScanState.Ready, photoState(3, chosen = 21L))
        // Even a single candidate waits for the user.
        assertEquals(ScanState.Choose, photoState(1, chosen = null))
        assertEquals(ScanState.NoMatch, photoState(0, chosen = null))
    }
}
