package edu.rit.campus.app.data

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** A local settings lock, not device management or authentication to the AGX. No default PIN. */
class AdminAccess(context: Context) {
    private val prefs = context.getSharedPreferences("campus-admin", Context.MODE_PRIVATE)
    val configured: Boolean get() = prefs.contains("pinHash")
    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    fun setInitialPin(pin: String) {
        check(!configured)
        require(pin.matches(Regex("[0-9]{5,12}"))) { "Use 5–12 digits." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        check(prefs.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pinHash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP)).commit()) { "Could not save PIN." }
    }
    fun unlock(pin: String): Boolean {
        require(configured) { "Set up an admin PIN first." }
        require(System.currentTimeMillis() >= prefs.getLong("lockedUntil", 0)) { "Too many attempts. Wait one minute and try again." }
        require(pin.length <= 12) { "Use your 5–12 digit PIN." }
        val expected = Base64.decode(prefs.getString("pinHash", ""), Base64.NO_WRAP)
        val salt = Base64.decode(prefs.getString("salt", ""), Base64.NO_WRAP)
        val match = MessageDigest.isEqual(expected, hash(pin, salt))
        val failures = if (match) 0 else prefs.getInt("failures", 0) + 1
        prefs.edit().putInt("failures", if (failures >= 5) 0 else failures)
            .putLong("lockedUntil", if (failures >= 5) System.currentTimeMillis() + 60_000 else 0).commit()
        return match
    }
}
