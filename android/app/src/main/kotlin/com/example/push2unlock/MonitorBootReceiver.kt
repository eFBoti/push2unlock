package com.example.push2unlock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log

/** Restarts previously enabled protection after the device has been unlocked following boot. */
class MonitorBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!MonitorService.prefs(context).getBoolean(MonitorService.ENABLED, false)) return
        if (!ManagedAppLock.isEnabled(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            Log.w("Push2UnlockMonitor", "Automatic restart needs display-over-apps permission")
            return
        }
        try {
            val service = Intent(context, MonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(service)
            else context.startService(service)
            Log.i("Push2UnlockMonitor", "Automatic restart requested after ${intent.action}")
        } catch (e: Exception) {
            // Keep the enabled flag so the app retries on its next manual launch.
            Log.e("Push2UnlockMonitor", "Automatic restart not permitted", e)
        }
    }
}
