package com.example.push2unlock

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    companion object {
        private val pinWorker = Executors.newSingleThreadExecutor()
    }
    private val CHANNEL = "com.example.push2unlock/app_control"
    private val TAG = "Push2Unlock"
    private var channel: MethodChannel? = null
    private var deliveringBlock = false

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "com.example.push2unlock/parental_pin")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "hasPin" -> result.success(ParentPinStore.hasPin(applicationContext))
                    "createPin", "verifyPin", "changePin" -> {
                        val pin = call.argument<String>("pin")
                        val oldPin = call.argument<String>("oldPin")
                        val purpose = call.argument<String>("purpose")
                        pinWorker.execute {
                            try {
                                val response = when (call.method) {
                                    "createPin" -> ParentPinStore.create(applicationContext, pin, purpose)
                                    "changePin" -> ParentPinStore.change(applicationContext, oldPin, pin)
                                    else -> ParentPinStore.verify(applicationContext, pin, purpose)
                                }
                                runOnUiThread { result.success(response) }
                            } catch (_: Exception) {
                                runOnUiThread { result.error("PIN_STORE", "PIN operation failed", null) }
                            }
                        }
                    }
                    else -> result.notImplemented()
                }
            }

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "com.example.push2unlock/device_protection")
            .setMethodCallHandler { call, result ->
                if (call.method !in listOf("status", "enable", "disable", "releaseTestOwner", "enableSystemLock", "disableSystemLock")) {
                    result.notImplemented()
                } else if (call.method != "status" && !ParentPinStore.consumeDeviceProtectionGrant()) {
                    result.error("PIN_REQUIRED", "Verify the parent PIN before changing device protection", null)
                } else {
                    pinWorker.execute {
                        try {
                            val protection = DeviceProtection(applicationContext)
                            val response = when (call.method) {
                                "enable" -> protection.enable()
                                "disable" -> protection.disable()
                                "releaseTestOwner" -> protection.releaseTestOwner()
                                "enableSystemLock" -> protection.setSystemLock(true)
                                "disableSystemLock" -> protection.setSystemLock(false)
                                else -> protection.status()
                            }
                            runOnUiThread { result.success(response) }
                        } catch (_: Exception) {
                            runOnUiThread { result.error("DEVICE_PROTECTION", "Android device protection operation failed", null) }
                        }
                    }
                }
            }

        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
        channel!!.setMethodCallHandler { call, result ->
            when (call.method) {
                "isManagedLockEnabled" -> result.success(ManagedAppLock.isEnabled(applicationContext))
                "startNativeMonitoring" -> {
                    try {
                        if (!ParentPinStore.hasPin(applicationContext)) {
                            result.error("PIN_REQUIRED", "Set a parent PIN before starting protection", null)
                            return@setMethodCallHandler
                        }
                        saveNativeConfig(call.argument<List<String>>("apps"), call.argument<Number>("deadline"))
                        if (!ManagedAppLock.isEnabled(applicationContext) && !checkOverlayPermission()) {
                            result.success(false)
                        } else {
                            MonitorService.prefs(this).edit().putBoolean(MonitorService.ENABLED, true).apply()
                            launchMonitor()
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                            }
                            result.success(true)
                        }
                    } catch (e: Exception) {
                        MonitorService.prefs(this).edit().putBoolean(MonitorService.ENABLED, false).apply()
                        result.error("START_MONITOR", e.message, null)
                    }
                }
                "updateNativeConfig" -> {
                    saveNativeConfig(call.argument<List<String>>("apps"), call.argument<Number>("deadline"))
                    result.success(true)
                }
                "restoreNativeMonitoring" -> {
                    val enabled = MonitorService.prefs(this).getBoolean(MonitorService.ENABLED, false)
                    try {
                        val canMonitor = ManagedAppLock.isEnabled(applicationContext) || checkOverlayPermission()
                        if (enabled && !MonitorService.running && canMonitor) launchMonitor()
                        result.success(enabled && canMonitor)
                    } catch (e: Exception) {
                        result.error("RESTORE_MONITOR", e.message, null)
                    }
                }
                "stopNativeMonitoring" -> {
                    if (!ParentPinStore.consumePauseGrant()) {
                        result.error("PIN_REQUIRED", "Verify the parent PIN before pausing protection", null)
                    } else {
                        val errors = if (ManagedAppLock.isEnabled(applicationContext))
                            ManagedAppLock.releaseAll(applicationContext) else emptyList()
                        if (errors.isNotEmpty()) {
                            result.error("SUSPENSION_RELEASE", "Android could not release all selected apps", errors)
                        } else {
                            MonitorService.prefs(this).edit().putBoolean(MonitorService.ENABLED, false)
                                .remove(MonitorService.PENDING).apply()
                            stopService(Intent(this, MonitorService::class.java))
                            result.success(true)
                        }
                    }
                }
                "takePendingBlockedApp" -> {
                    val prefs = MonitorService.prefs(this)
                    val pending = prefs.getString(MonitorService.PENDING, null)
                    prefs.edit().remove(MonitorService.PENDING).apply()
                    result.success(pending)
                }
                "bringToForeground" -> {
                    try {
                        bringAppToForeground()
                        result.success(true)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error bringing app to foreground: ${e.message}")
                        result.error("ERROR", e.message, null)
                    }
                }
                "checkOverlayPermission" -> {
                    val hasPermission = checkOverlayPermission()
                    result.success(hasPermission)
                }
                "requestOverlayPermission" -> {
                    requestOverlayPermission()
                    result.success(true)
                }
                else -> {
                    result.notImplemented()
                }
            }
        }
    }

    private fun saveNativeConfig(apps: List<String>?, deadline: Number?) {
        val prefs = MonitorService.prefs(this)
        val time = deadline?.toLong() ?: 0L
        val editor = prefs.edit().putStringSet(MonitorService.APPS, apps?.toSet() ?: emptySet())
            .putLong(MonitorService.DEADLINE, time)
        if (time > System.currentTimeMillis()) editor.remove(MonitorService.PENDING)
        editor.apply()
    }

    private fun launchMonitor() {
        val intent = Intent(this, MonitorService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
        else startService(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deliverPendingBlock()
    }

    override fun onResume() {
        super.onResume()
        deliverPendingBlock()
    }

    private fun deliverPendingBlock() {
        if (deliveringBlock) return
        val prefs = MonitorService.prefs(this)
        val app = prefs.getString(MonitorService.PENDING, null) ?: return
        val currentChannel = channel ?: return
        deliveringBlock = true
        currentChannel.invokeMethod("nativeAppBlocked", app, object : MethodChannel.Result {
            override fun success(result: Any?) {
                deliveringBlock = false
                if (prefs.getString(MonitorService.PENDING, null) == app) {
                    prefs.edit().remove(MonitorService.PENDING).apply()
                }
            }
            override fun error(errorCode: String, errorMessage: String?, errorDetails: Any?) {
                deliveringBlock = false
            }
            override fun notImplemented() { deliveringBlock = false }
        })
    }

    private fun checkOverlayPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun bringAppToForeground() {
        Log.d(TAG, "🚀 Attempting to bring app to foreground...")
        
        // Check if we have overlay permission
        if (!checkOverlayPermission()) {
            Log.w(TAG, "⚠️ Overlay permission not granted! Cannot force app to foreground.")
            Log.w(TAG, "💡 Request overlay permission from Flutter side first.")
        }
        
        try {
            val intent = Intent(this, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(intent)
            Log.d(TAG, "✅ Activity launched successfully!")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error bringing app to foreground: ${e.message}", e)
        }
    }
}
