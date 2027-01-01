package com.example.push2unlock

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/** Standard Android device administrator entry point; no wipe or lock-screen policy. */
class ParentAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Disabling Push2Unlock device administration may allow its removal."
}
