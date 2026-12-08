package app.crate.scanner.data.sync

import app.crate.scanner.data.remote.ArtistDto
import app.crate.scanner.data.remote.FormatDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MappingTest {
    @Test fun `strips Discogs disambiguation numbers`() {
        assertEquals("Nirvana", stripDisambiguation("Nirvana (2)"))
        assertEquals("Prince (Live)", stripDisambiguation("Prince (Live)"))
    }

    @Test fun `joins artists with their join words and prefers ANV`() {
        val a = listOf(
            ArtistDto(name = "Simon (3)", join = "&"),
            ArtistDto(name = "Art Garfunkel", anv = "Garfunkel"),
        )
        assertEquals("Simon & Garfunkel", displayArtist(a))
        assertEquals("A, B", displayArtist(listOf(ArtistDto(name = "A", join = ","), ArtistDto(name = "B"))))
        assertEquals("Unknown artist", displayArtist(emptyList()))
    }

    @Test fun `sort key drops leading The`() {
        assertEquals("beatles", artistSortKey("The Beatles"))
        assertEquals("theo parrish", artistSortKey("Theo Parrish"))
    }

    @Test fun `format summary`() {
        val f = listOf(
            FormatDto(name = "Vinyl", qty = "2", descriptions = listOf("LP", "Album", "RE")),
            FormatDto(name = "Vinyl", qty = "1", descriptions = listOf("7\""))
        )
        assertEquals("2×Vinyl, LP, Album, RE + Vinyl, 7\"", formatSummary(f))
    }

    @Test fun `parses Discogs dates with offsets`() {
        assertEquals(1469632295000L, parseDiscogsDate("2016-07-27T08:11:35-07:00"))
        assertNull(parseDiscogsDate("not a date"))
        assertNull(parseDiscogsDate(null))
    }
}
