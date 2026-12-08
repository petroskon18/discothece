package app.crate.scanner.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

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

    @GET("users/{username}/wants")
    suspend fun wantsPage(
        @Path("username") username: String,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int = 100,
    ): WantsPage
}

const val DISCOGS_API_HOST = "api.discogs.com"
const val DISCOGS_API_BASE = "https://$DISCOGS_API_HOST/"
