package app.crate.scanner.ui

import app.crate.scanner.data.local.FormatRef
import app.crate.scanner.data.local.LabelRef
import app.crate.scanner.data.local.ReleaseEntity
import app.crate.scanner.data.sync.artistSortKey
import app.crate.scanner.ui.library.LibraryQuery
import app.crate.scanner.ui.library.Scope
import app.crate.scanner.ui.library.ShelfEntry
import app.crate.scanner.ui.library.SortKey
import app.crate.scanner.ui.library.applyQuery
import app.crate.scanner.ui.library.facets
import app.crate.scanner.ui.library.naturalCompare
import app.crate.scanner.ui.library.shelves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFilterTest {
    private fun e(
        key: String, artist: String, title: String, year: Int = 2000, label: String = "L", catno: String = "C 1",
        format: String = "Vinyl", folder: Long? = 1, added: Long? = null,
    ) = ShelfEntry(
        key,
        ReleaseEntity(
            key.hashCode().toLong(), title, artist, artistSortKey(artist), year, "", "",
            listOf(LabelRef(1, label, catno)), listOf(FormatRef(format, 1, emptyList(), null)), format, emptyList(), emptyList(),
        ),
        null, folder, 0, added,
    )

    private val all = listOf(
        e("a", "Φοίβος Δεληβοριάς", "Anime", 2022, "Inner Ear", "INN 227L", added = 300),
        e("b", "The Beatles", "Abbey Road", 1969, "Apple", "PCS 7088", folder = 5, added = 100),
        e("c", "Björk", "Debut", 1993, "One Little Indian", "TPLP 31", format = "CD", added = 200),
        e("d", "Aphex Twin", "Selected Ambient Works", 0, "Apollo", "AMB 3922", format = "Cassette", added = null),
    )

    @Test fun `search ignores case and accents across artist, title, label`() {
        assertEquals(listOf("a"), applyQuery(all, LibraryQuery(text = "φοιβος")).map { it.key })
        assertEquals(listOf("c"), applyQuery(all, LibraryQuery(text = "bjork")).map { it.key })
        assertEquals(listOf("b"), applyQuery(all, LibraryQuery(text = "apple abbey")).map { it.key })
    }

    @Test fun `catalogue number search ignores spaces and dashes`() {
        assertEquals(listOf("a"), applyQuery(all, LibraryQuery(text = "inn-227l")).map { it.key })
        assertEquals(listOf("b"), applyQuery(all, LibraryQuery(text = "pcs7088")).map { it.key })
    }

    @Test fun `artist sort ignores leading The`() {
        assertEquals(listOf("d", "b", "c", "a"), applyQuery(all, LibraryQuery()).map { it.key })
    }

    @Test fun `year sort puts unknown last, added sort is newest first`() {
        assertEquals(listOf("b", "c", "a", "d"), applyQuery(all, LibraryQuery(sort = SortKey.Year)).map { it.key })
        assertEquals(listOf("a", "c", "b", "d"), applyQuery(all, LibraryQuery(sort = SortKey.Added)).map { it.key })
    }

    @Test fun `filters by folder, format and decade`() {
        assertEquals(listOf("b"), applyQuery(all, LibraryQuery(folderId = 5)).map { it.key })
        assertEquals(listOf("c"), applyQuery(all, LibraryQuery(format = "CD")).map { it.key })
        assertEquals(listOf("b"), applyQuery(all, LibraryQuery(decade = 1960)).map { it.key })
        assertEquals(2, LibraryQuery(format = "CD", decade = 1990).filterCount)
    }

    @Test fun `natural catalogue order`() {
        assertTrue(naturalCompare("inn9", "inn10") < 0)
        assertTrue(naturalCompare("inn227l", "inn227") > 0)
    }

    @Test fun `facets count formats and decades`() {
        val f = facets(all)
        assertEquals(2, f.formats.first { it.first == "Vinyl" }.second)
        assertEquals(listOf(1960, 1990, 2020), f.decades.map { it.first })
    }

    @Test fun `one shelf per folder, Uncategorized last`() {
        val g = shelves(applyQuery(all, LibraryQuery()), Scope.Collection, mapOf(1L to "Uncategorized", 5L to "Beatles box"))
        assertEquals(listOf("Beatles box", "Uncategorized"), g.map { it.title })
        assertEquals(listOf("d", "c", "a"), g[1].entries.map { it.key })
    }
}
