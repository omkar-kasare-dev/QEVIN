package com.example.qevin.data.crypto
/*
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
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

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

    fun load(uid: String): LoadResult {
        registered
        val name = keysetName(uid)
        if (!prefs.contains(name)) return LoadResult.Missing

        repeat(LOAD_ATTEMPTS) { attempt ->
            try {
                return LoadResult.Found(publicKeyOf(open(name, allowCreate = false)))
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

    /** Creates a keyset. Fails if one already exists: delete it first, explicitly. */
    fun generate(uid: String): LocalPublicKey {
        registered
        val name = keysetName(uid)
        check(!prefs.contains(name)) { "A local keyset already exists." }

        val handle = open(name, allowCreate = true)
        try {
            selfTest(handle)
        } catch (exception: Exception) {
            delete(uid)
            throw exception
        }
        return publicKeyOf(handle)
    }

    fun delete(uid: String) {
        prefs.edit().remove(keysetName(uid)).commit()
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
    }
}

 */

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
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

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
    }
}