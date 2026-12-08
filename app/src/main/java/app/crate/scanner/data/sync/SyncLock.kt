package app.crate.scanner.data.sync

import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Held by a full pull and by each outbox send, so a pull never reads Discogs halfway through a
 * change and then overwrites the outbox's idea of where a copy is.
 */
@Singleton
class SyncLock @Inject constructor() {
    val mutex = Mutex()
}
