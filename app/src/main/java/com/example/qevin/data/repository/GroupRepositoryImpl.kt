package com.example.qevin.data.repository

import com.example.qevin.data.remote.FirestoreGroupDataSource
import com.example.qevin.domain.crypto.MembersWithoutKeysException
import com.example.qevin.domain.repository.GroupRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GroupRepositoryImpl @Inject constructor(
    private val dataSource: FirestoreGroupDataSource,
    private val keyDirectory: PublicKeyDirectory
) : GroupRepository {

    override suspend fun createGroup(
        name: String,
        creatorUid: String,
        memberUids: Collection<String>
    ): Result<String> = safeResult {
        requireEncryptionKeys(memberUids, except = creatorUid)
        dataSource.createGroup(name, creatorUid, memberUids)
    }

    override suspend fun renameGroup(
        conversationId: String,
        newName: String
    ): Result<Unit> =
        safeResult { dataSource.renameGroup(conversationId, newName) }

    override suspend fun leaveGroup(
        conversationId: String,
        uid: String
    ): Result<Unit> =
        safeResult { dataSource.leaveGroup(conversationId, uid) }

    override suspend fun makeAdmin(
        conversationId: String,
        memberUid: String,
        actorUid: String
    ): Result<Unit> =
        safeResult { dataSource.makeAdmin(conversationId, memberUid, actorUid) }

    override suspend fun removeMember(
        conversationId: String,
        memberUid: String,
        actorUid: String
    ): Result<Unit> =
        safeResult { dataSource.removeMember(conversationId, memberUid, actorUid) }

    override suspend fun addMembers(
        conversationId: String,
        memberUids: Collection<String>,
        actorUid: String
    ): Result<Unit> = safeResult {
        requireEncryptionKeys(memberUids, except = actorUid)
        dataSource.addMembers(conversationId, memberUids, actorUid)
    }

    /**
     * Everyone who joins must already have a published encryption key,
     * because messages are wrapped per member. Reads the server, and a failed
     * read fails the operation.
     */
    private suspend fun requireEncryptionKeys(uids: Collection<String>, except: String) {
        val lookups = keyDirectory.lookup(
            uids = uids.filter { it != except },
            maxAgeMs = KEY_MAX_AGE_MS
        )
        val without = lookups.filterValues { it !is KeyLookup.Found }.keys
        if (without.isNotEmpty()) throw MembersWithoutKeysException(without.toList())
    }

    private suspend fun <T> safeResult(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }

    private companion object {
        const val KEY_MAX_AGE_MS = 120_000L
    }
}