package com.example.push2unlock

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/** Standard Android device administrator entry point; no wipe or lock-screen policy. */
class ParentAdminReceiver : DeviceAdminReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_LOCALE_CHANGED && ManagedAppLock.isEnabled(context)) {
            ManagedAppLock.ensureSupportMessage(context)
        }
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Disabling Push2Unlock device administration may allow its removal."
}
