package app.crate.scanner.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class IdentityDto(
    val id: Long,
    val username: String,
    @SerialName("consumer_name") val consumerName: String? = null,
)

@Serializable
data class FolderDto(
    val id: Long,
    val name: String,
    val count: Int = 0,
)

@Serializable
data class FoldersResponse(val folders: List<FolderDto> = emptyList())

@Serializable
data class FolderNameBody(val name: String)

/** Move and/or rate a copy. Null fields are left out of the JSON. */
@Serializable
data class InstanceEditBody(@SerialName("folder_id") val folderId: Long? = null, val rating: Int? = null)

@Serializable
data class FieldValueBody(val value: String)

@Serializable
data class Pagination(
    val page: Int = 1,
    val pages: Int = 1,
    val items: Int = 0,
    @SerialName("per_page") val perPage: Int = 50,
)

@Serializable
data class ArtistDto(val id: Long = 0, val name: String = "", val anv: String = "", val join: String = "")

@Serializable
data class LabelDto(val id: Long = 0, val name: String = "", val catno: String = "")

@Serializable
data class FormatDto(
    val name: String = "",
    val qty: String = "1",
    val descriptions: List<String> = emptyList(),
    val text: String? = null,
)

@Serializable
data class BasicInformationDto(
    val id: Long,
    val title: String = "",
    val year: Int = 0,
    val thumb: String = "",
    @SerialName("cover_image") val coverImage: String = "",
    val formats: List<FormatDto> = emptyList(),
    val labels: List<LabelDto> = emptyList(),
    val artists: List<ArtistDto> = emptyList(),
    val genres: List<String> = emptyList(),
    val styles: List<String> = emptyList(),
)

@Serializable
data class NoteDto(@SerialName("field_id") val fieldId: Long, val value: String = "")

@Serializable
data class CollectionItemDto(
    val id: Long,
    @SerialName("instance_id") val instanceId: Long,
    @SerialName("folder_id") val folderId: Long,
    val rating: Int = 0,
    @SerialName("date_added") val dateAdded: String? = null,
    @SerialName("basic_information") val basic: BasicInformationDto,
    val notes: List<NoteDto> = emptyList(),
)

@Serializable
data class CollectionPage(
    val pagination: Pagination = Pagination(),
    val releases: List<CollectionItemDto> = emptyList(),
)

@Serializable
data class FieldDto(
    val id: Long,
    val name: String,
    val type: String = "textarea",
    val options: List<String> = emptyList(),
    val position: Int = 0,
    val public: Boolean = false,
    val lines: Int? = null,
)

@Serializable
data class FieldsResponse(val fields: List<FieldDto> = emptyList())

@Serializable
data class WantDto(
    val id: Long,
    val rating: Int = 0,
    val notes: String? = null,
    @SerialName("date_added") val dateAdded: String? = null,
    @SerialName("basic_information") val basic: BasicInformationDto,
)

@Serializable
data class WantsPage(
    val pagination: Pagination = Pagination(),
    val wants: List<WantDto> = emptyList(),
)

@Serializable
data class CreditDto(val name: String = "", val anv: String = "", val role: String = "", val tracks: String = "")

@Serializable
data class TrackDto(
    val position: String = "",
    @SerialName("type_") val type: String = "track",
    val title: String = "",
    val duration: String = "",
    val artists: List<ArtistDto> = emptyList(),
    val extraartists: List<CreditDto> = emptyList(),
)

@Serializable
data class ImageDto(val type: String = "", val uri: String = "", val uri150: String = "", val width: Int = 0, val height: Int = 0)

@Serializable
data class IdentifierDto(val type: String = "", val value: String = "", val description: String? = null)

/** `GET /releases/{id}`: only the fields the app shows. */
@Serializable
data class ReleaseDto(
    val id: Long,
    val title: String = "",
    val year: Int = 0,
    val country: String? = null,
    val released: String? = null,
    val notes: String? = null,
    val artists: List<ArtistDto> = emptyList(),
    val labels: List<LabelDto> = emptyList(),
    val formats: List<FormatDto> = emptyList(),
    val genres: List<String> = emptyList(),
    val styles: List<String> = emptyList(),
    val tracklist: List<TrackDto> = emptyList(),
    val extraartists: List<CreditDto> = emptyList(),
    val images: List<ImageDto> = emptyList(),
    val identifiers: List<IdentifierDto> = emptyList(),
)

/** One hit from `GET /database/search`. `title` is "Artist - Title"; `year` may come as text or number. */
@Serializable
data class SearchResultDto(
    val id: Long,
    val type: String = "release",
    val title: String = "",
    val year: JsonElement? = null,
    val country: String? = null,
    val format: List<String> = emptyList(),
    val label: List<String> = emptyList(),
    val catno: String? = null,
    val thumb: String = "",
    @SerialName("cover_image") val coverImage: String = "",
    val barcode: List<String> = emptyList(),
)

@Serializable
data class SearchPage(
    val pagination: Pagination = Pagination(),
    val results: List<SearchResultDto> = emptyList(),
)

@Serializable
data class AddedInstanceDto(@SerialName("instance_id") val instanceId: Long = 0)
