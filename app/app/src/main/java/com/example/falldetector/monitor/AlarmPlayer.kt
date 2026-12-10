package com.example.falldetector.monitor

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Fall alarm: vibrates at once (1 s buzz, 3 s pause, repeating), then after [soundDelayMs] plays a
 * looping alarm sound. If the phone is on vibrate or silent it is switched to sound mode while the
 * alarm rings; alarm volume is raised to maximum. Ringer mode and volume are restored on [stop].
 * Call from the main thread.
 */
class AlarmPlayer(private val context: Context, private val soundDelayMs: Long) {

    private val handler = Handler(Looper.getMainLooper())
    private val startSound = Runnable { playSound() }
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var savedAlarmVolume: Int? = null
    private var savedRingerMode: Int? = null

    var active: Boolean = false
        private set

    fun start() {
        if (active) return
        active = true
        vibrate()
        handler.postDelayed(startSound, soundDelayMs)
    }

    fun stop() {
        if (!active) return
        active = false
        handler.removeCallbacks(startSound)
        vibrator()?.cancel()
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        tone?.release()
        tone = null
        restoreAudio()
    }

    private fun vibrate() {
        val vibrator = vibrator() ?: return
        val effect = VibrationEffect.createWaveform(VIBRATION_PATTERN, VIBRATION_REPEAT_FROM)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, ALARM_AUDIO)
            }
        }.onFailure { Log.w(TAG, "vibration failed: ${it.javaClass.simpleName}") }
    }

    private fun playSound() {
        if (!active) return
        switchToSoundMode()
        raiseAlarmVolume()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: Settings.System.DEFAULT_ALARM_ALERT_URI
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(ALARM_AUDIO)
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        }.onFailure {
            Log.w(TAG, "alarm sound failed (${it.javaClass.simpleName}); using a tone")
            tone = runCatching {
                ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME).apply {
                    startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, Int.MAX_VALUE)
                }
            }.getOrNull()
        }.getOrNull()
        Log.i(TAG, "alarm sound started")
    }

    /**
     * Phone on vibrate or silent: switch to sound mode while the alarm rings. Leaving silent mode
     * needs Do Not Disturb access ([canSwitchFromSilent]); without it the alarm still rings on the
     * alarm stream, which most phones play even in silent mode.
     */
    private fun switchToSoundMode() {
        val audio = ContextCompat.getSystemService(context, AudioManager::class.java) ?: return
        val mode = audio.ringerMode
        if (mode == AudioManager.RINGER_MODE_NORMAL) return
        if (mode == AudioManager.RINGER_MODE_SILENT && !canSwitchFromSilent(context)) {
            Log.w(TAG, "phone is silent and Do Not Disturb access is not granted; ringing on the alarm stream only")
            return
        }
        runCatching {
            audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
            savedRingerMode = mode
            Log.i(TAG, "switched ringer from ${if (mode == AudioManager.RINGER_MODE_SILENT) "silent" else "vibrate"} to sound")
        }.onFailure { Log.w(TAG, "could not switch ringer to sound: ${it.javaClass.simpleName}") }
    }

    private fun raiseAlarmVolume() {
        val audio = ContextCompat.getSystemService(context, AudioManager::class.java) ?: return
        runCatching {
            if (savedAlarmVolume == null) savedAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        }.onFailure { Log.w(TAG, "could not raise alarm volume: ${it.javaClass.simpleName}") }
    }

    private fun restoreAudio() {
        val audio = ContextCompat.getSystemService(context, AudioManager::class.java) ?: return
        savedRingerMode?.let { mode -> runCatching { audio.ringerMode = mode } }
        savedRingerMode = null
        val saved = savedAlarmVolume ?: return
        savedAlarmVolume = null
        runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, saved, 0) }
    }

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.getSystemService(context, VibratorManager::class.java)?.defaultVibrator
        } else {
            ContextCompat.getSystemService(context, Vibrator::class.java)
        }

    companion object {
        private const val TAG = "AlarmPlayer"

        /** Do Not Disturb access, needed to take the phone out of silent mode. */
        fun canSwitchFromSilent(context: Context): Boolean =
            ContextCompat.getSystemService(context, NotificationManager::class.java)
                ?.isNotificationPolicyAccessGranted ?: false

        /** Off/on timings: start at once, buzz 1 s, pause 3 s, repeat (from the buzz). */
        private val VIBRATION_PATTERN = longArrayOf(0, 1_000, 3_000)
        private const val VIBRATION_REPEAT_FROM = 1

        private val ALARM_AUDIO: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
