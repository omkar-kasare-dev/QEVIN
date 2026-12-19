package com.example.qevin.data.crypto

import android.content.Context
import android.util.Log
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remembers, per user, the key derived from the backup password, so the
 * backup can be updated later without asking for the password. It is
 * encrypted with a Keystore-protected key and stored in the backup-excluded
 * file. The password itself is never stored. Never logs key material.
 */
@Singleton
class BackupUnlockStore @Inject constructor(
    @ApplicationContext private val context: Context
) {

    sealed interface LoadResult {
        data object None : LoadResult
        data object Unreadable : LoadResult
        class Found(val unlock: BackupUnlock) : LoadResult
    }

    private val lock = Any()

    @Volatile
    private var aead: Aead? = null

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    }

    fun isEnabled(uid: String): Boolean = prefs.contains(entry(uid))

    /** Stores a copy. The caller still owns (and wipes) [unlock]. */
    fun save(uid: String, unlock: BackupUnlock) {
        val plain = pack(unlock)
        try {
            val sealed = loadAead().encrypt(plain, aad(uid))
            val stored = prefs.edit()
                .putString(entry(uid), Base64.getEncoder().encodeToString(sealed))
                .commit()
            check(stored) { "Could not store the backup unlock." }
        } finally {
            plain.fill(0)
        }
    }

    /** The caller must wipe the returned unlock. */
    fun load(uid: String): LoadResult {
        val stored = prefs.getString(entry(uid), null) ?: return LoadResult.None
        return try {
            val plain = loadAead().decrypt(Base64.getDecoder().decode(stored), aad(uid))
            try {
                LoadResult.Found(unpack(plain))
            } finally {
                plain.fill(0)
            }
        } catch (exception: Exception) {
            Log.w(TAG, "Backup unlock unreadable: ${exception.javaClass.simpleName}")
            LoadResult.Unreadable
        }
    }

    fun clear(uid: String) {
        prefs.edit().remove(entry(uid)).commit()
    }

    private fun pack(unlock: BackupUnlock): ByteArray {
        val buffer = ByteBuffer.allocate(1 + 4 + 1 + unlock.salt.size + 1 + unlock.key.size)
        buffer.put(FORMAT_VERSION.toByte())
        buffer.putInt(unlock.iterations)
        buffer.put(unlock.salt.size.toByte())
        buffer.put(unlock.salt)
        buffer.put(unlock.key.size.toByte())
        buffer.put(unlock.key)
        return buffer.array()
    }

    private fun unpack(bytes: ByteArray): BackupUnlock {
        val buffer = ByteBuffer.wrap(bytes)
        require(buffer.get().toInt() == FORMAT_VERSION) { "Unknown format." }
        val iterations = buffer.getInt()
        val salt = ByteArray(buffer.get().toInt() and 0xFF).also { buffer.get(it) }
        val key = ByteArray(buffer.get().toInt() and 0xFF).also { buffer.get(it) }
        return BackupUnlock(salt, iterations, key)
    }

    private fun loadAead(): Aead {
        aead?.let { return it }
        synchronized(lock) {
            aead?.let { return it }
            AeadConfig.register()
            val handle = AndroidKeysetManager.Builder()
                .withSharedPref(context, KEYSET_NAME, PREFS_FILE)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri(MASTER_KEY_URI)
                .build()
                .keysetHandle
            return handle
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
                .also { aead = it }
        }
    }

    private fun entry(uid: String) = "backup_unlock_$uid"

    private fun aad(uid: String): ByteArray =
        "qevin-backup-unlock-v1|$uid".toByteArray(Charsets.UTF_8)

    private companion object {
        const val TAG = "QEVIN_E2EE"
        const val FORMAT_VERSION = 1
        const val KEYSET_NAME = "backup_unlock_keyset"

        // Same backup-excluded file and master key as the other key storage.
        const val PREFS_FILE = "qevin_e2ee_keys"
        const val MASTER_KEY_URI = "android-keystore://qevin_e2ee_master_v1"
    }
}