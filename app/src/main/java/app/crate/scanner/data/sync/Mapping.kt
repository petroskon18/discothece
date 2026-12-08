package app.crate.scanner.data.sync

import app.crate.scanner.data.local.FieldEntity
import app.crate.scanner.data.local.FolderEntity
import app.crate.scanner.data.local.FormatRef
import app.crate.scanner.data.local.InstanceEntity
import app.crate.scanner.data.local.LabelRef
import app.crate.scanner.data.local.NoteEntity
import app.crate.scanner.data.local.ReleaseEntity
import app.crate.scanner.data.local.WantEntity
import app.crate.scanner.data.remote.ArtistDto
import app.crate.scanner.data.remote.BasicInformationDto
import app.crate.scanner.data.remote.CollectionItemDto
import app.crate.scanner.data.remote.FieldDto
import app.crate.scanner.data.remote.FolderDto
import app.crate.scanner.data.remote.FormatDto
import app.crate.scanner.data.remote.WantDto
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

private val disambiguation = Regex("""\s+\(\d+\)$""")

/** "Nirvana (2)" → "Nirvana". Discogs numbers artists and labels that share a name. */
fun stripDisambiguation(name: String): String = name.replace(disambiguation, "")

/** Joins artists the way Discogs shows them: ANV if set, each followed by its join word. */
fun displayArtist(artists: List<ArtistDto>): String = buildString {
    artists.forEachIndexed { i, a ->
        append(stripDisambiguation(a.anv.ifBlank { a.name }).trim())
        if (i < artists.lastIndex) {
            val join = a.join.trim()
            append(if (join.isEmpty() || join == ",") ", " else " $join ")
        }
    }
}.ifBlank { "Unknown artist" }

fun artistSortKey(artist: String): String = artist.lowercase().removePrefix("the ").trim()

/** e.g. [2×LP, Album, RE] + [7", Single] → "2×LP, Album, RE + 7", Single". */
fun formatSummary(formats: List<FormatDto>): String = formats.joinToString(" + ") { f ->
    val qty = f.qty.toIntOrNull() ?: 1
    val name = if (qty > 1) "$qty×${f.name}" else f.name
    (listOf(name) + f.descriptions).filter { it.isNotBlank() }.joinToString(", ")
}

fun parseDiscogsDate(value: String?): Long? = try {
    value?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() }
} catch (e: DateTimeParseException) {
    null
}

fun BasicInformationDto.toEntity(): ReleaseEntity {
    val artist = displayArtist(artists)
    return ReleaseEntity(
        id = id,
        title = title,
        artist = artist,
        artistSort = artistSortKey(artist),
        year = year,
        thumb = thumb,
        coverImage = coverImage,
        labels = labels.map { LabelRef(it.id, stripDisambiguation(it.name), it.catno) },
        formats = formats.map { FormatRef(it.name, it.qty.toIntOrNull() ?: 1, it.descriptions, it.text) },
        formatSummary = formatSummary(formats),
        genres = genres,
        styles = styles,
    )
}

fun CollectionItemDto.toInstance() = InstanceEntity(instanceId, id, folderId, rating, parseDiscogsDate(dateAdded))

fun CollectionItemDto.toNotes() = notes.map { NoteEntity(instanceId, it.fieldId, it.value) }

fun FolderDto.toEntity() = FolderEntity(id, name, count)

fun FieldDto.toEntity() = FieldEntity(id, name, type, options, position, public, lines)

fun WantDto.toEntity() = WantEntity(id, rating, notes.orEmpty(), parseDiscogsDate(dateAdded))
