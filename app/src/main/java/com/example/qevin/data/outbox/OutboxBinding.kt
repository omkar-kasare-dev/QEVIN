package com.example.qevin.data.outbox

/** What a stored outbox text is authenticated against. */
object OutboxBinding {

    fun of(localId: String, senderUid: String, conversationId: String): String =
        "qevin-outbox-v1|$localId|$senderUid|$conversationId"

    fun of(entity: OutboxMessageEntity): String =
        of(entity.localId, entity.senderUid, entity.conversationId)
}