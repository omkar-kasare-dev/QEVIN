package com.example.qevin.domain.crypto

import java.io.IOException

/** Transient: this device's key is not ready yet. The outbox retries later. */
class EncryptionNotReadyException(message: String) : IOException(message)

/** Permanent: the recipient has not published an encryption key. */
class RecipientKeyMissingException : Exception("The recipient has no encryption key yet.")

/** Permanent: the recipient's published key cannot be used. */
class RecipientKeyInvalidException : Exception("The recipient's encryption key is not usable.")

/** Permanent: encrypted messages are only supported in direct chats for now. */
class UnsupportedConversationException :
    Exception("Encrypted messages are only supported in direct chats.")