package app.crate.scanner.data.outbox

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.local.NoticeEntity
import app.crate.scanner.data.local.OutboxDao
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.remote.FieldValueBody
import app.crate.scanner.data.remote.InstanceEditBody
import app.crate.scanner.data.sync.SyncLock
import app.crate.scanner.util.L
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private class RetryLater : Exception()

/** Sends the outbox to Discogs, one copy (or want) at a time, under the shared [SyncLock]. */
@Singleton
class OutboxSender @Inject constructor(
    private val api: DiscogsApi,
    private val dao: OutboxDao,
    private val auth: AuthRepository,
    private val syncLock: SyncLock,
) {
    private val runLock = Mutex()
    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    /** True if something was dropped because it's gone on Discogs (the library should re-pull). */
    var droppedSomething = false
        private set

    suspend fun run(): Boolean = runLock.withLock {
        val state = withTimeoutOrNull(20_000) { auth.state.first { it !is AuthState.Loading } }
        // Signed out: nothing to send until sign-in, which kicks the outbox again. Unknown: try later.
        if (state is AuthState.SignedOut || state is AuthState.Rejected) return true
        val user = (state as? AuthState.SignedIn)?.username ?: return false
        droppedSomething = false
        _sending.value = true
        try {
            for (row in dao.sendableCopyEdits()) syncLock.mutex.withLock { sendCopy(user, row.instanceId) }
            for (row in dao.sendableWantEdits()) syncLock.mutex.withLock { sendWant(user, row.releaseId) }
            true
        } catch (e: IOException) {
            L.d("Outbox: offline, will retry")
            false
        } catch (e: RetryLater) {
            false
        } finally {
            _sending.value = false
        }
    }

    private suspend fun sendCopy(user: String, id: Long) {
        val row = dao.copyEdit(id)?.takeIf { it.error == null } ?: return
        val plan = OutboxLogic.plan(row)
        val title = dao.releaseTitle(row.releaseId) ?: "A record"
        try {
            if (plan.delete) {
                api.deleteInstance(user, row.remoteFolderId, row.releaseId, id)
                dao.deleteCopyEdit(id)
                L.d("Outbox: removed copy $id")
                return
            }
            if (plan.instancePost) {
                // Discogs ignores rating 0 on an instance; clearing needs the release-rating DELETE.
                val setRating = plan.rating?.takeIf { it > 0 }
                if (plan.moveTo != null || setRating != null) {
                    api.editInstance(user, row.remoteFolderId, row.releaseId, id, InstanceEditBody(plan.moveTo, setRating))
                }
                if (plan.rating == 0) {
                    try {
                        api.deleteReleaseRating(row.releaseId, user)
                    } catch (e: HttpException) {
                        if (e.code() != 404) throw e // 404: nothing to clear
                    }
                }
                dao.updateCopyEdit(id) { OutboxLogic.afterInstancePost(it, plan.moveTo, plan.rating) }
                L.d("Outbox: copy $id moved=${plan.moveTo} rating=${plan.rating}")
            }
            for ((fieldId, value) in plan.fields) {
                val now = dao.copyEdit(id) ?: return
                api.editField(user, now.remoteFolderId, now.releaseId, id, fieldId, FieldValueBody(value))
                dao.updateCopyEdit(id) { OutboxLogic.afterField(it, fieldId, value) }
                L.d("Outbox: copy $id field $fieldId set")
            }
            dao.updateCopyEdit(id) { it.takeUnless(OutboxLogic::isDone) }
        } catch (e: HttpException) {
            when (classifyHttp(e.code())) {
                Failure.Retry -> throw RetryLater()
                Failure.Gone -> {
                    dao.deleteCopyEdit(id)
                    if (!plan.delete) {
                        dao.insertNotice(NoticeEntity(text = "“$title”: Discogs no longer has this copy (or its folder), so your change was dropped.", createdAt = System.currentTimeMillis()))
                        droppedSomething = true
                    }
                }
                Failure.Refused -> {
                    val msg = discogsMessage(e)
                    L.w("Outbox: copy $id refused: $msg")
                    dao.setCopyError(id, msg)
                }
            }
        }
    }

    private suspend fun sendWant(user: String, releaseId: Long) {
        val row = dao.wantEdit(releaseId)?.takeIf { it.error == null } ?: return
        try {
            if (row.want) api.addWant(user, releaseId) else api.deleteWant(user, releaseId)
            dao.deleteWantEditIfUnchanged(releaseId, row.want, row.createdAt)
            L.d("Outbox: want $releaseId -> ${row.want}")
        } catch (e: HttpException) {
            when (classifyHttp(e.code())) {
                Failure.Retry -> throw RetryLater()
                Failure.Gone -> {
                    dao.deleteWantEditIfUnchanged(releaseId, row.want, row.createdAt)
                    if (row.want) {
                        dao.insertNotice(NoticeEntity(text = "Discogs couldn't find release $releaseId, so it wasn't added to your wantlist.", createdAt = System.currentTimeMillis()))
                        droppedSomething = true
                    }
                }
                Failure.Refused -> dao.setWantError(releaseId, discogsMessage(e))
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface OutboxWorkerEntryPoint {
    fun sender(): OutboxSender
    fun pullAfterDrop(): app.crate.scanner.data.sync.CollectionRepository
}

class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, OutboxWorkerEntryPoint::class.java)
        val sender = ep.sender()
        val ok = sender.run()
        if (sender.droppedSomething) ep.pullAfterDrop().fullPull()
        return if (ok) Result.success() else Result.retry()
    }
}

@Singleton
class OutboxScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    /** Appends a run so an edit made mid-send is picked up; runs only with a connection. */
    fun kick() {
        val request = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("outbox", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
