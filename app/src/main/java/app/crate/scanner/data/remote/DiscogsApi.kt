package app.crate.scanner.data.remote

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

/** Discogs REST API. Every call goes through [RateLimitInterceptor]. Base URL: [DISCOGS_API_BASE]. */
interface DiscogsApi {
    @GET("oauth/identity")
    suspend fun identity(): IdentityDto

    @GET("users/{username}/collection/folders")
    suspend fun folders(@Path("username") username: String): FoldersResponse

    @POST("users/{username}/collection/folders")
    suspend fun createFolder(@Path("username") username: String, @Body body: FolderNameBody): FolderDto

    /** Folder 0 = every copy in the collection. Max 100 per page. */
    @GET("users/{username}/collection/folders/{folderId}/releases")
    suspend fun collectionPage(
        @Path("username") username: String,
        @Path("folderId") folderId: Long,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int = 100,
        @Query("sort") sort: String = "added",
        @Query("sort_order") sortOrder: String = "desc",
    ): CollectionPage

    @GET("releases/{id}")
    suspend fun release(@Path("id") id: Long): ReleaseDto

    @GET("users/{username}/collection/fields")
    suspend fun fields(@Path("username") username: String): FieldsResponse

    /** Database search; `type=release` plus barcode / q / artist / release_title / catno filters. */
    @GET("database/search")
    suspend fun search(@QueryMap params: Map<String, String>): SearchPage

    /** Adds one copy; Discogs answers 201 with the new instance_id. */
    @POST("users/{username}/collection/folders/{folderId}/releases/{releaseId}")
    suspend fun addToFolder(
        @Path("username") username: String,
        @Path("folderId") folderId: Long,
        @Path("releaseId") releaseId: Long,
    ): AddedInstanceDto

    /** Every copy of one release in the user's collection (any folder). */
    @GET("users/{username}/collection/releases/{releaseId}")
    suspend fun copiesOf(@Path("username") username: String, @Path("releaseId") releaseId: Long): CollectionPage

    /** Rename (not folders 0 and 1). */
    @POST("users/{username}/collection/folders/{folderId}")
    suspend fun renameFolder(@Path("username") username: String, @Path("folderId") folderId: Long, @Body body: FolderNameBody): FolderDto

    /** Only empty folders can be deleted. */
    @DELETE("users/{username}/collection/folders/{folderId}")
    suspend fun deleteFolder(@Path("username") username: String, @Path("folderId") folderId: Long)

    /** Move (body folder_id) and/or rate a copy. [folderId] in the path is the folder it's in now. */
    @POST("users/{username}/collection/folders/{folderId}/releases/{releaseId}/instances/{instanceId}")
    suspend fun editInstance(
        @Path("username") username: String,
        @Path("folderId") folderId: Long,
        @Path("releaseId") releaseId: Long,
        @Path("instanceId") instanceId: Long,
        @Body body: InstanceEditBody,
    )

    @DELETE("users/{username}/collection/folders/{folderId}/releases/{releaseId}/instances/{instanceId}")
    suspend fun deleteInstance(
        @Path("username") username: String,
        @Path("folderId") folderId: Long,
        @Path("releaseId") releaseId: Long,
        @Path("instanceId") instanceId: Long,
    )

    /** Dropdown fields only accept one of their options (422 otherwise). */
    @POST("users/{username}/collection/folders/{folderId}/releases/{releaseId}/instances/{instanceId}/fields/{fieldId}")
    suspend fun editField(
        @Path("username") username: String,
        @Path("folderId") folderId: Long,
        @Path("releaseId") releaseId: Long,
        @Path("instanceId") instanceId: Long,
        @Path("fieldId") fieldId: Long,
        @Body body: FieldValueBody,
    )

    /** Clears the user's rating of a release. Editing an instance with rating 0 is accepted (204) but ignored. */
    @DELETE("releases/{releaseId}/rating/{username}")
    suspend fun deleteReleaseRating(@Path("releaseId") releaseId: Long, @Path("username") username: String)

    @PUT("users/{username}/wants/{releaseId}")
    suspend fun addWant(@Path("username") username: String, @Path("releaseId") releaseId: Long)

    @DELETE("users/{username}/wants/{releaseId}")
    suspend fun deleteWant(@Path("username") username: String, @Path("releaseId") releaseId: Long)

    @GET("users/{username}/wants")
    suspend fun wantsPage(
        @Path("username") username: String,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int = 100,
        // An unsorted list was seen lagging a just-added want by minutes; the sorted one was current.
        @Query("sort") sort: String = "added",
        @Query("sort_order") sortOrder: String = "desc",
    ): WantsPage
}

const val DISCOGS_API_HOST = "api.discogs.com"
const val DISCOGS_API_BASE = "https://$DISCOGS_API_HOST/"
