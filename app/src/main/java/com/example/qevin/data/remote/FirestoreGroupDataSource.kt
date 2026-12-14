package com.example.qevin.data.remote

import com.example.qevin.data.remote.model.ConversationDocument
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.repository.GroupLimits
import com.google.firebase.firestore.DocumentSnapshot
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
            FIELD_ADMINS to listOf(creatorUid),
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

    /**
     * Removes this user from participants and unreadCounts. A leaving admin is
     * also removed from admins, and when that leaves none, the first remaining
     * member becomes admin so the group is never left without one.
     */
    suspend fun leaveGroup(conversationId: String, uid: String) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(uid.isNotBlank()) { "User ID cannot be empty." }

        val reference = conversationsCollection.document(conversationId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(reference)
            check(snapshot.exists()) { "Group does not exist." }

            val participants = stringList(snapshot.get(ConversationDocument.FIELD_PARTICIPANTS))
            val admins = effectiveAdmins(snapshot)

            var extra: List<Any> = mutableListOf<Any>(
                FieldPath.of(FIELD_UNREAD_COUNTS, uid), FieldValue.delete()
            )

            if (uid in admins) {
                val remaining = admins - uid
                val newAdmins = remaining.ifEmpty {
                    participants.filter { it != uid }.take(1)
                }
                extra += FIELD_ADMINS
                extra += newAdmins
            }

            transaction.update(
                reference,
                ConversationDocument.FIELD_PARTICIPANTS, FieldValue.arrayRemove(uid),
                *extra.toTypedArray()
            )
            Unit
        }.await()
    }

    /** Adds [memberUid] to the admins. The rules allow this for admins only. */
    suspend fun makeAdmin(conversationId: String, memberUid: String) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(memberUid.isNotBlank()) { "User ID cannot be empty." }

        val reference = conversationsCollection.document(conversationId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(reference)
            check(snapshot.exists()) { "Group does not exist." }

            val participants = stringList(snapshot.get(ConversationDocument.FIELD_PARTICIPANTS))
            check(memberUid in participants) { "That person is not in the group." }

            val admins = effectiveAdmins(snapshot)
            if (memberUid in admins) return@runTransaction Unit

            transaction.update(reference, FIELD_ADMINS, admins + memberUid)
            Unit
        }.await()
    }

    /** Removes one member and their unread entry. The rules allow admins only. */
    suspend fun removeMember(conversationId: String, memberUid: String) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(memberUid.isNotBlank()) { "User ID cannot be empty." }

        val reference = conversationsCollection.document(conversationId)

        firestore.runTransaction { transaction ->
            transaction.update(
                reference,
                ConversationDocument.FIELD_PARTICIPANTS, FieldValue.arrayRemove(memberUid),
                FieldPath.of(FIELD_UNREAD_COUNTS, memberUid), FieldValue.delete()
            )
            Unit
        }.await()
    }

    /**
     * Adds people who are not in the group yet, each with an unread count of 0.
     * The rules allow admins only. People already in the group are skipped.
     */
    suspend fun addMembers(conversationId: String, memberUids: Collection<String>) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }

        val wanted = memberUids.filter { it.isNotBlank() }.distinct()
        require(wanted.isNotEmpty()) { "Pick at least one person." }

        val reference = conversationsCollection.document(conversationId)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(reference)
            check(snapshot.exists()) { "Group does not exist." }

            val current = stringList(snapshot.get(ConversationDocument.FIELD_PARTICIPANTS))
            val fresh = wanted.filter { it !in current }
            if (fresh.isEmpty()) return@runTransaction Unit

            check(current.size + fresh.size <= GroupLimits.MAX_PARTICIPANTS) {
                "A group can have at most ${GroupLimits.MAX_PARTICIPANTS} people."
            }

            val extra = mutableListOf<Any>()
            fresh.forEach { uid ->
                extra += FieldPath.of(FIELD_UNREAD_COUNTS, uid)
                extra += 0L
            }

            transaction.update(
                reference,
                ConversationDocument.FIELD_PARTICIPANTS,
                FieldValue.arrayUnion(*fresh.toTypedArray()),
                *extra.toTypedArray()
            )
            Unit
        }.await()
    }

    // The stored list, or for older groups the creator. Matches the rules.
    private fun effectiveAdmins(snapshot: DocumentSnapshot): List<String> {
        val stored = stringList(snapshot.get(FIELD_ADMINS))
        if (stored.isNotEmpty()) return stored
        return listOfNotNull(snapshot.getString("createdBy")?.takeIf { it.isNotBlank() })
    }

    private fun stringList(value: Any?): List<String> =
        (value as? List<*>)?.filterIsInstance<String>().orEmpty()

    private companion object {
        const val FIELD_ADMINS = "admins"
        const val FIELD_UNREAD_COUNTS = "unreadCounts"
    }
}