package com.example.push2unlock

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.util.Locale

/** Keeps the expiry / foreground check running independently of the Flutter activity. */
class MonitorService : Service() {
    companion object {
        const val PREFS = "push2unlock_monitor"
        const val ENABLED = "enabled"
        const val APPS = "apps"
        const val DEADLINE = "deadline"
        const val PENDING = "pending_block"
        const val CHANNEL_ID = "push2unlock_monitor"
        const val NOTIFICATION_ID = 101
        @Volatile var running = false
        fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastQuery = 0L
    private var lastResume = 0L
    private var foregroundPackage: String? = null
    private var lastLaunch = -5000L
    private var lastStatusLog = 0L
    private var managedNotificationLocked: Boolean? = null
    private var notificationLanguage: String? = null
    private val poll = object : Runnable {
        override fun run() {
            if (!prefs(this@MonitorService).getBoolean(ENABLED, false)) {
                stopSelf()
                return
            }
            try {
                checkForeground()
            } catch (e: Exception) {
                Log.e("Push2UnlockMonitor", "Monitoring check failed", e)
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!prefs(this).getBoolean(ENABLED, false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, monitoringNotification())
        } catch (e: Exception) {
            Log.e("Push2UnlockMonitor", "Could not start foreground service", e)
            prefs(this).edit().putBoolean(ENABLED, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        managedNotificationLocked = null
        notificationLanguage = UnlockText.forSystem(this).language
        if (ManagedAppLock.isEnabled(this)) {
            ManagedAppLock.ensureSupportMessage(this)
        }
        handler.removeCallbacks(poll)
        handler.post(poll)
        Log.i("Push2UnlockMonitor", "Native monitoring started")
        return START_STICKY
    }

    private fun monitoringNotification(locked: Boolean = false): Notification {
        val text = UnlockText.forSystem(this)
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, text.monitoringTitle, NotificationManager.IMPORTANCE_LOW
            ))
        }
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        val title = if (locked) "Push2Unlock – ${text.expiredTitle}" else text.monitoringTitle
        val body = if (locked) text.unlockMessage else text.monitoringMessage
        return builder.setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun checkForeground() {
        // Device Owner mode is enforced by Android itself, independent of
        // overlay / usage-access permission and of the foreground activity.
        if (ManagedAppLock.isEnabled(this)) {
            val errors = ManagedAppLock.reconcile(this)
            val locked = prefs(this).getLong(DEADLINE, 0L) <= System.currentTimeMillis()
            val language = UnlockText.forSystem(this).language
            if (managedNotificationLocked != locked || notificationLanguage != language) {
                if (notificationLanguage != language) ManagedAppLock.ensureSupportMessage(this)
                managedNotificationLocked = locked
                notificationLanguage = language
                try {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, monitoringNotification(locked))
                } catch (_: Exception) {
                    Log.w("Push2UnlockMonitor", "Unlock instruction notification unavailable")
                }
            }
            val tick = SystemClock.elapsedRealtime()
            if (tick - lastStatusLog >= 15000L) {
                lastStatusLog = tick
                if (errors.isNotEmpty()) Log.w("Push2UnlockMonitor", "System lock reports a policy error")
                else Log.i("Push2UnlockMonitor", "System lock monitoring active")
            }
            return
        }
        val language = UnlockText.forSystem(this).language
        if (managedNotificationLocked != null || notificationLanguage != language) {
            managedNotificationLocked = null
            notificationLanguage = language
            try {
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, monitoringNotification())
            } catch (_: Exception) {}
        }
        val now = System.currentTimeMillis()
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        if (lastQuery == 0L || now < lastQuery) {
            lastQuery = now - 24 * 60 * 60 * 1000L
            lastResume = 0L
            foregroundPackage = null
        }
        // Keep the most recent foreground package even when no new app-switch
        // event arrives (e.g. while a long YouTube video remains open).
        val events = manager.queryEvents((lastQuery - 5000L).coerceAtLeast(0L), now)
        if (events != null) {
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND &&
                    event.timeStamp >= lastResume && event.packageName != null) {
                    lastResume = event.timeStamp
                    foregroundPackage = event.packageName
                }
            }
        }
        lastQuery = now
        val current = foregroundPackage ?: return
        val config = prefs(this)
        val deadline = config.getLong(DEADLINE, 0L)
        val monitored = config.getStringSet(APPS, emptySet()) ?: emptySet()
        val match = monitored.firstOrNull { matches(current, it) }
        val elapsed = SystemClock.elapsedRealtime()
        if (elapsed - lastStatusLog >= 15000L) {
            lastStatusLog = elapsed
            Log.i("Push2UnlockMonitor", "monitor tick: remainingMillis=${(deadline - now).coerceAtLeast(0L)}, monitoredForeground=${match != null}")
        }
        if (deadline > now || match == null || current == packageName) return
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!power.isInteractive || keyguard.isKeyguardLocked) return
        if (!Settings.canDrawOverlays(this)) {
            Log.w("Push2UnlockMonitor", "Overlay permission missing; cannot enforce")
            return
        }
        if (elapsed - lastLaunch < 2000L) return
        lastLaunch = elapsed
        val appLabel = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(current, 0)).toString()
        } catch (_: Exception) { match }
        config.edit().putString(PENDING, appLabel).apply()
        Log.i("Push2UnlockMonitor", "Time expired: blocking $current")
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
    }

    private fun matches(packageId: String, appName: String): Boolean {
        val pkg = packageId.lowercase(Locale.ROOT)
        val name = appName.trim().lowercase(Locale.ROOT)
        if (name.isEmpty() || pkg == packageName || pkg == "com.android.phone" ||
            pkg.contains("dialer") || pkg.contains("emergency")) return false
        return when (name) {
            "youtube" -> pkg == "com.google.android.youtube"
            "instagram" -> pkg == "com.instagram.android"
            "facebook" -> pkg == "com.facebook.katana" || pkg == "com.facebook.lite"
            "x", "twitter" -> pkg == "com.twitter.android"
            "tiktok" -> pkg.contains("tiktok") || pkg == "com.zhiliaoapp.musically"
            "snapchat" -> pkg == "com.snapchat.android"
            else -> pkg == name || pkg.contains(name)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        running = false
        Log.i("Push2UnlockMonitor", "Native monitoring stopped")
        super.onDestroy()
    }
}
