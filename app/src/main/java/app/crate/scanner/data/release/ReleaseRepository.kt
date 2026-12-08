package app.crate.scanner.data.release

import app.crate.scanner.data.local.LibraryDao
import app.crate.scanner.data.local.ReleaseDetailEntity
import app.crate.scanner.data.local.ShelfItem
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.remote.ReleaseDto
import app.crate.scanner.util.L
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReleaseRepository @Inject constructor(
    private val api: DiscogsApi,
    private val dao: LibraryDao,
    private val json: Json,
) {
    val wantShelf: Flow<List<ShelfItem>> = dao.observeWantShelf()

    fun shelfItem(id: Long): Flow<ShelfItem?> = dao.observeShelfItem(id)

    fun detail(id: Long): Flow<ReleaseDto?> = dao.observeDetail(id).map { row ->
        row?.let { runCatching { json.decodeFromString(ReleaseDto.serializer(), it.json) }.getOrNull() }
    }

    /** Fetches `/releases/{id}` unless a copy younger than 30 days is cached. Offline: keeps the cache. */
    suspend fun refreshDetail(id: Long) {
        val fetched = dao.detailFetchedAt(id)
        if (fetched != null && System.currentTimeMillis() - fetched < TimeUnit.DAYS.toMillis(30)) return
        runCatching { api.release(id) }
            .onSuccess { dao.insertDetail(ReleaseDetailEntity(id, json.encodeToString(ReleaseDto.serializer(), it), System.currentTimeMillis())) }
            .onFailure { L.w("Release $id detail fetch failed", it) }
    }
}
