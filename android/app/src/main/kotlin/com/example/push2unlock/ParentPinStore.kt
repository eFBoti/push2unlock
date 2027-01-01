package com.example.push2unlock

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The PIN is never stored in clear text or logged. Verification is rate-limited. */
object ParentPinStore {
    private const val PREFS = "push2unlock_parent_pin"
    private const val ITERATIONS = 120000
    private const val MAX_ATTEMPTS = 5
    private const val LOCK_MILLIS = 60000L
    private var pauseGrantUntil = 0L
    private var deviceGrantUntil = 0L

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hasPin(context: Context): Boolean {
        val p = prefs(context)
        return p.contains("hash") || p.contains("salt")
    }

    private fun valid(pin: String?): Boolean = pin != null && pin.matches(Regex("[0-9]{6}"))
    private fun result(ok: Boolean, retryAfter: Long = 0L, reason: String = ""): Map<String, Any> =
        mapOf("ok" to ok, "retryAfter" to retryAfter, "reason" to reason)

    private fun derive(pin: String, salt: ByteArray, algorithm: String): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun save(context: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val algorithm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            "PBKDF2WithHmacSHA256" else "PBKDF2WithHmacSHA1"
        val hash = derive(pin, salt, algorithm)
        if (!prefs(context).edit()
                .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("hash", Base64.encodeToString(hash, Base64.NO_WRAP))
                .putString("algorithm", algorithm)
                .remove("failures").remove("lockUntil").commit()) {
            throw IllegalStateException("PIN could not be saved")
        }
    }

    @Synchronized fun create(context: Context, pin: String?, purpose: String?): Map<String, Any> {
        if (hasPin(context)) return result(false, reason = "already_set")
        if (!valid(pin)) return result(false, reason = "invalid")
        save(context, pin!!)
        grantPurpose(purpose)
        return result(true)
    }

    @Synchronized fun verify(context: Context, pin: String?, purpose: String?): Map<String, Any> {
        val p = prefs(context)
        if (!hasPin(context)) return result(false, reason = "not_set")
        val now = System.currentTimeMillis()
        val until = p.getLong("lockUntil", 0L)
        if (until > now) return result(false, (until - now + 999L) / 1000L, "locked")
        if (until != 0L) p.edit().remove("lockUntil").remove("failures").apply()
        val expected = p.getString("hash", null)
        val salt = p.getString("salt", null)
        val algorithm = p.getString("algorithm", null)
        val ok = if (valid(pin) && expected != null && salt != null && algorithm != null) {
            MessageDigest.isEqual(
                Base64.decode(expected, Base64.NO_WRAP),
                derive(pin!!, Base64.decode(salt, Base64.NO_WRAP), algorithm)
            )
        } else false
        if (ok) {
            p.edit().remove("failures").remove("lockUntil").apply()
            grantPurpose(purpose)
            return result(true)
        }
        val failures = p.getInt("failures", 0) + 1
        if (failures >= MAX_ATTEMPTS) {
            p.edit().putInt("failures", failures).putLong("lockUntil", now + LOCK_MILLIS).commit()
            return result(false, LOCK_MILLIS / 1000L, "locked")
        }
        p.edit().putInt("failures", failures).apply()
        return result(false, reason = "wrong_pin")
    }

    @Synchronized fun change(context: Context, oldPin: String?, newPin: String?): Map<String, Any> {
        if (!valid(newPin)) return result(false, reason = "invalid")
        val checked = verify(context, oldPin, null)
        if (checked["ok"] != true) return checked
        save(context, newPin!!)
        pauseGrantUntil = 0L
        deviceGrantUntil = 0L
        return result(true)
    }

    private fun grantPurpose(purpose: String?) {
        val until = SystemClock.elapsedRealtime() + 30000L
        when (purpose) {
            "pause" -> pauseGrantUntil = until
            "device_protection" -> deviceGrantUntil = until
        }
    }

    @Synchronized fun consumeDeviceProtectionGrant(): Boolean {
        val ok = deviceGrantUntil > SystemClock.elapsedRealtime()
        deviceGrantUntil = 0L
        return ok
    }

    @Synchronized fun consumePauseGrant(): Boolean {
        val ok = pauseGrantUntil > SystemClock.elapsedRealtime()
        pauseGrantUntil = 0L
        return ok
    }
}
