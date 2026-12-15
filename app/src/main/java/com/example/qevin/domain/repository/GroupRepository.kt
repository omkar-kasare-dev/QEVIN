package com.example.qevin.domain.repository

object GroupLimits {
    /** People besides the creator. */
    const val MIN_OTHER_MEMBERS = 2
    const val MAX_PARTICIPANTS = 50
    const val MAX_NAME_LENGTH = 60
}

interface GroupRepository {

    /**
     * Creates an empty group containing the creator and [memberUids].
     * Returns the new conversation ID. Fails when offline.
     */
    suspend fun createGroup(
        name: String,
        creatorUid: String,
        memberUids: Collection<String>
    ): Result<String>

    /** Renames a group. Only the creator is allowed by the security rules. */
    suspend fun renameGroup(
        conversationId: String,
        newName: String
    ): Result<Unit>

    /** Removes [uid] from the group. Fails when offline. */
    suspend fun leaveGroup(
        conversationId: String,
        uid: String
    ): Result<Unit>

    suspend fun makeAdmin(conversationId: String, memberUid: String, actorUid: String): Result<Unit>

    suspend fun removeMember(conversationId: String, memberUid: String, actorUid: String): Result<Unit>

    suspend fun addMembers(
        conversationId: String,
        memberUids: Collection<String>,
        actorUid: String
    ): Result<Unit>
}