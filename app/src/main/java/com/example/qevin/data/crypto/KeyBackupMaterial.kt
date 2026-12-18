package com.example.qevin.data.crypto

import com.example.qevin.data.crypto.BackupFormat.ITERATIONS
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

class BackupMaterial(
    val salt: ByteArray,
    val iterations: Int,
    val ciphertext: ByteArray,
    val fingerprint: String
)

sealed interface ImportResult {
    data object Installed : ImportResult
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