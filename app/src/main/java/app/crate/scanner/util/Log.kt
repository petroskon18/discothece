package app.crate.scanner.util

import android.util.Log

/** One logcat tag for the whole app: `adb logcat '*:S' DiscogsScanner:V`. Never log credentials. */
object L {
    const val TAG = "DiscogsScanner"
    fun d(msg: String) { Log.d(TAG, msg) }
    fun w(msg: String, t: Throwable? = null) { Log.w(TAG, msg, t) }
}
