package com.example.qevin.domain.crypto

import java.io.IOException

/** Transient: this device's key is not ready yet. The outbox retries later. */
class EncryptionNotReadyException(message: String) : IOException(message)

/** Transient: the group's members changed while the message was being sent. */
class MembershipChangedException :
    IOException("The group's members changed while sending.")

/** Permanent: the recipient has not published an encryption key. */
class RecipientKeyMissingException : Exception("The recipient has no encryption key yet.")

/** Permanent: a recipient's published key cannot be used. */
class RecipientKeyInvalidException : Exception("The recipient's encryption key is not usable.")

/** Permanent: some group members have not published an encryption key. */
class MembersWithoutKeysException(val uids: List<String>) :
    Exception("Some people haven't set up encryption yet. Ask them to open QEVIN, then try again.")

/** Permanent: this conversation cannot carry encrypted messages. */
class UnsupportedConversationException :
    Exception("Encrypted messages aren't available in this conversation.")