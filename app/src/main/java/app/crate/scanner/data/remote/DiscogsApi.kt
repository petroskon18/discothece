package app.crate.scanner.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/** Discogs REST API. Every call goes through [RateLimitInterceptor]. Base URL: [DISCOGS_API_BASE]. */
interface DiscogsApi {
    @GET("oauth/identity")
    suspend fun identity(): IdentityDto

    @GET("users/{username}/collection/folders")
    suspend fun folders(@Path("username") username: String): FoldersResponse

    @POST("users/{username}/collection/folders")
    suspend fun createFolder(@Path("username") username: String, @Body body: FolderNameBody): FolderDto
}

const val DISCOGS_API_HOST = "api.discogs.com"
const val DISCOGS_API_BASE = "https://$DISCOGS_API_HOST/"
