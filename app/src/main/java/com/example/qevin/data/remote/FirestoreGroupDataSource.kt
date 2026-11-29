package com.example.qevin.data.remote

import com.example.qevin.data.remote.model.ConversationDocument
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.repository.GroupLimits
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestoreGroupDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private val conversationsCollection =
        firestore.collection(ConversationDocument.COLLECTION)

    suspend fun createGroup(
        name: String,
        creatorUid: String,
        memberUids: Collection<String>
    ): String {
        val groupName = name.trim()

        require(creatorUid.isNotBlank()) { "Creator ID cannot be empty." }
        require(groupName.isNotEmpty()) { "Group name cannot be empty." }
        require(groupName.length <= GroupLimits.MAX_NAME_LENGTH) { "Group name is too long." }

        val participants = (memberUids + creatorUid)
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

        require(participants.size >= GroupLimits.MIN_OTHER_MEMBERS + 1) {
            "A group needs at least ${GroupLimits.MIN_OTHER_MEMBERS + 1} people."
        }
        require(participants.size <= GroupLimits.MAX_PARTICIPANTS) {
            "A group can have at most ${GroupLimits.MAX_PARTICIPANTS} people."
        }

        val reference = conversationsCollection.document()

        val data = mapOf(
            "conversationId" to reference.id,
            "type" to ConversationType.GROUP.value,
            "name" to groupName,
            ConversationDocument.FIELD_PARTICIPANTS to participants,
            "createdBy" to creatorUid,
            "unreadCounts" to participants.associateWith { 0L },
            "createdAt" to FieldValue.serverTimestamp(),
            ConversationDocument.FIELD_UPDATED_AT to FieldValue.serverTimestamp()
        )

        // A transaction fails when offline instead of queueing a write that
        // would create the group later, unexpectedly.
        firestore.runTransaction { transaction ->
            transaction.set(reference, data)
            Unit
        }.await()

        return reference.id
    }

    suspend fun renameGroup(conversationId: String, newName: String) {
        val groupName = newName.trim()

        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(groupName.isNotEmpty()) { "Group name cannot be empty." }
        require(groupName.length <= GroupLimits.MAX_NAME_LENGTH) { "Group name is too long." }

        val reference = conversationsCollection.document(conversationId)

        // Only "name" changes, which is exactly what the rules allow.
        firestore.runTransaction { transaction ->
            transaction.update(reference, "name", groupName)
            Unit
        }.await()
    }

    suspend fun leaveGroup(conversationId: String, uid: String) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(uid.isNotBlank()) { "User ID cannot be empty." }

        val reference = conversationsCollection.document(conversationId)

        // Removes only this user from participants and from unreadCounts.
        firestore.runTransaction { transaction ->
            transaction.update(
                reference,
                ConversationDocument.FIELD_PARTICIPANTS, FieldValue.arrayRemove(uid),
                FieldPath.of("unreadCounts", uid), FieldValue.delete()
            )
            Unit
        }.await()
    }
}