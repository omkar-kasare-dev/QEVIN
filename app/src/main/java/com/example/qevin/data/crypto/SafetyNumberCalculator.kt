package com.example.qevin.data.crypto

import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.HybridConfig
import java.security.GeneralSecurityException
import java.security.MessageDigest

/** Public data only. Never logs anything. */
object SafetyNumberCalculator {

    /**
     * The raw public key of the PRIMARY key in a serialized public keyset, or
     * null if it cannot be read. Retired keys in the keyset are ignored.
     */
    fun currentKeyBytes(publicKeyset: ByteArray): ByteArray? =
        try {
            HybridConfig.register()
            val handle = TinkProtoKeysetFormat.parseKeysetWithoutSecret(publicKeyset)
            val key = handle.primary.key as? HpkePublicKey
            key?.publicKeyBytes?.toByteArray()
        } catch (exception: GeneralSecurityException) {
            null
        }

    /** 60 digits. Same result on both phones regardless of who is "me". */
    fun combined(uidA: String, keyA: ByteArray, uidB: String, keyB: ByteArray): String {
        val first = digitsFor(uidA, keyA)
        val second = digitsFor(uidB, keyB)
        return if (uidA < uidB) first + second else second + first
    }

    // 30 digits: six groups of five, each from 5 bytes of SHA-512, mod 100000.
    private fun digitsFor(uid: String, keyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-512")
        digest.update("qevin-safety-number-v1|".toByteArray(Charsets.UTF_8))
        digest.update(uid.toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(keyBytes)
        val hash = digest.digest()

        val out = StringBuilder()
        for (group in 0 until 6) {
            var value = 0L
            for (index in 0 until 5) {
                value = (value shl 8) or (hash[group * 5 + index].toLong() and 0xFF)
            }
            out.append((value % 100_000L).toString().padStart(5, '0'))
        }
        return out.toString()
    }
}