package com.example.qevin.data.remote.model

import com.example.qevin.domain.model.EncryptedPayload
import com.example.qevin.domain.model.Message

/** A message as stored: the readable parts plus the encrypted payload, if any. */
data class StoredMessage(
    val message: Message,
    val payload: EncryptedPayload?
)