package app.crate.scanner.data.scan

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CrateWorkerEntryPoint {
    fun processor(): CrateProcessor
}

/** Runs [CrateProcessor] when there's a connection; retries with backoff after offline/server errors. */
class CrateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val processor = EntryPointAccessors.fromApplication(applicationContext, CrateWorkerEntryPoint::class.java).processor()
        return when (processor.run()) {
            RunResult.Done -> Result.success()
            RunResult.Retry -> Result.retry()
        }
    }
}

@Singleton
class CrateScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    /**
     * Appends a run after any current one, so a scan arriving mid-run is never missed and an add
     * in flight is never cancelled (cancelling could leave Discogs and the crate out of step).
     */
    fun kick() {
        val request = OneTimeWorkRequestBuilder<CrateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("crate", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
