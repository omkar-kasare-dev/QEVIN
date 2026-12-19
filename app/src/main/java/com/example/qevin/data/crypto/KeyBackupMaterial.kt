package com.example.qevin.data.crypto

import java.security.spec.KeySpec
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object BackupFormat {
    const val VERSION = 1L
    const val KDF = "pbkdf2-hmac-sha256"
    const val ITERATIONS = 600_000
    const val MIN_ITERATIONS = 300_000
    const val MAX_ITERATIONS = 5_000_000
    const val SALT_BYTES = 16
}

/** What is needed to update a backup later without the password. Call [wipe] when done. */
class BackupUnlock(val salt: ByteArray, val iterations: Int, val key: ByteArray) {
    fun wipe() {
        key.fill(0)
    }
}

/** An encrypted backup ready to upload. It owns [key]: call [wipe] when done. */
class BackupMaterial(
    val salt: ByteArray,
    val iterations: Int,
    val ciphertext: ByteArray,
    val fingerprint: String,
    val key: ByteArray
) {
    fun toUnlock() = BackupUnlock(salt, iterations, key)

    fun wipe() {
        key.fill(0)
    }
}

sealed interface ImportResult {
    /** The caller must wipe [unlock] when done. */
    class Installed(val unlock: BackupUnlock) : ImportResult
    data object WrongPassphrase : ImportResult
}

/** Turns a passphrase into a 256-bit key. Slow on purpose: call off the main thread. */
object BackupKdf {
    fun derive(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec: KeySpec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            (spec as PBEKeySpec).clearPassword()
        }
    }
}