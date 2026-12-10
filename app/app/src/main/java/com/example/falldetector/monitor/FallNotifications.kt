package com.example.falldetector.monitor

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.falldetector.MainActivity
import com.example.falldetector.R

object FallNotifications {

    private const val CHANNEL_MONITORING = "monitoring"

    /** Silent: [AlarmPlayer] does the vibration and sound so it can work in vibrate/silent mode. */
    private const val CHANNEL_ALARM = "fall_alert"

    /** Earlier channel with its own sound; channel sounds cannot be changed once created. */
    private const val LEGACY_CHANNEL_ALARM = "fall_alarm"
    const val ID_MONITORING = 1
    private const val ID_FALL = 2
    private const val FALL_RED = 0xFFD50000.toInt()
    private const val CONFIRM_AMBER = 0xFFFF8F00.toInt()

    fun createChannels(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        manager.deleteNotificationChannel(LEGACY_CHANNEL_ALARM)
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL_MONITORING, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("Fall monitoring")
                    .setDescription("Shown while fall detection runs in the background.")
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_ALARM, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName("Fall alert")
                    .setDescription("Full-screen alert when a fall is detected. The alarm sound and vibration are played by the app.")
                    .setSound(null, null)
                    .setVibrationEnabled(false)
                    .setLightsEnabled(true)
                    .setLightColor(FALL_RED)
                    .build(),
            ),
        )
    }

    fun monitoring(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_stat_fall)
            .setContentTitle("Fall detection active")
            .setContentText("Watching for falls in the background.")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(context))
            .addAction(0, "Stop", serviceIntent(context, FallMonitorService.ACTION_STOP, requestCode = 1))
            .build()

    /** Full-screen alarm: opens the red screen over the lock screen when allowed, else a heads-up alert. */
    @SuppressLint("MissingPermission") // areNotificationsEnabled() checked; notify() is a no-op otherwise.
    fun showFallAlarm(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val open = openAppIntent(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_fall)
            .setContentTitle("FALL DETECTED")
            .setContentText("Emergency alert is being sent. Alarm sound starts in 10 s. Tap to open.")
            .setColor(FALL_RED)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(open, true)
            .setContentIntent(open)
            .setOngoing(true)
            .setAutoCancel(false)
            .addAction(0, "I'm OK — reset", serviceIntent(context, FallMonitorService.ACTION_RESET, requestCode = 2))
            .build()
        runCatching { manager.notify(ID_FALL, notification) }
    }

    /** Ambiguous event: "Are you OK?" over the lock screen; the alert follows unless dismissed in time. */
    @SuppressLint("MissingPermission") // areNotificationsEnabled() checked; notify() is a no-op otherwise.
    fun showConfirmationPrompt(context: Context, timeoutMs: Long) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val open = openAppIntent(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_fall)
            .setContentTitle("Possible fall — are you OK?")
            .setContentText("An emergency alert is sent in ${timeoutMs / 1000} s unless you respond.")
            .setColor(CONFIRM_AMBER)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(open, true)
            .setContentIntent(open)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(timeoutMs)
            .addAction(0, "I'm OK", serviceIntent(context, FallMonitorService.ACTION_CONFIRM_OK, requestCode = 3))
            .addAction(0, "Send alert", serviceIntent(context, FallMonitorService.ACTION_CONFIRM_HELP, requestCode = 4))
            .build()
        runCatching { manager.notify(ID_FALL, notification) }
    }

    fun cancelFallAlarm(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_FALL)
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun serviceIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context,
            requestCode,
            FallMonitorService.intent(context, action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
