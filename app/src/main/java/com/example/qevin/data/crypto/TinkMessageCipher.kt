package com.example.qevin.data.crypto

import com.example.qevin.data.crypto.TinkKeysetStore.LoadResult
import com.example.qevin.domain.crypto.DecryptFailure
import com.example.qevin.domain.crypto.DecryptResult
import com.example.qevin.domain.crypto.EncryptionNotReadyException
import com.example.qevin.domain.crypto.MessageCipher
import com.example.qevin.domain.crypto.MessageContext
import com.example.qevin.domain.crypto.RecipientKey
import com.example.qevin.domain.crypto.RecipientKeyInvalidException
import com.example.qevin.domain.model.EncryptedPayload
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One random AES-256-GCM key per message; that key is wrapped per user with
 * HPKE. The conversation, message and sender IDs are bound into both layers.
 * Never logs plaintext, keys or ciphertext.
 */
@Singleton
class TinkMessageCipher @Inject constructor(
    private val keyStore: TinkKeysetStore,
    private val keyRepository: EncryptionKeyRepository
) : MessageCipher {

    override suspend fun encrypt(
        context: MessageContext,
        plaintext: String,
        recipients: Map<String, RecipientKey>
    ): EncryptedPayload {
        // Settles Idle/Failed states. Returns at once when already settled.
        keyRepository.ensureKeys(context.senderUid)
        if (keyRepository.status.value !is KeyStatus.Ready) {
            throw EncryptionNotReadyException("Encryption is not ready on this device.")
        }

        return withContext(Dispatchers.IO) {
            val own = (keyStore.load(context.senderUid) as? LoadResult.Found)?.key
                ?: throw EncryptionNotReadyException("This device has no encryption key.")

            val targets = LinkedHashMap<String, ByteArray>()
            targets[context.senderUid] = own.bytes
            recipients.forEach { (uid, key) ->
                require(uid != context.senderUid) { "Recipient must differ from the sender." }
                targets[uid] = key.publicKeyset
            }

            val messageKey = Random.randBytes(MESSAGE_KEY_BYTES)
            try {
                val ciphertext = AesGcmJce(messageKey)
                    .encrypt(plaintext.toByteArray(Charsets.UTF_8), aad(context))

                val wraps = targets.mapValues { (uid, publicKeyset) ->
                    KeyFingerprint.encode(wrap(context, uid, publicKeyset, messageKey))
                }

                EncryptedPayload(
                    version = EncryptedPayload.VERSION,
                    algorithm = EncryptedPayload.ALGORITHM,
                    ciphertext = KeyFingerprint.encode(ciphertext),
                    wraps = wraps
                )
            } finally {
                messageKey.fill(0)
            }
        }
    }

    override suspend fun decrypt(
        context: MessageContext,
        myUid: String,
        payload: EncryptedPayload
    ): DecryptResult = withContext(Dispatchers.Default) {
        decryptBlocking(context, myUid, payload)
    }

    private fun decryptBlocking(
        context: MessageContext,
        myUid: String,
        payload: EncryptedPayload
    ): DecryptResult {
        if (payload.version != EncryptedPayload.VERSION ||
            payload.algorithm != EncryptedPayload.ALGORITHM
        ) {
            return DecryptResult.Failure(DecryptFailure.UNSUPPORTED_FORMAT)
        }
        val wrapped = payload.wraps[myUid]
            ?: return DecryptResult.Failure(DecryptFailure.NO_KEY_FOR_THIS_USER)

        return try {
            val messageKey = keyStore.hybridDecrypt(myUid)
                .decrypt(Base64.getDecoder().decode(wrapped), wrapInfo(context, myUid))
            try {
                val plain = AesGcmJce(messageKey).decrypt(
                    Base64.getDecoder().decode(payload.ciphertext),
                    aad(context)
                )
                DecryptResult.Success(String(plain, Charsets.UTF_8))
            } finally {
                messageKey.fill(0)
            }
        } catch (exception: Exception) {
            // Wrong key, tampering, bad base64 or an unreadable keyset.
            DecryptResult.Failure(DecryptFailure.FAILED)
        }
    }

    private fun wrap(
        context: MessageContext,
        uid: String,
        publicKeyset: ByteArray,
        messageKey: ByteArray
    ): ByteArray {
        val encrypter = try {
            TinkProtoKeysetFormat.parseKeysetWithoutSecret(publicKeyset)
                .getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java)
        } catch (exception: java.security.GeneralSecurityException) {
            throw RecipientKeyInvalidException()
        }
        return encrypter.encrypt(messageKey, wrapInfo(context, uid))
    }

    private fun aad(c: MessageContext): ByteArray =
        "qevin-e2ee-v1|msg|${c.conversationId}|${c.messageId}|${c.senderUid}"
            .toByteArray(Charsets.UTF_8)

    private fun wrapInfo(c: MessageContext, uid: String): ByteArray =
        "qevin-e2ee-v1|wrap|${c.conversationId}|${c.messageId}|${c.senderUid}|$uid"
            .toByteArray(Charsets.UTF_8)

    private companion object {
        const val MESSAGE_KEY_BYTES = 32
    }
}