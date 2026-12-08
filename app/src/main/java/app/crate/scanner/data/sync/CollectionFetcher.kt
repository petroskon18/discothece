package app.crate.scanner.data.sync

import app.crate.scanner.data.remote.DiscogsApi
import javax.inject.Inject

data class PullProgress(val stage: Stage, val done: Int, val total: Int?) {
    enum class Stage { Folders, Collection, Wantlist }
}

/**
 * Reads the whole collection (folder 0, 100 per page), the folder list, custom fields and the
 * wantlist. Requests run one after another through the rate limiter, never in parallel.
 */
class CollectionFetcher @Inject constructor(private val api: DiscogsApi) {

    suspend fun fetchAll(username: String, onProgress: (PullProgress) -> Unit = {}): RemoteSnapshot {
        onProgress(PullProgress(PullProgress.Stage.Folders, 0, null))
        val folders = api.folders(username).folders
        val fields = api.fields(username).fields

        val items = buildList {
            var page = 1
            do {
                val res = api.collectionPage(username, folderId = 0, page = page)
                addAll(res.releases)
                onProgress(PullProgress(PullProgress.Stage.Collection, size, res.pagination.items))
                page++
            } while (page <= res.pagination.pages)
        }

        val wants = buildList {
            var page = 1
            do {
                val res = api.wantsPage(username, page)
                addAll(res.wants)
                onProgress(PullProgress(PullProgress.Stage.Wantlist, size, res.pagination.items))
                page++
            } while (page <= res.pagination.pages)
        }
        return RemoteSnapshot(folders, fields, items, wants)
    }
}
