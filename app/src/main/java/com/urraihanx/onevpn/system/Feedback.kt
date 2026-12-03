package com.urraihanx.onevpn.system

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/** Haptics and connection sounds, each gated by its own setting. */
object Feedback {
    fun tap(view: View, enabled: Boolean) {
        if (!enabled) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
        )
    }

    fun heavy(view: View, enabled: Boolean) {
        if (!enabled) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
        )
    }

    fun reject(view: View, enabled: Boolean) {
        if (!enabled) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS,
        )
    }

    /** Short tone on the notification stream, so a silenced phone stays silent. No audio files needed. */
    fun tone(connected: Boolean, enabled: Boolean) {
        if (!enabled) return
        try {
            val gen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
            gen.startTone(if (connected) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_PROMPT, 180)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ gen.release() }, 400)
        } catch (e: RuntimeException) {
            // No audio output available.
        }
    }
}
