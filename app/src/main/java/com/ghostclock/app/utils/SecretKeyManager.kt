package com.ghostclock.app.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.util.UUID

/**
 * Secure key store backed by EncryptedSharedPreferences.
 * All chat identity and pairing data lives here.
 */
class SecretKeyManager private constructor(context: Context) {

    companion object {
        private const val PREFS_FILE = "gc_secure_v1"

        /** ← The secret trigger time in 24-h HH:MM format. Default: 08:04 */
        const val DEFAULT_SECRET_TIME = "08:04"
        private const val KEY_SECRET_TIME = "secret_time"

        private const val KEY_MY_UID       = "my_uid"
        private const val KEY_PARTNER_UID  = "partner_uid"
        private const val KEY_CHANNEL_ID   = "channel_id"
        private const val KEY_IS_PAIRED    = "is_paired"

        @Volatile
        private var INSTANCE: SecretKeyManager? = null

        fun getInstance(context: Context): SecretKeyManager =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: SecretKeyManager(context.applicationContext).also { INSTANCE = it }
            }

        /**
         * Derives the shared channel ID from two UIDs.
         * Deterministic: same result regardless of who calls it.
         * Exposed statically so ChatRepository and ChatSetupFragment can use it.
         */
        fun deriveChannelId(uidA: String, uidB: String): String {
            val combined = listOf(uidA, uidB).sorted().joinToString(":")
            val bytes    = java.security.MessageDigest.getInstance("SHA-256")
                .digest(combined.toByteArray())
            return bytes.joinToString("") { "%02x".format(it) }.take(32)
        }
    }

    private val prefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            // Very rare fallback (e.g., key rotation on factory reset)
            context.getSharedPreferences("${PREFS_FILE}_fb", Context.MODE_PRIVATE)
        }
    }

    // ── Secret time ──────────────────────────────────────────────────────────

    fun getSecretTime(): String =
        prefs.getString(KEY_SECRET_TIME, DEFAULT_SECRET_TIME) ?: DEFAULT_SECRET_TIME

    /** Returns true if the hour/minute picked by the user matches the secret trigger. */
    fun isSecretTime(hour: Int, minute: Int): Boolean {
        val picked = "%02d:%02d".format(hour, minute)
        return picked == getSecretTime()
    }

    // ── Identity ─────────────────────────────────────────────────────────────

    fun getMyUid(): String {
        return prefs.getString(KEY_MY_UID, null) ?: run {
            // Generate a 16-char alphanumeric key on first run
            val uid = UUID.randomUUID().toString()
                .replace("-", "")
                .take(16)
                .uppercase()
            prefs.edit().putString(KEY_MY_UID, uid).apply()
            uid
        }
    }

    fun getPartnerUid(): String? = prefs.getString(KEY_PARTNER_UID, null)

    fun setPartnerUid(uid: String) {
        prefs.edit().putString(KEY_PARTNER_UID, uid).apply()
        generateChannelId()
    }

    // ── Channel ───────────────────────────────────────────────────────────────

    fun getChannelId(): String? = prefs.getString(KEY_CHANNEL_ID, null)

    private fun generateChannelId() {
        val myUid      = getMyUid()
        val partnerUid = getPartnerUid() ?: return
        // Deterministic: same channel regardless of who initiates
        val combined   = listOf(myUid, partnerUid).sorted().joinToString(":")
        val channelId  = sha256(combined).take(32)
        prefs.edit().putString(KEY_CHANNEL_ID, channelId).apply()
    }

    // ── Pairing state ─────────────────────────────────────────────────────────

    fun isPaired(): Boolean = prefs.getBoolean(KEY_IS_PAIRED, false)

    fun setPaired(paired: Boolean) {
        prefs.edit().putBoolean(KEY_IS_PAIRED, paired).apply()
    }

    /** Clears partner + channel data so the user can re-enter a key. */
    fun clearPairing() {
        prefs.edit()
            .remove(KEY_PARTNER_UID)
            .remove(KEY_CHANNEL_ID)
            .putBoolean(KEY_IS_PAIRED, false)
            .apply()
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
