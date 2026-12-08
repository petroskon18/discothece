package app.crate.scanner.ui.scan

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * A short tick and a quiet beep per new scan. The beep plays on the notification stream so the
 * phone's silent/vibrate mode mutes it; haptics follow the phone's touch-feedback setting.
 */
class Feedback : AutoCloseable {
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 45) }.getOrNull()

    fun added(view: View, sound: Boolean) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
        if (sound) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 70)
    }

    fun alreadyInCrate(view: View, sound: Boolean) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
        if (sound) tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 90)
    }

    override fun close() { tone?.release() }
}
