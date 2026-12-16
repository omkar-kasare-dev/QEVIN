package com.example.qevin.data.crypto

import android.content.Context
import android.util.Log
import com.example.qevin.domain.crypto.LocalTextProtector
import com.example.qevin.domain.crypto.LocalTextResult
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AES-256-GCM with a key that is itself protected by the Android Keystore.
 * Stored form: "e1:" + base64(ciphertext). A value without the prefix is a
 * pre-E3 plaintext row and is returned as is (and re-protected at startup).
 * Never logs text, keys or ciphertext.
 */
@Singleton
class TinkLocalTextProtector @Inject constructor(
    @ApplicationContext private val context: Context
) : LocalTextProtector {

    private val lock = Any()

    @Volatile
    private var aead: Aead? = null

    override suspend fun protect(text: String, binding: String): String =
        withContext(Dispatchers.IO) {
            val sealed = loadAead().encrypt(
                text.toByteArray(Charsets.UTF_8),
                binding.toByteArray(Charsets.UTF_8)
            )
            PREFIX + Base64.getEncoder().encodeToString(sealed)
        }

    override suspend fun reveal(stored: String, binding: String): LocalTextResult =
        withContext(Dispatchers.IO) {
            // Pre-E3 row.
            if (!stored.startsWith(PREFIX)) {
                return@withContext LocalTextResult.Revealed(stored)
            }

            val primitive = try {
                loadAead()
            } catch (exception: GeneralSecurityException) {
                Log.w(TAG, "Local key unavailable: ${exception.javaClass.simpleName}")
                return@withContext LocalTextResult.Unavailable
            } catch (exception: IOException) {
                Log.w(TAG, "Local key unavailable: ${exception.javaClass.simpleName}")
                return@withContext LocalTextResult.Unavailable
            }

            try {
                val plain = primitive.decrypt(
                    Base64.getDecoder().decode(stored.removePrefix(PREFIX)),
                    binding.toByteArray(Charsets.UTF_8)
                )
                LocalTextResult.Revealed(String(plain, Charsets.UTF_8))
            } catch (exception: GeneralSecurityException) {
                LocalTextResult.Unrecoverable
            } catch (exception: IllegalArgumentException) {
                LocalTextResult.Unrecoverable
            }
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

    private companion object {
        const val TAG = "QEVIN_OUTBOX"
        const val PREFIX = "e1:"
        const val KEYSET_NAME = "outbox_text_keyset"

        // Must match TinkKeysetStore: same backup-excluded file, same master key.
        const val PREFS_FILE = "qevin_e2ee_keys"
        const val MASTER_KEY_URI = "android-keystore://qevin_e2ee_master_v1"
    }
}