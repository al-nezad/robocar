package com.example.falldetector.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Debug builds only: lets adb trigger the alarm without a real fall.
 * `adb shell am broadcast -n com.example.falldetector/.monitor.SimulateFallReceiver`
 */
class SimulateFallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching {
            context.startService(FallMonitorService.intent(context, FallMonitorService.ACTION_SIMULATE_FALL))
        }
    }
}
