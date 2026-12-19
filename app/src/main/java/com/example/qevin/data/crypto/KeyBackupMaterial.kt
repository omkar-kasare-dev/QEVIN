package com.example.qevin.data.crypto

import android.util.Log
import java.nio.CharBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.KeySpec
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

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

/**
 * Turns a passphrase into a 256-bit key (PBKDF2-HMAC-SHA256). Slow on purpose:
 * call off the main thread.
 *
 * Uses a faster loop around the standard HMAC-SHA256 only when a one-time
 * self-test proves it gives the same result as the built-in implementation
 * and is actually faster. Otherwise, or on any error, the built-in is used.
 * Never logs passwords, keys or salts.
 */
object BackupKdf {

    private const val TAG = "QEVIN_E2EE"
    private const val HMAC = "HmacSHA256"
    private const val HASH_BYTES = 32
    private const val KEY_BITS = 256
    private const val BENCHMARK_ROUNDS = 10_000

    // password = "password", salt = "salt"; published PBKDF2-HMAC-SHA256 vectors, 32 bytes.
    private val VECTORS = listOf(
        1 to "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b",
        2 to "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43",
        4096 to "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a"
    )

    private val fastPathApproved: Boolean by lazy {
        try {
            selfTest()
        } catch (exception: Exception) {
            Log.w(TAG, "KDF self-test error: ${exception.javaClass.simpleName}")
            false
        }
    }

    fun derive(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val started = System.nanoTime()
        if (isWellFormed(passphrase) && fastPathApproved) {
            try {
                val key = fastDerive(passphrase, salt, iterations)
                logDuration("fast", iterations, started)
                return key
            } catch (exception: Exception) {
                Log.w(TAG, "Fast KDF failed, using built-in: ${exception.javaClass.simpleName}")
            }
        }
        val key = builtInDerive(passphrase, salt, iterations)
        logDuration("built-in", iterations, started)
        return key
    }

    // --------------------------------------------------
    // BUILT-IN (the original implementation, unchanged)
    // --------------------------------------------------

    private fun builtInDerive(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec: KeySpec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            (spec as PBEKeySpec).clearPassword()
        }
    }

    // --------------------------------------------------
    // FAST PATH: PBKDF2, one block (32 bytes), reusing one Mac
    // --------------------------------------------------

    private fun fastDerive(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        require(iterations >= 1) { "Iterations must be positive." }

        val password = utf8(passphrase)
        val u = ByteArray(HASH_BYTES)
        val t = ByteArray(HASH_BYTES)
        var ok = false
        try {
            val mac = Mac.getInstance(HMAC)
            mac.init(SecretKeySpec(password, HMAC))

            // U1 = HMAC(password, salt || INT_32_BE(1))
            mac.update(salt)
            mac.update(byteArrayOf(0, 0, 0, 1))
            mac.doFinal(u, 0)
            u.copyInto(t)

            // Uj = HMAC(password, U(j-1)); result = U1 xor U2 xor ... xor Uc
            for (round in 2..iterations) {
                mac.update(u)
                mac.doFinal(u, 0)
                for (index in 0 until HASH_BYTES) {
                    t[index] = (t[index].toInt() xor u[index].toInt()).toByte()
                }
            }
            ok = true
            return t
        } finally {
            password.fill(0)
            u.fill(0)
            if (!ok) t.fill(0)
        }
    }

    private fun utf8(chars: CharArray): ByteArray {
        val buffer = Charsets.UTF_8.encode(CharBuffer.wrap(chars))
        try {
            return ByteArray(buffer.remaining()).also { buffer.get(it) }
        } finally {
            if (buffer.hasArray()) buffer.array().fill(0)
        }
    }

    /** False when the text has an unpaired surrogate; providers may encode that differently. */
    private fun isWellFormed(chars: CharArray): Boolean {
        var index = 0
        while (index < chars.size) {
            val c = chars[index]
            when {
                Character.isHighSurrogate(c) -> {
                    if (index + 1 >= chars.size || !Character.isLowSurrogate(chars[index + 1])) {
                        return false
                    }
                    index += 2
                }
                Character.isLowSurrogate(c) -> return false
                else -> index++
            }
        }
        return true
    }

    // --------------------------------------------------
    // SELF-TEST (runs once per process, on first use)
    // --------------------------------------------------

    private fun selfTest(): Boolean {
        // 1. Published vectors.
        val vectorPassword = "password".toCharArray()
        val vectorSalt = "salt".toByteArray(Charsets.UTF_8)
        for ((rounds, expected) in VECTORS) {
            val actual = fastDerive(vectorPassword, vectorSalt, rounds)
            val same = toHex(actual) == expected
            actual.fill(0)
            if (!same) {
                Log.w(TAG, "KDF self-test: vector mismatch ($rounds rounds). Using built-in.")
                return false
            }
        }

        // 2. Same answer as the built-in, including non-ASCII and random input.
        val random = SecureRandom()
        val samples = listOf(
            "correct horse battery staple".toCharArray(),
            "p\u00e4ssw\u00f6rd-\u65e5\u672c\u8a9e-\uD83D\uDE00-12".toCharArray(),
            CharArray(24) { ALPHABET[random.nextInt(ALPHABET.length)] }
        )
        for (sample in samples) {
            val sampleSalt = ByteArray(BackupFormat.SALT_BYTES).also { random.nextBytes(it) }
            val fast = fastDerive(sample, sampleSalt, 1_000)
            val builtIn = builtInDerive(sample, sampleSalt, 1_000)
            val same = MessageDigest.isEqual(fast, builtIn)
            fast.fill(0)
            builtIn.fill(0)
            sample.fill(' ')
            if (!same) {
                Log.w(TAG, "KDF self-test: built-in mismatch. Using built-in.")
                return false
            }
        }

        // 3. Only use it if it is actually faster here (both are warm by now).
        val benchPassword = "benchmark-password".toCharArray()
        val benchSalt = ByteArray(BackupFormat.SALT_BYTES)
        val fastStart = System.nanoTime()
        fastDerive(benchPassword, benchSalt, BENCHMARK_ROUNDS).fill(0)
        val fastMs = (System.nanoTime() - fastStart) / 1_000_000
        val builtInStart = System.nanoTime()
        builtInDerive(benchPassword, benchSalt, BENCHMARK_ROUNDS).fill(0)
        val builtInMs = (System.nanoTime() - builtInStart) / 1_000_000

        val approved = fastMs < builtInMs
        Log.i(
            TAG,
            "KDF self-test passed. $BENCHMARK_ROUNDS rounds: fast=${fastMs}ms, " +
                    "built-in=${builtInMs}ms. Using ${if (approved) "fast" else "built-in"}."
        )
        return approved
    }

    private fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun logDuration(path: String, iterations: Int, startedNanos: Long) {
        val ms = (System.nanoTime() - startedNanos) / 1_000_000
        Log.i(TAG, "KDF done: path=$path, rounds=$iterations, ${ms}ms")
    }

    private const val ALPHABET =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
}