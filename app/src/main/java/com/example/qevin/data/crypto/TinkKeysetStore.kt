package com.example.qevin.data.crypto

import android.content.Context
import android.util.Log
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.proto.KeyTemplate
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.google.crypto.tink.integration.android.SharedPrefKeysetWriter
import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Random
object KeyFingerprint {
    fun of(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** Null when [value] is not valid base64. */
    fun ofBase64(value: String): String? =
        try {
            of(Base64.getDecoder().decode(value))
        } catch (exception: IllegalArgumentException) {
            null
        }

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
}

/** The public half of a key pair, as a serialized Tink keyset without secrets. */
class LocalPublicKey(val bytes: ByteArray) {
    val base64: String get() = KeyFingerprint.encode(bytes)
    val fingerprint: String get() = KeyFingerprint.of(bytes)
}

/**
 * Stores one Tink HPKE private keyset per user. The keyset is encrypted with
 * an AES key held in the Android Keystore and written to a SharedPreferences
 * file that is excluded from backup. All methods block: call them off the
 * main thread. Never logs key material.
 */
@Singleton
class TinkKeysetStore @Inject constructor(
    @ApplicationContext private val context: Context
) {

    sealed interface LoadResult {
        data object Missing : LoadResult
        data object Unreadable : LoadResult
        class Found(val key: LocalPublicKey) : LoadResult
    }

    private val registered by lazy {
        AeadConfig.register()
        HybridConfig.register()
    }

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    }

    // In-memory only. Cleared whenever a keyset is deleted or generated.
    private val publicKeys = ConcurrentHashMap<String, LocalPublicKey>()
    private val decrypters = ConcurrentHashMap<String, HybridDecrypt>()

    fun load(uid: String): LoadResult {
        registered
        val name = keysetName(uid)
        if (!prefs.contains(name)) return LoadResult.Missing
        publicKeys[uid]?.let { return LoadResult.Found(it) }

        repeat(LOAD_ATTEMPTS) { attempt ->
            try {
                val key = publicKeyOf(open(name, allowCreate = false))
                publicKeys[uid] = key
                return LoadResult.Found(key)
            } catch (exception: GeneralSecurityException) {
                Log.w(TAG, "Keyset load failed: ${exception.javaClass.simpleName}")
            } catch (exception: IOException) {
                Log.w(TAG, "Keyset load failed: ${exception.javaClass.simpleName}")
            }
            // The Keystore can be briefly unavailable; try once more.
            if (attempt < LOAD_ATTEMPTS - 1) Thread.sleep(RETRY_DELAY_MS)
        }
        return LoadResult.Unreadable
    }

    /** The private-key primitive for opening wrapped message keys. Cached. */
    fun hybridDecrypt(uid: String): HybridDecrypt {
        decrypters[uid]?.let { return it }
        registered
        val name = keysetName(uid)
        check(prefs.contains(name)) { "No local keyset." }
        val primitive = open(name, allowCreate = false)
            .getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)
        decrypters[uid] = primitive
        return primitive
    }

    /** Creates a keyset. Fails if one already exists: delete it first, explicitly. */
    fun generate(uid: String): LocalPublicKey {
        registered
        val name = keysetName(uid)
        check(!prefs.contains(name)) { "A local keyset already exists." }
        forget(uid)

        val handle = open(name, allowCreate = true)
        try {
            selfTest(handle)
        } catch (exception: Exception) {
            delete(uid)
            throw exception
        }
        return publicKeyOf(handle).also { publicKeys[uid] = it }
    }

    /**
     * Makes a new key the primary one. If the existing keyset can still be
     * opened and has room, the old private keys are KEPT, so earlier messages
     * stay readable. Otherwise a fresh keyset replaces it (old messages become
     * unreadable). Call only after explicit user confirmation.
     */
    fun reset(uid: String): LocalPublicKey {
        registered
        val name = keysetName(uid)

        if (prefs.contains(name)) {
            try {
                forget(uid)
                val manager = AndroidKeysetManager.Builder()
                    .withSharedPref(context, name, PREFS_FILE)
                    .withMasterKeyUri(MASTER_KEY_URI)
                    .build()

                if (manager.keysetHandle.size() < MAX_KEYS) {
                    manager.rotate(KeyTemplates.get(KEY_TEMPLATE) as KeyTemplate?)
                    return publicKeyOf(manager.keysetHandle).also { publicKeys[uid] = it }
                }
            } catch (exception: GeneralSecurityException) {
                Log.w(TAG, "Key rotation failed: ${exception.javaClass.simpleName}")
            } catch (exception: IOException) {
                Log.w(TAG, "Key rotation failed: ${exception.javaClass.simpleName}")
            }
        }

        // Missing, unreadable or full: start fresh.
        delete(uid)
        return generate(uid)
    }

    /** Encrypts the whole local keyset (retired keys included) under [passphrase]. */
    /**
     * Encrypts the whole local keyset (retired keys included) under [passphrase].
     * The caller must wipe the returned material.
     */
    fun exportBackup(uid: String, passphrase: CharArray): BackupMaterial {
        registered
        check(prefs.contains(keysetName(uid))) { "No local keyset." }
        val salt = Random.randBytes(BackupFormat.SALT_BYTES)
        val key = BackupKdf.derive(passphrase, salt, BackupFormat.ITERATIONS)
        return sealKeyset(uid, salt, BackupFormat.ITERATIONS, key)
    }

    /**
     * Same, with a key derived earlier: no password and no slow step. Works on
     * copies, so [unlock] stays usable. The caller must wipe the returned material.
     */
    fun exportBackupWithKey(uid: String, unlock: BackupUnlock): BackupMaterial {
        registered
        return sealKeyset(uid, unlock.salt.copyOf(), unlock.iterations, unlock.key.copyOf())
    }

    // Takes ownership of [key]: wiped on failure, handed to the result on success.
    private fun sealKeyset(
        uid: String,
        salt: ByteArray,
        iterations: Int,
        key: ByteArray
    ): BackupMaterial {
        try {
            val name = keysetName(uid)
            check(prefs.contains(name)) { "No local keyset." }
            val handle = open(name, allowCreate = false)
            val aad = backupAad(uid)
            val sealed = TinkProtoKeysetFormat.serializeEncryptedKeyset(handle, AesGcmJce(key), aad)
            val fingerprint = publicKeyOf(handle).fingerprint

            // Proves the backup opens before anything is uploaded.
            val reopened = TinkProtoKeysetFormat.parseEncryptedKeyset(sealed, AesGcmJce(key), aad)
            check(publicKeyOf(reopened).fingerprint == fingerprint) {
                "Backup verification failed."
            }

            return BackupMaterial(salt, iterations, sealed, fingerprint, key)
        } catch (exception: Exception) {
            key.fill(0)
            throw exception
        }
    }

    /**
     * Opens a backup and installs it as this user's local keyset, replacing
     * whatever (unusable) keyset is there. A wrong passphrase or damaged
     * backup returns [ImportResult.WrongPassphrase] and changes nothing. On
     * success the caller must wipe the returned unlock.
     */
    fun importBackup(
        uid: String,
        salt: ByteArray,
        iterations: Int,
        ciphertext: ByteArray,
        passphrase: CharArray
    ): ImportResult {
        registered
        val key = BackupKdf.derive(passphrase, salt, iterations)
        try {
            val handle = try {
                TinkProtoKeysetFormat.parseEncryptedKeyset(ciphertext, AesGcmJce(key), backupAad(uid))
            } catch (exception: GeneralSecurityException) {
                key.fill(0)
                return ImportResult.WrongPassphrase
            }

            selfTest(handle) // throws if the keyset cannot be used
            install(uid, handle)
            return ImportResult.Installed(BackupUnlock(salt.copyOf(), iterations, key))
        } catch (exception: Exception) {
            key.fill(0)
            throw exception
        }
    }

    private fun install(uid: String, handle: KeysetHandle) {
        val name = keysetName(uid)
        forget(uid)

        // Makes sure the Keystore master key exists without ever replacing an
        // existing one: AndroidKeysetManager only creates a missing key. The
        // throwaway keyset it writes is removed again straight away.
        AndroidKeysetManager.Builder()
            .withSharedPref(context, MASTER_PROBE_NAME, PREFS_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
        prefs.edit().remove(MASTER_PROBE_NAME).commit()

        val masterAead = AndroidKeystoreKmsClient().getAead(MASTER_KEY_URI)

        prefs.edit().remove(name).commit()
        handle.write(SharedPrefKeysetWriter(context, name, PREFS_FILE), masterAead)

        // It must read back before success is reported.
        publicKeyOf(open(name, allowCreate = false))
    }

    private fun backupAad(uid: String): ByteArray =
        "qevin-e2ee-backup-v1|$uid".toByteArray(Charsets.UTF_8)

    fun delete(uid: String) {
        forget(uid)
        prefs.edit().remove(keysetName(uid)).commit()
    }

    private fun forget(uid: String) {
        publicKeys.remove(uid)
        decrypters.remove(uid)
    }

    private fun open(name: String, allowCreate: Boolean): KeysetHandle {
        val builder = AndroidKeysetManager.Builder()
            .withSharedPref(context, name, PREFS_FILE)
            .withMasterKeyUri(MASTER_KEY_URI)
        // The template is what permits generating a keyset. Only set it for an
        // explicit create, never when loading.
        if (allowCreate) builder.withKeyTemplate(KeyTemplates.get(KEY_TEMPLATE))
        return builder.build().keysetHandle
    }

    private fun publicKeyOf(handle: KeysetHandle): LocalPublicKey =
        LocalPublicKey(
            TinkProtoKeysetFormat.serializeKeysetWithoutSecret(handle.publicKeysetHandle)
        )

    /** Proves HPKE works on this device before the key is published. */
    private fun selfTest(handle: KeysetHandle) {
        val encrypt = handle.publicKeysetHandle
            .getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java)
        val decrypt = handle
            .getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)
        val probe = "qevin-selftest".toByteArray()
        val info = "qevin-e2ee-selftest-v1".toByteArray()
        check(decrypt.decrypt(encrypt.encrypt(probe, info), info).contentEquals(probe)) {
            "Key self-test failed."
        }
    }

    private fun keysetName(uid: String) = "keyset_$uid"

    private companion object {
        const val TAG = "QEVIN_E2EE"
        const val PREFS_FILE = "qevin_e2ee_keys" // file: qevin_e2ee_keys.xml
        const val MASTER_KEY_URI = "android-keystore://qevin_e2ee_master_v1"
        const val KEY_TEMPLATE = "DHKEM_X25519_HKDF_SHA256_HKDF_SHA256_AES_128_GCM"
        const val LOAD_ATTEMPTS = 2
        const val RETRY_DELAY_MS = 300L
        const val MAX_KEYS = 16

        const val MASTER_PROBE_NAME = "master_key_probe"
    }
}