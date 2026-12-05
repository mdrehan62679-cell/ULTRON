package com.example.license

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * ULTRON licensing: free for the owner, ₹149 (UPI) for everyone else.
 * Each phone shows a Device ID; the owner turns it into an unlock code in the
 * Owner panel after checking the UPI payment. Works fully offline.
 * KEEP THE GITHUB REPO PRIVATE — the secret below signs every unlock code.
 */
object License {
    const val OWNER_UPI_ID = "7975237687@ptyes"
    const val PRICE_INR = 149
    private const val SECRET = "5e39b9d48fce4224367cfe3a67af56645e42d275bca046ed"
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val PREFS = "ultron_license"

    private fun hmac(message: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SECRET.toByteArray(), "HmacSHA256"))
        return mac.doFinal(message.toByteArray())
    }

    private fun encode(bytes: ByteArray, length: Int): String =
        (0 until length).map { ALPHABET[(bytes[it].toInt() and 0xFF) % 32] }.joinToString("")

    private fun group(code: String) = code.chunked(4).joinToString("-")

    private fun normalize(code: String) = code.uppercase().filter { it in ALPHABET }

    @SuppressLint("HardwareIds")
    fun deviceId(context: Context): String {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        val digest = MessageDigest.getInstance("SHA-256").digest(("ultron:" + raw).toByteArray())
        return group(encode(digest, 8))
    }

    /** Unlock code for a buyer's Device ID (owner panel). */
    fun unlockCodeFor(deviceId: String): String = group(encode(hmac("UNLOCK:" + normalize(deviceId)), 12))

    private val ownerCode: String get() = group(encode(hmac("OWNER-MASTER"), 12))

    fun isOwner(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("owner", false)

    fun isUnlocked(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("owner", false)) return true
        val saved = prefs.getString("code", null) ?: return false
        return normalize(saved) == normalize(unlockCodeFor(deviceId(context)))
    }

    /** Returns "owner", "unlocked" or null when the code is wrong. */
    fun redeem(context: Context, code: String): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val c = normalize(code)
        return when (c) {
            normalize(ownerCode) -> { prefs.edit().putBoolean("owner", true).apply(); "owner" }
            normalize(unlockCodeFor(deviceId(context))) -> { prefs.edit().putString("code", c).apply(); "unlocked" }
            else -> null
        }
    }

    fun upiLink(context: Context): String =
        "upi://pay?pa=$OWNER_UPI_ID&pn=ULTRON%20AI&am=$PRICE_INR.00&cu=INR&tn=ULTRON%20unlock%20${deviceId(context).replace("-", "")}"
}
