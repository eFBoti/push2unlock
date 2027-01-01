package com.example.push2unlock

import android.Manifest
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings

/** Opt-in policies for the app's own package only; no global restrictions or data wipes. */
class DeviceProtection(private val context: Context) {
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val admin = ComponentName(context, ParentAdminReceiver::class.java)
    private val pkg = context.packageName
    private val prefs = context.getSharedPreferences("push2unlock_device_protection", Context.MODE_PRIVATE)

    private fun isOwner() = dpm.isDeviceOwnerApp(pkg)
    private fun ownCameraGranted() =
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun status(errors: List<String> = emptyList()): Map<String, Any> {
        val owner = isOwner()
        val active = dpm.isAdminActive(admin)
        val uninstall = if (owner) try { dpm.isUninstallBlocked(admin, pkg) } catch (_: Exception) { false } else false
        val userControl = if (owner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try { dpm.getUserControlDisabledPackages(admin)?.contains(pkg) == true } catch (_: Exception) { false }
        } else false
        val cameraFixed = if (owner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                dpm.getPermissionGrantState(admin, pkg, Manifest.permission.CAMERA) ==
                    DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
            } catch (_: Exception) { false }
        } else false
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val usage = try {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), pkg) ==
                AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) { false }
        return mapOf(
            "deviceOwner" to owner,
            "adminActive" to active,
            "supportsUserControl" to (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R),
            "uninstallBlocked" to uninstall,
            "userControlDisabled" to userControl,
            "cameraFixed" to cameraFixed,
            "cameraGranted" to ownCameraGranted(),
            "usageAccess" to usage,
            "overlayAccess" to Settings.canDrawOverlays(context),
            "errors" to errors
        ) + ManagedAppLock.status(context)
    }

    fun enable(): Map<String, Any> {
        if (!isOwner()) return status(listOf("Device Owner is not assigned."))
        val errors = mutableListOf<String>()
        try { dpm.setUninstallBlocked(admin, pkg, true) }
        catch (_: Exception) { errors.add("Android did not apply the uninstall block.") }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val previous = dpm.getUserControlDisabledPackages(admin) ?: emptyList()
                dpm.setUserControlDisabledPackages(admin, (previous + pkg).distinct())
            } catch (_: Exception) { errors.add("Android did not disable Force stop / Clear data controls.") }
        } else errors.add("Per-app user-control protection requires Android 11 or later.")

        // Fix only the camera permission already granted by the parent.
        if (ownCameraGranted() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val previous = dpm.getPermissionGrantState(admin, pkg, Manifest.permission.CAMERA)
                if (previous != DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED) {
                    if (dpm.setPermissionGrantState(admin, pkg, Manifest.permission.CAMERA,
                            DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)) {
                        prefs.edit().putBoolean("camera_fixed_by_us", true).apply()
                    } else errors.add("Android did not fix the granted camera permission.")
                }
            } catch (_: Exception) { errors.add("Android did not fix the granted camera permission.") }
        }
        return status(errors)
    }

    fun setSystemLock(enabled: Boolean): Map<String, Any> =
        status(ManagedAppLock.setEnabled(context, enabled))

    fun disable(): Map<String, Any> {
        if (!isOwner()) return status()
        val suspensionErrors = ManagedAppLock.setEnabled(context, false)
        if (suspensionErrors.isNotEmpty()) return status(suspensionErrors)
        val errors = mutableListOf<String>()
        try { dpm.setUninstallBlocked(admin, pkg, false) }
        catch (_: Exception) { errors.add("Uninstall policy could not be removed.") }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val previous = dpm.getUserControlDisabledPackages(admin) ?: emptyList()
                dpm.setUserControlDisabledPackages(admin, previous.filterNot { it == pkg })
            } catch (_: Exception) { errors.add("User-control policy could not be removed.") }
        }
        if (prefs.getBoolean("camera_fixed_by_us", false) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                if (dpm.setPermissionGrantState(admin, pkg, Manifest.permission.CAMERA,
                        DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT)) {
                    prefs.edit().remove("camera_fixed_by_us").apply()
                } else errors.add("Camera policy could not be removed.")
            } catch (_: Exception) { errors.add("Camera policy could not be removed.") }
        }
        return status(errors)
    }

    @Suppress("DEPRECATION")
    fun releaseTestOwner(): Map<String, Any> {
        if (!isOwner()) return status()
        val cleared = disable()
        if ((cleared["errors"] as? List<*>)?.isNotEmpty() == true) return cleared
        if (cleared["uninstallBlocked"] == true || cleared["userControlDisabled"] == true) {
            return status(listOf("Android still reports an active package policy."))
        }
        return try {
            // Official Android test-only API; never calls wipeData or resets the phone.
            dpm.clearDeviceOwnerApp(pkg)
            if (isOwner()) status(listOf("Android still reports Device Owner; release not confirmed."))
            else {
                if (dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin)
                status()
            }
        } catch (_: Exception) {
            status(listOf("Android refused to release Device Owner. No reset was attempted."))
        }
    }
}
