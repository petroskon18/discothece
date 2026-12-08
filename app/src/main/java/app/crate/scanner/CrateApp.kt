package app.crate.scanner

import android.app.Application
import app.crate.scanner.data.scan.CrateScheduler
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class CrateApp : Application(), SingletonImageLoader.Factory {
    @Inject lateinit var imageLoader: ImageLoader
    @Inject lateinit var crateScheduler: CrateScheduler

    override fun onCreate() {
        super.onCreate()
        // Catch up on lookups/adds left from last time (no-op if the crate has nothing waiting).
        crateScheduler.kick()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader
}
