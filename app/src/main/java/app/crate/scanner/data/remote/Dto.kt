package app.crate.scanner.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
