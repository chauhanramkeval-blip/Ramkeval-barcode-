package com.example.hardware

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Provides crisp industrial beep and vibration feedback on a successful barcode/QR scan.
 */
class ScanFeedbackManager(private val context: Context) {

    fun triggerSuccess(beepEnabled: Boolean, vibrateEnabled: Boolean) {
        if (beepEnabled) {
            playBeep()
        }
        if (vibrateEnabled) {
            vibratePulse()
        }
    }

    private fun playBeep() {
        runCatching {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 95)
            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
            // Release safely on a tiny background delay so the tone finishes cleanly
            Thread {
                runCatching { Thread.sleep(220) }
                runCatching { toneGen.release() }
            }.start()
        }
    }

    @Suppress("DEPRECATION")
    private fun vibratePulse() {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(85L, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    vibrator.vibrate(85L)
                }
            }
        }
    }
}
