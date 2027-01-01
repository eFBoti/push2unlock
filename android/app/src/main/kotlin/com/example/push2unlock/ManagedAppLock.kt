package com.example.push2unlock

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telecom.TelecomManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import java.util.Locale

/**
 * Official Device Owner package suspension. Only parent-selected, identifiable,
 * non-essential apps are suspended; no device-wide policies are imposed.
 */
object ManagedAppLock {
    private const val PREFS = "push2unlock_managed_lock"
    private const val ENABLED = "enabled"
    private const val HELD = "suspended_by_us"
    private const val UNRESOLVED = "unresolved"
    private const val ERRORS = "errors"
    private const val SUPPORT_OWNED = "support_message_owned"
    private const val SUPPORT_PREVIOUS = "support_message_previous"
    private const val SUPPORT_LAST = "support_message_last"
    private const val LEGACY_UNLOCK_MESSAGE = "A feloldáshoz nyisd meg a Push2Unlockot, és végezd el a gyakorlatot. / To unlock apps, open Push2Unlock and complete the exercise."
    private var lastSignature = ""
    private var lastCheckElapsed = -10000L
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun manager(context: Context) =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private fun admin(context: Context) = ComponentName(context, ParentAdminReceiver::class.java)
    private fun owner(context: Context) = manager(context).isDeviceOwnerApp(context.packageName)

    private val known = mapOf(
        "instagram" to listOf("com.instagram.android"),
        "x" to listOf("com.twitter.android"),
        "twitter" to listOf("com.twitter.android"),
        "youtube" to listOf("com.google.android.youtube"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "snapchat" to listOf("com.snapchat.android"),
        "reddit" to listOf("com.reddit.frontpage"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "discord" to listOf("com.discord"),
        "linkedin" to listOf("com.linkedin.android"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "prime video" to listOf("com.amazon.avod.thirdpartyclient"),
        "disney+" to listOf("com.disney.disneyplus"),
        "spotify" to listOf("com.spotify.music"),
        "chrome" to listOf("com.android.chrome"),
        "samsung internet" to listOf("com.sec.android.app.sbrowser")
    )

    fun isEnabled(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            prefs(context).getBoolean(ENABLED, false) && owner(context)

    @Synchronized fun status(context: Context): Map<String, Any> {
        val p = prefs(context)
        return mapOf(
            "managedLockEnabled" to isEnabled(context),
            "unlockMessageConfigured" to supportMessageConfigured(context),
            "unlockMessageLanguage" to UnlockText.forSystem(context).language,
            "managedSuspended" to (p.getStringSet(HELD, emptySet()) ?: emptySet()).sorted(),
            "managedUnresolved" to (p.getStringSet(UNRESOLVED, emptySet()) ?: emptySet()).sorted(),
            "managedErrors" to (p.getStringSet(ERRORS, emptySet()) ?: emptySet()).sorted()
        )
    }

    private fun supportMessageConfigured(context: Context): Boolean {
        if (!owner(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            manager(context).getShortSupportMessage(admin(context))?.toString() == UnlockText.forSystem(context).unlockMessage
        } catch (_: Exception) { false }
    }

    /** Android's supported administrator help text; OEMs decide where to display it. */
    @Synchronized fun ensureSupportMessage(context: Context): Boolean {
        if (!isEnabled(context)) return false
        val message = UnlockText.forSystem(context).unlockMessage
        val p = prefs(context)
        if (supportMessageConfigured(context)) {
            if (p.getBoolean(SUPPORT_OWNED, false)) p.edit().putString(SUPPORT_LAST, message).apply()
            return true
        }
        return try {
            val dpm = manager(context)
            val a = admin(context)
            if (!p.getBoolean(SUPPORT_OWNED, false)) {
                val previous = dpm.getShortSupportMessage(a)?.toString()
                val editor = p.edit().putBoolean(SUPPORT_OWNED, true)
                if (previous == null) editor.remove(SUPPORT_PREVIOUS)
                else editor.putString(SUPPORT_PREVIOUS, previous)
                if (!editor.commit()) return false
            }
            dpm.setShortSupportMessage(a, message)
            val configured = supportMessageConfigured(context)
            if (configured) p.edit().putString(SUPPORT_LAST, message).apply()
            configured
        } catch (_: Exception) {
            false
        }
    }

    private fun restoreSupportMessage(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean(SUPPORT_OWNED, false) || !owner(context)) return
        try {
            val dpm = manager(context)
            val a = admin(context)
            if (dpm.getShortSupportMessage(a)?.toString() == p.getString(SUPPORT_LAST, LEGACY_UNLOCK_MESSAGE)) {
                dpm.setShortSupportMessage(a, p.getString(SUPPORT_PREVIOUS, null))
            }
            p.edit().remove(SUPPORT_OWNED).remove(SUPPORT_PREVIOUS).remove(SUPPORT_LAST).apply()
        } catch (_: Exception) {
            Log.w("Push2UnlockMonitor", "Could not restore the previous administrator help text")
        }
    }

    private fun resolve(context: Context, names: Set<String>): Pair<Set<String>, Set<String>> {
        val pm = context.packageManager
        val safeKnown = known.values.flatten().toSet()
        val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val dialer = try {
            (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage
        } catch (_: Exception) { null }
        val sms = try { Telephony.Sms.getDefaultSmsPackage(context) } catch (_: Exception) { null }
        val protected = setOf(
            context.packageName, "android", "com.android.settings", "com.android.systemui",
            "com.android.phone", "com.android.server.telecom", "com.google.android.gms",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.android.incallui", "com.samsung.android.incallui", home, dialer, sms
        )
        fun safe(pkg: String): Boolean {
            if (pkg in protected || pkg.contains("emergency", true) ||
                pkg.contains("dialer", true) || pkg.contains("incall", true)) return false
            return try {
                val ai = pm.getApplicationInfo(pkg, 0)
                // A custom system package is never suspended just because of its display label.
                (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || pkg in safeKnown
            } catch (_: Exception) { false }
        }

        val selected = mutableSetOf<String>()
        val unresolved = mutableSetOf<String>()
        for (original in names) {
            val name = original.trim().lowercase(Locale.ROOT)
            if (name.isBlank()) continue
            val aliases = known[name]
            val candidates = if (aliases != null) {
                aliases.filter { safe(it) }
            } else {
                val installed = pm.getInstalledApplications(0)
                val matches = installed.filter { a ->
                    a.packageName.equals(name, true) ||
                        pm.getApplicationLabel(a).toString().trim().equals(original.trim(), true)
                }.map { it.packageName }.distinct().filter { safe(it) }
                if (matches.size == 1) matches else emptyList()
            }
            if (candidates.isEmpty()) unresolved.add(original) else selected.addAll(candidates)
        }
        return selected to unresolved
    }

    @Synchronized fun setEnabled(context: Context, value: Boolean): List<String> {
        if (!owner(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return listOf("System app locking requires an Android Device Owner.")
        }
        if (!value) {
            val failures = releaseAll(context)
            if (failures.isNotEmpty()) return failures
            restoreSupportMessage(context)
            prefs(context).edit().putBoolean(ENABLED, false).remove(UNRESOLVED).remove(ERRORS).commit()
            lastSignature = ""
            return emptyList()
        }
        if (!prefs(context).edit().putBoolean(ENABLED, true).commit()) {
            return listOf("Could not save managed lock mode.")
        }
        lastSignature = ""
        val errors = reconcile(context, true)
        return if (ensureSupportMessage(context)) errors
        else errors + "Android did not accept the custom unlock instruction; see the Push2Unlock notification."
    }

    private fun installed(context: Context, pkg: String): Boolean = try {
        context.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) { false }

    @Synchronized fun releaseAll(context: Context): List<String> {
        val p = prefs(context)
        val held = (p.getStringSet(HELD, emptySet()) ?: emptySet()).toMutableSet()
        held.retainAll(held.filter { installed(context, it) }.toSet())
        if (held.isEmpty()) {
            p.edit().remove(HELD).apply()
            return emptyList()
        }
        if (!owner(context)) return listOf("Device Owner is unavailable; recorded suspensions could not be released.")
        val errors = mutableListOf<String>()
        val failed = try {
            manager(context).setPackagesSuspended(admin(context), held.toTypedArray(), false).toSet()
        } catch (_: Exception) { held.toSet() }
        held.retainAll(failed)
        p.edit().putStringSet(HELD, held.toSet()).commit()
        if (failed.isNotEmpty()) errors.add("Android refused to release: " + failed.sorted().joinToString(", "))
        p.edit().putStringSet(ERRORS, errors.toSet()).apply()
        lastSignature = ""
        return errors
    }

    @Synchronized fun reconcile(context: Context, force: Boolean = false): List<String> {
        if (!isEnabled(context)) return emptyList()
        val config = MonitorService.prefs(context)
        val names = config.getStringSet(MonitorService.APPS, emptySet())?.toSet() ?: emptySet()
        val now = System.currentTimeMillis()
        val shouldLock = config.getBoolean(MonitorService.ENABLED, false) &&
            config.getLong(MonitorService.DEADLINE, 0L) <= now
        val signature = shouldLock.toString() + "|" + names.sorted().joinToString("|")
        val elapsed = SystemClock.elapsedRealtime()
        val p = prefs(context)
        if (!force && signature == lastSignature && elapsed - lastCheckElapsed < 5000L) {
            return (p.getStringSet(ERRORS, emptySet()) ?: emptySet()).sorted()
        }
        lastSignature = signature
        lastCheckElapsed = elapsed
        val (selected, unresolved) = resolve(context, names)
        val desired = if (shouldLock) selected else emptySet()
        val held = (p.getStringSet(HELD, emptySet()) ?: emptySet()).toMutableSet()
        held.retainAll(held.filter { installed(context, it) }.toSet())
        val dpm = manager(context)
        val receiver = admin(context)
        val errors = mutableListOf<String>()
        val release = held - desired

        if (release.isNotEmpty()) {
            val failed = try {
                dpm.setPackagesSuspended(receiver, release.toTypedArray(), false).toSet()
            } catch (_: Exception) { release }
            held.removeAll(release - failed)
            if (failed.isNotEmpty()) errors.add("Could not resume: " + failed.sorted().joinToString(", "))
        }

        // If another administrator has suspended an app, do not claim or
        // remove that administrator's suspension.
        val toSuspend = desired.filter { pkg ->
            try {
                !dpm.isPackageSuspended(receiver, pkg)
            } catch (_: Exception) { true }
        }.toSet()
        if (toSuspend.isNotEmpty()) {
            // Record planned changes before applying them so release remains
            // possible after a crash or interruption.
            if (!p.edit().putStringSet(HELD, held + toSuspend).commit()) {
                errors.add("Could not persist the suspension record; no new apps were suspended.")
            } else {
                val failed = try {
                    dpm.setPackagesSuspended(receiver, toSuspend.toTypedArray(), true).toSet()
                } catch (_: Exception) { toSuspend }
                held.addAll(toSuspend - failed)
                if (failed.isNotEmpty()) errors.add("Could not suspend: " + failed.sorted().joinToString(", "))
                Log.i("Push2UnlockMonitor", "System lock applied to ${toSuspend.size - failed.size} selected app(s)")
            }
        }
        p.edit().putStringSet(HELD, held.toSet())
            .putStringSet(UNRESOLVED, unresolved.toSet())
            .putStringSet(ERRORS, errors.toSet()).commit()
        return errors
    }
}
